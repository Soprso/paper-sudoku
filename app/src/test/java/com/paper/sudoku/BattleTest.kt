package com.paper.sudoku

import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import org.junit.Assert.*
import org.junit.Test

class BattleTest {
    private val engine = BattleScoringEngine(BattleScoringEngine.generate(42))
    private val cells = engine.clues.indices.filter { engine.clues[it] == '0' }
    private val puzzle = SudokuBoard.fromGridString(engine.clues)
    private val solution = SudokuSolver.solve(puzzle)!!
    private fun move(i: Int) = BattleScoringEngine.entry(i, solution[i])
    private fun wrong(i: Int) = BattleScoringEngine.entry(i, solution[i] % 9 + 1)

    @Test fun negativeAndExactlyOnce() {
        assertTrue(SudokuSolver.hasUniqueSolution(puzzle))
        val cell = cells.first()
        val miss = engine.batch(Run(), 0, wrong(cell), 0)
        assertEquals(-20, miss.score)
        assertEquals(miss, engine.batch(miss, 0, wrong(cell), 10))
        assertThrows(IllegalArgumentException::class.java) { engine.batch(miss, 0, move(cell), 10) }
        val given = engine.clues.indexOfFirst { it != '0' }
        val run = engine.batch(miss, 1, move(given) + wrong(given) + move(cell) + move(cell) + wrong(cell), 20)
        assertEquals(-10 + run.bonus, run.score)
        assertEquals(1, run.correct)
        assertEquals(1, run.mistakes)
        assertEquals(solution[cell], engine.grid(run)[cell].digitToInt())
        assertEquals(run, engine.batch(run, run.sequence, move(cells[1]), DURATION))
        assertEquals(Run(), engine.batch(Run(), 0, move(cell), -1))
        assertThrows(IllegalArgumentException::class.java) { engine.batch(run, 6, "999", 21) }
    }
    @Test fun crossingUnitsAndReplay() {
        val grid = solution.toGridString().toCharArray()
        listOf(0, 1, 9, 40).forEach { grid[it] = '0' }
        val board = BattleScoringEngine(grid.concatToString())
        val col = board.batch(Run(), 0, move(1), 12)
        assertEquals(15, col.score)
        val row = board.batch(col, 1, move(9), 14)
        assertEquals(29, row.score)
        val cross = board.batch(row, 2, move(0) + move(0), 17)
        assertEquals(54, cross.score)
        assertEquals(cross, board.batch(cross, 2, move(0) + move(0), 18))
        val full = board.batch(cross, 4, move(40), 20)
        assertEquals(79, full.score)
        assertEquals(full, board.batch(Run(), 0, full.moves, 20))
        assertEquals(full.bonus, Computer(board, Skill.Advanced, 4).at(DURATION).bonus)
        assertEquals(Outcome.WIN, BattleScoringEngine.result(col, Run(correct = 1)))
    }
    @Test fun completionAndTies() {
        val first = engine.batch(Run(), 0, wrong(cells.first()).repeat(2) + cells.take(30).joinToString("") { move(it) }, 100)
        assertEquals(260 + first.bonus, first.score)
        val full = engine.batch(first, first.sequence, cells.drop(30).joinToString("") { move(it) }, 5000)
        assertTrue(full.done)
        assertEquals(full, engine.batch(full, full.sequence, wrong(cells.first()), 5010))
        with(BattleScoringEngine) {
            assertEquals(Outcome.WIN, result(full, full.copy(finish = 5001)))
            assertEquals(Outcome.DRAW, result(full, full))
            assertEquals(Outcome.DRAW, result(first, first))
            assertEquals(Outcome.WIN, result(first, Run(correct = 26, bonus = first.bonus)))
            assertEquals(Outcome.LOSS, result(first, Run(correct = 27, bonus = first.bonus)))
        }
    }
    @Test fun recordsStreakAndDeduplication() {
        var stats: Data = emptyMap()
        repeat(8) { stats = stats.settle("$it", "CPU", Run(mistakes=1), Run(), Outcome.LOSS, "TIME") }
        assertFalse("points" in stats); assertEquals(-20L, stats["high"])
        repeat(3) { stats = stats.settle("w$it", "CPU", Run(correct=5), Run(), Outcome.WIN, "TIME") }
        stats = stats.settle("tie", "CPU", Run(), Run(), Outcome.DRAW, "TIME")
        assertEquals(0L, stats.history().first()["credit"]); assertEquals(3L, stats["best"]); assertEquals(0L, stats["streak"])
        assertEquals(15L, stats["correct"]); assertEquals(8L, stats["mistakes"])
        assertEquals(12, stats.history().size)
        assertEquals(stats, stats.settle("tie", "CPU", Run(), Run(), Outcome.WIN, "TIME"))
    }
    @Test fun fundedWinnerGetsFinalScoreExactlyOnceAcrossModes() {
        for (mode in listOf("practice", "quick", "create")) {
            var stats: Data = emptyMap()
            var total = 9990
            for ((i, outcome) in listOf(Outcome.WIN, Outcome.LOSS, Outcome.DRAW, Outcome.LOSS, Outcome.WIN).withIndex()) {
                val run = Run(correct = 30, mistakes = 2, bonus = 105)
                stats = stats.settle("$i", "Rival", run, Run(), outcome, "TIME", mode = mode, held = contribution(total))
                total += stats.history().first().countOf("credit").toInt()
                assertEquals(listOf(10455, 10355, 10355, 10255, 10720)[i], total)
                assertEquals(stats, stats.settle("$i", "Rival", run, Run(), outcome, "TIME", mode = mode, held = contribution(total)))
            }
        }
        for (outcome in Outcome.entries) {
            assertEquals(200L, outcome.payout(contribution(100), Run()) + outcome.opposite().payout(contribution(100), Run()))
            assertEquals(0L, outcome.payout(contribution(99), Run(correct = 40)))
        }
        val board = Run(correct = 41, bonus = 135, mistakes = 1)
        assertEquals(725L, Outcome.WIN.payout(100, board))
        assertEquals(100L, Outcome.DRAW.payout(100, board))
        assertEquals(0L, Outcome.LOSS.payout(100, board))
        assertEquals(200L, Outcome.WIN.payout(100, Run(mistakes = 1)))
        assertEquals(50L, Outcome.WIN.payout(25, board))
    }
    @Test fun rosterRestoresOfflineAndEveryOpponentUsesTheSameScoreRules() {
        val profiles = Rival.entries.map { rival ->
            val scores = (1L..20L).map { seed ->
                val opponent = Computer(engine, rival.skill, seed, rival)
                val restored = Computer(engine, rival.skill, seed, rival)
                assertEquals(opponent.at(123456), restored.at(123456))
                val end = opponent.at(DURATION)
                val replay = end.moves.chunked(MAX_BATCH * 3).fold(Run()) { run, batch ->
                    engine.batch(run, run.sequence, batch, end.finish.takeIf { it >= 0 } ?: DURATION - 1)
                }
                assertEquals(end, replay)
                assertTrue(end.finish < DURATION)
                end.score
            }
            println("$rival: ${scores.average()} mean score (20 schedules)")
            Computer(engine, rival.skill, 21, rival).at(80000)
        }
        assertEquals(20, profiles.distinct().size)
    }

    @Test fun logicalRivalsPlayLegalCandidatesWithVariedPacingAndRecoverableSlips() {
        val puzzles = (1L..18L).map { BattleScoringEngine(BattleScoringEngine.generate(it)) }
        val byTier = mutableMapOf<Skill, MutableList<Int>>()
        for (rival in Rival.entries.filter { it.expansion }) {
            var errors = 0
            val openings = mutableSetOf<Long>()
            for ((index, puzzle) in puzzles.withIndex()) {
                val cpu = Computer(puzzle, rival.skill, index.toLong(), rival)
                val end = cpu.at(DURATION)
                byTier.getOrPut(rival.skill) { mutableListOf() }.add(cpu.at(90000).correct)
                errors += end.mistakes
                var lo = 0L
                var hi = DURATION
                while (hi - lo > 1) {
                    val mid = (lo + hi) / 2
                    if (cpu.at(mid).sequence == 0) lo = mid else hi = mid
                }
                openings.add(hi)
                var replay = Run()
                for (entry in end.moves.chunked(3)) {
                    val cell = entry.take(2).toInt()
                    val grid = puzzle.grid(replay)
                    assertEquals('0', grid[cell])
                    for (unit in Section.entries)
                        assertTrue((0..8).none { grid[unit.cell(cell, it)] == entry.last() })
                    replay = puzzle.batch(replay, replay.sequence, entry, 0)
                }
                assertEquals(end.score, replay.score)
                if (rival.skill == Skill.Advanced) assertTrue(end.done)
            }
            assertTrue("$rival should vary opening time", openings.size > 8)
            if (rival.skill == Skill.Beginner) assertTrue("$rival never made a mistake", errors > 0)
        }
        assertTrue(Skill.entries.map { byTier.getValue(it).average() }.zipWithNext().all { it.first < it.second })
    }

    @Test fun deterministicOfflinePacing() {
        val averages = Skill.entries.map { skill ->
            val scores = (1L..40L).map { seed ->
                val cpu = Computer(engine, skill, seed)
                assertEquals(Run(), cpu.at(1000))
                assertEquals(cpu.at(DURATION), cpu.at(Long.MAX_VALUE))
                assertEquals(cpu.at(90_000), Computer(engine, skill, seed).at(90_000))
                cpu.at(DURATION).score
            }
            println("${skill.name} mean score ${scores.average()} over ${scores.size} schedules, ${engine.total} blanks")
            scores.average()
        }
        assertTrue(averages.zipWithNext().all { it.first < it.second })
    }
}
