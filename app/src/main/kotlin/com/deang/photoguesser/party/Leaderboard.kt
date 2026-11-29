package com.deang.photoguesser.party

import com.deang.photoguesser.model.Standing
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class LeaderboardEntry(
    /** Permanent device ID of the player (empty for entries saved before IDs existed). */
    val id: String = "",
    /** Latest nickname, for display. */
    val name: String,
    val totalPoints: Long = 0,
    val games: Int = 0,
    val wins: Int = 0,
    val bestGame: Int = 0,
) {
    val average: Int get() = if (games == 0) 0 else (totalPoints / games).toInt()
}

/** All-time ranking kept on the host device. Players are keyed by device ID, so changing nickname keeps the points. */
class Leaderboard(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun all(): List<LeaderboardEntry> = runCatching {
        json.decodeFromString(ListSerializer(LeaderboardEntry.serializer()), file.readText())
    }.getOrDefault(emptyList()).sortedWith(compareByDescending<LeaderboardEntry> { it.totalPoints }.thenByDescending { it.wins })

    private fun key(id: String, name: String) = id.ifBlank { "name:" + name.lowercase() }

    /** Adds one finished game. */
    fun record(standings: List<Standing>) {
        if (standings.isEmpty()) return
        val byKey = all().associateBy { key(it.id, it.name) }.toMutableMap()
        val winner = standings.maxBy { it.score }
        standings.forEach { s ->
            val k = key(s.id, s.name)
            val old = byKey[k] ?: LeaderboardEntry(s.id, s.name)
            byKey[k] = old.copy(
                id = s.id,
                name = s.name,
                totalPoints = old.totalPoints + s.score,
                games = old.games + 1,
                wins = old.wins + if (s === winner && s.score > 0) 1 else 0,
                bestGame = maxOf(old.bestGame, s.score),
            )
        }
        save(byKey.values.toList())
    }

    /** Removes one player from the all-time leaderboard. */
    fun remove(entry: LeaderboardEntry) {
        val target = key(entry.id, entry.name)
        val remaining = all().filterNot { key(it.id, it.name) == target }
        if (remaining.isEmpty()) clear() else save(remaining)
    }

    private fun save(entries: List<LeaderboardEntry>) {
        runCatching { file.writeText(json.encodeToString(ListSerializer(LeaderboardEntry.serializer()), entries)) }
    }

    fun clear() { file.delete() }
}
