package com.deang.photoguesser.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class GitHubRelease(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val htmlUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: GitHubRelease) : UpdateState
    data class Downloading(val release: GitHubRelease, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: GitHubRelease, val apk: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

@Serializable
private data class GhAsset(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
)

@Serializable
private data class GhReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GhAsset> = emptyList(),
)

/** Checks GitHub Releases for a newer APK, downloads it to cache, and launches the Android installer. */
class GitHubUpdater(
    private val context: Context,
    private val owner: String = "Nessuno6",
    private val repo: String = "photo-guesser",
) {
    private val json = Json { ignoreUnknownKeys = true }

    val currentVersion: String
        get() = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        }.getOrDefault("1.0")

    suspend fun checkLatest(): Result<GitHubRelease?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://api.github.com/repos/$owner/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PhotoGuesser/$currentVersion")
            }
            try {
                if (conn.responseCode == 404) return@runCatching null // no releases published yet
                if (conn.responseCode !in 200..299) error("GitHub returned HTTP ${conn.responseCode}")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val dto = json.decodeFromString(GhReleaseDto.serializer(), body)
                val latest = normalizeVersion(dto.tagName)
                if (latest.isBlank() || !isNewer(latest, currentVersion)) return@runCatching null
                val apk = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank() }
                    ?: return@runCatching null
                GitHubRelease(
                    version = latest,
                    notes = dto.body.orEmpty().trim(),
                    apkUrl = apk.downloadUrl,
                    apkName = apk.name,
                    htmlUrl = dto.htmlUrl,
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadApk(release: GitHubRelease, onProgress: (Float) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val dest = File(dir, release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "PhotoGuesser/$currentVersion")
            }
            try {
                if (conn.responseCode !in 200..299) error("Download failed (HTTP ${conn.responseCode})")
                val total = conn.contentLengthLong
                var read = 0L
                conn.inputStream.use { input ->
                    dest.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            read += n
                            if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                onProgress(1f)
                dest
            } finally {
                conn.disconnect()
            }
        }
    }

    /** Launches the system APK installer, or opens "Install unknown apps" settings if permission is needed. */
    fun installApk(apk: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    companion object {
        fun normalizeVersion(tag: String): String = tag.trim().removePrefix("v").removePrefix("V")

        /** Semantic version comparison: returns true if [candidate] > [current]. */
        fun isNewer(candidate: String, current: String): Boolean {
            val a = normalizeVersion(candidate).substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val b = normalizeVersion(current).substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val len = maxOf(a.size, b.size)
            for (i in 0 until len) {
                val ai = a.getOrElse(i) { 0 }
                val bi = b.getOrElse(i) { 0 }
                if (ai != bi) return ai > bi
            }
            return false
        }
    }
}
