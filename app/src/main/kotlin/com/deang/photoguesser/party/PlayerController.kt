package com.deang.photoguesser.party

import android.content.Context
import com.deang.photoguesser.model.AvatarMeta
import com.deang.photoguesser.model.GameOver
import com.deang.photoguesser.model.Hello
import com.deang.photoguesser.model.Rename
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.model.Guess
import com.deang.photoguesser.model.GuessProgress
import com.deang.photoguesser.model.AsyncProgress
import com.deang.photoguesser.model.Lobby
import com.deang.photoguesser.model.MyResult
import com.deang.photoguesser.model.PlayerAvatar
import com.deang.photoguesser.model.Prefetch
import com.deang.photoguesser.model.PhotoMeta
import com.deang.photoguesser.model.Reveal
import com.deang.photoguesser.model.RoundStart
import com.deang.photoguesser.model.SelectedPhoto
import com.deang.photoguesser.model.Standing
import com.deang.photoguesser.model.UploadDone
import com.deang.photoguesser.model.Welcome
import com.deang.photoguesser.photos.PhotoRepository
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
import java.util.UUID

enum class PlayerPhase { Searching, Connecting, Picking, Sending, Waiting, Guessing, Reveal, Done, Over, Disconnected }

data class FoundHost(val id: String, val name: String)

data class PlayerState(
    val phase: PlayerPhase = PlayerPhase.Searching,
    val requestedName: String = "",
    val myName: String = "",
    val hosts: List<FoundHost> = emptyList(),
    val hostId: String? = null,
    val hostName: String = "",
    val maxPhotos: Int = 10,
    val lobby: Lobby? = null,
    val sent: Int = 0,
    val toSend: Int = 0,
    val round: RoundStart? = null,
    val roundPhoto: File? = null,
    val secondsLeft: Int = 0,
    val myGuess: GeoPoint? = null,
    val submitted: Boolean = false,
    val guessed: List<String> = emptyList(),
    val reveal: Reveal? = null,
    val standings: List<Standing> = emptyList(),
    val error: String? = null,
    /** Party code from a scanned QR (auto-connect), or null to pick from the list. */
    val targetCode: String? = null,
    /** End-of-game flavour chosen by the host. */
    val over: GameOver? = null,
    /** Self-paced: how my previous photo went (shown while I guess the next one). */
    val lastResult: MyResult? = null,
    /** Self-paced: everyone's progress. */
    val progress: AsyncProgress? = null,
    /** Everyone's selfies (by nickname), forwarded by the host. */
    val avatars: Map<String, File> = emptyMap(),
) {
    val isMyPhoto: Boolean get() = round != null && round.owner == myName
    /** My own photo and the host doesn't let owners guess: just watch. */
    val watchOnly: Boolean get() = isMyPhoto && round?.ownerCanGuess != true
}

/** The phone side of a party: find the tablet, send photos, guess. */
class PlayerController(
    private val context: Context,
    private val link: NearbyLink,
    private val photos: PhotoRepository,
    private val scope: CoroutineScope,
    /** This player's profile picture (selfie), if any; sent to the tablet on connect. */
    private val avatar: () -> File?,
    /** This device's permanent player ID. */
    private val playerId: () -> String,
) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private var eventsJob: Job? = null
    private var timerJob: Job? = null
    private var localHost: HostController? = null
    private val roundFiles = HashMap<Long, File>()
    private val pendingAvatars = HashMap<Long, String>() // payloadId → player name
    private val pendingPrefetch = HashMap<Long, String>() // payloadId → photoId (sent ahead by the tablet)
    private val prefetched = HashMap<String, File>()      // photoId → photo already on this phone
    private val outgoing = HashSet<Long>()

    /** [code] = party code from a QR: connect to that tablet as soon as it's found. */
    fun start(name: String, code: String? = null) {
        localHost = null
        _state.value = PlayerState(requestedName = name, targetCode = code)
        eventsJob?.cancel()
        eventsJob = scope.launch { link.events.collect(::onEvent) }
        scope.launch {
            runCatching { link.startDiscovery() }
                .onFailure { e -> _state.update { it.copy(error = "Can't search for tablets: ${e.message}") } }
        }
    }

    /** Joins the local [host] running on this very same device ("Host & Play" mode). */
    fun startLocal(name: String, host: HostController) {
        localHost = host
        _state.value = PlayerState(
            phase = PlayerPhase.Picking,
            requestedName = name,
            myName = name,
            hostId = HostController.LOCAL_ENDPOINT,
            hostName = host.state.value.hostName,
            maxPhotos = host.state.value.maxPhotos,
        )
        eventsJob?.cancel()
        eventsJob = scope.launch {
            host.localMessages.collect { msg -> onEvent(LinkEvent.Message(HostController.LOCAL_ENDPOINT, msg)) }
        }
        host.joinLocal(playerId(), name, avatar())
    }

    fun stop() {
        val wasLocal = localHost != null
        localHost = null
        timerJob?.cancel(); eventsJob?.cancel()
        if (!wasLocal) link.stopAll()
        pendingAvatars.clear(); pendingPrefetch.clear(); prefetched.clear()
        File(context.cacheDir, "rounds").deleteRecursively()
        File(context.cacheDir, "avatars").deleteRecursively() // other players' selfies don't outlive the party
        _state.value = PlayerState()
    }

    /** Change name while in the lobby; the host confirms with a new Welcome (may add a number if taken). */
    fun rename(name: String) {
        if (name.isBlank()) return
        val lh = localHost
        if (lh != null) { lh.sendLocal(Rename(name.trim())); return }
        val host = _state.value.hostId ?: return
        link.send(listOf(host), Rename(name.trim()))
    }

    /** (Re)send the profile picture to the tablet. */
    fun sendAvatar() {
        val lh = localHost
        if (lh != null) { lh.updateLocalAvatar(avatar()); return }
        val host = _state.value.hostId ?: return
        val file = avatar()?.takeIf { it.exists() } ?: return
        val prepared = link.prepareFile(file)
        link.send(listOf(host), AvatarMeta(prepared.payloadId))
        prepared.send(listOf(host))
    }

    /** A photo sent ahead arrived; if it's the one on screen right now, show it. */
    private fun onPrefetched(photoId: String, file: File) {
        val s = _state.value
        if (s.round?.photoId == photoId && s.round.payloadId == -1L && s.roundPhoto == null) _state.update { it.copy(roundPhoto = file) }
        else prefetched[photoId] = file
    }

    private fun storeAvatar(name: String, file: File) {
        val dir = File(context.cacheDir, "avatars").apply { mkdirs() }
        val dest = File(dir, "${name.hashCode().toUInt()}-${System.currentTimeMillis()}.jpg")
        if (!file.renameTo(dest)) { file.copyTo(dest, overwrite = true); file.delete() }
        _state.update { s -> s.avatars[name]?.delete(); s.copy(avatars = s.avatars + (name to dest)) }
    }

    /** QR scanned while already searching: connect to that party (now, if it's already in the list). */
    fun useCode(code: String) {
        _state.update { it.copy(targetCode = code, error = null) }
        val s = _state.value
        if (s.phase == PlayerPhase.Searching) s.hosts.firstOrNull { PartyQr.codeOf(it.name) == code }?.let { join(it) }
    }

    fun join(host: FoundHost) {
        _state.update { it.copy(phase = PlayerPhase.Connecting, hostId = host.id, hostName = host.name, error = null) }
        scope.launch {
            runCatching { link.connect(host.id, _state.value.requestedName) }
                .onFailure { _ ->
                    _state.update { s -> s.copy(
                        phase = PlayerPhase.Searching,
                        hosts = s.hosts.filterNot { it.id == host.id },
                        error = "Couldn't reach ${host.name}. Make sure the tablet is on the party lobby screen; it will reappear here.",
                    ) }
                    // Restart discovery so the tablet shows up again with a fresh entry.
                    link.stopDiscovery(); runCatching { link.startDiscovery() }
                }
        }
    }

    fun sendPhotos(selection: List<SelectedPhoto>) {
        val lh = localHost
        val usable = selection.filter { it.location != null }.take(_state.value.maxPhotos)
        if (lh != null) {
            _state.update { it.copy(phase = PlayerPhase.Sending, sent = 0, toSend = usable.size) }
            scope.launch {
                val encoded = ArrayList<Triple<String, File, Pair<GeoPoint, Long>>>(usable.size)
                for (sel in usable) {
                    val loc = sel.location ?: continue
                    val file = runCatching { photos.encodeForSending(sel.photo.uri) }.getOrNull() ?: continue
                    encoded += Triple(UUID.randomUUID().toString(), file, loc to sel.photo.takenAt)
                    _state.update { it.copy(sent = encoded.size) }
                }
                lh.commitLocalPhotos(encoded)
                _state.update { if (it.phase == PlayerPhase.Sending) it.copy(phase = PlayerPhase.Waiting) else it }
            }
            return
        }
        val host = _state.value.hostId ?: return
        _state.update { it.copy(phase = PlayerPhase.Sending, sent = 0, toSend = usable.size) }
        scope.launch {
            for (sel in usable) {
                val loc = sel.location ?: continue
                val file = runCatching { photos.encodeForSending(sel.photo.uri) }.getOrNull()
                if (file == null) { _state.update { it.copy(toSend = it.toSend - 1) }; continue }
                val prepared = link.prepareFile(file)
                outgoing += prepared.payloadId
                link.send(listOf(host), PhotoMeta(UUID.randomUUID().toString(), prepared.payloadId, loc.lat, loc.lng, sel.photo.takenAt))
                prepared.send(listOf(host))
            }
            if (_state.value.toSend == 0) finishSending()
        }
    }

    /** Lets the player add more photos later (back to the picker). */
    fun pickMore() = _state.update { it.copy(phase = PlayerPhase.Picking) }

    private fun finishSending() {
        val host = _state.value.hostId ?: return
        link.send(listOf(host), UploadDone(_state.value.sent))
        _state.update { if (it.phase == PlayerPhase.Sending) it.copy(phase = PlayerPhase.Waiting) else it }
    }

    fun setGuess(p: GeoPoint) = _state.update { if (it.submitted) it else it.copy(myGuess = p) }

    fun submitGuess() {
        val s = _state.value
        val g = s.myGuess ?: return
        val r = s.round ?: return
        val lh = localHost
        if (lh != null) lh.sendLocal(Guess(r.round, g.lat, g.lng))
        else link.send(listOfNotNull(s.hostId), Guess(r.round, g.lat, g.lng))
        _state.update { it.copy(submitted = true) }
    }

    private suspend fun onEvent(e: LinkEvent) {
        when (e) {
            // Same tablet seen again (e.g. it restarted hosting): keep only the newest entry.
            is LinkEvent.Found -> {
                _state.update { s -> s.copy(hosts = s.hosts.filterNot { it.id == e.id || it.name == e.name } + FoundHost(e.id, e.name)) }
                val s = _state.value
                if (s.phase == PlayerPhase.Searching && s.targetCode != null && PartyQr.codeOf(e.name) == s.targetCode) join(FoundHost(e.id, e.name))
            }
            is LinkEvent.Lost -> _state.update { s -> s.copy(hosts = s.hosts.filterNot { it.id == e.id }) }
            is LinkEvent.Connected -> if (e.id == _state.value.hostId) {
                link.stopDiscovery()
                _state.update { it.copy(phase = PlayerPhase.Picking, error = null) }
                link.send(listOf(e.id), Hello(playerId(), _state.value.requestedName))
                sendAvatar()
            }
            is LinkEvent.ConnectFailed -> if (e.id == _state.value.hostId) {
                _state.update { it.copy(phase = PlayerPhase.Searching, error = e.reason) }
            }
            is LinkEvent.Disconnected -> if (e.id == _state.value.hostId) {
                timerJob?.cancel()
                _state.update { it.copy(phase = PlayerPhase.Disconnected) }
            }
            is LinkEvent.FileSent -> if (outgoing.remove(e.payloadId)) {
                _state.update { it.copy(sent = it.sent + 1) }
                if (outgoing.isEmpty() && _state.value.sent >= _state.value.toSend) finishSending()
            }
            is LinkEvent.FileFailed -> if (outgoing.remove(e.payloadId)) {
                _state.update { it.copy(toSend = it.toSend - 1) }
                if (outgoing.isEmpty()) finishSending()
            }
            is LinkEvent.FileReceived -> {
                val dest = File(context.cacheDir, "rounds").apply { mkdirs() }.let { File(it, "${e.payloadId}.jpg") }
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(e.uri)!!.use { i -> dest.outputStream().use { i.copyTo(it) } }
                        context.contentResolver.delete(e.uri, null, null)
                    }
                }
                val avatarOf = pendingAvatars.remove(e.payloadId)
                val prefetchOf = pendingPrefetch.remove(e.payloadId)
                if (avatarOf != null) storeAvatar(avatarOf, dest)
                else if (prefetchOf != null) onPrefetched(prefetchOf, dest)
                else {
                    roundFiles[e.payloadId] = dest
                    _state.update { s -> if (s.round?.payloadId == e.payloadId) s.copy(roundPhoto = dest) else s }
                }
            }
            is LinkEvent.Message -> when (val m = e.msg) {
                is Welcome -> _state.update { it.copy(myName = m.name, hostName = m.hostName, maxPhotos = m.maxPhotos) }
                is Lobby -> _state.update { it.copy(lobby = m, maxPhotos = m.maxPhotos, hostName = m.hostName) }
                is RoundStart -> {
                    if (localHost == null) _state.value.roundPhoto?.delete()
                    val photoFile = when (m.payloadId) {
                        HostController.LOCAL_PAYLOAD_ID -> localHost?.resolvePhotoFile(m.photoId)
                        -1L -> prefetched.remove(m.photoId)
                        else -> roundFiles.remove(m.payloadId)
                    }
                    _state.update {
                        it.copy(phase = PlayerPhase.Guessing, round = m,
                            roundPhoto = photoFile,
                            myGuess = null, submitted = false, guessed = emptyList(), reveal = null, secondsLeft = m.seconds)
                    }
                    timerJob?.cancel()
                    timerJob = scope.launch {
                        while (_state.value.secondsLeft > 0 && _state.value.phase == PlayerPhase.Guessing) {
                            delay(1000)
                            _state.update { it.copy(secondsLeft = (it.secondsLeft - 1).coerceAtLeast(0)) }
                        }
                    }
                }
                is GuessProgress -> _state.update { if (it.round?.round == m.round) it.copy(guessed = m.guessed) else it }
                is Reveal -> {
                    timerJob?.cancel()
                    _state.update { it.copy(phase = PlayerPhase.Reveal, reveal = m, standings = m.standings) }
                }
                is MyResult -> _state.update {
                    it.copy(lastResult = m, phase = if (m.round >= m.total) PlayerPhase.Done else it.phase)
                }
                is AsyncProgress -> _state.update { it.copy(progress = m) }
                is GameOver -> _state.update { it.copy(phase = PlayerPhase.Over, standings = m.standings, over = m) }
                is Prefetch -> {
                    val early = roundFiles.remove(m.payloadId)
                    if (early != null) onPrefetched(m.photoId, early) else pendingPrefetch[m.payloadId] = m.photoId
                }
                is PlayerAvatar -> {
                    if (m.payloadId == HostController.LOCAL_PAYLOAD_ID) {
                        localHost?.state?.value?.avatarOf(m.name)?.let { f ->
                            _state.update { s -> s.copy(avatars = s.avatars + (m.name to f)) }
                        }
                    } else {
                        // The file may already be here (it can overtake the message).
                        val early = roundFiles.remove(m.payloadId)
                        if (early != null) storeAvatar(m.name, early) else pendingAvatars[m.payloadId] = m.name
                    }
                }
                else -> Unit
            }
        }
    }
}
