package com.deang.photoguesser.party

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.model.Hello
import com.deang.photoguesser.model.Msg
import com.deang.photoguesser.model.ProtocolJson
import com.deang.photoguesser.model.Variety
import com.deang.photoguesser.photos.PlaceClassifier
import com.deang.photoguesser.photos.PlaceVerdict
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/** An approved photo from a browser / Apple Shortcut player, ready to commit to the party folder. */
class WebApprovedPhoto(
    val id: String,
    val jpeg: ByteArray,
    val location: GeoPoint,
    val takenAt: Long,
)

@Serializable
private data class WebInfoResponse(
    val hostName: String,
    val code: String,
    val maxPhotos: Int,
)

@Serializable
private data class CandidateResponse(
    val accepted: Boolean,
    val id: String? = null,
    val verdict: String,
    val lat: Double? = null,
    val lng: Double? = null,
    val reason: String? = null,
)

@Serializable
private data class ProposedItem(
    val id: String,
    val lat: Double,
    val lng: Double,
    val takenAt: Long,
    val verdict: String,
)

@Serializable
private data class ProposalResponse(
    val items: List<ProposedItem>,
    val maxPhotos: Int,
    val poolSize: Int,
    val rejectedByMl: Int,
    val canReroll: Boolean,
)

/**
 * Embedded local HTTP + WebSocket server for iPhone (and browser) players on the same Wi-Fi.
 * Runs alongside NearbyLink and emits the exact same [LinkEvent]s so HostController sees one unified lobby.
 * Incoming photos from the Apple Shortcut are classified in RAM with [PlaceClassifier] and spread with [Variety];
 * rejected photos are discarded immediately and never written to disk.
 */
class WebPartyServer(
    private val context: Context,
    private val classifier: PlaceClassifier,
    private val scope: CoroutineScope,
    private val hostInfo: () -> Triple<String, String, Int>, // (hostName, code, maxPhotos)
    private val resolvePhoto: (String) -> File?,
    private val resolveAvatar: (String) -> File?,
    private val onConfirmPhotos: (endpointId: String, photos: List<WebApprovedPhoto>) -> Unit,
    private val onAvatar: (endpointId: String, jpeg: ByteArray) -> Unit,
) {
    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<LinkEvent> = _events

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var boundPort: Int = 0

    private val sockets = ConcurrentHashMap<String, DefaultWebSocketServerSession>() // endpointId -> ws

    /** In-memory candidate buffer per web player token (wiped on confirm, disconnect, or party stop). */
    private class CandidatePool {
        val mutex = Mutex()
        val all = LinkedHashMap<String, Candidate>()
        val proposed = ArrayList<String>()
        val rejectedIds = HashSet<String>()
        var rejectedByMl: Int = 0
    }

    private class Candidate(
        val id: String,
        val jpeg: ByteArray,
        val location: GeoPoint,
        val takenAt: Long,
        val verdict: PlaceVerdict,
    )

    private val pools = ConcurrentHashMap<String, CandidatePool>()

    fun start(code: String): String? {
        stop()
        val ip = localWifiIpv4() ?: return null
        val ports = (8080..8090).toList()
        for (port in ports) {
            val started = runCatching {
                embeddedServer(CIO, port = port, host = "0.0.0.0") {
                    install(WebSockets)
                    routing {
                        get("/") {
                            val html = context.assets.open("web/index.html").bufferedReader().use { it.readText() }
                            call.respondText(html, ContentType.Text.Html)
                        }
                        get("/oneui.css") {
                            val css = context.assets.open("web/oneui.css").bufferedReader().use { it.readText() }
                            call.respondText(css, ContentType.Text.CSS)
                        }
                        get("/PhotoGuesser.shortcut") {
                            val bytes = context.assets.open("web/PhotoGuesser.shortcut").use { it.readBytes() }
                            call.response.header(HttpHeaders.ContentDisposition, "inline; filename=\"PhotoGuesser.shortcut\"")
                            call.respondBytes(bytes, ContentType.Application.OctetStream)
                        }
                        get("/api/info") {
                            val (hostName, partyCode, maxPhotos) = hostInfo()
                            call.respondText(
                                json.encodeToString(WebInfoResponse.serializer(), WebInfoResponse(hostName, partyCode, maxPhotos)),
                                ContentType.Application.Json,
                            )
                        }
                        webSocket("/ws") {
                            val token = call.request.queryParameters["token"]?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                            val name = call.request.queryParameters["name"]?.trim()?.take(24).orEmpty().ifBlank { "Player" }
                            val playerId = call.request.queryParameters["id"]?.takeIf { it.isNotBlank() } ?: token
                            val endpointId = endpointOf(token)
                            sockets[endpointId] = this
                            _events.tryEmit(LinkEvent.Connected(endpointId, name))
                            _events.tryEmit(LinkEvent.Message(endpointId, Hello(playerId, name)))
                            try {
                                for (frame in incoming) {
                                    if (frame is Frame.Text) {
                                        runCatching {
                                            val msg = ProtocolJson.decodeFromString(Msg.serializer(), frame.readText())
                                            _events.tryEmit(LinkEvent.Message(endpointId, msg))
                                        }.onFailure { Log.w(TAG, "Bad WS message from $endpointId", it) }
                                    }
                                }
                            } finally {
                                if (sockets[endpointId] === this) {
                                    sockets.remove(endpointId)
                                    _events.tryEmit(LinkEvent.Disconnected(endpointId))
                                }
                            }
                        }

                        // Shortcut or manual upload: classify in RAM, never write rejected photos to disk.
                        post("/api/candidate") {
                            val token = call.request.queryParameters["token"]?.takeIf { it.isNotBlank() }
                                ?: return@post call.respond(HttpStatusCode.BadRequest, "Missing token")
                            val force = call.request.queryParameters["force"] == "1"
                            val raw = runCatching { call.receive<ByteArray>() }.getOrNull()
                                ?: return@post call.respond(HttpStatusCode.BadRequest, "Empty body")
                            if (raw.isEmpty() || raw.size > 25 * 1024 * 1024) {
                                return@post call.respond(HttpStatusCode.PayloadTooLarge, "Invalid image size")
                            }

                            val lat = (call.request.headers["X-Lat"] ?: call.request.queryParameters["lat"])?.toDoubleOrNull()
                            val lng = (call.request.headers["X-Lng"] ?: call.request.queryParameters["lng"])?.toDoubleOrNull()
                            val taken = (call.request.headers["X-Taken"] ?: call.request.queryParameters["taken"])?.toLongOrNull()
                                ?: System.currentTimeMillis()
                            val loc = if (lat != null && lng != null && !(lat == 0.0 && lng == 0.0)) {
                                GeoPoint(lat, lng)
                            } else {
                                readExifLocation(raw)
                            }
                            if (loc == null) {
                                return@post call.respondText(
                                    json.encodeToString(CandidateResponse.serializer(), CandidateResponse(false, verdict = "NoLocation", reason = "No GPS location")),
                                    ContentType.Application.Json,
                                )
                            }

                            val decoded = decodeNormalizedJpeg(raw, maxSide = 1600)
                                ?: return@post call.respond(HttpStatusCode.BadRequest, "Unreadable image")
                            val (bmp, jpeg) = decoded
                            val verdict = try {
                                classifier.classifyBitmap(bmp)
                            } finally {
                                bmp.recycle()
                            }

                            val pool = pools.computeIfAbsent(token) { CandidatePool() }
                            if (!force && verdict == PlaceVerdict.NotPlace) {
                                pool.mutex.withLock { pool.rejectedByMl++ }
                                return@post call.respondText(
                                    json.encodeToString(CandidateResponse.serializer(), CandidateResponse(false, verdict = verdict.name, lat = loc.lat, lng = loc.lng)),
                                    ContentType.Application.Json,
                                )
                            }

                            val id = UUID.randomUUID().toString()
                            pool.mutex.withLock {
                                // Cap in-memory buffer per player to keep host RAM bounded.
                                if (pool.all.size >= 45) {
                                    val dropKey = pool.all.keys.firstOrNull { it !in pool.proposed }
                                    if (dropKey != null) pool.all.remove(dropKey)
                                }
                                pool.all[id] = Candidate(id, jpeg, loc, taken, verdict)
                                if (force && pool.proposed.size < hostInfo().third) {
                                    pool.proposed += id
                                }
                            }
                            call.respondText(
                                json.encodeToString(CandidateResponse.serializer(), CandidateResponse(true, id = id, verdict = verdict.name, lat = loc.lat, lng = loc.lng)),
                                ContentType.Application.Json,
                            )
                        }

                        // Run Variety.pick on the player's in-memory filtered candidates.
                        post("/api/propose") {
                            val token = call.request.queryParameters["token"]?.takeIf { it.isNotBlank() }
                                ?: return@post call.respond(HttpStatusCode.BadRequest, "Missing token")
                            val pool = pools.computeIfAbsent(token) { CandidatePool() }
                            val maxPhotos = hostInfo().third
                            val response = pool.mutex.withLock {
                                rebuildProposal(pool, maxPhotos)
                                buildProposalResponse(pool, maxPhotos)
                            }
                            call.respondText(json.encodeToString(ProposalResponse.serializer(), response), ContentType.Application.Json)
                        }

                        get("/api/proposal") {
                            val token = call.request.queryParameters["token"]?.takeIf { it.isNotBlank() }
                                ?: return@get call.respond(HttpStatusCode.BadRequest, "Missing token")
                            val pool = pools[token]
                            val maxPhotos = hostInfo().third
                            val response = if (pool == null) {
                                ProposalResponse(emptyList(), maxPhotos, 0, 0, false)
                            } else {
                                pool.mutex.withLock {
                                    if (pool.proposed.isEmpty() && pool.all.isNotEmpty()) rebuildProposal(pool, maxPhotos)
                                    buildProposalResponse(pool, maxPhotos)
                                }
                            }
                            call.respondText(json.encodeToString(ProposalResponse.serializer(), response), ContentType.Application.Json)
                        }

                        get("/api/candidate/{id}") {
                            val token = call.request.queryParameters["token"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                            val pool = pools[token] ?: return@get call.respond(HttpStatusCode.NotFound)
                            val bytes = pool.mutex.withLock { pool.all[id]?.jpeg } ?: return@get call.respond(HttpStatusCode.NotFound)
                            call.response.header(HttpHeaders.CacheControl, "private, max-age=600")
                            call.respondBytes(bytes, ContentType.Image.JPEG)
                        }

                        post("/api/reroll") {
                            val token = call.request.queryParameters["token"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val photoId = call.request.queryParameters["photoId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val pool = pools[token] ?: return@post call.respond(HttpStatusCode.NotFound)
                            val maxPhotos = hostInfo().third
                            val response = pool.mutex.withLock {
                                pool.rejectedIds += photoId
                                val idx = pool.proposed.indexOf(photoId)
                                val others = pool.proposed.filterNot { it == photoId }.mapNotNull { pool.all[it] }
                                val remaining = pool.all.values.filter { it.id !in pool.rejectedIds && it.id !in pool.proposed }
                                val replacement = pickFromPool(remaining, 1, already = others).firstOrNull()
                                if (idx >= 0) {
                                    if (replacement != null) pool.proposed[idx] = replacement.id
                                    else pool.proposed.removeAt(idx)
                                }
                                buildProposalResponse(pool, maxPhotos)
                            }
                            call.respondText(json.encodeToString(ProposalResponse.serializer(), response), ContentType.Application.Json)
                        }

                        post("/api/remove-proposal") {
                            val token = call.request.queryParameters["token"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val photoId = call.request.queryParameters["photoId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val pool = pools[token] ?: return@post call.respond(HttpStatusCode.NotFound)
                            val maxPhotos = hostInfo().third
                            val response = pool.mutex.withLock {
                                pool.rejectedIds += photoId
                                pool.proposed.remove(photoId)
                                buildProposalResponse(pool, maxPhotos)
                            }
                            call.respondText(json.encodeToString(ProposalResponse.serializer(), response), ContentType.Application.Json)
                        }

                        post("/api/clear-candidates") {
                            val token = call.request.queryParameters["token"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            pools.remove(token)
                            call.respondText("""{"ok":true}""", ContentType.Application.Json)
                        }

                        post("/api/confirm") {
                            val token = call.request.queryParameters["token"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val pool = pools.remove(token)
                            val approved = if (pool == null) emptyList() else pool.mutex.withLock {
                                pool.proposed.mapNotNull { id ->
                                    pool.all[id]?.let { WebApprovedPhoto(it.id, it.jpeg, it.location, it.takenAt) }
                                }
                            }
                            onConfirmPhotos(endpointOf(token), approved)
                            call.respondText("""{"ok":true,"count":${approved.size}}""", ContentType.Application.Json)
                        }

                        post("/api/avatar") {
                            val token = call.request.queryParameters["token"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val raw = runCatching { call.receive<ByteArray>() }.getOrNull() ?: return@post call.respond(HttpStatusCode.BadRequest)
                            val jpeg = encodeSquareAvatar(raw) ?: return@post call.respond(HttpStatusCode.BadRequest)
                            onAvatar(endpointOf(token), jpeg)
                            call.respondText("""{"ok":true}""", ContentType.Application.Json)
                        }

                        get("/api/photo/{id}") {
                            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                            val file = resolvePhoto(id)?.takeIf { it.exists() } ?: return@get call.respond(HttpStatusCode.NotFound)
                            call.response.header(HttpHeaders.CacheControl, "private, max-age=3600")
                            call.respondFile(file)
                        }

                        get("/api/avatar/{name}") {
                            val name = call.parameters["name"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                            val file = resolveAvatar(name)?.takeIf { it.exists() } ?: return@get call.respond(HttpStatusCode.NotFound)
                            call.response.header(HttpHeaders.CacheControl, "no-cache")
                            call.respondFile(file)
                        }
                    }
                }.start(wait = false)
            }.getOrNull()
            if (started != null) {
                server = started
                boundPort = port
                return PartyQr.webLink(ip, port, code)
            }
        }
        return null
    }

    fun send(to: Collection<String>, msg: Msg) {
        val webTargets = to.filter { isWebEndpoint(it) }
        if (webTargets.isEmpty()) return
        val text = ProtocolJson.encodeToString(Msg.serializer(), msg)
        scope.launch(Dispatchers.IO) {
            webTargets.forEach { ep ->
                runCatching { sockets[ep]?.send(Frame.Text(text)) }
            }
        }
    }

    fun disconnect(endpointId: String) {
        if (!isWebEndpoint(endpointId)) return
        val ws = sockets.remove(endpointId) ?: return
        pools.remove(endpointId.removePrefix(WEB_PREFIX))
        scope.launch(Dispatchers.IO) { runCatching { ws.incoming.cancel() } }
    }

    fun stop() {
        runCatching { server?.stop(200, 500) }
        server = null
        boundPort = 0
        sockets.clear()
        pools.clear()
    }

    private suspend fun rebuildProposal(pool: CandidatePool, maxPhotos: Int) {
        val available = pool.all.values.filter { it.id !in pool.rejectedIds }
        val picked = pickFromPool(available, maxPhotos)
        pool.proposed.clear()
        pool.proposed.addAll(picked.map { it.id })
    }

    private suspend fun pickFromPool(candidates: List<Candidate>, count: Int, already: List<Candidate> = emptyList()): List<Candidate> {
        if (candidates.isEmpty() || count <= 0) return emptyList()
        val places = Variety.pick(candidates, count, location = { it.location }, already = already) { it.verdict == PlaceVerdict.Place }
        val rest = if (places.size < count) {
            val taken = places.mapTo(HashSet()) { it.id }
            Variety.pick(candidates.filterNot { it.id in taken }, count - places.size, location = { it.location }, already = already + places) {
                it.verdict != PlaceVerdict.NotPlace
            }
        } else emptyList()
        return places + rest
    }

    private fun buildProposalResponse(pool: CandidatePool, maxPhotos: Int): ProposalResponse {
        val items = pool.proposed.mapNotNull { id ->
            pool.all[id]?.let { ProposedItem(it.id, it.location.lat, it.location.lng, it.takenAt, it.verdict.name) }
        }
        val remaining = pool.all.keys.count { it !in pool.rejectedIds && it !in pool.proposed }
        return ProposalResponse(
            items = items,
            maxPhotos = maxPhotos,
            poolSize = pool.all.size,
            rejectedByMl = pool.rejectedByMl,
            canReroll = remaining > 0,
        )
    }

    private fun readExifLocation(bytes: ByteArray): GeoPoint? = runCatching {
        val ll = ExifInterface(ByteArrayInputStream(bytes)).latLong ?: return null
        if ((ll[0] == 0.0 && ll[1] == 0.0) || ll[0].isNaN() || ll[1].isNaN()) null else GeoPoint(ll[0], ll[1])
    }.getOrNull()

    /** Decodes raw image bytes into an upright, maxSide-bounded Bitmap + stripped JPEG bytes. */
    private fun decodeNormalizedJpeg(raw: ByteArray, maxSide: Int): Pair<Bitmap, ByteArray>? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxSide * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(raw)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        val maxDim = max(decoded.width, decoded.height)
        if (maxDim > maxSide) {
            val scale = maxSide.toFloat() / maxDim
            matrix.postScale(scale, scale)
        }
        val finalBmp = if (!matrix.isIdentity) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else decoded
        val out = ByteArrayOutputStream()
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        finalBmp to out.toByteArray()
    }.getOrNull()

    private fun encodeSquareAvatar(raw: ByteArray): ByteArray? = runCatching {
        val (bmp, _) = decodeNormalizedJpeg(raw, maxSide = 768) ?: return null
        val side = minOf(bmp.width, bmp.height)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        if (sq !== bmp) bmp.recycle()
        val scaled = Bitmap.createScaledBitmap(sq, 384, 384, true)
        if (scaled !== sq) sq.recycle()
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        scaled.recycle()
        out.toByteArray()
    }.getOrNull()

    companion object {
        private const val TAG = "WebPartyServer"
        const val WEB_PREFIX = "web:"
        fun isWebEndpoint(endpointId: String) = endpointId.startsWith(WEB_PREFIX)
        fun endpointOf(token: String) = "$WEB_PREFIX$token"

        /** Finds the host's local Wi-Fi IPv4 address (prefers 192.168.x.x / 10.x.x.x / 172.16-31.x.x). */
        fun localWifiIpv4(): String? = runCatching {
            val addrs = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { iface ->
                    iface.inetAddresses.toList()
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                        .map { iface.name.lowercase() to it }
                }
            val preferred = addrs.firstOrNull { (name, ip) ->
                (name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("ap")) && ip.isSiteLocalAddress
            } ?: addrs.firstOrNull { (_, ip) -> ip.isSiteLocalAddress } ?: addrs.firstOrNull()
            preferred?.second?.hostAddress
        }.getOrNull()
    }
}
