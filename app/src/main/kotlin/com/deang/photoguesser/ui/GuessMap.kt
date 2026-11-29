package com.deang.photoguesser.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.oneUiGlassFallback
import com.deang.photoguesser.oneui.recoilClickable
import org.osmdroid.tileprovider.MapTileProviderBasic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.oneui.OneUi
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.util.GeoPoint as OsmPoint

/** [photo] = the player's selfie: drawn inside the pin instead of the initial. */
data class MapPin(val point: GeoPoint, val label: String, val color: Color, val big: Boolean = false, val photo: java.io.File? = null)

/** Line from a guess to the real place. */
data class MapLine(val from: GeoPoint, val to: GeoPoint, val color: Color)

/**
 * OpenStreetMap view (no API key). Tap to place a guess when [onTap] is set.
 * [fitKey]: when it changes, the camera fits all pins (used on reveal).
 */
@Composable
fun GuessMap(
    modifier: Modifier = Modifier,
    pins: List<MapPin> = emptyList(),
    lines: List<MapLine> = emptyList(),
    onTap: ((GeoPoint) -> Unit)? = null,
    fitKey: Any? = null,
    initialCenter: GeoPoint? = null,
    initialZoom: Double = 3.0,
) {
    val context = LocalContext.current
    val dark = OneUi.colors.isDark
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tapHolder = remember { arrayOfNulls<((GeoPoint) -> Unit)?>(1) }
    tapHolder[0] = onTap

    val map = remember {
        MapView(context).apply {
            setTileSource(if (MapPrefs.satellite) MapStyles.Satellite else TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 2.0
            maxZoomLevel = 19.0
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(MapView.getTileSystem().maxLatitude, MapView.getTileSystem().minLatitude, 0)
            controller.setZoom(initialZoom)
            controller.setCenter(OsmPoint(initialCenter?.lat ?: 30.0, initialCenter?.lng ?: 10.0))
            overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: OsmPoint): Boolean {
                    val cb = tapHolder[0] ?: return false
                    cb(GeoPoint(p.latitude, p.longitude)); return true
                }
                override fun longPressHelper(p: OsmPoint) = false
            }))
            // Let the map own horizontal drags inside scrolling parents.
            setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        map.onResume()
        onDispose { lifecycle.removeObserver(obs); map.onPause(); map.onDetach() }
    }

    // Satellite (Esri imagery + borders/place-name labels) or the plain street map. Shared by every map in the app.
    val satellite = MapPrefs.satellite
    val labels = remember {
        TilesOverlay(MapTileProviderBasic(context.applicationContext, MapStyles.Labels), context).apply {
            loadingBackgroundColor = android.graphics.Color.TRANSPARENT
            loadingLineColor = android.graphics.Color.TRANSPARENT
        }
    }
    LaunchedEffect(satellite, dark) {
        map.tileProvider.clearTileCache() // don't show the other style's tiles while loading
        if (satellite) {
            map.setTileSource(MapStyles.Satellite)
            map.overlayManager.tilesOverlay.setColorFilter(null)
            if (labels !in map.overlays) map.overlays.add(0, labels)
        } else {
            map.setTileSource(TileSourceFactory.MAPNIK)
            map.overlays.remove(labels)
            map.overlayManager.tilesOverlay.setColorFilter(if (dark) TilesOverlay.INVERT_COLORS else null)
        }
        map.invalidate()
    }
    DisposableEffect(Unit) { onDispose { labels.onDetach(map) } }

    LaunchedEffect(fitKey) {
        if (fitKey == null) return@LaunchedEffect
        val pts = pins.map { it.point }
        if (pts.isEmpty()) return@LaunchedEffect
        map.post {
            if (pts.size == 1) {
                map.controller.animateTo(OsmPoint(pts[0].lat, pts[0].lng), 13.0, 600L)
            } else {
                val box = BoundingBox.fromGeoPointsSafe(pts.map { OsmPoint(it.lat, it.lng) })
                val padded = box.increaseByScale(1.35f)
                runCatching { map.zoomToBoundingBox(padded, true, 80) }
            }
        }
    }

    Box(modifier) {
    AndroidView(
        factory = { map },
        modifier = Modifier.fillMaxSize(),
        update = { view ->
            view.overlays.removeAll { it is Marker || it is Polyline }
            lines.forEach { l ->
                view.overlays.add(Polyline(view).apply {
                    setPoints(listOf(OsmPoint(l.from.lat, l.from.lng), OsmPoint(l.to.lat, l.to.lng)))
                    outlinePaint.color = l.color.toArgb()
                    outlinePaint.strokeWidth = 3f * view.resources.displayMetrics.density
                    outlinePaint.pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
                    outlinePaint.strokeCap = Paint.Cap.ROUND
                    isGeodesic = true
                    infoWindow = null
                })
            }
            pins.forEach { pin ->
                view.overlays.add(Marker(view).apply {
                    position = OsmPoint(pin.point.lat, pin.point.lng)
                    icon = BitmapDrawable(view.resources, pinBitmap(view.resources.displayMetrics.density, pin))
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    setInfoWindow(null)
                    setOnMarkerClickListener { _, _ -> true }
                })
            }
            view.invalidate()
        },
    )
        // Map / Satellite switch: glass capsule, top-end of the map.
        Row(
            Modifier.align(Alignment.TopEnd).padding(10.dp).height(40.dp)
                .oneUiGlassFallback(CircleShape).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(true to "Satellite", false to "Map").forEach { (sat, label) ->
                val selected = satellite == sat
                Box(
                    Modifier.height(32.dp).clip(CircleShape)
                        .background(if (selected) OneUi.colors.selectedCapsule else Color.Transparent)
                        .recoilClickable(RecoilKind.Button, CircleShape) { MapPrefs.satellite = sat }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, style = OneUi.type.chip, color = OneUi.colors.onSurface) }
            }
        }
        if (satellite) Text(
            MapStyles.ATTRIBUTION, style = OneUi.type.caption.copy(fontSize = 9.sp), color = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 6.dp),
        )
    }
}

/** App-wide map style choice (satellite by default). */
object MapPrefs {
    var satellite by mutableStateOf(true)
}

/** Decoded, circle-ready selfies, cached by file + date so a new selfie shows up. */
private val selfieCache = object : android.util.LruCache<String, Bitmap>(24) {}

private fun selfie(file: java.io.File, px: Int): Bitmap? {
    val key = "${file.path}#${file.lastModified()}#$px"
    selfieCache.get(key)?.let { return it }
    val bmp = runCatching {
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
        android.graphics.BitmapFactory.decodeFile(file.path, opts)?.let { Bitmap.createScaledBitmap(it, px, px, true) }
    }.getOrNull() ?: return null
    selfieCache.put(key, bmp)
    return bmp
}

/** Round marker: coloured ring around the player's selfie, or a coloured disc with the initial (a dot for the real place). */
private fun pinBitmap(density: Float, pin: MapPin): Bitmap {
    val sizeDp = if (pin.photo != null) (if (pin.big) 44f else 38f) else if (pin.big) 34f else 28f
    val px = (sizeDp * density).toInt()
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = px / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = 0x33000000
    c.drawCircle(r, r + density, r - density, paint)
    paint.color = android.graphics.Color.WHITE
    c.drawCircle(r, r, r - density, paint)
    paint.color = pin.color.toArgb()
    c.drawCircle(r, r, r - 3.5f * density, paint)
    val face = pin.photo?.takeIf { it.exists() }?.let { selfie(it, (px - 9 * density).toInt()) }
    if (face != null) {
        // Selfie clipped to a circle inside the coloured ring.
        val inner = r - 4.5f * density
        val shader = android.graphics.BitmapShader(face, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        shader.setLocalMatrix(android.graphics.Matrix().apply { setTranslate(r - face.width / 2f, r - face.height / 2f) })
        c.drawCircle(r, r, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
    } else if (pin.label.isNotEmpty()) {
        paint.color = android.graphics.Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = (if (pin.big) 15f else 13f) * density
        val y = r - (paint.descent() + paint.ascent()) / 2
        c.drawText(pin.label.take(1).uppercase(), r, y, paint)
    } else {
        paint.color = android.graphics.Color.WHITE
        c.drawCircle(r, r, 4f * density, paint)
    }
    return bmp
}
