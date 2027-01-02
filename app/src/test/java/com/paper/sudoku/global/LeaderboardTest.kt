package com.paper.sudoku.global

import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.appendPage
import com.paper.sudoku.domain.model.AvatarCatalog
import com.paper.sudoku.presentation.profile.AvatarOptions
import org.junit.Assert.*
import org.junit.Test

class LeaderboardTest {
    @Test fun nonStagingUsesLegacyPublicationAndInitials() {
        if (com.paper.sudoku.BuildConfig.APPLICATION_ID != "com.paper.sudoku") return
        assertFalse(com.paper.sudoku.BuildConfig.PUBLIC_AVATARS_ENABLED)
        val row = player("member", 5000).copy(avatarId = "fox")
        val visible = com.paper.sudoku.data.cloud.LeaderboardRepository.visible(row)
        assertNull(visible.avatarId)
        assertEquals(setOf("badges", "score", "name"), visible.fields().keys)
    }
    @Test fun onlyPublicCanonicalIdsCanSurviveSync() {
        val hidden = player("opaque", 5000)
        assertEquals(AvatarOptions.map { it.id }.toSet(), AvatarCatalog.ids)
        for (id in AvatarCatalog.ids) {
            assertEquals("private", AvatarCatalog.opponent(id, null))
            assertEquals("private", AvatarCatalog.opponent(id, false))
            assertEquals(id, AvatarCatalog.opponent(id, true))
            assertNull(hidden.refreshingPortrait(hidden.fields(), id).avatarId)
            val optedIn = hidden.copy(avatarId = id)
            assertEquals(optedIn, PublicPlayer.read(hidden.id, optedIn.fields()))
            assertEquals(optedIn, hidden.refreshingPortrait(optedIn.fields(), null))
            assertEquals("dragon", hidden.refreshingPortrait(optedIn.fields(), "bear").avatarId)
            assertNull(hidden.refreshingPortrait(optedIn.fields(), "unknown").avatarId)
        }
        for (bad in listOf("cat", "battle_milo", "", "https://example.org", "a@example.org", 2, listOf("fox"))) {
            val fields = hidden.fields() + ("avatarId" to bad)
            assertEquals(hidden, PublicPlayer.read(hidden.id, fields))
            assertNull(hidden.refreshingPortrait(fields, "fox").avatarId)
        }
    }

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
