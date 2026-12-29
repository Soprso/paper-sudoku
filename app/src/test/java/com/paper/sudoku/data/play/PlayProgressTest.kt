package com.paper.sudoku.data.play

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.achievements.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class PlayProgressTest {
    @get:Rule val folder = TemporaryFolder()
    private val partition = PartitionState("A", true)
    private fun open(scope: CoroutineScope) = PlayProgress(PreferenceDataStoreFactory.create(scope = scope) {
        folder.root.resolve("pgs.preferences_pb")
    }, partition)

    @Test fun catalogAndHistoricalUnlocks() {
        val local = AchievementCatalog.all.associateBy { it.id }
        assertEquals(local.keys, playTargets.filterValues { it.artwork != null }.keys)
        assertEquals(65, playTargets.values.map { it.resource }.distinct().size)
        assertEquals(17, playTargets.values.count { it.steps > 0 })
        assertFalse(playTargets.keys.any { it.startsWith("battle") })
        val badges = AchievementEvaluator.evaluate(AchievementSnapshot(distinctPuzzles = 7, longestStreak = 4),
            setOf("score_500000", "mini_solves_50", "speed_3"))
        val progress = playProgress(badges, 0, 34)
        assertEquals(1, progress["speed_3"])
        assertEquals(1, progress["rank_a"])
        assertEquals(1, progress["rank_b"])
        assertEquals(1, progress["streak_3"])
        assertNull(progress["streak_7"])
        assertEquals(7, progress["puzzles_10"])
        assertEquals(50, progress["mini_solves_50"])
        assertEquals(30, progress["daily_30"])
        assertEquals(1, progress["daily_first"])
        assertEquals(1, playProgress(emptyList(), 150000, 0)["rank_b"])
    }

    @Test fun offlineRestartSwitchAndInFlightChanges() = runBlocking {
        var job = Job()
        var queue = open(CoroutineScope(job + Dispatchers.IO))
        try {
            val calls = mutableListOf<Int>()
            val item = "puzzles_10"
            queue.save("A", mapOf(item to 7))
            assertTrue(queue.confirm("A", "p1"))
            try {
                queue.drain("A","p1",{true}) { _, _ -> throw IOException("offline") }
                fail()
            } catch (_: IOException) {}
            job.cancelAndJoin()
            job = Job()
            queue = open(CoroutineScope(job + Dispatchers.IO))
            partition.activate("B")
            assertFalse(queue.confirm("B", "p1"))
            assertTrue(queue.confirm("B", "p2"))
            queue.drain("A","p1",{true}) { _, _ -> fail() }
            queue.drain("B","p2",{true}) { _, _ -> fail() }
            partition.activate("A")
            queue.drain("A","p2",{true}) { _, _ -> fail() }
            queue.drain("A","p1",{true}) { _, n ->
                calls.add(n)
                queue.save("A", mapOf(item to 9))
            }
            for (n in listOf(7, 4, 9)) {
                queue.save("A", mapOf(item to n))
                queue.drain("A","p1",{true}) { _, sent -> calls.add(sent) }
            }
            assertEquals(listOf(7,9), calls)
            queue.save("A", mapOf("guide_finish" to 1))
            queue.drain("A","p1",{true}) { _, _ -> partition.activate("B") }
            partition.activate("A")
            queue.drain("A","p1",{true}) { target, n ->
                assertEquals(playTargets["guide_finish"], target)
                calls.add(n)
            }
            assertEquals(listOf(7,9,1), calls)
            queue.drain("A","p1",{true}) { _, _ -> fail() }
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test fun onlyVerifiedValuesAreAcknowledgedForTheBoundPlayer() = runBlocking {
        val job = Job()
        val queue = open(CoroutineScope(job + Dispatchers.IO))
        try {
            assertTrue(queue.confirm("A", "p1", "Player One"))
            assertFalse(queue.confirm("A", "p2", "Other"))
            assertEquals("Player One", queue.name("A"))
            val desired = mapOf("puzzles_10" to 7, "guide_finish" to 1)
            queue.save("A", desired)
            val steps = playTargets.getValue("puzzles_10")
            val award = playTargets.getValue("guide_finish")
            queue.drain("A", "p1", { true }, verify = { emptyMap() }) { _, _ -> }
            assertEquals(desired, queue.pending("A"))
            queue.drain("A", "p1", { true }, verify = { mapOf(steps to 6, award to 1) }) { _, _ -> }
            assertEquals(mapOf("puzzles_10" to 7), queue.pending("A"))
            queue.drain("A", "p1", { true }, verify = {
                partition.activate("B")
                mapOf(steps to 7)
            }) { _, _ -> }
            assertNull(queue.name("B"))
            partition.activate("A")
            assertEquals(mapOf("puzzles_10" to 7), queue.pending("A"))
            queue.drain("A", "p1", { true }, verify = { mapOf(steps to 8) }) { target, _ ->
                assertEquals(steps, target)
            }
            assertTrue(queue.pending("A").isEmpty())
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test fun confirmedImportAndScoreDropDoNotReplayRewards() = runBlocking {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) {
            folder.root.resolve("import.preferences_pb")
        }
        val settings = SettingsRepository(store, partitionState = partition)
        val queue = PlayProgress(store, partition)
        try {
            partition.activate(null)
            queue.save("guest", mapOf("guide_notes" to 1))
            assertFalse(queue.confirm("guest", "player"))
            partition.activate("A")
            assertTrue(queue.confirm("A", "player"))
            queue.drain("A", "player", { true }) { _, _ -> fail() }
            settings.copyPartition("guest", "A")
            val sent = mutableListOf<PlayTarget>()
            for (score in listOf(9990, 10015, 9990, 10015)) {
                val badges = AchievementEvaluator.evaluate(AchievementSnapshot(lifetimeScore = score))
                queue.save("A", playProgress(badges, score, 0))
                queue.drain("A", "player", { true }) { target, _ -> sent.add(target) }
            }
            assertEquals(3, sent.size)
            assertEquals(setOf("guide_notes","score_1000","score_10000").map(playTargets::getValue).toSet(), sent.toSet())
            assertTrue(settings.achievementUnlockTimestampsFor("A").isEmpty())
            partition.retire("A")
            settings.eraseAccount("A")
            partition.activate("B")
            assertTrue(queue.confirm("B", "player"))
            queue.drain("B", "player", { true }) { _, _ -> fail() }
        } finally {
            job.cancelAndJoin()
        }
    }
}
