package com.paper.sudoku.domain.battle

import com.paper.sudoku.domain.engine.SudokuGenerator
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard
import kotlin.random.Random

const val DURATION = 300_000L
const val COUNTDOWN = 3_000L
const val REVEAL = 4_800L
const val INTRO = REVEAL + COUNTDOWN
const val CONTRIBUTION = 100L
const val PRIZE_POOL = CONTRIBUTION * 2
const val CANCELLATION_FEE = 5L
const val PORTRAIT_REVEAL = 820L
const val COMPUTER_BALANCE = 1_000

fun contribution(balance: Int) = if (balance >= CONTRIBUTION) CONTRIBUTION else 0L

/** The exclusive seat holds points, not a second balance. Post only payout minus hold. */
fun Outcome.performance(held: Long, run: Run): Long =
    if (this == Outcome.WIN && held == CONTRIBUTION) run.score.coerceAtLeast(0).toLong() else 0L

fun Outcome.payout(held: Long, run: Run): Long {
    // Matches reserved by the previous build finish under their original terms.
    require(held == 0L || held == 25L || held == CONTRIBUTION)
    return when (this) {
        Outcome.WIN -> held * 2 + performance(held, run)
        Outcome.DRAW -> held
        Outcome.LOSS -> 0L
    }
}
const val SEARCH = 5_500L
const val ROOM = 180_000L
const val MAX_BATCH = 32
const val MAX_MOVES = 1200

enum class Outcome { WIN, LOSS, DRAW;
    fun opposite() = when (this) { WIN -> LOSS; LOSS -> WIN; DRAW -> DRAW }
}

enum class Section(val label: String, val points: Int) {
    ROW("Row", 4), COLUMN("Column", 5), BOX("Box", 6);

    fun cell(origin: Int, k: Int) = when (this) {
        ROW -> origin / 9 * 9 + k
        COLUMN -> origin % 9 + 9 * k
        BOX -> origin / 27 * 27 + origin % 9 / 3 * 3 + k / 3 * 9 + k % 3
    }

    inline fun complete(origin: Int, filled: (Int) -> Boolean) =
        (0..8).all { filled(cell(origin, it)) }
}

data class Run(val moves: String = "", val correct: Int = 0, val mistakes: Int = 0, val finish: Long = -1,
               val bonus: Int = 0) {
    val score get() = correct * 10 - mistakes * 20 + bonus
    val done get() = finish >= 0
    val sequence get() = moves.length / 3
}

/** Each offset is a move ID scoped to one participant and game. Only the authority supplies elapsed time. */
class BattleScoringEngine(val clues: String) {
    private val solution = requireNotNull(SudokuSolver.solve(SudokuBoard.fromGridString(clues))).toGridString()
    val total = clues.count { it == '0' }
    private fun board(log: String): CharArray {
        val grid = clues.toCharArray()
        for (i in log.indices step 3) {
            val index = log.substring(i, i + 2).toInt()
            if (solution[index] == log[i + 2]) grid[index] = solution[index]
        }
        return grid
    }
    fun grid(run: Run) = board(run.moves).concatToString()
    fun batch(run: Run, offset: Int, entries: String, elapsed: Long): Run {
        require(offset in 0..run.sequence && entries.length in 3..MAX_BATCH * 3 && entries.length % 3 == 0)
        require(entries.all { it in '0'..'9' })
        if (offset < run.sequence) {
            require(run.moves.startsWith(entries, offset * 3))
            return run
        }
        require(run.moves.length + entries.length <= MAX_MOVES * 3)
        if (elapsed !in 0 until DURATION || run.done) return run
        var correct = run.correct
        var mistakes = run.mistakes
        var bonus = run.bonus
        val grid = board(run.moves)
        val accepted = StringBuilder(run.moves)
        for (i in entries.indices step 3) {
            val index = entries.substring(i, i + 2).toInt()
            val digit = entries[i + 2]
            require(index in 0..80 && digit != '0')
            if (correct == total) break
            accepted.append(entries, i, i + 3)
            if (grid[index] != '0') continue
            if (digit != solution[index]) { mistakes++; continue }
            // Only an empty -> locked transition can close a unit. No claims or resettable flags.
            grid[index] = digit
            correct++
            for (section in Section.entries) {
                if (section.complete(index) { grid[it] != '0' }) bonus += section.points
            }
        }
        return Run(accepted.toString(), correct, mistakes, if (correct == total) elapsed else -1, bonus)
    }
    companion object {
        fun generate(seed: Long) = SudokuGenerator().generate(Difficulty.EASY, seed).initial.toGridString()
        fun entry(index: Int, digit: Int) = index.toString().padStart(2, '0') + digit
        fun result(me: Run, other: Run): Outcome {
            val comparison = me.score.compareTo(other.score).takeIf { it != 0 }
                ?: me.correct.compareTo(other.correct).takeIf { it != 0 }
                ?: if (me.done && other.done) other.finish.compareTo(me.finish) else 0
            return when { comparison > 0 -> Outcome.WIN; comparison < 0 -> Outcome.LOSS; else -> Outcome.DRAW }
        }
    }
}

enum class Skill(val seconds: Int, val errorPercent: Int) { Beginner(10, 13), Intermediate(6, 7), Advanced(3, 3) }

/** The original ten retain their exact save keys and seeded timelines. */
enum class Rival(val skill: Skill, val thinkMs: Long, val errorPercent: Int, expansionId: String? = null) {
    Milo(Skill.Beginner, 10600, 15), Nora(Skill.Beginner, 11800, 6), Kai(Skill.Beginner, 9100, 11),
    Ivy(Skill.Intermediate, 6650, 4), Leo(Skill.Intermediate, 5750, 10),
    Zara(Skill.Intermediate, 5100, 9), Theo(Skill.Intermediate, 6300, 5),
    Maya(Skill.Advanced, 3750, 1), Ren(Skill.Advanced, 3000, 3), Nova(Skill.Advanced, 2550, 6),
    Aiko(Skill.Beginner, 11100, 7, "aiko"), Rafi(Skill.Intermediate, 5900, 6, "rafi"),
    Sienna(Skill.Beginner, 9650, 12, "sienna"), Omar(Skill.Intermediate, 6450, 3, "omar"),
    Jun(Skill.Advanced, 2850, 2, "jun"), Freya(Skill.Intermediate, 5650, 4, "freya"),
    Elias(Skill.Advanced, 3450, 1, "elias"), Tessa(Skill.Intermediate, 5350, 9, "tessa"),
    Amara(Skill.Advanced, 3150, 1, "amara"), Luca(Skill.Beginner, 8800, 14, "luca");

    val id = expansionId ?: name
    val expansion = expansionId != null

    internal fun pace(step: Int, total: Int, rng: Random): Long {
        val factor = when (this) {
            Milo -> if (step % 6 == 5) 1450 else rng.nextInt(690, 1200)
            Nora -> rng.nextInt(870, 1150)
            Kai -> rng.nextInt(950, 1050)
            Ivy -> rng.nextInt(775, 1200)
            Leo -> if (step >= total * 2 / 3) rng.nextInt(580, 930) else rng.nextInt(850, 1300)
            Zara -> if (step % 4 == 0) 1600 else rng.nextInt(480, 1070)
            Theo -> if (step % 5 == 0) 1320 else rng.nextInt(775, 1050)
            Maya -> rng.nextInt(890, 1150)
            Ren -> rng.nextInt(715, 1190)
            Nova -> if (step < 8) rng.nextInt(480, 760) else rng.nextInt(665, 1380)
            else -> error("Expanded rivals use candidate-based pacing")
        }
        return thinkMs * factor / 1000
    }

    internal fun order(shuffled: List<Int>): List<Int> {
        val pending = shuffled.toMutableList()
        val path = ArrayList<Int>(pending.size)
        val rows = IntArray(9)
        val columns = IntArray(9)
        val boxes = IntArray(9)
        fun box(i: Int) = i / 27 * 3 + i % 9 / 3
        for (i in pending) { rows[i / 9]++; columns[i % 9]++; boxes[box(i)]++ }
        while (pending.isNotEmpty()) {
            // Stable tie breaks use the seeded shuffle, not the human's progress.
            val cell = pending.minBy { i ->
                val row = rows[i / 9]
                val col = columns[i % 9]
                val block = boxes[box(i)]
                when (this) {
                    Nora -> row
                    Kai -> i / 9
                    Ivy -> row + col + block
                    Zara -> if (path.size % 2 == 0) row else col
                    Theo -> block
                    Maya -> minOf(row, col, block) * 30 + row + col + block
                    Ren -> minOf(row, col)
                    Nova -> if (path.size < 8) 0 else minOf(row, col, block)
                    else -> 0
                }
            }
            path.add(cell)
            pending.remove(cell)
            rows[cell / 9]--; columns[cell % 9]--; boxes[box(cell)]--
        }
        return path
    }
}

/** Independent deterministic timeline. Recreating it after suspension needs no human board or timer ticks. */
class Computer(engine: BattleScoringEngine, skill: Skill, seed: Long, rival: Rival? = null) {
    private val steps = buildList {
        val rng = Random(seed)
        if (rival != null && rival.expansion) {
            addAll(logicalTimeline(engine, rival, rng))
            return@buildList
        }
        val solution = SudokuSolver.solve(SudokuBoard.fromGridString(engine.clues))!!
        var elapsed = 0L
        var run = Run()
        val shuffled = engine.clues.indices.filter { engine.clues[it] == '0' }.shuffled(rng)
        for ((step, cell) in (rival?.order(shuffled) ?: shuffled).withIndex()) {
            val digit = solution[cell]
            val slip = rng.nextInt(100) < (rival?.errorPercent ?: skill.errorPercent)
            for (attempt in 0..(if (slip) 1 else 0)) {
                elapsed += rival?.pace(step, engine.total, rng) ?: (skill.seconds * rng.nextLong(550, 1451))
                if (elapsed >= DURATION) return@buildList
                val value = if (slip && attempt == 0) (digit + rng.nextInt(8)) % 9 + 1 else digit
                run = engine.batch(run, run.sequence, BattleScoringEngine.entry(cell, value), elapsed)
                add(elapsed to run)
            }
        }
    }
    fun at(elapsed: Long): Run = steps.lastOrNull { it.first <= elapsed }?.second ?: Run()
}

typealias Data = Map<String, Any>
fun Data.countOf(key: String, default: Long = 0) = (get(key) as? Number)?.toLong() ?: default
@Suppress("UNCHECKED_CAST")
fun Data.history() = get("recent") as? List<Data> ?: emptyList()

/** Called within the same transaction that retires the active match. */
fun Data.settle(id: String, name: String, mine: Run, rival: Run, result: Outcome, reason: String,
                at: Long = 0, mode: String = "practice", avatar: String = "robot", held: Long = 0,
                avatarShared: Boolean = false): Data {
    if (history().any { it["id"] == id }) return this
    val payout = result.payout(held, mine)
    val streak = if (result == Outcome.WIN) countOf("streak") + 1 else 0L
    val row = mapOf("id" to id, "name" to name, "outcome" to result.name, "score" to mine.score.toLong(),
        "other" to rival.score.toLong(), "reason" to reason, "at" to at, "mode" to mode, "avatar" to avatar,
        "held" to held, "payout" to payout, "credit" to payout - held,
        "performance" to result.performance(held, mine),
        "finish" to mine.finish, "otherFinish" to rival.finish,
        "bonus" to mine.bonus.toLong(), "otherBonus" to rival.bonus.toLong(),
        "correct" to mine.correct.toLong(), "mistakes" to mine.mistakes.toLong(),
        "otherCorrect" to rival.correct.toLong(), "otherMistakes" to rival.mistakes.toLong()) +
        if (avatarShared) mapOf("avatarShared" to true) else emptyMap()
    return (this - setOf("points", "day", "credited")) + mapOf("played" to countOf("played") + 1,
        result.name to countOf(result.name) + 1, "streak" to streak, "best" to maxOf(countOf("best"), streak),
        "high" to maxOf(countOf("high", Long.MIN_VALUE), mine.score.toLong()),
        "correct" to countOf("correct") + mine.correct, "mistakes" to countOf("mistakes") + mine.mistakes,
        "recent" to (listOf(row) + history().map { it - "delta" }).take(30))
}
