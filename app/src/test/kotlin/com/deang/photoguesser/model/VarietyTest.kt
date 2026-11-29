package com.deang.photoguesser.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VarietyTest {
    private fun around(lat: Double, lng: Double, n: Int) = List(n) { GeoPoint(lat + it * 0.001, lng + it * 0.001) }
    private val rome = around(41.9028, 12.4964, 6)
    private val paris = around(48.8584, 2.2945, 4)
    private val tokyo = around(35.6586, 139.7454, 3)
    private val nyc = around(40.7128, -74.0060, 3)
    private val budapest = around(47.4979, 19.0402, 4)

    @Test fun sameCityIsOneArea() {
        assertEquals(1, rome.map(Variety::areaOf).toSet().size)
        assertNotEquals(Variety.areaOf(rome[0]), Variety.areaOf(paris[0]))
    }

    @Test fun orderNeverThreeInARowAndDoublesAreRare() {
        val all = rome + paris + tokyo + nyc + budapest
        var doubles = 0; var pairs = 0
        repeat(300) { seed ->
            val ordered = Variety.order(all, location = { it }, random = Random(seed))
            assertEquals(all.size, ordered.size)
            val areas = ordered.map(Variety::areaOf)
            areas.windowed(3).forEach { w -> assertTrue("three in a row (seed $seed)", !(w[0] == w[1] && w[1] == w[2])) }
            areas.zipWithNext().forEach { (a, b) -> pairs++; if (a == b) doubles++ }
        }
        // Doubles happen sometimes ("Rome, Rome" is fine), but rarely.
        assertTrue("doubles ${doubles * 100 / pairs}%", doubles > 0 && doubles.toDouble() / pairs < 0.08)
    }

    @Test fun pickSpreadsAcrossAreasButIsRandom() = runBlocking {
        // Home city with lots of photos + a few trips.
        val home = around(45.07, 7.68, 300) // Turin
        val pool = home + rome + paris + tokyo + nyc + budapest
        val firstPicks = HashSet<GeoPoint>()
        repeat(200) { seed ->
            val picks = Variety.pick(pool, 10, location = { it }, random = Random(seed))
            assertEquals(10, picks.size)
            val perArea = picks.groupingBy(Variety::areaOf).eachCount()
            assertTrue("an area over the cap: $perArea", perArea.values.all { it <= Variety.areaCap(10) })
            assertTrue("too few places: $perArea", perArea.size >= 4)
            firstPicks += picks.first()
        }
        assertTrue("not random enough", firstPicks.size > 20)
    }

    @Test fun pickRespectsAccept() = runBlocking {
        val picks = Variety.pick(rome + paris, 3, location = { it }) { it !in paris }
        assertTrue(picks.none { it in paris })
    }
}
