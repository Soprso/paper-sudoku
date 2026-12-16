package com.paper.sudoku.global

import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.appendPage
import org.junit.Assert.*
import org.junit.Test

class LeaderboardTest {
    private fun player(id: String, score: Int) = PublicPlayer.publish(id, "Solver", score.toLong(), emptyList<String>())

    @Test fun scoreOrderTiesAcrossPagesAndRepeatedCursor() {
        val first = appendPage(emptyList(), listOf(player("z", 500), player("y", 300)))
        val next = listOf(player("x", 300), player("w", 100))
        val ranked = appendPage(first, next)
        assertEquals(listOf(500, 300, 300, 100), ranked.map { it.player.score })
        assertEquals(listOf(1L, 2L, 2L, 4L), ranked.map { it.rank })
        assertEquals(ranked, appendPage(ranked, next))
        assertEquals(ranked, appendPage(ranked, emptyList()))
    }

    @Test fun gradesUseExistingLifetimeBoundaries() {
        val thresholds = listOf(0, 10000, 50000, 150000, 350000, 1000000)
        thresholds.forEachIndexed { index, score ->
            assertEquals("EDCBAS"[index].toString(), player("p", score).grade)
            if (index > 0) assertEquals("EDCBAS"[index - 1].toString(), player("p", score - 1).grade)
        }
    }

    @Test fun onlyKnownBadgeIdsAndPublicFieldsLeaveTheAccount() {
        val published = PublicPlayer.publish("opaque", "Paper Fox", 1900,
            listOf("puzzles_1", "puzzles_1", "private-key", "email"))
        assertEquals(mapOf("name" to "Paper Fox", "score" to 1900L, "badges" to listOf("puzzles_1")),
            published.fields())
        assertEquals(published, PublicPlayer.read("opaque", published.fields()))
        assertFalse(PublicPlayer.validName("player@example.com"))
        assertFalse(PublicPlayer.validName(" "))
        assertThrows(IllegalArgumentException::class.java) { player("p", -1) }
    }

    @Test fun missingProfilesAndCorrectedScoresAreNotInventedOrAccumulated() {
        assertNull(PublicPlayer.read("withdrawn", null))
        val before = player("p", 5000)
        assertEquals(before.fields(), player("p", 5000).fields())
        assertEquals(0L, player("p", 0).fields()["score"])
        assertTrue(before.badges.isEmpty())
    }
}
