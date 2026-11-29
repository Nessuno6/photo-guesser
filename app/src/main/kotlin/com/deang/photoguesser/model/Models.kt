package com.deang.photoguesser.model

import android.net.Uri
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GeoPoint(val lat: Double, val lng: Double)

enum class PhotoSource(val label: String) { SamsungGallery("Samsung Gallery") }

/** A photo on this device, from the MediaStore (what Samsung Gallery shows). */
data class LocalPhoto(
    val key: String,
    val uri: Uri,
    val location: GeoPoint?,
    val takenAt: Long,
    val source: PhotoSource,
    val album: String? = null,
    val screenshot: Boolean = false,
)

/** A photo the player chose to send. [pinned] is set by hand when the photo has no GPS data. */
data class SelectedPhoto(val photo: LocalPhoto, val pinned: GeoPoint? = null) {
    val location: GeoPoint? get() = pinned ?: photo.location
}

// ---------------------------------------------------------------------------------------------
// Party protocol (JSON over Nearby Connections BYTES payloads; photos travel as FILE payloads).
// ---------------------------------------------------------------------------------------------

@Serializable
sealed interface Msg

/** Host → player right after connecting: the (unique) name the host gave this player. */
@Serializable @SerialName("welcome")
data class Welcome(val name: String, val hostName: String, val maxPhotos: Int) : Msg

/** Player → host: metadata for the FILE payload [payloadId] that follows. */
@Serializable @SerialName("photo")
data class PhotoMeta(val photoId: String, val payloadId: Long, val lat: Double, val lng: Double, val takenAt: Long) : Msg

/** Player → host: finished sending photos. */
@Serializable @SerialName("done")
data class UploadDone(val count: Int) : Msg

/** Player → host. */
@Serializable @SerialName("guess")
data class Guess(val round: Int, val lat: Double, val lng: Double) : Msg

@Serializable
data class PlayerInfo(val name: String, val photos: Int, val ready: Boolean, val connected: Boolean, val score: Int)

/** Host → everyone whenever the lobby changes. */
@Serializable @SerialName("lobby")
data class Lobby(val hostName: String, val players: List<PlayerInfo>, val totalPhotos: Int, val maxPhotos: Int) : Msg

/** Host → everyone: a new round. The photo arrives as FILE payload [payloadId]. */
@Serializable @SerialName("round")
data class RoundStart(
    val round: Int,
    val total: Int,
    val photoId: String,
    val owner: String,
    val payloadId: Long,
    val seconds: Int,
    /** Host option: the person who took the photo may guess too. */
    val ownerCanGuess: Boolean = false,
    /** Self-paced game (speed bonus on): round/total are this player's own progress; no shared reveal. */
    val selfPaced: Boolean = false,
) : Msg

/** Host → one player (self-paced): photo [photoId] follows as FILE payload [payloadId], sent ahead of time. */
@Serializable @SerialName("prefetch")
data class Prefetch(val photoId: String, val payloadId: Long) : Msg

/** Host → one player (self-paced): how your last guess went. The next [RoundStart] follows right away. */
@Serializable @SerialName("my_result")
data class MyResult(val round: Int, val total: Int, val actual: GeoPoint, val result: GuessResult, val score: Int) : Msg

@Serializable
data class PlayerProgress(val name: String, val done: Int, val total: Int, val score: Int, val finished: Boolean)

/** Host → everyone (self-paced): how far each player is. */
@Serializable @SerialName("progress_all")
data class AsyncProgress(val players: List<PlayerProgress>, val endsAtPercent: Int) : Msg

/** Host → everyone: who already guessed this round. */
@Serializable @SerialName("progress")
data class GuessProgress(val round: Int, val guessed: List<String>) : Msg

/** points = distPoints (how near, ≤ 5000) + speedPoints (how fast, ≤ 1000, scaled by accuracy). */
@Serializable
data class GuessResult(
    val name: String, val lat: Double?, val lng: Double?, val km: Double?, val points: Int,
    val distPoints: Int = 0, val speedPoints: Int = 0, val seconds: Int? = null,
)

/** Player → host: their profile picture follows as FILE payload [payloadId]. */
@Serializable @SerialName("avatar")
data class AvatarMeta(val payloadId: Long) : Msg

/** Host → phones: [name]'s selfie follows as FILE payload [payloadId] (for map pins and scoreboards). */
@Serializable @SerialName("player_avatar")
data class PlayerAvatar(val name: String, val payloadId: Long) : Msg

/** Player → host: change my name (lobby only). The host answers with a new [Welcome]. */
@Serializable @SerialName("rename")
data class Rename(val name: String) : Msg

/** [id] = the player's permanent device ID (leaderboard key); [name] = current nickname shown on screen. */
@Serializable
data class Standing(val name: String, val score: Int, val id: String = "")

/** Player → host right after connecting: permanent device ID + nickname. */
@Serializable @SerialName("hello")
data class Hello(val id: String, val name: String) : Msg

@Serializable @SerialName("reveal")
data class Reveal(
    val round: Int,
    val total: Int,
    val owner: String,
    val actual: GeoPoint,
    val results: List<GuessResult>,
    val standings: List<Standing>,
    /** Host-chosen flavour (null when the host turned roasts & quotes off). */
    val roast: String? = null,
    val roastTarget: String? = null,
    val quote: String? = null,
) : Msg

@Serializable @SerialName("over")
data class GameOver(val standings: List<Standing>, val roast: String? = null, val roastTarget: String? = null, val quote: String? = null) : Msg

val ProtocolJson = Json {
    classDiscriminator = "t"
    ignoreUnknownKeys = true
    encodeDefaults = true
}
