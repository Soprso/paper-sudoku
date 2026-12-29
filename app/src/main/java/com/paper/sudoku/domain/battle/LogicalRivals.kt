package com.paper.sudoku.domain.battle

import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import kotlin.random.Random

private data class Choice(
    val index: Int, val mask: Int, val forced: Int,
    val row: Int, val column: Int, val box: Int, val fresh: Boolean, val nearby: Boolean, val sameBox: Boolean
) {
    val single get() = mask.countOneBits() == 1
    val pressure get() = row + column + box
    val closest get() = minOf(row, column, box)

    // Lower costs win. Only compare cells with deductions, unless no single exists.
    fun cost(rival: Rival, step: Int): Int = when (rival) {
        Rival.Aiko -> box * 30 + mask.countOneBits()
        Rival.Rafi -> (if (step % 2 == 0) row else column) - (if (fresh) 12 else 0)
        Rival.Sienna -> (if (single) 0 else 30) + closest
        Rival.Omar -> box * 30 + pressure
        Rival.Jun -> (if (single) 0 else 24) + (if (fresh) 0 else 10) + closest
        Rival.Freya -> (if (!single) 0 else 14) + (if (sameBox && !fresh) 10 else 0) + closest
        Rival.Elias -> pressure - (if (fresh) 15 else if (nearby) 6 else 0)
        Rival.Tessa -> (if (single) 0 else 30) + (if (step < 7) pressure else closest)
        Rival.Amara -> closest * 32 + pressure
        Rival.Luca -> (if (single) 0 else 20) + (if (sameBox && !fresh) 10 else 0) + box
        else -> error("Original rival")
    }

    fun delay(rival: Rival, step: Int, rng: Random): Long {
        val factor = when (rival) {
            Rival.Aiko -> rng.nextInt(860, 1200) + if (sameBox) 0 else 170
            Rival.Rafi -> rng.nextInt(810, 1190) - if (fresh) 230 else 0
            Rival.Sienna -> rng.nextInt(730, 1190) + if (single) 0 else 280
            Rival.Omar -> rng.nextInt(925, 1075) + if (single) 0 else 210
            Rival.Jun -> if (fresh || nearby && single) rng.nextInt(595, 900) else rng.nextInt(990, 1370)
            Rival.Freya -> if (fresh || step % 4 in 1..2) rng.nextInt(645, 960) else rng.nextInt(1110, 1480)
            Rival.Elias -> rng.nextInt(920, 1110) - if (nearby) 95 else 0
            Rival.Tessa -> when {
                step < 6 -> rng.nextInt(570, 820)
                rng.nextInt(6) == 0 -> rng.nextInt(1350, 1770)
                else -> rng.nextInt(765, 1130)
            }
            Rival.Amara -> rng.nextInt(875, 1130) - if (single || closest == 1) 180 else 0
            Rival.Luca -> rng.nextInt(670, 1270) + if (nearby) 0 else 175
            else -> error("Original rival")
        }
        return rival.thinkMs * (factor + if (forced == 0) 850 else 0) / 1000
    }
}

/** Simulate only this player's visible puzzle. The seed reproduces the same clock after a restart. */
internal fun logicalTimeline(engine: BattleScoringEngine, rival: Rival, rng: Random) = buildList {
    var run = Run()
    var elapsed = 0L
    var last = -1
    var previous = IntArray(81)
    while (!run.done && run.correct < engine.total) {
        val grid = engine.grid(run)
        val empty = grid.indices.filter { grid[it] == '0' }
        val masks = IntArray(81)
        for (i in empty) {
            var mask = 0x3fe
            for (unit in Section.entries) for (k in 0..8) {
                mask = mask and (1 shl grid[unit.cell(i, k)].digitToInt()).inv()
            }
            masks[i] = mask
        }
        val choices = empty.map { i ->
            val counts = IntArray(3)
            var forced = if (masks[i].countOneBits() == 1) masks[i] else 0
            var nearby = false
            var sameBox = false
            for (unit in Section.entries) {
                var others = 0
                for (k in 0..8) {
                    val j = unit.cell(i, k)
                    if (j != i) others = others or masks[j]
                    if (masks[j] != 0) counts[unit.ordinal]++
                    if (j == last) {
                        nearby = true
                        if (unit == Section.BOX) sameBox = true
                    }
                }
                forced = forced or (masks[i] and others.inv())
            }
            Choice(i, masks[i], forced, counts[0], counts[1], counts[2],
                last >= 0 && previous[i] == 0 && forced != 0, nearby, sameBox)
        }
        val options = choices.filter { it.forced != 0 }.ifEmpty {
            val fewest = choices.minOf { it.mask.countOneBits() }
            choices.filter { it.mask.countOneBits() == fewest }
        }
        // Sometimes follow a hidden single even when simpler moves are available.
        // Bold openings expose Tessa to more plausible slips than Omar's box checks.
        val challenge = when (rival) {
            Rival.Tessa -> if (run.correct < 6) 24 else 54
            Rival.Luca -> 39
            Rival.Sienna -> 32
            Rival.Rafi -> 28
            Rival.Aiko -> 18
            else -> 0
        }
        val scan = if (challenge > 0 && rng.nextInt(100) < challenge)
            options.filterNot { it.single }.ifEmpty { options } else options
        val pick = scan.shuffled(rng).minBy { it.cost(rival, run.correct) }
        val cell = pick.index
        // If singles run out, use the same solver on the current grid and budget extra time.
        val digit = if (pick.forced != 0) pick.forced.countTrailingZeroBits()
            else requireNotNull(SudokuSolver.solve(SudokuBoard.fromGridString(grid)))[cell]
        elapsed += pick.delay(rival, run.correct, rng)
        if (elapsed >= DURATION) break
        // A misread hidden single must still be a locally legal pencil candidate.
        val alternatives = pick.mask and (1 shl digit).inv()
        if (alternatives != 0 && rng.nextInt(100) < rival.errorPercent) {
            val slip = (1..9).filter { alternatives and (1 shl it) != 0 }.random(rng)
            run = engine.batch(run, run.sequence, BattleScoringEngine.entry(cell, slip), elapsed)
            add(elapsed to run)
            elapsed += rival.thinkMs * rng.nextLong(570, 1080) / 1000
            if (elapsed >= DURATION) break
        }
        run = engine.batch(run, run.sequence, BattleScoringEngine.entry(cell, digit), elapsed)
        add(elapsed to run)
        last = cell
        previous = IntArray(81)
        for (choice in choices) previous[choice.index] = choice.forced
    }
}
