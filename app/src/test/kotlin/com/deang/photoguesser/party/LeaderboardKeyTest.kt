package com.deang.photoguesser.party

import com.deang.photoguesser.model.Standing
import org.junit.Assert.assertEquals
import org.junit.Test

/** Points belong to the device ID, so changing nickname keeps them. */
class LeaderboardKeyTest {
    @Test fun renameKeepsPoints() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val board = Leaderboard(java.io.File(dir, "leaderboard.json"))
        board.record(listOf(Standing("Marco", 3000, "dev-1"), Standing("Anna", 2000, "dev-2")))
        board.record(listOf(Standing("Il Marchese", 4000, "dev-1"), Standing("Anna", 1000, "dev-2")))
        val all = board.all()
        assertEquals(2, all.size)
        val marco = all.first { it.id == "dev-1" }
        assertEquals("Il Marchese", marco.name)
        assertEquals(7000L, marco.totalPoints)
        assertEquals(2, marco.games)
        assertEquals(2, marco.wins)
        board.remove(marco)
        val after = board.all()
        assertEquals(1, after.size)
        assertEquals("Anna", after.single().name)
        dir.deleteRecursively()
    }
}