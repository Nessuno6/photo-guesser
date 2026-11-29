package com.deang.photoguesser.model

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    const val MAX_POINTS = 5000
    private const val EARTH_KM = 6371.0088
    private const val WORLD_SCALE_KM = 14916.862

    /** Great-circle distance in km (haversine). */
    fun km(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).let { it * it }
        return 2 * EARTH_KM * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /**
     * Score scale, like GeoGuessr's "map size": the diagonal of the box around all photos of the game.
     * Photos all from one city → a few km matter; photos from trips around the world → hundreds of km are fine.
     */
    fun scaleKm(points: List<GeoPoint>): Double {
        if (points.size < 2) return 50.0
        val sw = GeoPoint(points.minOf { it.lat }, points.minOf { it.lng })
        val ne = GeoPoint(points.maxOf { it.lat }, points.maxOf { it.lng })
        return km(sw, ne).coerceIn(2.0, WORLD_SCALE_KM)
    }

    fun points(km: Double, scaleKm: Double): Int =
        (MAX_POINTS * exp(-10.0 * km / scaleKm)).roundToInt().coerceIn(0, MAX_POINTS)

    fun formatKm(km: Double): String = when {
        km < 1.0 -> "${(km * 1000).roundToInt()} m"
        km < 100.0 -> String.format(Locale.getDefault(), "%.1f km", km)
        else -> String.format(Locale.getDefault(), "%,d km", km.roundToInt())
    }
}
