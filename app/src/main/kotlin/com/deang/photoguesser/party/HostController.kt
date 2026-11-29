package com.deang.photoguesser.party

import android.content.Context
import com.deang.photoguesser.model.AsyncProgress
import com.deang.photoguesser.model.AvatarMeta
import com.deang.photoguesser.model.MyResult
import com.deang.photoguesser.model.PlayerProgress
import com.deang.photoguesser.model.Prefetch
import com.deang.photoguesser.model.FlavorConfig
import com.deang.photoguesser.model.GameOver
import com.deang.photoguesser.model.Geo
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.model.Guess
import com.deang.photoguesser.model.Hello
import com.deang.photoguesser.model.GuessProgress
import com.deang.photoguesser.model.GuessResult
import com.deang.photoguesser.model.Lobby
import com.deang.photoguesser.model.PhotoMeta
import com.deang.photoguesser.model.PlayerAvatar
import com.deang.photoguesser.model.PlayerInfo
import com.deang.photoguesser.model.Rename
import com.deang.photoguesser.model.Reveal
import com.deang.photoguesser.model.RoundStart
import com.deang.photoguesser.model.Standing
import com.deang.photoguesser.model.UploadDone
import com.deang.photoguesser.model.Variety
import com.deang.photoguesser.model.Welcome
import com.deang.photoguesser.photos.PlaceClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

enum class HostPhase { Lobby, Guessing, Reveal, Live, Over }

/** A photo every player has dealt with (self-paced mode): shown in the tablet's carousel. */
data class CompletedPhoto(val photo: PartyPhoto, val results: List<GuessResult>)

/** Self-paced game state on the tablet. */
data class LiveState(val progress: List<PlayerProgress> = emptyList(), val completed: List<CompletedPhoto> = emptyList())

data class HostPlayer(
    val name: String,
    val endpointId: String?,
    /** Permanent device ID (from [Hello]); the leaderboard key. */
    val id: String = "",
    val ready: Boolean = false,
    val score: Int = 0,
    val avatar: File? = null,
) {
    val connected get() = endpointId != null
}

data class PartyPhoto(val id: String, val owner: String, val file: File, val location: GeoPoint, val takenAt: Long)

data class HostState(
    val phase: HostPhase = HostPhase.Lobby,
    val advertising: Boolean = false,
    val hostName: String = "",
    /** 4-digit party code (in the QR and in the advertised name, e.g. "Host · 4821"). */
    val code: String = "",
    /** Local Wi-Fi URL for iPhone / browser players (e.g. "http://192.168.1.20:8080/?code=4821"), null if offline. */
    val webUrl: String? = null,
    val partyDir: File? = null,
    val players: List<HostPlayer> = emptyList(),
    val photos: List<PartyPhoto> = emptyList(),
    val receiving: Int = 0,
    val roundSeconds: Int = 60,
    val maxPhotos: Int = 10,
    val round: Int = 0,
    val total: Int = 0,
    val current: PartyPhoto? = null,
    val secondsLeft: Int = 0,
    /** Optional rule: end the round as soon as this % of players guessed (0 = off). */
    val endEarlyPercent: Int = 0,
    /** Host option: the person who took the photo may guess it too. */
    val ownerCanGuess: Boolean = false,
    /** Host option: bonus points for guessing fast (while on, the host can't skip a photo early). */
    val speedBonus: Boolean = true,
    /** Self-paced only: each player gets the photos in a different random order. */
    val randomOrder: Boolean = true,
    /** Self-paced game in progress (speed bonus on). */
    val live: LiveState = LiveState(),
    /** Host's roasts & quotes (editable, saved on this device). */
    val flavor: FlavorConfig = FlavorConfig(),
    /** Final-screen roast for last place. */
    val finalRoast: String? = null,
    val guesses: Map<String, GeoPoint> = emptyMap(),
    val reveal: Reveal? = null,
    val error: String? = null,
) {
    val standings: List<Standing> get() = players.map { Standing(it.name, it.score, it.id) }.sortedByDescending { it.score }
    val canStart: Boolean get() = photos.isNotEmpty() && players.count { it.connected } >= 1 && receiving == 0
    fun photosOf(name: String) = photos.count { it.owner == name }
    fun avatarOf(name: String): File? = players.firstOrNull { it.name == name }?.avatar
}

const val MAX_SPEED_POINTS = 1000

/**
 * Runs the party on the tablet: lobby, receiving photos, rounds, timer and scoring.
 * Received photos live in a temporary party folder that is deleted when the party ends.
 */
class HostController(
    private val context: Context,
    private val link: NearbyLink,
    private val storage: PartyStorage,
    private val leaderboard: Leaderboard,
    private val flavorStore: FlavorStore,
    private val classifier: PlaceClassifier,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(HostState())
    val state: StateFlow<HostState> = _state

    /** Outbound messages for the host device itself when playing in "Host & Play" mode. */
    private val _localMessages = kotlinx.coroutines.flow.MutableSharedFlow<com.deang.photoguesser.model.Msg>(extraBufferCapacity = 64)
    val localMessages: kotlinx.coroutines.flow.SharedFlow<com.deang.photoguesser.model.Msg> = _localMessages

    private val webServer = WebPartyServer(
        context = context,
        classifier = classifier,
        scope = scope,
        hostInfo = { val s = _state.value; Triple(s.hostName, s.code, s.maxPhotos) },
        resolvePhoto = { id -> _state.value.photos.firstOrNull { it.id == id }?.file },
        resolveAvatar = { name -> _state.value.players.firstOrNull { it.name == name }?.avatar },
        onConfirmPhotos = { ep, photos -> scope.launch { commitWebPhotos(ep, photos) } },
        onAvatar = { ep, jpeg -> scope.launch { saveWebAvatar(ep, jpeg) } },
    )

    private val pendingMeta = HashMap<Long, Pair<String, PhotoMeta>>() // payloadId → (owner, meta)
    private val pendingFiles = HashMap<Long, File>()                    // payloadId → received file
    private val pendingAvatars = HashMap<Long, String>()                 // payloadId → endpointId
    private var order: List<PartyPhoto> = emptyList()
    private var scaleKm = 50.0
    private var timerJob: Job? = null
    private var eventsJob: Job? = null
    private var webEventsJob: Job? = null
    private var roundStartedAt = 0L
    private val guessMillis = HashMap<String, Long>()

    // Self-paced mode (per player, keyed by nickname).
    private val queues = HashMap<String, List<PartyPhoto>>()
    private val nextIndex = HashMap<String, Int>()
    private val sentAt = HashMap<String, Long>()
    private val playerTimers = HashMap<String, Job>()
    private val photoResults = HashMap<String, MutableMap<String, GuessResult>>()
    private val completedIds = HashSet<String>()

    // Prefetch: each player's photos are sent ahead, one at a time per phone, so the next photo is already there.
    private val prefetchQueues = HashMap<String, ArrayDeque<PartyPhoto>>() // endpointId → photos still to send
    private val prefetchInFlight = HashMap<String, Pair<Long, String>>()     // endpointId → (payloadId, photoId)
    private val prefetched = HashSet<String>()                               // "endpointId|photoId" delivered

    fun start(baseName: String) {
        val code = PartyQr.newCode()
        val hostName = PartyQr.advertisedName(baseName, code)
        _state.value = HostState(hostName = hostName, code = code, partyDir = storage.newPartyDir(), flavor = flavorStore.load())
        eventsJob?.cancel()
        webEventsJob?.cancel()
        eventsJob = scope.launch { link.events.collect(::onEvent) }
        webEventsJob = scope.launch { webServer.events.collect(::onEvent) }
        scope.launch(Dispatchers.IO) {
            val url = runCatching { webServer.start(code) }.getOrNull()
            _state.update { it.copy(webUrl = url) }
        }
        scope.launch {
            runCatching { link.startHosting(hostName) }
                .onSuccess { _state.update { it.copy(advertising = true, error = null) } }
                .onFailure { e -> _state.update { it.copy(error = "Can't start the party: ${e.message}") } }
        }
    }

    /** Ends the party and deletes every photo (and avatar) received from the players. */
    fun stop() {
        timerJob?.cancel(); eventsJob?.cancel(); webEventsJob?.cancel()
        resetSelfPaced()
        link.stopAll()
        webServer.stop()
        val dir = _state.value.partyDir
        _state.value = HostState()
        scope.launch(Dispatchers.IO) {
            dir?.deleteRecursively()
            File(context.cacheDir, "incoming").deleteRecursively()
            storage.root.listFiles()?.forEach { it.deleteRecursively() } // leftovers from older parties
        }
    }

    private fun sendMsg(to: Collection<String>, msg: com.deang.photoguesser.model.Msg) {
        val local = to.any { it == LOCAL_ENDPOINT }
        val (web, nearby) = to.filterNot { it == LOCAL_ENDPOINT }.partition { WebPartyServer.isWebEndpoint(it) }
        if (local) _localMessages.tryEmit(msg)
        if (nearby.isNotEmpty()) link.send(nearby, msg)
        if (web.isNotEmpty()) webServer.send(web, msg)
    }

    /** Joins this hosting device itself as a player ("Host & Play" mode, no tablet required). */
    fun joinLocal(playerId: String, name: String, avatar: File?) {
        scope.launch {
            onEvent(LinkEvent.Connected(LOCAL_ENDPOINT, name))
            onEvent(LinkEvent.Message(LOCAL_ENDPOINT, Hello(playerId, name)))
            if (avatar != null && avatar.exists()) updateLocalAvatar(avatar)
        }
    }

    /** Delivers a protocol message from the local player directly into this HostController. */
    fun sendLocal(msg: com.deang.photoguesser.model.Msg) {
        scope.launch { onEvent(LinkEvent.Message(LOCAL_ENDPOINT, msg)) }
    }

    /** Commits the local player's encoded photos into the party folder and marks them ready. */
    fun commitLocalPhotos(encoded: List<Triple<String, File, Pair<GeoPoint, Long>>>) {
        scope.launch {
            val owner = nameOf(LOCAL_ENDPOINT) ?: return@launch
            val partyDir = _state.value.partyDir ?: return@launch
            val maxPhotos = _state.value.maxPhotos
            val dir = storage.playerDir(partyDir, owner)
            val saved = withContext(Dispatchers.IO) {
                encoded.take(maxPhotos).map { (id, src, meta) ->
                    val dest = File(dir, "$id.jpg")
                    src.copyTo(dest, overwrite = true)
                    src.delete()
                    PartyPhoto(id, owner, dest, meta.first, meta.second)
                }
            }
            _state.update { st ->
                val keep = st.photos.filterNot { it.owner == owner }
                st.copy(
                    photos = keep + saved,
                    players = st.players.map { if (it.endpointId == LOCAL_ENDPOINT) it.copy(ready = true) else it },
                )
            }
            broadcastLobby()
        }
    }

    /** Updates the local player's avatar on the host and shares it with all connected players. */
    fun updateLocalAvatar(file: File?) {
        scope.launch {
            val partyDir = _state.value.partyDir ?: return@launch
            val dest = if (file != null && file.exists()) {
                withContext(Dispatchers.IO) {
                    val dir = File(partyDir, ".avatars").apply { mkdirs() }
                    File(dir, "local-${System.currentTimeMillis()}.jpg").also { file.copyTo(it, overwrite = true) }
                }
            } else null
            _state.update { s -> s.copy(players = s.players.map { if (it.endpointId == LOCAL_ENDPOINT) it.copy(avatar = dest) else it }) }
            _state.value.players.firstOrNull { it.endpointId == LOCAL_ENDPOINT }?.let { shareAvatar(it, connectedIds()) }
        }
    }

    fun resolvePhotoFile(photoId: String): File? = _state.value.photos.firstOrNull { it.id == photoId }?.file

    companion object {
        const val LOCAL_ENDPOINT = "local:host"
        const val LOCAL_PAYLOAD_ID = -2L
    }

    fun setRoundSeconds(s: Int) { _state.update { it.copy(roundSeconds = s) }; broadcastLobby() }
    fun setMaxPhotos(n: Int) { _state.update { it.copy(maxPhotos = n) }; broadcastLobby() }

    fun removePlayer(name: String) {
        val p = _state.value.players.firstOrNull { it.name == name } ?: return
        p.endpointId?.let {
            if (it == LOCAL_ENDPOINT) return@let
            if (WebPartyServer.isWebEndpoint(it)) webServer.disconnect(it) else link.disconnect(it)
        }
        _state.value.photos.filter { it.owner == name }.forEach { it.file.delete() }
        _state.update { s -> s.copy(players = s.players - p, photos = s.photos.filterNot { it.owner == name }) }
        broadcastLobby()
    }

    private suspend fun onEvent(e: LinkEvent) {
        when (e) {
            is LinkEvent.Connected -> onPlayerConnected(e.id, e.name)
            is LinkEvent.Disconnected -> {
                nameOf(e.id)?.let { playerTimers.remove(it)?.cancel() }
                _state.update { s -> s.copy(players = s.players.map { if (it.endpointId == e.id) it.copy(endpointId = null) else it }) }
                broadcastLobby()
                checkGuesses()
                if (_state.value.phase == HostPhase.Live) checkEnd()
            }
            is LinkEvent.Message -> when (val m = e.msg) {
                is PhotoMeta -> {
                    val owner = nameOf(e.from) ?: return
                    pendingMeta[m.payloadId] = owner to m
                    _state.update { it.copy(receiving = pendingMeta.size) }
                    tryMatch(m.payloadId)
                }
                is AvatarMeta -> {
                    pendingAvatars[m.payloadId] = e.from
                    pendingFiles.remove(m.payloadId)?.let { saveAvatar(e.from, it) }
                }
                is Rename -> onRename(e.from, m.name)
                is Hello -> onHello(e.from, m)
                is UploadDone -> {
                    _state.update { s -> s.copy(players = s.players.map { if (it.endpointId == e.from) it.copy(ready = true) else it }) }
                    broadcastLobby()
                }
                is Guess -> onGuess(e.from, m)
                else -> Unit
            }
            is LinkEvent.FileReceived -> {
                val tmp = File(context.cacheDir, "incoming").apply { mkdirs() }.let { File(it, "${e.payloadId}.jpg") }
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(e.uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                        context.contentResolver.delete(e.uri, null, null)
                    }
                }
                val avatarOwner = pendingAvatars[e.payloadId]
                if (avatarOwner != null) saveAvatar(avatarOwner, tmp)
                else { pendingFiles[e.payloadId] = tmp; tryMatch(e.payloadId) }
            }
            is LinkEvent.FileSent -> onPrefetchDone(e.to, e.payloadId, ok = true)
            is LinkEvent.FileFailed -> {
                prefetchInFlight.entries.firstOrNull { it.value.first == e.payloadId }?.let { onPrefetchDone(it.key, e.payloadId, ok = false) }
                pendingMeta.remove(e.payloadId); pendingFiles.remove(e.payloadId); pendingAvatars.remove(e.payloadId)
                _state.update { it.copy(receiving = pendingMeta.size) }
            }
            else -> Unit
        }
    }

    private fun saveAvatar(endpointId: String, tmp: File) {
        pendingAvatars.entries.removeAll { it.value == endpointId && pendingFiles[it.key] == null }
        val dir = File(_state.value.partyDir ?: return, ".avatars").apply { mkdirs() }
        val dest = File(dir, "$endpointId-${System.currentTimeMillis()}.jpg")
        tmp.copyTo(dest, overwrite = true); tmp.delete()
        _state.update { s -> s.copy(players = s.players.map { if (it.endpointId == endpointId) it.copy(avatar = dest) else it }) }
        _state.value.players.firstOrNull { it.endpointId == endpointId }?.let { shareAvatar(it, connectedIds()) }
    }

    /** Saves approved photos from a web / Apple Shortcut player into the party folder and marks them ready. */
    private suspend fun commitWebPhotos(endpointId: String, approved: List<WebApprovedPhoto>) {
        val owner = nameOf(endpointId) ?: return
        val partyDir = _state.value.partyDir ?: return
        val maxPhotos = _state.value.maxPhotos
        val dir = storage.playerDir(partyDir, owner)
        val saved = withContext(Dispatchers.IO) {
            approved.take(maxPhotos).map { p ->
                val dest = File(dir, "${p.id}.jpg")
                dest.writeBytes(p.jpeg)
                PartyPhoto(p.id, owner, dest, p.location, p.takenAt)
            }
        }
        _state.update { st ->
            val keep = st.photos.filterNot { it.owner == owner }
            st.copy(
                photos = keep + saved,
                players = st.players.map { if (it.endpointId == endpointId) it.copy(ready = true) else it },
            )
        }
        broadcastLobby()
    }

    /** Saves a selfie uploaded from a web player and shares it with everyone. */
    private suspend fun saveWebAvatar(endpointId: String, jpeg: ByteArray) {
        val partyDir = _state.value.partyDir ?: return
        val dest = withContext(Dispatchers.IO) {
            val dir = File(partyDir, ".avatars").apply { mkdirs() }
            File(dir, "web-${endpointId.hashCode().toUInt()}-${System.currentTimeMillis()}.jpg").apply { writeBytes(jpeg) }
        }
        _state.update { s -> s.copy(players = s.players.map { if (it.endpointId == endpointId) it.copy(avatar = dest) else it }) }
        _state.value.players.firstOrNull { it.endpointId == endpointId }?.let { shareAvatar(it, connectedIds()) }
    }

    /** Sends [p]'s selfie to the given phones so they can show it on maps and scoreboards. */
    private fun shareAvatar(p: HostPlayer, to: List<String>) {
        val file = p.avatar?.takeIf { it.exists() } ?: return
        if (to.isEmpty()) return
        val local = to.any { it == LOCAL_ENDPOINT }
        val (web, nearby) = to.filterNot { it == LOCAL_ENDPOINT }.partition { WebPartyServer.isWebEndpoint(it) }
        if (local) _localMessages.tryEmit(PlayerAvatar(p.name, LOCAL_PAYLOAD_ID))
        if (nearby.isNotEmpty()) {
            val prepared = link.prepareFile(file)
            link.send(nearby, PlayerAvatar(p.name, prepared.payloadId))
            prepared.send(nearby)
        }
        if (web.isNotEmpty()) {
            webServer.send(web, PlayerAvatar(p.name, 0L))
        }
    }

    private fun onPlayerConnected(endpointId: String, requested: String) {
        val s = _state.value
        val clean = requested.trim().ifBlank { "Player" }.take(24)
        // Re-join: same name, currently away → take that seat back (keeps photos & score).
        val away = s.players.firstOrNull { it.name.equals(clean, ignoreCase = true) && !it.connected }
        val name = away?.name ?: uniqueName(clean, s.players.map { it.name })
        _state.update { st ->
            st.copy(players = if (away != null) st.players.map { if (it === away) it.copy(endpointId = endpointId) else it }
            else st.players + HostPlayer(name, endpointId))
        }
        sendMsg(listOf(endpointId), Welcome(name, s.hostName, s.maxPhotos))
        broadcastLobby()
        // Catch the newcomer up on everyone's selfies.
        _state.value.players.filter { it.endpointId != endpointId }.forEach { shareAvatar(it, listOf(endpointId)) }
        val cur = _state.value
        if (cur.phase == HostPhase.Guessing && cur.current != null) sendRound(listOf(endpointId), cur)
        if (cur.phase == HostPhase.Live && queues.containsKey(name)) {
            val q = queues.getValue(name)
            startPrefetch(endpointId, q.drop((nextIndex[name] ?: 0) + 1))
            sendNextTo(name)
        }
    }

    /**
     * The player's permanent ID arrives. If a disconnected seat has the same ID (they dropped and rejoined),
     * the new connection takes that seat back with its photos and score, under the current nickname.
     */
    private fun onHello(endpointId: String, hello: Hello) {
        val s = _state.value
        val seat = s.players.firstOrNull { it.endpointId == endpointId } ?: return
        val old = s.players.firstOrNull { it !== seat && it.id == hello.id && hello.id.isNotBlank() }
        if (old == null) {
            _state.update { st -> st.copy(players = st.players.map { if (it === seat) it.copy(id = hello.id) else it }) }
            return
        }
        _state.update { st ->
            st.copy(
                players = st.players.filterNot { it === seat }.map { if (it === old) it.copy(endpointId = endpointId, name = seat.name, avatar = seat.avatar ?: it.avatar) else it },
                photos = st.photos.map { if (it.owner == old.name) it.copy(owner = seat.name) else it },
            )
        }
        broadcastLobby()
    }

    private fun onRename(endpointId: String, requested: String) {
        val s = _state.value
        val p = s.players.firstOrNull { it.endpointId == endpointId } ?: return
        if (s.phase != HostPhase.Lobby) return
        val clean = requested.trim().take(24).ifBlank { return }
        val name = if (clean.equals(p.name, true)) clean else uniqueName(clean, s.players.filter { it !== p }.map { it.name })
        _state.update { st ->
            st.copy(
                players = st.players.map { if (it === p) it.copy(name = name) else it },
                photos = st.photos.map { if (it.owner == p.name) it.copy(owner = name) else it },
            )
        }
        sendMsg(listOf(endpointId), Welcome(name, s.hostName, s.maxPhotos))
        broadcastLobby()
        // Phones key selfies by name: resend under the new name.
        _state.value.players.firstOrNull { it.endpointId == endpointId }?.let { shareAvatar(it, connectedIds()) }
    }

    private fun uniqueName(base: String, taken: List<String>): String {
        if (taken.none { it.equals(base, true) }) return base
        var i = 2
        while (taken.any { it.equals("$base $i", true) }) i++
        return "$base $i"
    }

    private fun nameOf(endpointId: String) = _state.value.players.firstOrNull { it.endpointId == endpointId }?.name

    private fun tryMatch(payloadId: Long) {
        val (owner, meta) = pendingMeta[payloadId] ?: return
        val file = pendingFiles[payloadId] ?: return
        pendingMeta.remove(payloadId); pendingFiles.remove(payloadId)
        val s = _state.value
        val dir = storage.playerDir(s.partyDir ?: return, owner)
        val dest = File(dir, "${meta.photoId}.jpg")
        file.copyTo(dest, overwrite = true); file.delete()
        val photo = PartyPhoto(meta.photoId, owner, dest, GeoPoint(meta.lat, meta.lng), meta.takenAt)
        _state.update { st ->
            val already = st.photos.count { it.owner == owner }
            st.copy(
                photos = if (already >= st.maxPhotos) st.photos else st.photos.filterNot { it.id == photo.id } + photo,
                receiving = pendingMeta.size,
            )
        }
        broadcastLobby()
    }

    private fun connectedIds() = _state.value.players.mapNotNull { it.endpointId }

    private fun broadcastLobby() {
        val s = _state.value
        sendMsg(connectedIds(), Lobby(
            s.hostName,
            s.players.map { PlayerInfo(it.name, s.photosOf(it.name), it.ready, it.connected, it.score) },
            s.photos.size, s.maxPhotos,
        ))
    }

    // ------------------------------------------------------------------ game

    fun startGame() {
        val s = _state.value
        if (!s.canStart) return
        if (s.speedBonus) { startSelfPaced(); return }
        order = Variety.order(s.photos, location = { it.location }, owner = { it.owner })
        scaleKm = Geo.scaleKm(order.map { it.location })
        _state.update { st -> st.copy(players = st.players.map { it.copy(score = 0) }, total = order.size, round = 0) }
        nextRound()
    }

    fun nextRound() {
        val s = _state.value
        if (s.round >= order.size) { finish(); return }
        val photo = order[s.round]
        _state.update {
            it.copy(phase = HostPhase.Guessing, round = s.round + 1, current = photo, guesses = emptyMap(),
                reveal = null, secondsLeft = it.roundSeconds)
        }
        guessMillis.clear()
        roundStartedAt = System.currentTimeMillis()
        sendRound(connectedIds(), _state.value)
        timerJob?.cancel()
        timerJob = scope.launch {
            while (_state.value.secondsLeft > 0) {
                delay(1000)
                _state.update { it.copy(secondsLeft = (it.secondsLeft - 1).coerceAtLeast(0)) }
            }
            revealNow()
        }
    }

    private fun sendRound(to: List<String>, s: HostState) {
        val photo = s.current ?: return
        val local = to.any { it == LOCAL_ENDPOINT }
        val (web, nearby) = to.filterNot { it == LOCAL_ENDPOINT }.partition { WebPartyServer.isWebEndpoint(it) }
        if (local) {
            _localMessages.tryEmit(RoundStart(s.round, s.total, photo.id, photo.owner, LOCAL_PAYLOAD_ID, s.secondsLeft, s.ownerCanGuess))
        }
        if (nearby.isNotEmpty()) {
            val file = link.prepareFile(photo.file)
            link.send(nearby, RoundStart(s.round, s.total, photo.id, photo.owner, file.payloadId, s.secondsLeft, s.ownerCanGuess))
            file.send(nearby)
        }
        if (web.isNotEmpty()) {
            webServer.send(web, RoundStart(s.round, s.total, photo.id, photo.owner, 0L, s.secondsLeft, s.ownerCanGuess))
        }
    }

    private fun eligibleGuessers(s: HostState) =
        s.players.filter { it.connected && (s.ownerCanGuess || it.name != s.current?.owner) }.map { it.name }

    private fun onGuess(from: String, g: Guess) {
        val s = _state.value
        val name = nameOf(from) ?: return
        if (s.phase == HostPhase.Live) { resolve(name, g.round, GeoPoint(g.lat, g.lng)); return }
        if (s.phase != HostPhase.Guessing || g.round != s.round || name in s.guesses) return
        if (name == s.current?.owner && !s.ownerCanGuess) return
        guessMillis[name] = System.currentTimeMillis() - roundStartedAt
        _state.update { it.copy(guesses = it.guesses + (name to GeoPoint(g.lat, g.lng))) }
        sendMsg(connectedIds(), GuessProgress(s.round, _state.value.guesses.keys.toList()))
        checkGuesses()
    }

    /**
     * Everyone guessed → reveal. Optional rule ([HostState.endEarlyPercent]): once that share of the players
     * has guessed, the round ends right away for everybody (players who haven't guessed get 0).
     */
    private fun checkGuesses() {
        val s = _state.value
        if (s.phase != HostPhase.Guessing) return
        val eligible = eligibleGuessers(s)
        val done = eligible.count { it in s.guesses }
        if (eligible.isNotEmpty() && done == eligible.size) { revealNow(); return }
        val pct = s.endEarlyPercent
        if (pct > 0 && eligible.size >= 2 && done * 100 >= pct * eligible.size) revealNow()
    }

    fun setOwnerCanGuess(on: Boolean) { _state.update { it.copy(ownerCanGuess = on) } }
    fun setSpeedBonus(on: Boolean) { _state.update { it.copy(speedBonus = on) } }
    fun setRandomOrder(on: Boolean) { _state.update { it.copy(randomOrder = on) } }

    // Roasts & quotes: changes are saved right away.
    private fun editFlavor(change: (FlavorConfig) -> FlavorConfig) {
        _state.update { it.copy(flavor = change(it.flavor)) }
        flavorStore.save(_state.value.flavor)
    }
    fun setFlavorEnabled(on: Boolean) = editFlavor { it.copy(enabled = on) }
    fun addRoast(line: String) { if (line.isNotBlank()) editFlavor { it.copy(roasts = it.roasts + line.trim()) } }
    fun addQuote(line: String) { if (line.isNotBlank()) editFlavor { it.copy(quotes = it.quotes + line.trim()) } }
    fun removeRoast(index: Int) = editFlavor { it.copy(roasts = it.roasts.filterIndexed { i, _ -> i != index }) }
    fun removeQuote(index: Int) = editFlavor { it.copy(quotes = it.quotes.filterIndexed { i, _ -> i != index }) }
    fun resetFlavor() = editFlavor { FlavorConfig(enabled = it.enabled) }

    /** 0 = off; otherwise the % of players that must have guessed to end the round. */
    fun setEndEarly(percent: Int) { _state.update { it.copy(endEarlyPercent = percent) } }

    fun revealNow() {
        val s = _state.value
        val photo = s.current ?: return
        if (s.phase != HostPhase.Guessing) return
        timerJob?.cancel()
        val limitMs = s.roundSeconds * 1000.0
        val guessers = (eligibleGuessers(s) + s.guesses.keys).distinct()
        val results = guessers.map { name ->
            val g = s.guesses[name]
            scoreGuess(name, g, photo, guessMillis[name] ?: limitMs.toLong(), limitMs, s.speedBonus)
        }.sortedByDescending { it.points }
        val players = s.players.map { p -> p.copy(score = p.score + (results.firstOrNull { it.name == p.name }?.points ?: 0)) }
        // Flavour: roast the worst guess of the round (if 2+ played), plus a quote for everyone else.
        val target = results.takeIf { it.size >= 2 }?.last()?.name
        val reveal = Reveal(s.round, s.total, photo.owner, photo.location, results,
            players.map { Standing(it.name, it.score, it.id) }.sortedByDescending { it.score },
            roast = target?.let { s.flavor.roastFor(it, s.round * 31 + results.size) }, roastTarget = target,
            quote = s.flavor.quote(s.round * 17))
        _state.update { it.copy(phase = HostPhase.Reveal, players = players, reveal = reveal) }
        sendMsg(connectedIds(), reveal)
    }

    fun finish() {
        timerJob?.cancel()
        if (_state.value.phase == HostPhase.Live) {
            playerTimers.values.forEach { it.cancel() }; playerTimers.clear()
            // Photos not everyone reached still go in the carousel with the guesses they got.
            queues.values.flatten().distinctBy { it.id }.filter { it.id !in completedIds }.forEach { complete(it) }
        }
        _state.update { it.copy(phase = HostPhase.Over, current = null) }
        val standings = _state.value.standings
        leaderboard.record(standings)
        val target = standings.takeIf { it.size >= 2 }?.last()?.name
        val roast = target?.let { _state.value.flavor.roastFor(it, standings.size * 7 + standings.sumOf { s -> s.score }) }
        _state.update { it.copy(finalRoast = roast) }
        sendMsg(connectedIds(), GameOver(standings, roast, target, _state.value.flavor.quote(standings.size * 5)))
    }

    fun backToLobby() {
        timerJob?.cancel()
        resetSelfPaced()
        _state.update { it.copy(phase = HostPhase.Lobby, round = 0, current = null, reveal = null, guesses = emptyMap()) }
        broadcastLobby()
    }

    /** Distance points (≤ 5000) + speed bonus (≤ 1000, scaled by accuracy: no points for fast random taps). */
    private fun scoreGuess(name: String, g: GeoPoint?, photo: PartyPhoto, ms: Long, limitMs: Double, speedBonus: Boolean): GuessResult {
        if (g == null) return GuessResult(name, null, null, null, 0)
        val km = Geo.km(g, photo.location)
        val dist = Geo.points(km, scaleKm)
        val speed = if (!speedBonus) 0 else (MAX_SPEED_POINTS * (1 - ms / limitMs).coerceIn(0.0, 1.0) * dist / Geo.MAX_POINTS).roundToInt()
        return GuessResult(name, g.lat, g.lng, km, dist + speed, dist, speed, (ms / 1000).toInt())
    }

    // ------------------------------------------------------------------ self-paced game (speed bonus on)

    /**
     * Everyone plays at their own pace: each phone gets its next photo as soon as it guesses (or its time runs out).
     * With [HostState.randomOrder] each player gets a different random order (still varied, never clumped).
     */
    private fun startSelfPaced() {
        val s = _state.value
        resetSelfPaced()
        scaleKm = Geo.scaleKm(s.photos.map { it.location })
        val shared = Variety.order(s.photos, location = { it.location }, owner = { it.owner })
        s.players.filter { it.connected }.forEach { p ->
            val mine = shared.filter { s.ownerCanGuess || it.owner != p.name }
            queues[p.name] = if (s.randomOrder) Variety.order(mine, location = { it.location }, owner = { it.owner }) else mine
            nextIndex[p.name] = 0
        }
        _state.update { st ->
            st.copy(phase = HostPhase.Live, players = st.players.map { it.copy(score = 0) }, reveal = null, current = null, live = LiveState())
        }
        queues.keys.forEach { name ->
            s.players.firstOrNull { it.name == name }?.endpointId?.let { startPrefetch(it, queues.getValue(name)) }
        }
        queues.keys.forEach { sendNextTo(it) }
        publishProgress()
    }

    private fun startPrefetch(endpointId: String, photos: List<PartyPhoto>) {
        if (endpointId == LOCAL_ENDPOINT || WebPartyServer.isWebEndpoint(endpointId)) return // local & web clients don't need Nearby prefetch
        prefetchQueues[endpointId] = ArrayDeque(photos.filter { "$endpointId|${it.id}" !in prefetched })
        pumpPrefetch(endpointId)
    }

    private fun pumpPrefetch(endpointId: String) {
        if (prefetchInFlight.containsKey(endpointId)) return
        val photo = prefetchQueues[endpointId]?.removeFirstOrNull() ?: return
        val prepared = link.prepareFile(photo.file)
        link.send(listOf(endpointId), Prefetch(photo.id, prepared.payloadId))
        prepared.send(listOf(endpointId))
        prefetchInFlight[endpointId] = prepared.payloadId to photo.id
    }

    private fun onPrefetchDone(endpointId: String, payloadId: Long, ok: Boolean) {
        val inFlight = prefetchInFlight[endpointId] ?: return
        if (inFlight.first != payloadId) return
        prefetchInFlight.remove(endpointId)
        if (ok) prefetched += "$endpointId|${inFlight.second}"
        pumpPrefetch(endpointId)
    }

    private fun resetSelfPaced() {
        playerTimers.values.forEach { it.cancel() }
        playerTimers.clear(); queues.clear(); nextIndex.clear(); sentAt.clear(); photoResults.clear(); completedIds.clear()
        prefetchQueues.clear(); prefetchInFlight.clear(); prefetched.clear()
        _state.update { it.copy(live = LiveState()) }
    }

    private fun sendNextTo(name: String) {
        val s = _state.value
        val queue = queues[name] ?: return
        val i = nextIndex[name] ?: 0
        val endpoint = s.players.firstOrNull { it.name == name }?.endpointId ?: return
        if (i >= queue.size) return
        val photo = queue[i]
        if (endpoint == LOCAL_ENDPOINT) {
            _localMessages.tryEmit(RoundStart(i + 1, queue.size, photo.id, photo.owner, LOCAL_PAYLOAD_ID, s.roundSeconds, s.ownerCanGuess, selfPaced = true))
        } else if (WebPartyServer.isWebEndpoint(endpoint)) {
            webServer.send(listOf(endpoint), RoundStart(i + 1, queue.size, photo.id, photo.owner, 0L, s.roundSeconds, s.ownerCanGuess, selfPaced = true))
        } else {
            val key = "$endpoint|${photo.id}"
            val inFlight = prefetchInFlight[endpoint]?.second == photo.id
            if (key in prefetched || inFlight) {
                // Already on the phone (or arriving right now): payloadId -1 = use the prefetched copy.
                link.send(listOf(endpoint), RoundStart(i + 1, queue.size, photo.id, photo.owner, -1L, s.roundSeconds, s.ownerCanGuess, selfPaced = true))
            } else {
                prefetchQueues[endpoint]?.removeAll { it.id == photo.id }
                val file = link.prepareFile(photo.file)
                link.send(listOf(endpoint), RoundStart(i + 1, queue.size, photo.id, photo.owner, file.payloadId, s.roundSeconds, s.ownerCanGuess, selfPaced = true))
                file.send(listOf(endpoint))
            }
        }
        sentAt[name] = System.currentTimeMillis()
        playerTimers[name]?.cancel()
        // Time's up for this photo → counts as no guess, next photo. (+2 s for the transfer.)
        playerTimers[name] = scope.launch { delay(s.roundSeconds * 1000L + 2000); resolve(name, i + 1, null) }
    }

    private fun resolve(name: String, round: Int, guess: GeoPoint?) {
        val s = _state.value
        if (s.phase != HostPhase.Live) return
        val queue = queues[name] ?: return
        val i = nextIndex[name] ?: 0
        if (round != i + 1 || i >= queue.size) return
        playerTimers.remove(name)?.cancel()
        val photo = queue[i]
        val limitMs = s.roundSeconds * 1000.0
        val ms = (System.currentTimeMillis() - (sentAt[name] ?: System.currentTimeMillis())).coerceAtMost(limitMs.toLong())
        val result = scoreGuess(name, guess, photo, ms, limitMs, s.speedBonus)
        photoResults.getOrPut(photo.id) { LinkedHashMap() }[name] = result
        nextIndex[name] = i + 1
        _state.update { st -> st.copy(players = st.players.map { if (it.name == name) it.copy(score = it.score + result.points) else it }) }
        val score = _state.value.players.firstOrNull { it.name == name }?.score ?: 0
        s.players.firstOrNull { it.name == name }?.endpointId?.let { ep ->
            sendMsg(listOf(ep), MyResult(round, queue.size, photo.location, result, score))
        }
        if (isDone(photo)) complete(photo)
        sendNextTo(name)
        publishProgress()
        checkEnd()
    }

    /** Every connected player who has this photo in their list has guessed it (or ran out of time). */
    private fun isDone(photo: PartyPhoto): Boolean {
        val done = photoResults[photo.id]?.keys.orEmpty()
        val connected = _state.value.players.filter { it.connected }.mapTo(HashSet()) { it.name }
        return queues.filterKeys { it in connected }.filterValues { q -> q.any { it.id == photo.id } }.keys.all { it in done }
    }

    private fun complete(photo: PartyPhoto) {
        if (!completedIds.add(photo.id)) return
        val results = photoResults[photo.id]?.values.orEmpty().sortedByDescending { it.points }
        _state.update { st -> st.copy(live = st.live.copy(completed = st.live.completed + CompletedPhoto(photo, results))) }
    }

    private fun publishProgress() {
        val s = _state.value
        val progress = queues.map { (name, q) ->
            val done = (nextIndex[name] ?: 0).coerceAtMost(q.size)
            PlayerProgress(name, done, q.size, s.players.firstOrNull { it.name == name }?.score ?: 0, done >= q.size)
        }.sortedByDescending { it.score }
        _state.update { it.copy(live = it.live.copy(progress = progress)) }
        sendMsg(connectedIds(), AsyncProgress(progress, s.endEarlyPercent))
    }

    /** Ends when every connected player finished, or (optional rule) once that share of players finished. */
    private fun checkEnd() {
        val s = _state.value
        if (s.phase != HostPhase.Live) return
        val active = s.players.filter { it.connected && queues.containsKey(it.name) }.map { it.name }
        val finished = active.count { (nextIndex[it] ?: 0) >= (queues[it]?.size ?: 0) }
        if (active.isEmpty()) return
        if (finished == active.size) { finish(); return }
        val pct = s.endEarlyPercent
        if (pct > 0 && active.size >= 2 && finished * 100 >= pct * active.size) finish()
    }
}