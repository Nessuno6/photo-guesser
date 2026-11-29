package com.deang.photoguesser.model

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

/**
 * "Random, but with care": games should feel random, yet not clump.
 * Rome, Rome is fine once in a while; Rome, Rome, NYC, Budapest, Budapest, Budapest is not.
 * An *area* is a ~30 km grid cell (a city and its surroundings).
 */
object Variety {
    private const val CELL_DEG = 0.27 // ≈ 30 km of latitude

    fun areaOf(p: GeoPoint): String {
        val lngCell = CELL_DEG / max(cos(Math.toRadians(p.lat)), 0.2)
        return "${floor(p.lat / CELL_DEG).toInt()}:${floor(p.lng / lngCell).toInt()}"
    }

    /** Max photos from one area in a game of [total] photos (≈30%, at least 2). */
    fun areaCap(total: Int): Int = max(2, ceil(total * 0.3).toInt())

    /**
     * Picks [count] items at random, with care:
     *  - each area's chance shrinks every time it's used (×0.3), and an area can't exceed [areaCap];
     *  - big areas (home, with thousands of photos) get only a bit more chance than a small trip
     *    (weight grows with size^0.4), so trips show up;
     *  - [accept] can reject an item (e.g. the on-device "is this a place?" check), then another is tried.
     * [already] = items already in the game (count toward area usage). Stops after [maxChecks] tries.
     */
    suspend fun <T> pick(
        pool: List<T>,
        count: Int,
        location: (T) -> GeoPoint,
        already: List<T> = emptyList(),
        maxChecks: Int = 400,
        random: Random = Random.Default,
        accept: suspend (T) -> Boolean = { true },
    ): List<T> {
        if (count <= 0) return emptyList()
        val queues = pool.groupBy { areaOf(location(it)) }.mapValues { it.value.shuffled(random).toMutableList() }
        val used = HashMap<String, Int>()
        already.forEach { used.merge(areaOf(location(it)), 1, Int::plus) }
        val cap = areaCap(count + already.size)
        val out = ArrayList<T>(count)
        var checks = 0
        while (out.size < count && checks < maxChecks) {
            val open = queues.filterValues { it.isNotEmpty() }
            if (open.isEmpty()) break
            fun weight(a: String, q: List<T>, capped: Boolean): Double {
                val u = used[a] ?: 0
                if (capped && u >= cap) return 0.0
                return q.size.toDouble().pow(0.4) * 0.3.pow(u)
            }
            var weights = open.map { (a, q) -> a to weight(a, q, capped = true) }
            if (weights.all { it.second == 0.0 }) weights = open.map { (a, q) -> a to weight(a, q, capped = false) }
            val area = weightedPick(weights, random)
            val item = queues.getValue(area).removeAt(0)
            checks++
            if (accept(item)) {
                out += item
                used.merge(area, 1, Int::plus)
            }
        }
        return out
    }

    /**
     * Random order with care: the same area right after itself is rare (but possible), never three in a row
     * when something else is left; an area seen in the last 3 rounds is less likely; in party mode the
     * same player twice in a row is less likely.
     */
    fun <T> order(items: List<T>, location: (T) -> GeoPoint, owner: (T) -> String? = { null }, random: Random = Random.Default): List<T> {
        val remaining = items.shuffled(random).toMutableList()
        val out = ArrayList<T>(items.size)
        while (remaining.isNotEmpty()) {
            val lastArea = out.lastOrNull()?.let { areaOf(location(it)) }
            val secondLastArea = out.getOrNull(out.size - 2)?.let { areaOf(location(it)) }
            val recent = out.takeLast(3).map { areaOf(location(it)) }
            val lastOwner = out.lastOrNull()?.let(owner)
            val left = remaining.groupingBy { areaOf(location(it)) }.eachCount()
            // Look ahead: if one area holds so many of the remaining photos that it could be forced into
            // a triple at the end, only that area may be picked now (unless it just had a double).
            val (bigArea, bigCount) = left.maxBy { it.value }.toPair()
            val tight = bigCount >= 2 * (remaining.size - bigCount) && !(bigArea == lastArea && bigArea == secondLastArea)
            var weights = remaining.map { c ->
                val a = areaOf(location(c))
                if (tight && a != bigArea) return@map c to 0.0
                // Areas with more photos left get used up a bit sooner, so they don't clump at the end.
                var w = left.getValue(a).toDouble().pow(0.7)
                if (a == lastArea) w *= if (a == secondLastArea) 0.0 else 0.15
                else if (a in recent) w *= 0.5
                val o = owner(c)
                if (o != null && o == lastOwner) w *= 0.35
                c to w
            }
            if (weights.all { it.second == 0.0 }) weights = remaining.map { it to 1.0 }
            val next = weightedPick(weights, random)
            remaining.remove(next)
            out += next
        }
        return out
    }

    private fun <K> weightedPick(weights: List<Pair<K, Double>>, random: Random): K {
        val total = weights.sumOf { it.second }
        var r = random.nextDouble() * total
        for ((k, w) in weights) {
            r -= w
            if (r <= 0) return k
        }
        return weights.last { it.second > 0 }.first
    }
}
