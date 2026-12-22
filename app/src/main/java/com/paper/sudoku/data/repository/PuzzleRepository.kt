package com.paper.sudoku.data.repository

import com.paper.sudoku.data.dao.DailyPuzzleDao
import com.paper.sudoku.data.dao.PuzzleDao
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.entity.PuzzleEntity
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.engine.PuzzleGenerationException
import com.paper.sudoku.domain.engine.PuzzleSeeds
import com.paper.sudoku.domain.engine.PuzzleSource
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.engine.SudokuValidator
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GeneratedPuzzle
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.domain.model.SudokuPuzzle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Owns puzzle generation and the persistent puzzle records.
 *
 * Mutexes make daily/level creation safe when two screens ask for the same
 * puzzle at once (for example after a configuration change).
 */
class PuzzleRepository(
    private val puzzleDao: PuzzleDao,
    private val dailyPuzzleDao: DailyPuzzleDao,
    private val source: PuzzleSource,
    private val clock: () -> Long = System::currentTimeMillis,
    private val partitionState: PartitionState = PartitionState.readyGuest()
) {
    private val dailyMutex = Mutex()
    internal suspend fun drainDaily() = dailyMutex.withLock { Unit }
    private val levelMutex = Mutex()

    private suspend fun activeOwner(): String {
        partitionState.awaitReady()
        return partitionState.current
    }

    suspend fun getOrCreateDailyPuzzle(date: LocalDate): SudokuPuzzle {
        val key = date.toString()
        val owner = activeOwner()
        dailyPuzzleDao.getByDateForOwner(key, owner)?.let { return it.toPuzzle() }

        return dailyMutex.withLock {
            check(!partitionState.retired(owner))
            dailyPuzzleDao.getByDateForOwner(key, owner)?.let { return@withLock it.toPuzzle() }

            val difficulty = Difficulty.forDailyDate(date.toEpochDay())
            val seed = dailySeed(date, difficulty)
            generateValidated(difficulty, seed) { generated ->
                val entity = DailyPuzzleEntity(
                    date = key,
                    ownerUid = owner,
                    puzzle = generated.initial.toGridString(),
                    solution = generated.solution.toGridString(),
                    difficulty = difficulty.name,
                    seed = seed,
                    generatedAt = clock()
                )
                dailyPuzzleDao.storeDistinct(entity)?.toPuzzle()
            }
        }
    }

    /** Returns a stored daily puzzle without generating one. */
    suspend fun findDailyPuzzle(date: LocalDate): SudokuPuzzle? =
        dailyPuzzleDao.getByDateForOwner(date.toString(), activeOwner())?.toPuzzle()

    suspend fun getOrCreateLevelPuzzle(difficulty: Difficulty, level: Int): SudokuPuzzle {
        require(level >= 1) { "Levels start at 1." }
        puzzleDao.getLevelPuzzle(difficulty.name, level)?.let { return it.toPuzzle() }

        return levelMutex.withLock {
            puzzleDao.getLevelPuzzle(difficulty.name, level)?.let { return@withLock it.toPuzzle() }

            val seed = levelSeed(difficulty, level)
            generateValidated(difficulty, seed) { generated ->
                requireStorableLevelPuzzle(difficulty, level, seed, generated)
                val entity = PuzzleEntity(
                    puzzle = generated.initial.toGridString(),
                    solution = generated.solution.toGridString(),
                    difficulty = difficulty.name,
                    level = level,
                    seed = seed,
                    classifiedDifficulty = generated.classifiedDifficulty?.name,
                    createdAt = clock()
                )
                puzzleDao.storeDistinct(entity)?.toPuzzle()
            }
        }
    }

    suspend fun getStoredLevelPuzzle(difficulty: Difficulty, level: Int): SudokuPuzzle? =
        puzzleDao.getLevelPuzzle(difficulty.name, level)?.toPuzzle()

    suspend fun getPuzzleById(id: Long): SudokuPuzzle? = puzzleDao.getById(id)?.toPuzzle()

    /**
     * Retries with deterministic derived seeds. Callers keep storing the
     * original request seed, so a row always identifies the difficulty, level
     * and canonical seed that were asked for.
     */
    private suspend fun generateValidated(
        difficulty: Difficulty,
        seed: Long,
        storeDistinct: suspend (GeneratedPuzzle) -> SudokuPuzzle?
    ): SudokuPuzzle = withContext(Dispatchers.Default) {
        repeat(MAX_SEED_ATTEMPTS) { attempt ->
            val generated = try {
                source.generate(difficulty, PuzzleSeeds.candidate(difficulty, seed, attempt))
            } catch (_: PuzzleGenerationException) {
                null
            }
            if (generated != null &&
                generated.difficulty == difficulty &&
                generated.classifiedDifficulty.satisfies(difficulty)
            ) {
                val structurallySound = generated.solution.isComplete &&
                    SudokuValidator.isCompleteAndValid(generated.solution) &&
                    generated.initial.cluesMatch(generated.solution) &&
                    SudokuValidator.isStructurallyValid(generated.initial)
                if (structurallySound && SudokuSolver.hasUniqueSolution(generated.initial)) {
                    storeDistinct(generated)?.let { return@withContext it }
                }
            }
        }
        throw PuzzleGenerationException(
            "Could not generate a distinct, valid $difficulty puzzle after " +
                "$MAX_SEED_ATTEMPTS seeds. Nothing was stored."
        )
    }

    /**
     * Defense-in-depth: generation must never hand us a puzzle whose measured
     * difficulty is different from the request. A null classification is only
     * accepted for Diabolical, where it means "harder than the classifier".
     */
    private fun requireStorableLevelPuzzle(
        requestedDifficulty: Difficulty,
        requestedLevel: Int,
        requestedSeed: Long,
        generated: GeneratedPuzzle
    ) {
        require(requestedLevel >= 1) { "Levels start at 1." }
        if (generated.difficulty != requestedDifficulty) {
            throw PuzzleGenerationException(
                "Generated ${generated.difficulty} puzzle cannot be stored as " +
                    "$requestedDifficulty level $requestedLevel (seed=$requestedSeed)."
            )
        }
        if (!generated.classifiedDifficulty.satisfies(requestedDifficulty)) {
            throw PuzzleGenerationException(
                "Generated puzzle classifies as ${generated.classifiedDifficulty ?: "unknown"}, " +
                    "not the requested $requestedDifficulty (seed=$requestedSeed). " +
                    "Nothing was stored."
            )
        }
    }

    private fun Difficulty?.satisfies(requested: Difficulty): Boolean =
        this == requested || (requested == Difficulty.DIABOLICAL && this == null)

    private fun DailyPuzzleEntity.toPuzzle(): SudokuPuzzle = SudokuPuzzle(
        sourceId = 0,
        initial = SudokuBoard.fromGridString(puzzle),
        solution = SudokuBoard.fromGridString(solution),
        difficulty = Difficulty.fromStorage(difficulty),
        level = null,
        dailyDate = LocalDate.parse(date)
    )

    private fun PuzzleEntity.toPuzzle(): SudokuPuzzle = SudokuPuzzle(
        sourceId = id,
        initial = SudokuBoard.fromGridString(puzzle),
        solution = SudokuBoard.fromGridString(solution),
        difficulty = Difficulty.fromStorage(difficulty),
        level = level
    )

    companion object {
        private const val MAX_SEED_ATTEMPTS = 4
        fun levelSeed(difficulty: Difficulty, level: Int): Long =
            PuzzleSeeds.level(difficulty, level)

        fun dailySeed(date: LocalDate, difficulty: Difficulty): Long =
            PuzzleSeeds.daily(difficulty, date.toEpochDay())
    }
}
