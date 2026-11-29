package com.deang.photoguesser.party

import android.content.Context
import android.os.Environment
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class StoredPhoto(val id: String, val owner: String, val file: String, val lat: Double, val lng: Double, val takenAt: Long)

@Serializable
data class PartyManifest(val name: String, val createdAt: Long, val photos: List<StoredPhoto>)

data class PartyFolder(val dir: File, val name: String, val createdAt: Long, val photoCount: Int, val players: List<String>)

/**
 * The tablet keeps every party in its own folder:
 *   Android/data/com.deang.photoguesser/files/Pictures/PhotoGuesser/<party>/<player>/<photo>.jpg + party.json
 * A saved folder can be loaded again to replay the same photos.
 */
class PartyStorage(context: Context) {
    val root: File = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "PhotoGuesser").apply { mkdirs() }
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun newPartyDir(): File {
        val name = "Party " + SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.getDefault()).format(Date())
        var dir = File(root, name); var n = 2
        while (dir.exists()) dir = File(root, "$name ($n)").also { n++ }
        dir.mkdirs()
        return dir
    }

    fun playerDir(party: File, player: String): File =
        File(party, player.replace(Regex("[^\\p{L}\\p{N} _-]"), "_").ifBlank { "player" }).apply { mkdirs() }

    fun save(party: File, photos: List<StoredPhoto>) {
        val manifest = PartyManifest(party.name, party.lastModified(), photos)
        File(party, "party.json").writeText(json.encodeToString(PartyManifest.serializer(), manifest))
    }

    fun load(party: File): List<StoredPhoto> = runCatching {
        json.decodeFromString(PartyManifest.serializer(), File(party, "party.json").readText()).photos
            .filter { File(party, it.file).exists() }
    }.getOrDefault(emptyList())

    fun list(): List<PartyFolder> = (root.listFiles() ?: emptyArray())
        .filter { it.isDirectory && File(it, "party.json").exists() }
        .map { dir ->
            val photos = load(dir)
            PartyFolder(dir, dir.name, dir.lastModified(), photos.size, photos.map { it.owner }.distinct())
        }
        .filter { it.photoCount > 0 }
        .sortedByDescending { it.createdAt }

    fun delete(party: PartyFolder) { party.dir.deleteRecursively() }
}
