package com.paper.sudoku.mini

import com.paper.sudoku.domain.achievements.*
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.mini.*
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameStatus
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MiniProgressTest {
    @Test fun `four ratings are deterministic and agree with the actual hint path`() {
        val fixtures = listOf(
            Triple(Difficulty.EASY, solved.dropLast(1) + 0, solved),
            Triple(Difficulty.MEDIUM, "100000006120000500060004040002610000".grid(), solved),
            Triple(Difficulty.HARD, "010002002050000500003040000000204030".grid(),
                "315462642351426513153246531624264135".grid()),
            // A pointing pair is available first but doesn't suffice to finish.
            Triple(Difficulty.DIABOLICAL, "000506000040050003002100014600060000".grid(),
                "143526526341451263632154214635365412".grid()),
            Triple(Difficulty.DIABOLICAL, "600300043010000020004005060040002000".grid(),
                "621354543612156423234165365241412536".grid())
        )
        for ((expected, clues, solution) in fixtures) {
            val puzzle = MiniPuzzle(clues, solution)
            repeat(3) { assertEquals(puzzle.key, expected, MiniDifficulty.evaluate(puzzle)) }
            val game = MiniSession(MiniSnapshot(puzzle))
            val path = mutableSetOf<HintTechnique>()
            while (game.currentStatus == GameStatus.IN_PROGRESS) {
                val step = (game.hint() as HintResult.HintAvailable).hint
                path += step.technique
                val outcome = when (step) {
                    is SudokuHint.Placement -> game.useHint(step)
                    is SudokuHint.Elimination -> game.eliminate(step)
                }
                assertTrue(outcome.changed)
            }
            val observed = when {
                HintTechnique.MINI_CONTRADICTION in path -> Difficulty.DIABOLICAL
                path.any { it in setOf(HintTechnique.MINI_BAND_TRANSFER, HintTechnique.POINTING_PAIR,
                    HintTechnique.NAKED_PAIR) } -> Difficulty.HARD
                HintTechnique.HIDDEN_SINGLE in path -> Difficulty.MEDIUM
                else -> Difficulty.EASY
            }
            assertEquals(expected, observed)
            assertEquals(200, game.currentScore)
        }
    }

    @Test fun `dates are distinct and historical totals do not invent times or perfect wins`() {
        val today = LocalDate.of(2026, 12, 15)
        fun win(days: Long, mistakes: Int, time: Long) = MiniResult(
            Difficulty.HARD, time, 0, today.minusDays(days), 250, mistakes, 1)
        val stats = MiniStatistics(listOf(win(6,0,10000), win(3,1,20000),
            win(2,0,30000), win(2,0,40000), win(1,0,50000),
            MiniResult(Difficulty.EASY, 2000, 1000, null, 10, 0, 0)),
            legacyCompleted = 4, legacyPoints = 1200, legacyBest = 9000, today = today)
        assertEquals(10, stats.played)
        assertEquals(9, stats.completed)
        assertEquals(2450, stats.points)
        assertEquals(9000L, stats.best)
        assertEquals(30000L, stats.average)
        assertEquals(153000L, stats.timePlayed)
        assertEquals(3, stats.currentStreak)
        assertEquals(3, stats.longestStreak)
        assertEquals(0, stats.copy(today = today.plusDays(1)).currentStreak)
        assertEquals(3, stats.perfectRun)
        assertEquals(4, stats.flawless)
        assertEquals(0, stats.noHints)
        assertEquals(5, stats.completedByDifficulty[Difficulty.HARD])
        assertEquals(1, stats.playedByDifficulty[Difficulty.EASY])
        val badges = AchievementEvaluator.evaluate(AchievementSnapshot(mini = stats))
        assertTrue(badges.single { it.definition.id == "mini_hard" }.unlocked)
        assertFalse(badges.single { it.definition.id == "mini_no_hints" }.unlocked)
        assertFalse(badges.any { it.definition.category != AchievementCategory.MINI && it.unlocked })
        assertEquals(9, badges.single { it.definition.id == "mini_solves_10" }.current)
    }

    @Test fun `all seventeen badges independent from Classic progress`() {
        val today = LocalDate.now()
        val stats = MiniStatistics(List(100) { i ->
            MiniResult(Difficulty.entries[i % 4], 60000L, 0, today.minusDays(99L - i), 400, 0, 0)
        })
        fun mini(s: AchievementSnapshot) = AchievementEvaluator.evaluate(s)
            .filter { it.definition.category == AchievementCategory.MINI }
        val unlocked = mini(AchievementSnapshot(mini = stats))
        assertEquals(17, unlocked.map { it.definition.id }.distinct().size)
        assertTrue(unlocked.all { it.unlocked })
        assertTrue(mini(AchievementSnapshot(distinctPuzzles = 1000, longestStreak = 500,
            bestTimeMillis = 1000, flawlessPuzzles = 200, noHintPuzzles = 200, perfectPuzzles = 200,
            difficultyCounts = Difficulty.entries.associateWith { 200 })).none { it.unlocked })
    }
}
