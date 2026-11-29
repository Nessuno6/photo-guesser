package com.deang.photoguesser

import android.app.Application
import android.graphics.Bitmap
import java.io.File
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.deang.photoguesser.model.Geo
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.model.LocalPhoto
import com.deang.photoguesser.model.PhotoSource
import com.deang.photoguesser.model.SelectedPhoto
import com.deang.photoguesser.model.Variety
import com.deang.photoguesser.party.HostController
import com.deang.photoguesser.party.NearbyLink
import com.deang.photoguesser.party.Leaderboard
import com.deang.photoguesser.party.LeaderboardEntry
import com.deang.photoguesser.party.PartyStorage
import com.deang.photoguesser.party.PlayerController
import com.deang.photoguesser.photos.PhotoRepository
import com.deang.photoguesser.photos.PlaceClassifier
import com.deang.photoguesser.photos.PlaceVerdict
import com.deang.photoguesser.update.GitHubUpdater
import com.deang.photoguesser.update.UpdateState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { Home, Solo, Host, Join, Leaderboard }

data class SoloRound(val photo: LocalPhoto, val guess: GeoPoint? = null, val km: Double? = null, val points: Int? = null)

data class SoloState(
    val loading: Boolean = true,
    val scanned: Int = 0,
    val rounds: List<SoloRound> = emptyList(),
    val index: Int = 0,
    val pending: GeoPoint? = null,
    val scaleKm: Double = 50.0,
    val error: String? = null,
) {
    val current: SoloRound? get() = rounds.getOrNull(index)
    val revealed: Boolean get() = current?.points != null
    val finished: Boolean get() = rounds.isNotEmpty() && index >= rounds.size
    val score: Int get() = rounds.sumOf { it.points ?: 0 }
}

data class GalleryState(val loading: Boolean = false, val photos: List<LocalPhoto> = emptyList(), val loaded: Boolean = false)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("photo_guesser", 0)
    val photos = PhotoRepository(app)
    private val classifier = PlaceClassifier(app)
    val storage = PartyStorage(app)
    private val link = NearbyLink(app)
    val leaderboard = Leaderboard(File(app.filesDir, "leaderboard.json"))
    val host = HostController(app, link, storage, leaderboard, com.deang.photoguesser.party.FlavorStore(File(app.filesDir, "flavor.json")), classifier, viewModelScope)
    private val avatarFile = File(app.filesDir, "avatar.jpg")
    /** Permanent random ID of this device's player: the leaderboard key, so nickname changes keep the points. */
    val playerId: String = prefs.getString("player_id", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("player_id", it).apply() }
    val player = PlayerController(app, link, photos, viewModelScope, avatar = { avatarFile.takeIf { it.exists() } }, playerId = { playerId })

    private val _screen = MutableStateFlow(Screen.Home)
    val screen: StateFlow<Screen> = _screen

    private val _solo = MutableStateFlow(SoloState())
    val solo: StateFlow<SoloState> = _solo

    private val _gallery = MutableStateFlow(GalleryState())
    val gallery: StateFlow<GalleryState> = _gallery
    private var galleryJob: Job? = null

    private val _board = MutableStateFlow<List<LeaderboardEntry>>(emptyList())
    val board: StateFlow<List<LeaderboardEntry>> = _board
    fun refreshBoard() { _board.value = leaderboard.all() }
    fun removeFromBoard(entry: LeaderboardEntry) { leaderboard.remove(entry); refreshBoard() }
    fun clearBoard() { leaderboard.clear(); refreshBoard() }

    // ----------------------------------------------------------------- GitHub auto-update

    private val updater = GitHubUpdater(app)
    val appVersion: String get() = updater.currentVersion

    private val _autoUpdate = MutableStateFlow(prefs.getBoolean("auto_update", true))
    val autoUpdate: StateFlow<Boolean> = _autoUpdate

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState

    init {
        if (_autoUpdate.value) checkForUpdates(silent = true)
    }

    fun setAutoUpdate(enabled: Boolean) {
        prefs.edit().putBoolean("auto_update", enabled).apply()
        _autoUpdate.value = enabled
        if (enabled && _updateState.value is UpdateState.Idle) checkForUpdates(silent = true)
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (_updateState.value is UpdateState.Checking || _updateState.value is UpdateState.Downloading) return
        if (!silent) _updateState.value = UpdateState.Checking
        viewModelScope.launch {
            updater.checkLatest()
                .onSuccess { rel ->
                    _updateState.value = when {
                        rel != null -> UpdateState.Available(rel)
                        !silent -> UpdateState.UpToDate
                        else -> UpdateState.Idle
                    }
                }
                .onFailure { e ->
                    if (!silent) _updateState.value = UpdateState.Error(e.message ?: "Could not reach GitHub")
                }
        }
    }

    fun installUpdate() {
        when (val s = _updateState.value) {
            is UpdateState.ReadyToInstall -> updater.installApk(s.apk)
            is UpdateState.Available -> {
                _updateState.value = UpdateState.Downloading(s.release, 0f)
                viewModelScope.launch {
                    updater.downloadApk(s.release) { pct ->
                        _updateState.value = UpdateState.Downloading(s.release, pct)
                    }.onSuccess { apk ->
                        _updateState.value = UpdateState.ReadyToInstall(s.release, apk)
                        updater.installApk(apk)
                    }.onFailure { e ->
                        _updateState.value = UpdateState.Error(e.message ?: "Download failed")
                    }
                }
            }
            else -> Unit
        }
    }

    // ----------------------------------------------------------------- profile (name + selfie)

    private val _profile = MutableStateFlow(0L to (avatarFile.takeIf { it.exists() }))
    /** (version, avatar file): version changes so images reload after a new selfie. */
    val profile: StateFlow<Pair<Long, File?>> = _profile

    fun setAvatar(bmp: Bitmap) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val side = minOf(bmp.width, bmp.height)
            val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(square, 384, 384, true)
            avatarFile.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            _profile.value = System.currentTimeMillis() to avatarFile
            player.sendAvatar()
        }
    }

    fun removeAvatar() { avatarFile.delete(); _profile.value = System.currentTimeMillis() to null }

    /** Saves the name; during a party also renames the player on the tablet. */
    fun rename(name: String) {
        if (name.isBlank()) return
        playerName = name
        _profile.value = System.currentTimeMillis() to avatarFile.takeIf { it.exists() }
        player.rename(name)
    }

    var playerName: String
        get() = prefs.getString("name", null) ?: defaultName()
        set(v) = prefs.edit().putString("name", v.trim()).apply()

    private fun defaultName(): String =
        runCatching { Settings.Global.getString(getApplication<Application>().contentResolver, "device_name") }.getOrNull()
            ?.substringBefore("'")?.trim()?.takeIf { it.isNotBlank() } ?: Build.MODEL

    /** Name the hosting device advertises to phones (not the owner's name: the host isn't a player). */
    val hostName: String = "Host"

    fun go(s: Screen) { _screen.value = s }

    /** True when this device is both hosting the party AND playing in it ("Host & Play", no tablet needed). */
    private val _hostAndPlay = MutableStateFlow(false)
    val hostAndPlay: StateFlow<Boolean> = _hostAndPlay

    fun back(): Boolean {
        if (_hostAndPlay.value && _screen.value == Screen.Host) {
            _screen.value = Screen.Join
            return true
        }
        when (_screen.value) {
            Screen.Home -> return false
            Screen.Host -> host.stop()
            Screen.Join -> {
                player.stop()
                if (_hostAndPlay.value) { host.stop(); _hostAndPlay.value = false }
                _selection.value = emptyList(); rejected.clear(); _joinCode.value = null
            }
            Screen.Solo, Screen.Leaderboard -> Unit
        }
        _screen.value = Screen.Home
        return true
    }

    // ----------------------------------------------------------------- party

    fun hostParty() {
        _hostAndPlay.value = false
        host.start(hostName)
        go(Screen.Host)
    }

    /** Hosts the party on this device AND joins it as a player (no separate tablet required). */
    fun hostAndPlayParty() {
        _hostAndPlay.value = true
        _selection.value = emptyList()
        rejected.clear()
        clearUndo()
        host.start(hostName)
        player.startLocal(playerName, host)
        go(Screen.Host) // start on Host lobby so friends can scan the QR, then tap "Play" to pick & guess
    }

    /** Party code from a scanned QR / opened link: the phone connects to that tablet automatically. */
    private val _joinCode = MutableStateFlow<String?>(null)
    val joinCode: StateFlow<String?> = _joinCode

    fun openJoin(code: String) {
        if (_screen.value == Screen.Host) return // this device is hosting
        if (_screen.value == Screen.Join && player.state.value.requestedName.isNotEmpty()) player.stop()
        _joinCode.value = code
        go(Screen.Join)
    }

    fun joinParty(name: String) {
        playerName = name
        _selection.value = emptyList()
        rejected.clear()
        clearUndo()
        player.start(name, _joinCode.value)
    }

    // ----------------------------------------------------------------- photo pool

    /** One chosen album in the photo pool (empty list = whole gallery, smart pick). */
    data class PhotoPool(val bucketId: Long, val name: String)

    private fun loadSavedPool(): List<PhotoPool> {
        val raw = prefs.getString("pool_albums", null)
        if (raw != null) {
            return raw.lineSequence().mapNotNull { line ->
                val i = line.indexOf('\t')
                if (i <= 0) null else line.substring(0, i).toLongOrNull()?.let { PhotoPool(it, line.substring(i + 1)) }
            }.toList()
        }
        // Migrate legacy single-album preference if present.
        val legacyId = prefs.getLong("pool_bucket", -1L)
        return if (legacyId != -1L) listOf(PhotoPool(legacyId, prefs.getString("pool_name", null) ?: "Album")) else emptyList()
    }

    private val _pool = MutableStateFlow(loadSavedPool())
    val pool: StateFlow<List<PhotoPool>> = _pool

    suspend fun albums() = photos.albums()

    /** Use only these albums for future games (empty = whole gallery). Forgets the current scan and proposal. */
    fun setPool(selected: List<PhotoPool>) {
        val clean = selected.distinctBy { it.bucketId }
        prefs.edit().apply {
            remove("pool_bucket").remove("pool_name")
            if (clean.isEmpty()) remove("pool_albums")
            else putString("pool_albums", clean.joinToString("\n") { "${it.bucketId}\t${it.name.replace('\t', ' ').replace('\n', ' ')}" })
        }.apply()
        _pool.value = clean
        galleryJob?.cancel()
        _gallery.value = GalleryState()
        proposalJob?.cancel()
        _selection.value = emptyList()
        _proposal.value = ProposalStatus()
        clearUndo()
    }

    // ----------------------------------------------------------------- gallery

    /** Scans the whole gallery once per session (fast after the first time: locations are cached). */
    fun loadGallery() {
        if (_gallery.value.loaded || _gallery.value.loading) return
        galleryJob = viewModelScope.launch { ensureGallery() }
    }

    private suspend fun ensureGallery(): List<LocalPhoto> {
        if (_gallery.value.loaded) return _gallery.value.photos
        galleryJob?.takeIf { it.isActive && it != kotlinx.coroutines.currentCoroutineContext()[Job] }?.join()
        if (_gallery.value.loaded) return _gallery.value.photos
        _gallery.value = GalleryState(loading = true)
        val ids = _pool.value.mapTo(HashSet()) { it.bucketId }
        runCatching { photos.galleryPhotos(ids).collect { list -> _gallery.update { it.copy(photos = list) } } }
        _gallery.update { it.copy(loading = false, loaded = true) }
        return _gallery.value.photos
    }

    /** Photos with a location that aren't screenshots: the pool everything is picked from. */
    private fun locatedPool(all: List<LocalPhoto>) = all.filter { it.location != null && !it.screenshot }

    // A hand-picked pool is trusted: every photo with a location counts (no indoor/outdoor filter).
    private suspend fun isPlace(p: LocalPhoto) = _pool.value.isNotEmpty() || classifier.classify(p.key, p.uri, p.screenshot) == PlaceVerdict.Place
    private suspend fun isPlaceOrMaybe(p: LocalPhoto) = classifier.classify(p.key, p.uri, p.screenshot) != PlaceVerdict.NotPlace

    /** Random-with-care pick: places first; "maybe" photos only fill gaps. */
    private suspend fun pickPhotos(pool: List<LocalPhoto>, count: Int, already: List<LocalPhoto> = emptyList()): List<LocalPhoto> {
        val loc = { p: LocalPhoto -> p.location!! }
        val good = Variety.pick(pool, count, loc, already) { isPlace(it) }
        val rest = if (good.size < count) {
            val taken = good.mapTo(HashSet()) { it.key }
            Variety.pick(pool.filterNot { it.key in taken }, count - good.size, loc, already + good, maxChecks = 200) { isPlaceOrMaybe(it) }
        } else emptyList()
        classifier.flush()
        return good + rest
    }

    // ----------------------------------------------------------------- party: proposed photos

    /** The photos this phone proposes to send (the guest can reroll any of them before sending). */
    private val _selection = MutableStateFlow<List<SelectedPhoto>>(emptyList())
    val selection: StateFlow<List<SelectedPhoto>> = _selection

    data class ProposalStatus(val working: Boolean = false, val rerolling: Set<String> = emptySet(), val shortBy: Int = 0, val canUndo: Boolean = false)
    private val _proposal = MutableStateFlow(ProposalStatus())
    val proposal: StateFlow<ProposalStatus> = _proposal

    /** Photos the guest rerolled away: never proposed again this session (unless the reroll is undone). */
    private val rejected = HashSet<String>()

    /** Undo history: the list before each reroll, plus the photos that reroll rejected. */
    private class Snapshot(val selection: List<SelectedPhoto>, val rejectedKeys: List<String>)
    private val undoStack = ArrayDeque<Snapshot>()
    private fun pushUndo(keys: List<String>) {
        undoStack.addLast(Snapshot(_selection.value, keys))
        while (undoStack.size > 30) undoStack.removeFirst()
        _proposal.update { it.copy(canUndo = true) }
    }
    private fun clearUndo() { undoStack.clear(); _proposal.update { it.copy(canUndo = false) } }

    /** Puts back the photos from before the last reroll (one step per tap). */
    fun undoReroll() {
        if (_proposal.value.rerolling.isNotEmpty()) return
        val snap = undoStack.removeLastOrNull() ?: return
        proposalJob?.cancel()
        rejected -= snap.rejectedKeys.toSet()
        _selection.value = snap.selection
        _proposal.value = ProposalStatus(canUndo = undoStack.isNotEmpty())
    }
    private var proposalJob: Job? = null

    /** Makes the proposal exactly [count] photos long (adds or trims), e.g. when the host changes the number. */
    fun propose(count: Int) {
        if (proposalJob?.isActive == true) return
        val current = _selection.value
        if (current.size == count && !_proposal.value.working) return
        if (current.size > count) { _selection.value = current.take(count); return }
        proposalJob = viewModelScope.launch {
            _proposal.update { it.copy(working = true) }
            val pool = locatedPool(ensureGallery()).filterNot { it.key in rejected || current.any { c -> c.photo.key == it.key } }
            val more = pickPhotos(pool, count - current.size, already = current.map { it.photo })
            _selection.value = current + more.map { SelectedPhoto(it) }
            _proposal.update { it.copy(working = false, shortBy = (count - _selection.value.size).coerceAtLeast(0)) }
        }
    }

    /** Swap one proposed photo for another random one (the old one is never proposed again). */
    fun reroll(key: String) {
        if (key in _proposal.value.rerolling) return
        pushUndo(listOf(key))
        rejected += key
        _proposal.update { it.copy(rerolling = it.rerolling + key) }
        viewModelScope.launch {
            val others = _selection.value.filterNot { it.photo.key == key }
            val pool = locatedPool(ensureGallery()).filterNot { it.key in rejected || others.any { o -> o.photo.key == it.key } }
            val replacement = pickPhotos(pool, 1, already = others.map { it.photo }).firstOrNull()
            _selection.update { sel ->
                if (replacement == null) sel.filterNot { it.photo.key == key }
                else sel.map { if (it.photo.key == key) SelectedPhoto(replacement) else it }
            }
            _proposal.update { it.copy(rerolling = it.rerolling - key, shortBy = if (replacement == null) it.shortBy + 1 else it.shortBy) }
        }
    }

    /** Reroll everything (none of the current photos come back). */
    fun rerollAll(count: Int) {
        proposalJob?.cancel()
        pushUndo(_selection.value.map { it.photo.key })
        rejected += _selection.value.map { it.photo.key }
        _selection.value = emptyList()
        _proposal.value = ProposalStatus(canUndo = true)
        propose(count)
    }

    fun sendSelection() {
        player.sendPhotos(_selection.value)
        _selection.value = emptyList()
        clearUndo()
    }

    // ----------------------------------------------------------------- solo

    fun startSolo(rounds: Int = 10) {
        go(Screen.Solo)
        _solo.value = SoloState(loading = true)
        viewModelScope.launch {
            val all = if (_gallery.value.loaded) _gallery.value.photos else {
                val job = launch { _gallery.collect { g -> _solo.update { it.copy(scanned = g.photos.size) } } }
                ensureGallery().also { job.cancel() }
            }
            val pool = locatedPool(all)
            if (pool.isEmpty()) {
                _solo.value = SoloState(loading = false, error = "No photos with a location found in your gallery. Turn on \"Location tags\" in the Samsung Camera settings, or allow access to all photos.")
                return@launch
            }
            val picks = Variety.order(pickPhotos(pool, rounds), location = { it.location!! })
            if (picks.isEmpty()) {
                _solo.value = SoloState(loading = false, error = "Your photos with a location all look like indoor shots or screenshots. Take some photos outside and try again.")
                return@launch
            }
            _solo.value = SoloState(
                loading = false,
                rounds = picks.map { SoloRound(it) },
                scaleKm = Geo.scaleKm(picks.mapNotNull { it.location }),
            )
        }
    }

    fun soloSetGuess(p: GeoPoint) = _solo.update { if (it.revealed) it else it.copy(pending = p) }

    fun soloSubmit() = _solo.update { s ->
        val cur = s.current ?: return@update s
        val g = s.pending ?: return@update s
        val km = Geo.km(g, cur.photo.location!!)
        val updated = cur.copy(guess = g, km = km, points = Geo.points(km, s.scaleKm))
        s.copy(rounds = s.rounds.toMutableList().also { it[s.index] = updated })
    }

    fun soloNext() = _solo.update { it.copy(index = it.index + 1, pending = null) }

    override fun onCleared() {
        host.stop(); player.stop()
    }
}
