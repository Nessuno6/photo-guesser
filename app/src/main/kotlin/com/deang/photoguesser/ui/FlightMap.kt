package com.deang.photoguesser.ui

import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Geo
import com.deang.photoguesser.model.GeoPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.osmdroid.util.GeoPoint as OsmPoint

/** Places the plane hops between (random order, never the same twice in a row). */
private val Cities = listOf(
    GeoPoint(41.9028, 12.4964), GeoPoint(48.8566, 2.3522), GeoPoint(40.7128, -74.0060), GeoPoint(35.6762, 139.6503),
    GeoPoint(47.4979, 19.0402), GeoPoint(-33.8688, 151.2093), GeoPoint(-22.9068, -43.1729), GeoPoint(64.1466, -21.9426),
    GeoPoint(30.0444, 31.2357), GeoPoint(-33.9249, 18.4241), GeoPoint(37.7749, -122.4194), GeoPoint(1.3521, 103.8198),
    GeoPoint(19.4326, -99.1332), GeoPoint(55.6761, 12.5683), GeoPoint(25.2048, 55.2708), GeoPoint(45.0703, 7.6869),
)

/**
 * Decorative satellite world map with a plane flying great-circle hops between cities, leaving a dashed trail.
 * Not interactive. Used on the tablet home screen.
 */
@Composable
fun FlightMap(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val map = remember {
        MapView(context).apply {
            setTileSource(MapStyles.Satellite)
            isTilesScaledToDpi = true
            setMultiTouchControls(false)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 1.5
            isHorizontalMapRepetitionEnabled = true
            isVerticalMapRepetitionEnabled = false
            setOnTouchListener { _, _ -> true } // decorative: ignore touches
            overlays.add(TilesOverlay(MapTileProviderBasic(context.applicationContext, MapStyles.Labels), context).apply {
                loadingBackgroundColor = android.graphics.Color.TRANSPARENT
                loadingLineColor = android.graphics.Color.TRANSPARENT
            })
            controller.setZoom(2.2)
            controller.setCenter(OsmPoint(35.0, 10.0))
        }
    }
    val trail = remember {
        Polyline(map).apply {
            outlinePaint.color = android.graphics.Color.WHITE
            outlinePaint.strokeWidth = 3f * context.resources.displayMetrics.density
            outlinePaint.strokeCap = Paint.Cap.ROUND
            outlinePaint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
            infoWindow = null
        }
    }
    val plane = remember {
        Marker(map).apply {
            icon = ContextCompat.getDrawable(context, R.drawable.ic_flight)!!.mutate().also {
                val px = (34 * context.resources.displayMetrics.density).toInt(); it.setBounds(0, 0, px, px)
            }
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            isFlat = true
            setInfoWindow(null)
            setOnMarkerClickListener { _, _ -> true }
        }
    }

    DisposableEffect(lifecycle) {
        map.overlays.add(trail); map.overlays.add(plane)
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) map.onResume() else if (e == Lifecycle.Event.ON_PAUSE) map.onPause()
        }
        lifecycle.addObserver(obs); map.onResume()
        onDispose { lifecycle.removeObserver(obs); map.onPause(); map.onDetach() }
    }

    LaunchedEffect(Unit) {
        var from = Cities.random()
        while (isActive) {
            val to = Cities.filter { it != from && Geo.km(it, from) > 800 }.random()
            val km = Geo.km(from, to)
            // Frame the hop: fit both cities, but never closer than a continent view.
            map.post {
                val box = BoundingBox.fromGeoPointsSafe(listOf(OsmPoint(from.lat, from.lng), OsmPoint(to.lat, to.lng))).increaseByScale(1.6f)
                runCatching { map.zoomToBoundingBox(box, true, 60, 4.5, 1200L) }
            }
            delay(1300)
            val durationMs = (2500 + km / 3.0).toLong().coerceAtMost(9000)
            val steps = (durationMs / 33).toInt()
            val path = ArrayList<OsmPoint>()
            for (i in 0..steps) {
                val f = i.toDouble() / steps
                val p = slerp(from, to, easeInOut(f))
                val ahead = slerp(from, to, easeInOut((f + 0.01).coerceAtMost(1.0)))
                path += OsmPoint(p.lat, p.lng)
                plane.position = OsmPoint(p.lat, p.lng)
                if (ahead != p) plane.rotation = -bearing(p, ahead).toFloat()
                trail.setPoints(path)
                map.invalidate()
                delay(33)
            }
            delay(900)
            from = to
        }
    }

    AndroidView(factory = { map }, modifier = modifier)
}

private fun easeInOut(t: Double) = if (t < 0.5) 2 * t * t else 1 - (-2 * t + 2).let { it * it } / 2

/** Point at fraction [f] along the great circle from [a] to [b]. */
private fun slerp(a: GeoPoint, b: GeoPoint, f: Double): GeoPoint {
    val la1 = Math.toRadians(a.lat); val lo1 = Math.toRadians(a.lng)
    val la2 = Math.toRadians(b.lat); val lo2 = Math.toRadians(b.lng)
    val d = 2 * asin(sqrt(sin((la2 - la1) / 2).let { it * it } + cos(la1) * cos(la2) * sin((lo2 - lo1) / 2).let { it * it }))
    if (d == 0.0) return a
    val s1 = sin((1 - f) * d) / sin(d); val s2 = sin(f * d) / sin(d)
    val x = s1 * cos(la1) * cos(lo1) + s2 * cos(la2) * cos(lo2)
    val y = s1 * cos(la1) * sin(lo1) + s2 * cos(la2) * sin(lo2)
    val z = s1 * sin(la1) + s2 * sin(la2)
    return GeoPoint(Math.toDegrees(atan2(z, sqrt(x * x + y * y))), Math.toDegrees(atan2(y, x)))
}

/** Compass bearing (0 = north, clockwise) from [a] towards [b]. */
private fun bearing(a: GeoPoint, b: GeoPoint): Double {
    val la1 = Math.toRadians(a.lat); val la2 = Math.toRadians(b.lat); val dLo = Math.toRadians(b.lng - a.lng)
    val y = sin(dLo) * cos(la2)
    val x = cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(dLo)
    return (Math.toDegrees(atan2(y, x)) + 360) % 360
}
