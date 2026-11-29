package com.deang.photoguesser.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Is this photo a recognisable place to guess? */
enum class PlaceVerdict { Place, Maybe, NotPlace }

/**
 * On-device check (ML Kit image labeling, bundled model: no internet, photos never leave the phone).
 * Outdoor/landmark labels (sky, building, mountain, beach, street…) → Place.
 * Indoor, close-up, food, people, text/documents → NotPlace. Screenshots are rejected before the model runs.
 * Results are cached on disk so each photo is only checked once.
 */
class PlaceClassifier(private val context: Context) {
    private val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.45f).build())
    private val cache = ConcurrentHashMap<String, PlaceVerdict>()
    private val cacheFile = File(context.filesDir, "place_verdicts.txt")
    private val mutex = Mutex()
    @Volatile private var loaded = false
    private var dirty = 0

    fun cached(key: String): PlaceVerdict? = cache[key]

    suspend fun classify(key: String, uri: Uri, screenshot: Boolean = false): PlaceVerdict {
        ensureLoaded()
        cache[key]?.let { return it }
        val verdict = if (screenshot) PlaceVerdict.NotPlace else runCatching { label(uri) }.getOrDefault(PlaceVerdict.Maybe)
        cache[key] = verdict
        if (++dirty >= 20) flush()
        return verdict
    }

    /** Classifies an in-memory bitmap (used by the host to filter incoming iPhone/web photos without saving them). */
    suspend fun classifyBitmap(bmp: Bitmap): PlaceVerdict = runCatching {
        val maxSide = maxOf(bmp.width, bmp.height)
        val input = if (maxSide > 384) {
            val s = 384f / maxSide
            Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        } else bmp
        try {
            classifyLabels(labeler.process(InputImage.fromBitmap(input, 0)).await())
        } finally {
            if (input !== bmp) input.recycle()
        }
    }.getOrDefault(PlaceVerdict.Maybe)

    private suspend fun label(uri: Uri): PlaceVerdict {
        val bmp = withContext(Dispatchers.IO) { thumbnail(uri) }
        return try {
            classifyLabels(labeler.process(InputImage.fromBitmap(bmp, 0)).await())
        } finally {
            bmp.recycle()
        }
    }

    private fun classifyLabels(labels: List<com.google.mlkit.vision.label.ImageLabel>): PlaceVerdict {
        var outdoor = 0f; var indoor = 0f
        for (l in labels) {
            val name = l.text.lowercase()
            if (name in OUTDOOR) outdoor = maxOf(outdoor, l.confidence)
            if (name in INDOOR) indoor = maxOf(indoor, l.confidence)
        }
        return when {
            outdoor >= 0.6f && outdoor >= indoor -> PlaceVerdict.Place
            indoor >= 0.6f && outdoor < 0.55f -> PlaceVerdict.NotPlace
            outdoor > indoor -> PlaceVerdict.Maybe
            indoor > 0f -> PlaceVerdict.NotPlace
            else -> PlaceVerdict.Maybe
        }
    }

    private fun thumbnail(uri: Uri): Bitmap {
        if (uri.scheme == "content") runCatching { return context.contentResolver.loadThumbnail(uri, Size(384, 384), null) }
        val src = if (uri.scheme == "file") ImageDecoder.createSource(File(uri.path!!)) else ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { d, info, _ ->
            val s = 384f / maxOf(info.size.width, info.size.height)
            if (s < 1f) d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return
            withContext(Dispatchers.IO) {
                runCatching {
                    cacheFile.forEachLine { line ->
                        val i = line.lastIndexOf('\t')
                        if (i > 0) runCatching { cache[line.substring(0, i)] = PlaceVerdict.valueOf(line.substring(i + 1)) }
                    }
                }
            }
            loaded = true
        }
    }

    suspend fun flush() {
        dirty = 0
        val snapshot = cache.entries.joinToString("\n") { "${it.key}\t${it.value.name}" }
        withContext(Dispatchers.IO) { runCatching { cacheFile.writeText(snapshot) } }
    }

    companion object {
        /** Screenshot / screen-recording folders (Samsung: DCIM/Screenshots, Pictures/Screenshots). */
        fun isScreenshotPath(album: String?, relativePath: String?): Boolean {
            val s = "${album.orEmpty()} ${relativePath.orEmpty()}".lowercase()
            return "screenshot" in s || "screen record" in s || "screen_record" in s
        }

        private val OUTDOOR = setOf(
            "sky", "cloud", "mountain", "hill", "beach", "sea", "ocean", "lake", "river", "waterfall", "water", "sand", "snow",
            "building", "skyscraper", "tower", "bridge", "monument", "statue", "castle", "church", "temple", "mosque", "palace",
            "ruins", "lighthouse", "fountain", "road", "street", "highway", "park", "garden", "tree", "forest", "jungle", "field",
            "grass", "farm", "desert", "canyon", "cliff", "rock", "coast", "shore", "harbor", "pier", "marina", "boat", "ship",
            "sunset", "sunrise", "rainbow", "volcano", "glacier", "iceberg", "island", "landscape", "cityscape", "city", "town",
            "village", "stadium", "skiing", "surfing", "hiking", "camping", "bonfire", "leisure", "vacation", "plant", "flower",
            "train", "airplane", "car", "bicycle", "motorcycle", "bus", "dam", "windmill", "factory", "market", "plaza",
        )
        private val INDOOR = setOf(
            "room", "bedroom", "kitchen", "bathroom", "bed", "couch", "sofa", "desk", "shelf", "curtain", "cushion", "wall",
            "ceiling", "television", "computer", "monitor", "screen", "keyboard", "laptop", "mobile phone", "musical instrument",
            "sink", "toilet", "gym", "muscle", "weight", "selfie", "eyelash", "beard", "smile", "hair", "skin", "nail",
            "food", "cuisine", "dish", "cake", "pizza", "bento", "cheeseburger", "coffee", "cup", "tableware",
            "text", "font", "document", "paper", "receipt", "menu", "handwriting", "comics", "poster", "screenshot",
            "toy", "cat", "dog", "pet", "baby", "jacket", "shoe", "glasses", "sitting",
        )
    }
}
