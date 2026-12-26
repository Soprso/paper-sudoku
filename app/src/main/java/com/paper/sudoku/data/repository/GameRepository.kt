package com.paper.sudoku.data.repository

import androidx.room.withTransaction
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.engine.SudokuValidator
import com.paper.sudoku.domain.game.ScoringConfig
import com.paper.sudoku.domain.model.CompletionResult
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameSnapshot
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.domain.model.SudokuPuzzle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class StoredGame(
    val entity: GameSessionEntity,
    val puzzle: SudokuPuzzle,
    val snapshot: GameSnapshot,
    val elapsedMillis: Long,
    /** True when this session row was just created; false when an existing session was restored. */
    val isNew: Boolean = false,
    /**
     * True when an existing session for this puzzle could not be restored and
     * its row was instead preserved under a reserved quarantine key/status.
     * The presentation layer surfaces a one-time notice for this event.
     */
    val quarantinedPrevious: Boolean = false
)

/**
 * Persists games and completes them transactionally.
 *
 * Every read is defensive: a session whose saved progress cannot be restored
 * is preserved under a reserved quarantine key/status (never silently wiped)
 * and a fresh, valid session is started in its place instead of crashing the
 * game screen.
 */
class GameRepository(
    private val database: AppDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val partitionState: PartitionState = PartitionState.readyGuest()
) {
    private val sessionDao = database.gameSessionDao()
    private val completedDao = database.completedGameDao()
    private val dailyDao = database.dailyPuzzleDao()

    /**
     * The partition that should receive this operation. It is captured once per
     * call so a sign-out mid-write cannot redirect an already-started action.
     */
    private suspend fun owner(): String {
        partitionState.awaitReady()
        return partitionState.current
    }

    suspend fun getSessionByKey(key: String): GameSessionEntity? =
        sessionDao.getByKeyForOwner(key, owner())

    /**
     * The permanent completion record for a puzzle identity, if any.
     *
     * Completion history is authoritative for "solved" state: a restored
     * device may have the completion row before (or without) a session row.
     */
    suspend fun getCompletion(sessionKey: String): CompletedGameEntity? =
        completedDao.getBySessionKeyForOwner(sessionKey, owner())

    suspend fun getLatestActiveNonDaily(): GameSessionEntity? =
        sessionDao.getLatestActiveNonDailyForOwner(owner())

    suspend fun getActiveSessionByDifficulty(difficulty: Difficulty): GameSessionEntity? =
        sessionDao.getActiveSessionByDifficultyForOwner(difficulty.name, owner())

    /**
     * The givens of every curated Shop challenge that has at least one
     * permanent completion record.
     *
     * This is derived from `completed_games`, not from the mutable session
     * rows, so a solved puzzle stays solved after its active attempt is cleared
     * for replay or the app is restarted.
     */
    suspend fun completedShopGrids(): Set<String> =
        completedDao.completedShopSessionKeysForOwner(owner())
            .mapNotNullTo(LinkedHashSet()) { key ->
                key.removePrefix(SHOP_SESSION_PREFIX).takeIf { it.length == 81 }
            }

    /** Existing unfinished Vault attempts are grandfathered for resume. */
    suspend fun unfinishedShopGrids(): Set<String> =
        sessionDao.getAllForOwner(owner())
            .asSequence()
            .filter { it.mode == GameMode.SHOP.name && it.status == GameStatus.IN_PROGRESS.name }
            .mapNotNull { it.sessionKey.removePrefix(SHOP_SESSION_PREFIX).takeIf { grid -> grid.length == 81 } }
            .toSet()

    /**
     * Repairs completions recorded before scoring was wired into the gameplay
     * flow. A legitimate solved game can never have a zero score, so zero is a
     * safe marker for a legacy row. Only rows with both stored grids can be
     * reconstructed; anything else is left untouched.
     */
    suspend fun backfillLegacyScores(): Int = database.withTransaction {
        var repaired = 0
        for (owner in completedDao.distinctOwners()) {
            for (game in completedDao.getAllForOwner(owner)) {
                if (game.score != 0 && game.finalScore != 0) continue
                val initialGrid = game.originalGrid ?: continue
                val completedGrid = game.completedGrid ?: continue
                if (initialGrid.length != 81 || completedGrid.length != 81) continue
                val baseScore = ScoringConfig.scoreFullyCompletedGame(initialGrid, game.hintsUsed)
                if (baseScore <= 0) continue
                val difficulty = Difficulty.fromStorage(game.difficulty)
                val multiplier = ScoringConfig.multiplierFor(difficulty)
                val adjustedScore = ScoringConfig.finalBoardScore(baseScore, difficulty)
                val manualEntryPoints =
                    (initialGrid.count { it == '0' } - game.hintsUsed.coerceAtLeast(0))
                        .coerceAtLeast(0) * ScoringConfig.CORRECT_ENTRY
                val rowPoints = 9 * ScoringConfig.ROW_COMPLETION
                val columnPoints = 9 * ScoringConfig.COLUMN_COMPLETION
                val boxPoints = 9 * ScoringConfig.SUBGRID_COMPLETION
                val puzzlePoints = ScoringConfig.PUZZLE_COMPLETION

                completedDao.update(
                    game.copy(
                        score = adjustedScore,
                        manualEntryPoints = manualEntryPoints,
                        rowBonusPoints = rowPoints,
                        columnBonusPoints = columnPoints,
                        boxBonusPoints = boxPoints,
                        puzzleCompletionBonus = puzzlePoints,
                        difficultyMultiplier = multiplier,
                        finalScore = adjustedScore
                    )
                )
                sessionDao.getByKeyForOwner(game.sessionKey, owner)?.let { session ->
                    if (session.score == 0) {
                        sessionDao.update(
                            session.copy(
                                score = adjustedScore,
                                manualEntryPoints = manualEntryPoints,
                                rowBonusPoints = rowPoints,
                                columnBonusPoints = columnPoints,
                                boxBonusPoints = boxPoints,
                                puzzleCompletionBonus = puzzlePoints
                            )
                        )
                    }
                }
                repaired++
            }
        }
        repaired
    }

    suspend fun ensureSession(
        puzzle: SudokuPuzzle,
        mode: GameMode,
        replay: Boolean = false
    ): StoredGame {
        val owner = owner()
        val key = when (mode) {
            GameMode.DAILY -> {
                val date = requireNotNull(puzzle.dailyDate) { "Daily puzzle is missing its date." }
                dailySessionKey(date)
            }

            GameMode.LEVEL -> levelSessionKey(puzzle.difficulty, requireNotNull(puzzle.level))
            GameMode.REPLAY -> replayKey(puzzle)
            GameMode.SHOP -> shopSessionKey(puzzle)
        }

        val existing = sessionDao.getByKeyForOwner(key, owner)
        var isNew = false
        var quarantined = false
        if (existing != null) {
            val restored = restore(existing)
            // Cloud restore can supply an older generator's session without its puzzle
            // table row. Resume its own verified grid, never transplant moves onto v2.
            if (restored != null && restored.puzzle.initial != puzzle.initial &&
                (mode == GameMode.LEVEL || mode == GameMode.DAILY) &&
                existing.mode == mode.name && existing.difficulty == puzzle.difficulty.name &&
                existing.level == puzzle.level && restored.puzzle.dailyDate == puzzle.dailyDate &&
                (existing.status == GameStatus.IN_PROGRESS.name ||
                    existing.status == GameStatus.COMPLETED.name) &&
                withContext(Dispatchers.Default) { SudokuSolver.hasUniqueSolution(restored.puzzle.initial) }
            ) {
                return restored
            }
            if (restored != null && samePuzzle(restored.puzzle, puzzle)) {
                // A Shop replay always clears the existing attempt and starts
                // again from the original givens. The permanent completion row
                // lives in `completed_games` and is deliberately untouched.
                if (mode == GameMode.SHOP && replay) {
                    return reset(existing, puzzle).copy(isNew = false)
                }
                val shouldStartFresh = mode == GameMode.REPLAY && restored.snapshot.status == GameStatus.COMPLETED
                if (shouldStartFresh) {
                    // Fall through below to create a brand-new session row.
                } else if (existing.status == GameStatus.FAILED.name) {
                    return reset(existing, puzzle).copy(isNew = false)
                } else {
                    return restored.copy(isNew = false)
                }
            } else {
                // The stored progress is unreadable (or no longer belongs to this
                // puzzle). Preserve the row as-is under a reserved quarantine
                // key/status instead of silently wiping it, then fall through and
                // hand the original key to a fresh, valid session.
                quarantined = true
                quarantineRow(existing)
            }
        }

        if (mode == GameMode.REPLAY && puzzle.sourceId > 0) {
            val activeReplay = sessionDao.getActiveReplayForOwner(puzzle.sourceId, owner)
            if (activeReplay != null) {
                val restored = restore(activeReplay)
                if (restored != null && samePuzzle(restored.puzzle, puzzle)) {
                    // Resume the active replay attempt rather than duplicating it.
                    return restored.copy(isNew = false, quarantinedPrevious = quarantined)
                }
                // The active attempt is unreadable: keep it quarantined so Home's
                // active queries can't surface it, and start a clean attempt below.
                quarantined = true
                quarantineRow(activeReplay)
            }
        }

        val entity = newSessionEntity(owner, key, puzzle, mode)
        val inserted = database.withTransaction {
            check(!partitionState.retired(owner))
            sessionDao.insertIfAbsent(entity)
        }
        val storedEntity = if (inserted == -1L) {
            sessionDao.getByKeyForOwner(key, owner)
                ?: error("Session row disappeared after insert.")
        } else {
            isNew = true
            entity.copy(id = inserted)
        }
        val restored = restore(storedEntity)
        return restored?.copy(isNew = true, quarantinedPrevious = quarantined)
            ?: reset(storedEntity, puzzle).copy(isNew = true, quarantinedPrevious = quarantined)
    }

    internal fun forGuestAttempt() = GameRepository(database, clock, PartitionState.readyGuest())

    suspend fun saveProgress(
        stored: StoredGame,
        snapshot: GameSnapshot,
        elapsedMillis: Long,
        requireWrite: Boolean = false,
        pencil: PencilOperation? = null
    ): GameSessionEntity {
        val partition = owner()
        // A sign-out/account switch invalidates an already-open game. Never
        // write that attempt into the newly active account's partition.
        if (stored.entity.ownerUid != partition) {
            check(!requireWrite && pencil == null)
            return stored.entity
        }
        if (pencil != null) {
            check(pencil.phase == "CONFIRMED" && pencil.matchesResult(snapshot))
            val plan = PencilOperation.plan(pencil.uid, PencilOperation.classicIdentity(stored.entity),
                com.paper.sudoku.domain.model.BoardGeometry.CLASSIC, checkNotNull(restore(stored.entity)).snapshot)
            check(plan?.copy(id = pencil.id, phase = pencil.phase) == pencil)
        }
        val previous = noteGeneration(stored.entity.notes)
        val notes = encodeNotes(snapshot.notes)
        // A timer save must not outrank a later Undo on a slower device.
        val changed = previous > 0 && notes != stored.entity.notes.substringBeforeLast(";v")
        val generation = previous + if (pencil != null || changed) 1 else 0
        val now = maxOf(clock(), stored.entity.updatedAt + 1)
        val entity = stored.entity.copy(
            playerGrid = snapshot.grid.joinToString(""),
            notes = notes + if (generation == 0L) "" else ";v$generation",
            hintedCells = snapshot.hintedIndices.sorted().joinToString(","),
            lockedCells = snapshot.lockedIndices.sorted().joinToString(","),
            mistakes = snapshot.mistakes,
            hintsUsed = snapshot.hintsUsed,
            fastPencilUses = snapshot.fastPencilUses,
            fastPencilBonus = snapshot.fastPencilBonus,
            elapsedMillis = elapsedMillis.coerceAtLeast(0),
            status = snapshot.status.name,
            updatedAt = now,
            completedAt = if (snapshot.status == GameStatus.COMPLETED) {
                stored.entity.completedAt ?: now
            } else {
                null
            },
            score = snapshot.score,
            manualEntryPoints = snapshot.scoreBreakdown.manualEntryPoints,
            rowBonusPoints = snapshot.scoreBreakdown.rowBonusPoints,
            columnBonusPoints = snapshot.scoreBreakdown.columnBonusPoints,
            boxBonusPoints = snapshot.scoreBreakdown.boxBonusPoints,
            puzzleCompletionBonus = snapshot.scoreBreakdown.puzzleCompletionBonus
        )
        database.withTransaction {
            val latest = sessionDao.getByKeyForOwner(entity.sessionKey, partition)
            if (requireWrite || pencil != null || generation > 0 || noteGeneration(latest?.notes.orEmpty()) > 0) {
                check(latest == stored.entity) { "Session changed during save" }
            }
            val updated = sessionDao.update(entity)
            check((!requireWrite && pencil == null) || updated == 1)
            if (pencil != null) {
                check(database.pencilDao().pending(pencil.uid) == pencil)
                check(database.pencilDao().transition(pencil.uid, pencil.id, "CONFIRMED", "APPLIED") == 1)
            }
        }
        return entity
    }

    suspend fun completeSession(
        stored: StoredGame,
        snapshot: GameSnapshot,
        elapsedMillis: Long,
        finalScore: Int = snapshot.score,
        futureSight: Boolean = false
    ): CompletionResult {
        val partition = owner()
        check(stored.entity.ownerUid == partition) {
            "This attempt belongs to a different local account partition."
        }
        val completedAt = clock()
        val baseScore = finalScore
        val multiplier = ScoringConfig.multiplierFor(stored.puzzle.difficulty)
        val adjustedScore = ScoringConfig.finalBoardScore(baseScore, stored.puzzle.difficulty)
        return database.withTransaction {
            check(!partitionState.retired(partition))
            val fresh = sessionDao.getByKeyForOwner(stored.entity.sessionKey, partition)
                ?: stored.entity
            val previousBest = completedDao.getAllForOwner(partition)
                .filter {
                    it.difficulty == stored.puzzle.difficulty.name &&
                        it.sessionKey != fresh.sessionKey
                }
                .minOfOrNull { it.durationMillis }

            val alreadyCompleted =
                completedDao.getBySessionKeyForOwner(fresh.sessionKey, partition)
            if (alreadyCompleted != null) {
                if (alreadyCompleted.score == 0 && adjustedScore > 0) {
                    completedDao.update(
                        alreadyCompleted.copy(
                            score = adjustedScore,
                            manualEntryPoints = snapshot.scoreBreakdown.manualEntryPoints,
                            rowBonusPoints = snapshot.scoreBreakdown.rowBonusPoints,
                            columnBonusPoints = snapshot.scoreBreakdown.columnBonusPoints,
                            boxBonusPoints = snapshot.scoreBreakdown.boxBonusPoints,
                            puzzleCompletionBonus = snapshot.scoreBreakdown.puzzleCompletionBonus,
                            difficultyMultiplier = multiplier,
                            finalScore = adjustedScore
                        )
                    )
                    if (fresh.score == 0) {
                        sessionDao.update(
                            fresh.copy(
                                score = adjustedScore,
                                manualEntryPoints = snapshot.scoreBreakdown.manualEntryPoints,
                                rowBonusPoints = snapshot.scoreBreakdown.rowBonusPoints,
                                columnBonusPoints = snapshot.scoreBreakdown.columnBonusPoints,
                                boxBonusPoints = snapshot.scoreBreakdown.boxBonusPoints,
                                puzzleCompletionBonus = snapshot.scoreBreakdown.puzzleCompletionBonus
                            )
                        )
                    }
                }
                return@withTransaction CompletionResult(
                    completedAt = alreadyCompleted.completedAt,
                    durationMillis = alreadyCompleted.durationMillis,
                    isPersonalBest = false,
                    previousBestMillis = previousBest
                )
            }

            val updated = fresh.copy(
                playerGrid = snapshot.grid.joinToString(""),
                notes = encodeNotes(snapshot.notes),
                hintedCells = snapshot.hintedIndices.sorted().joinToString(","),
                lockedCells = snapshot.lockedIndices.sorted().joinToString(","),
                mistakes = snapshot.mistakes,
                hintsUsed = snapshot.hintsUsed,
                fastPencilUses = snapshot.fastPencilUses,
                fastPencilBonus = snapshot.fastPencilBonus,
                elapsedMillis = elapsedMillis.coerceAtLeast(0),
                status = GameStatus.COMPLETED.name,
                updatedAt = completedAt,
                completedAt = completedAt,
                score = adjustedScore,
                manualEntryPoints = snapshot.scoreBreakdown.manualEntryPoints,
                rowBonusPoints = snapshot.scoreBreakdown.rowBonusPoints,
                columnBonusPoints = snapshot.scoreBreakdown.columnBonusPoints,
                boxBonusPoints = snapshot.scoreBreakdown.boxBonusPoints,
                puzzleCompletionBonus = snapshot.scoreBreakdown.puzzleCompletionBonus
            )
            sessionDao.update(updated)

            val completedGridString = snapshot.grid.joinToString("")
            completedDao.insertIfAbsent(
                CompletedGameEntity(
                    ownerUid = partition,
                    sessionKey = fresh.sessionKey,
                    puzzleId = fresh.puzzleId,
                    difficulty = fresh.difficulty,
                    level = fresh.level,
                    dailyDate = fresh.dailyDate,
                    isDaily = fresh.mode == GameMode.DAILY.name,
                    durationMillis = elapsedMillis.coerceAtLeast(0),
                    mistakes = snapshot.mistakes,
                    hintsUsed = snapshot.hintsUsed,
                    completedAt = completedAt,
                    wasPerfect = snapshot.mistakes == 0 && snapshot.hintsUsed == 0 && !futureSight,
                    futureSight = futureSight,
                    score = adjustedScore,
                    originalGrid = fresh.initialGrid,
                    completedGrid = completedGridString,
                    manualEntryPoints = snapshot.scoreBreakdown.manualEntryPoints,
                    rowBonusPoints = snapshot.scoreBreakdown.rowBonusPoints,
                    columnBonusPoints = snapshot.scoreBreakdown.columnBonusPoints,
                    boxBonusPoints = snapshot.scoreBreakdown.boxBonusPoints,
                    puzzleCompletionBonus = snapshot.scoreBreakdown.puzzleCompletionBonus,
                    difficultyMultiplier = multiplier,
                    finalScore = adjustedScore
                )
            )

            fresh.dailyDate?.let { date ->
                dailyDao.markCompletedForOwner(
                    date,
                    partition,
                    completedAt,
                    elapsedMillis.coerceAtLeast(0)
                )
            }

            CompletionResult(
                completedAt = completedAt,
                durationMillis = elapsedMillis.coerceAtLeast(0),
                recordedScore = adjustedScore,
                isPersonalBest = previousBest == null || elapsedMillis < previousBest,
                previousBestMillis = previousBest
            )
        }
    }

    suspend fun reset(stored: StoredGame): StoredGame =
        if (stored.entity.ownerUid != owner()) stored else reset(stored.entity, stored.puzzle)

    suspend fun updateStatus(stored: StoredGame, status: GameStatus, elapsedMillis: Long) {
        if (stored.entity.ownerUid != owner()) return
        sessionDao.update(
            stored.entity.copy(
                status = status.name,
                elapsedMillis = elapsedMillis.coerceAtLeast(0),
                updatedAt = clock(),
                completedAt = null
            )
        )
    }

    private suspend fun reset(
        entity: GameSessionEntity,
        puzzle: SudokuPuzzle
    ): StoredGame {
        val now = clock()
        val fresh = entity.copy(
            difficulty = puzzle.difficulty.name,
            level = puzzle.level,
            dailyDate = puzzle.dailyDate?.toString(),
            initialGrid = puzzle.initial.toGridString(),
            solution = puzzle.solution.toGridString(),
            playerGrid = puzzle.initial.toGridString(),
            notes = "",
            hintedCells = "",
            lockedCells = "",
            mistakes = 0,
            hintsUsed = 0,
            fastPencilUses = 0,
            fastPencilBonus = false,
            elapsedMillis = 0,
            status = GameStatus.IN_PROGRESS.name,
            startedAt = now,
            updatedAt = now,
            completedAt = null,
            score = 0,
            manualEntryPoints = 0,
            rowBonusPoints = 0,
            columnBonusPoints = 0,
            boxBonusPoints = 0,
            puzzleCompletionBonus = 0
        )
        sessionDao.update(fresh)
        return restore(fresh) ?: error("Failed to reset a game session.")
    }

    private fun newSessionEntity(
        owner: String,
        key: String,
        puzzle: SudokuPuzzle,
        mode: GameMode
    ): GameSessionEntity {
        val now = clock()
        return GameSessionEntity(
            ownerUid = owner,
            sessionKey = key,
            mode = mode.name,
            puzzleId = puzzle.sourceId.takeIf { it > 0 },
            dailyDate = puzzle.dailyDate?.toString(),
            difficulty = puzzle.difficulty.name,
            level = puzzle.level,
            initialGrid = puzzle.initial.toGridString(),
            solution = puzzle.solution.toGridString(),
            playerGrid = puzzle.initial.toGridString(),
            notes = "",
            hintedCells = "",
            lockedCells = "",
            mistakes = 0,
            hintsUsed = 0,
            elapsedMillis = 0,
            status = GameStatus.IN_PROGRESS.name,
            startedAt = now,
            updatedAt = now
        )
    }

    fun restore(entity: GameSessionEntity): StoredGame? {
        return runCatching {
            val initial = SudokuBoard.fromGridString(entity.initialGrid)
            val solution = SudokuBoard.fromGridString(entity.solution)
            val player = SudokuBoard.fromGridString(entity.playerGrid)
            if (!solution.isComplete || !SudokuValidator.isCompleteAndValid(solution)) return null
            if (!initial.cluesMatch(solution)) return null
            if (!SudokuValidator.isStructurallyValid(initial)) return null

            val grid = IntArray(SudokuBoard.CELL_COUNT) { index ->
                if (initial[index] != 0) initial[index] else player[index]
            }
            // Player values must not overwrite givens; hints must match the solution.
            val hinted = parseIndices(entity.hintedCells)
                .filter { index ->
                    index in 0 until 81 && initial[index] == 0 &&
                        grid[index] == solution[index]
                }
                .toSet()

            // Locked cells: non-given, non-hinted, and currently holds correct value.
            val locked = parseIndices(entity.lockedCells)
                .filter { index ->
                    index in 0 until 81 && initial[index] == 0 &&
                        grid[index] == solution[index] && index !in hinted
                }
                .toSet()

            val notes = decodeNotes(entity.notes).filterKeys { index ->
                index in 0 until 81 && initial[index] == 0 && grid[index] == 0
            }

            val puzzle = SudokuPuzzle(
                sourceId = entity.puzzleId ?: 0,
                initial = initial,
                solution = solution,
                difficulty = Difficulty.fromStorage(entity.difficulty),
                level = entity.level,
                dailyDate = entity.dailyDate?.let { LocalDate.parse(it) }
            )

            val solved = grid.indices.all { grid[it] == solution[it] }
            val requestedStatus = runCatching { GameStatus.valueOf(entity.status) }
                .getOrDefault(GameStatus.IN_PROGRESS)
            val status = when {
                solved -> GameStatus.COMPLETED
                requestedStatus == GameStatus.FAILED -> GameStatus.FAILED
                else -> GameStatus.IN_PROGRESS
            }

            val snapshot = GameSnapshot(
                puzzle = puzzle,
                grid = grid.toList(),
                notes = notes,
                hintedIndices = hinted,
                lockedIndices = locked,
                mistakes = entity.mistakes.coerceAtLeast(0),
                hintsUsed = entity.hintsUsed.coerceAtLeast(0),
                fastPencilUses = entity.fastPencilUses.coerceAtLeast(0),
                fastPencilBonus = entity.fastPencilBonus,
                status = status,
                moveCount = 0,
                // A solved legacy board cannot legitimately carry a zero
                // score; derive the deterministic value so every read agrees.
                score = if (solved && entity.score == 0) {
                    ScoringConfig.scoreFullyCompletedGame(
                        entity.initialGrid,
                        entity.hintsUsed.coerceAtLeast(0)
                    )
                } else {
                    entity.score
                },
                scoreBreakdown = com.paper.sudoku.domain.model.ScoreBreakdown(
                    manualEntryPoints = entity.manualEntryPoints,
                    rowBonusPoints = entity.rowBonusPoints,
                    columnBonusPoints = entity.columnBonusPoints,
                    boxBonusPoints = entity.boxBonusPoints,
                    puzzleCompletionBonus = entity.puzzleCompletionBonus
                )
            )
            StoredGame(
                entity = entity,
                puzzle = puzzle,
                snapshot = snapshot,
                elapsedMillis = entity.elapsedMillis.coerceAtLeast(0)
            )
        }.getOrNull()
    }

    private fun samePuzzle(a: SudokuPuzzle, b: SudokuPuzzle): Boolean =
        a.initial == b.initial && a.solution == b.solution &&
            a.difficulty == b.difficulty && a.level == b.level &&
            a.dailyDate == b.dailyDate

    private fun replayKey(puzzle: SudokuPuzzle): String {
        val base = puzzle.sourceId.takeIf { it > 0 }?.toString()
            ?: "${puzzle.difficulty.name}:${puzzle.level}"
        return "replay:$base:${clock()}"
    }

    /**
     * Preserves a session row whose saved progress cannot be restored.
     *
     * The row is renamed to a reserved key that no normal lookup or active-
     * session query can find, marked with a reserved status, and every
     * progress column is preserved as-is for future inspection or recovery.
     * This frees the original key so a valid replacement session can take
     * its place. Renaming (rather than overwriting) the row guarantees the
     * player's data is never silently destroyed.
     */
    private suspend fun quarantineRow(existing: GameSessionEntity) {
        sessionDao.update(
            existing.copy(
                sessionKey = "$QUARANTINE_KEY_PREFIX${existing.sessionKey}:${existing.id}",
                status = QUARANTINED_STATUS,
                updatedAt = clock()
            )
        )
    }

    companion object {
        /** Reserved status for preserved session rows that could not be restored. */
        private const val QUARANTINED_STATUS = "QUARANTINED"
        /** Key prefix for quarantined rows. The row's primary key id is appended
         * so repeated quarantines of replacement sessions never collide. */
        private const val QUARANTINE_KEY_PREFIX = "quarantine:"

        fun dailySessionKey(date: LocalDate): String = "daily:$date"

        fun levelSessionKey(difficulty: Difficulty, level: Int): String =
            "level:${difficulty.name}:$level"

        /** Prefix that keeps curated Shop sessions and completions isolated. */
        const val SHOP_SESSION_PREFIX = "shop:"

        /** True when [sessionKey] belongs to a curated Puzzle Shop challenge. */
        fun isShopSession(sessionKey: String): Boolean =
            sessionKey.startsWith(SHOP_SESSION_PREFIX)

        /**
         * A stable, isolated key for a curated Puzzle Shop challenge.
         *
         * The key is derived from the puzzle's own givens, so it can never
         * collide with a daily or level session and a shop puzzle always
         * resumes the exact board it was started from. Shop sessions are
         * deliberately excluded from the active-game queries, so they never
         * appear as "Continue" on Home or overwrite normal progress.
         */
        fun shopSessionKey(puzzle: SudokuPuzzle): String =
            "$SHOP_SESSION_PREFIX${puzzle.initial.toGridString()}"

        // Optional 82nd field: old decoders read only cells 0..80. This is a
        // gameplay generation, never a wallet revision, UID or purchase token.
        fun noteGeneration(notes: String): Long =
            notes.substringAfterLast(";v", "").toLongOrNull()?.takeIf { it in 1..Int.MAX_VALUE } ?: 0L

        fun encodeNotes(notes: Map<Int, Set<Int>>): String =
            (0 until SudokuBoard.CELL_COUNT).joinToString(";") { index ->
                notes[index]?.filter { it in 1..9 }?.sorted()?.joinToString("") ?: ""
            }

        fun decodeNotes(encoded: String): Map<Int, Set<Int>> {
            if (encoded.isBlank()) return emptyMap()
            val parts = encoded.split(';')
            val result = LinkedHashMap<Int, Set<Int>>()
            parts.forEachIndexed { index, part ->
                if (index >= SudokuBoard.CELL_COUNT) return@forEachIndexed
                val digits = part.filter { it in '1'..'9' }.map { it - '0' }.toSortedSet()
                if (digits.isNotEmpty()) result[index] = digits
            }
            return result
        }

        private fun parseIndices(value: String): List<Int> {
            if (value.isBlank()) return emptyList()
            return value.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0 until 81 }
        }
    }
}
