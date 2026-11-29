package com.deang.photoguesser.photos

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.model.LocalPhoto
import com.deang.photoguesser.model.PhotoSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import kotlin.math.max

/**
 * Reads photos from Samsung Gallery. Samsung Gallery has no public API; it shows the device MediaStore
 * (DCIM/Camera, albums…), so we read the MediaStore directly and get the original GPS EXIF via
 * ACCESS_MEDIA_LOCATION.
 */
class PhotoRepository(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val exifDispatcher = Dispatchers.IO.limitedParallelism(6)

    val hasMediaLocation: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Photo id → (date modified, location or null). Saved so EXIF is only read once per photo. */
    private val locationCache = HashMap<Long, Pair<Long, GeoPoint?>>()
    private val locationCacheFile = File(context.filesDir, "photo_locations.tsv")
    private var locationCacheLoaded = false

    /**
     * Streams the WHOLE gallery (every photo on the phone and SD card, newest first). Emits the accumulated list
     * a few times per second so the grid fills while locations are read. The first scan reads EXIF for every
     * photo (several at a time); later scans only read photos that are new or changed.
     */
    data class Album(val id: Long, val name: String, val count: Int)

    /** Albums / folders as Samsung Gallery shows them (MediaStore buckets), biggest first. */
    suspend fun albums(): List<Album> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val counts = LinkedHashMap<Long, Pair<String, Int>>()
        resolver.query(collection, arrayOf(MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME), null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val old = counts[id]
                counts[id] = (old?.first ?: (c.getString(nameCol) ?: "Unnamed")) to ((old?.second ?: 0) + 1)
            }
        }
        counts.map { (id, v) -> Album(id, v.first, v.second) }.sortedByDescending { it.count }
    }

    /** [bucketIds] = only those albums (the photo pool); empty = the whole gallery. */
    fun galleryPhotos(bucketIds: Set<Long> = emptySet()): Flow<List<LocalPhoto>> = flow {
        loadLocationCache()
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
        )
        val args = Bundle().apply {
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media.DATE_TAKEN))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            if (bucketIds.isNotEmpty()) {
                val placeholders = bucketIds.joinToString(",") { "?" }
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.Images.Media.BUCKET_ID} IN ($placeholders)")
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, bucketIds.map { it.toString() }.toTypedArray())
            }
        }
        data class Row(val id: Long, val uri: Uri, val taken: Long, val modified: Long, val bucket: String?, val screenshot: Boolean)
        val rows = mutableListOf<Row>()
        resolver.query(collection, projection, args, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val modCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                val bucket = c.getString(bucketCol)
                rows += Row(id, ContentUris.withAppendedId(collection, id), taken, c.getLong(modCol), bucket,
                    PlaceClassifier.isScreenshotPath(bucket, c.getString(pathCol)))
            }
        }
        // Locations are only trustworthy (not redacted) with ACCESS_MEDIA_LOCATION; only then are misses cached.
        val canCache = hasMediaLocation
        val out = ArrayList<LocalPhoto>(rows.size)
        var lastEmit = 0L
        var newReads = 0
        for (batch in rows.chunked(48)) {
            val located = coroutineScope {
                batch.map { r ->
                    async(exifDispatcher) {
                        when {
                            r.screenshot -> null // screenshots never carry a real "taken here" location
                            else -> {
                                val hit = synchronized(locationCache) { locationCache[r.id] }
                                if (hit != null && hit.first == r.modified) hit.second
                                else readLocation(r.uri, fromMediaStore = true).also { loc ->
                                    if (canCache || loc != null) synchronized(locationCache) { locationCache[r.id] = r.modified to loc }
                                    newReads++
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            batch.forEachIndexed { i, r ->
                out += LocalPhoto(
                    key = r.uri.toString(), uri = r.uri, location = located[i], takenAt = r.taken,
                    source = PhotoSource.SamsungGallery, album = r.bucket, screenshot = r.screenshot,
                )
            }
            val now = System.currentTimeMillis()
            if (now - lastEmit > 350) { emit(out.toList()); lastEmit = now }
            if (newReads >= 500) { saveLocationCache(); newReads = 0 }
        }
        emit(out.toList())
        // Forget deleted photos (only knowable after a whole-gallery scan), then save.
        if (bucketIds.isEmpty()) {
            val alive = rows.mapTo(HashSet()) { it.id }
            synchronized(locationCache) { locationCache.keys.retainAll(alive) }
        }
        saveLocationCache()
    }.flowOn(Dispatchers.IO)

    private fun loadLocationCache() {
        if (locationCacheLoaded) return
        runCatching {
            locationCacheFile.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 2) {
                    val loc = if (p.size >= 4 && p[2].isNotEmpty()) GeoPoint(p[2].toDouble(), p[3].toDouble()) else null
                    locationCache[p[0].toLong()] = p[1].toLong() to loc
                }
            }
        }
        locationCacheLoaded = true
    }

    private fun saveLocationCache() {
        val text = synchronized(locationCache) {
            locationCache.entries.joinToString("\n") { (id, v) ->
                "$id\t${v.first}\t${v.second?.lat ?: ""}\t${v.second?.lng ?: ""}"
            }
        }
        runCatching { locationCacheFile.writeText(text) }
    }

    /** GPS from EXIF. For MediaStore items asks for the un-redacted original. */
    fun readLocation(uri: Uri, fromMediaStore: Boolean): GeoPoint? {
        val candidates = buildList {
            if (fromMediaStore && hasMediaLocation) add(runCatching { MediaStore.setRequireOriginal(uri) }.getOrNull())
            add(uri)
        }.filterNotNull()
        for (u in candidates) {
            val p = runCatching {
                resolver.openFileDescriptor(u, "r")?.use { ExifInterface(it.fileDescriptor).validLatLong() }
            }.getOrNull() ?: runCatching {
                resolver.openInputStream(u)?.use { ExifInterface(it).validLatLong() }
            }.getOrNull()
            if (p != null) return p
        }
        return null
    }

    /** Downscaled, upright JPEG for sending to the tablet (EXIF isn't needed: location travels as metadata). */
    suspend fun encodeForSending(uri: Uri, maxSide: Int = 1600): File = withContext(Dispatchers.IO) {
        val src = if (uri.scheme == "file") ImageDecoder.createSource(File(uri.path!!)) else ImageDecoder.createSource(resolver, uri)
        val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            val w = info.size.width; val h = info.size.height
            val scale = maxSide.toFloat() / max(w, h)
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val out = File(context.cacheDir, "outgoing").apply { mkdirs() }.let { File(it, "${UUID.randomUUID()}.jpg") }
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        bmp.recycle()
        out
    }
}

private fun ExifInterface.validLatLong(): GeoPoint? {
    val ll = latLong ?: return null
    if (ll[0] == 0.0 && ll[1] == 0.0) return null
    if (ll[0].isNaN() || ll[1].isNaN()) return null
    return GeoPoint(ll[0], ll[1])
}

private fun ExifInterface.takenAt(): Long? {
    val raw = getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: getAttribute(ExifInterface.TAG_DATETIME) ?: return null
    return runCatching { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(raw)?.time }.getOrNull()
}
