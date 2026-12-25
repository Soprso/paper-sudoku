package com.paper.sudoku.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.entity.PuzzleEntity
import com.paper.sudoku.domain.engine.puzzleFingerprint
import com.paper.sudoku.domain.engine.storedFingerprint

// Include pre-upgrade rows without rewriting them or imposing a unique index on legacy duplicates.
private fun List<String>.containsGrid(candidate: String): Boolean {
    val fingerprint = puzzleFingerprint(candidate)
    return any { storedFingerprint(it).contentEquals(fingerprint) }
}

/**
 * Puzzle content is shared by every local partition. It contains no player
 * state, so it deliberately has no owner column.
 */
@Dao
interface PuzzleDao {
    @Query("SELECT * FROM puzzles WHERE difficulty = :difficulty AND level = :level LIMIT 1")
    suspend fun getLevelPuzzle(difficulty: String, level: Int): PuzzleEntity?

    @Query("SELECT * FROM puzzles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PuzzleEntity?

    @Query("SELECT * FROM puzzles WHERE difficulty = :difficulty ORDER BY level ASC")
    suspend fun getPuzzlesForDifficulty(difficulty: String): List<PuzzleEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(puzzle: PuzzleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(puzzle: PuzzleEntity): Long

    @Query("SELECT DISTINCT puzzle FROM puzzles")
    suspend fun classicGrids(): List<String>

    /** Return the winner for this key, or null if another key already owns the grid. */
    @Transaction
    suspend fun storeDistinct(candidate: PuzzleEntity): PuzzleEntity? {
        getLevelPuzzle(candidate.difficulty, candidate.level)?.let { return it }
        if (classicGrids().containsGrid(candidate.puzzle)) return null
        return candidate.copy(id = insert(candidate))
    }
}

@Dao
interface DailyPuzzleDao {
    // --- Owner-scoped production queries ---------------------------------
    @Query("SELECT * FROM daily_puzzles WHERE date = :date AND ownerUid = :ownerUid LIMIT 1")
    suspend fun getByDateForOwner(date: String, ownerUid: String): DailyPuzzleEntity?

    @Query(
        """
        UPDATE daily_puzzles
        SET completed = 1, completedAt = :completedAt, elapsedMillis = :elapsedMillis
        WHERE date = :date AND ownerUid = :ownerUid
        """
    )
    suspend fun markCompletedForOwner(
        date: String,
        ownerUid: String,
        completedAt: Long,
        elapsedMillis: Long
    )

    @Query(
        """
        UPDATE daily_puzzles SET completed = 0, completedAt = NULL, elapsedMillis = 0
        WHERE ownerUid = :ownerUid
        """
    )
    suspend fun clearCompletionFlagsForOwner(ownerUid: String)

    @Query("SELECT COUNT(*) FROM daily_puzzles WHERE ownerUid = :ownerUid")
    suspend fun countForOwner(ownerUid: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(puzzle: DailyPuzzleEntity): Long

    @Query("SELECT DISTINCT puzzle FROM daily_puzzles WHERE ownerUid = :ownerUid")
    suspend fun dailyGrids(ownerUid: String): List<String>

    @Transaction
    suspend fun storeDistinct(candidate: DailyPuzzleEntity): DailyPuzzleEntity? {
        getByDateForOwner(candidate.date, candidate.ownerUid)?.let { return it }
        if (dailyGrids(candidate.ownerUid).containsGrid(candidate.puzzle)) return null
        check(insertIfAbsent(candidate) != -1L)
        return candidate
    }

    /** Re-attributes legacy rows after the one-time ownership migration. */
    @Query(
        """
        UPDATE OR IGNORE daily_puzzles SET ownerUid = :to
        WHERE ownerUid = :from
        """
    )
    suspend fun reassignOwner(from: String, to: String)

    /** Copies daily puzzle/completion rows without deleting the source. */
    @Query(
        """
        INSERT OR IGNORE INTO daily_puzzles
            (date, ownerUid, puzzle, solution, difficulty, seed, generatedAt,
             completed, completedAt, elapsedMillis)
        SELECT date, :to, puzzle, solution, difficulty, seed, generatedAt,
               completed, completedAt, elapsedMillis
        FROM daily_puzzles WHERE ownerUid = :from
        """
    )
    suspend fun copyPartition(from: String, to: String)

    // --- Legacy/global helpers used by tests and maintenance -------------
    @Query("SELECT * FROM daily_puzzles WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): DailyPuzzleEntity?

    @Query(
        """
        UPDATE daily_puzzles
        SET completed = 1, completedAt = :completedAt, elapsedMillis = :elapsedMillis
        WHERE date = :date
        """
    )
    suspend fun markCompleted(date: String, completedAt: Long, elapsedMillis: Long)

    @Query("UPDATE daily_puzzles SET completed = 0, completedAt = NULL, elapsedMillis = 0")
    suspend fun clearCompletionFlags()
}

@Dao
interface GameSessionDao {
    @Query("DELETE FROM game_sessions WHERE ownerUid = :uid")
    suspend fun eraseSessions(uid: String)

    @Query("DELETE FROM daily_puzzles WHERE ownerUid = :uid")
    suspend fun eraseDaily(uid: String)

    @Query("DELETE FROM pencil_outbox WHERE uid = :uid")
    suspend fun eraseOperations(uid: String)

    @Query("DELETE FROM pencil_purchases WHERE uid = :uid")
    suspend fun erasePurchases(uid: String)

    // --- Owner-scoped production queries ---------------------------------
    @Query("SELECT * FROM game_sessions WHERE ownerUid = :ownerUid AND sessionKey = :key LIMIT 1")
    suspend fun getByKeyForOwner(key: String, ownerUid: String): GameSessionEntity?

    @Query("SELECT * FROM game_sessions WHERE ownerUid = :ownerUid")
    suspend fun getAllForOwner(ownerUid: String): List<GameSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: GameSessionEntity): Long

    @Query(
        """
        SELECT * FROM game_sessions
        WHERE ownerUid = :ownerUid
          AND status = 'IN_PROGRESS' AND mode != 'DAILY' AND mode != 'SHOP'
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getLatestActiveNonDailyForOwner(ownerUid: String): GameSessionEntity?

    @Query(
        """
        SELECT * FROM game_sessions
        WHERE ownerUid = :ownerUid
          AND status = 'IN_PROGRESS' AND mode != 'DAILY' AND mode != 'SHOP'
          AND difficulty = :difficulty
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getActiveSessionByDifficultyForOwner(
        difficulty: String,
        ownerUid: String
    ): GameSessionEntity?

    @Query(
        """
        SELECT * FROM game_sessions
        WHERE ownerUid = :ownerUid
          AND mode = 'REPLAY' AND puzzleId = :puzzleId AND status = 'IN_PROGRESS'
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getActiveReplayForOwner(puzzleId: Long, ownerUid: String): GameSessionEntity?

    @Query(
        """
        SELECT COUNT(*) FROM game_sessions
        WHERE ownerUid = :ownerUid AND status = :status
        """
    )
    suspend fun countByStatusForOwner(status: String, ownerUid: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(session: GameSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(session: GameSessionEntity): Long

    @Update
    suspend fun update(session: GameSessionEntity): Int

    @Query(
        """
        UPDATE game_sessions SET status = :status, updatedAt = :updatedAt
        WHERE id = :id AND ownerUid = :ownerUid
        """
    )
    suspend fun updateStatusForOwner(
        id: Long,
        ownerUid: String,
        status: String,
        updatedAt: Long
    )

    @Query("DELETE FROM game_sessions WHERE ownerUid = :ownerUid AND sessionKey = :key")
    suspend fun deleteByKeyForOwner(key: String, ownerUid: String)

    @Query(
        """
        DELETE FROM game_sessions
        WHERE ownerUid = :ownerUid AND status != 'IN_PROGRESS'
        """
    )
    suspend fun deleteFinishedSessionsForOwner(ownerUid: String)

    @Query("SELECT COUNT(*) FROM game_sessions WHERE ownerUid = :ownerUid")
    suspend fun countForOwner(ownerUid: String): Int

    /** Re-attributes legacy rows after the one-time ownership migration. */
    @Query("UPDATE OR IGNORE game_sessions SET ownerUid = :to WHERE ownerUid = :from")
    suspend fun reassignOwner(from: String, to: String)

    /** Copies session rows without deleting the source partition. */
    @Query(
        """
        INSERT OR IGNORE INTO game_sessions
            (ownerUid, sessionKey, mode, puzzleId, dailyDate, difficulty, level,
             initialGrid, solution, playerGrid, notes, hintedCells, lockedCells,
             mistakes, hintsUsed, elapsedMillis, status, startedAt, updatedAt,
             completedAt, score, manualEntryPoints, rowBonusPoints,
             columnBonusPoints, boxBonusPoints, puzzleCompletionBonus)
        SELECT :to, sessionKey, mode, puzzleId, dailyDate, difficulty, level,
               initialGrid, solution, playerGrid, notes, hintedCells, lockedCells,
               mistakes, hintsUsed, elapsedMillis, status, startedAt, updatedAt,
               completedAt, score, manualEntryPoints, rowBonusPoints,
               columnBonusPoints, boxBonusPoints, puzzleCompletionBonus
        FROM game_sessions WHERE ownerUid = :from
        """
    )
    suspend fun copyPartition(from: String, to: String)

    // --- Legacy/global helpers used by tests and maintenance -------------
    @Query("SELECT * FROM game_sessions WHERE sessionKey = :key LIMIT 1")
    suspend fun getByKey(key: String): GameSessionEntity?

    @Query("SELECT * FROM game_sessions")
    suspend fun getAll(): List<GameSessionEntity>

    @Query(
        """
        SELECT * FROM game_sessions
        WHERE status = 'IN_PROGRESS' AND mode != 'DAILY' AND mode != 'SHOP'
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getLatestActiveNonDaily(): GameSessionEntity?

    @Query(
        """
        SELECT * FROM game_sessions
        WHERE status = 'IN_PROGRESS' AND mode != 'DAILY' AND mode != 'SHOP'
        AND difficulty = :difficulty
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getActiveSessionByDifficulty(difficulty: String): GameSessionEntity?

    @Query(
        """
        SELECT * FROM game_sessions
        WHERE mode = 'REPLAY' AND puzzleId = :puzzleId AND status = 'IN_PROGRESS'
        ORDER BY updatedAt DESC LIMIT 1
        """
    )
    suspend fun getActiveReplay(puzzleId: Long): GameSessionEntity?

    @Query("SELECT COUNT(*) FROM game_sessions WHERE status = :status")
    suspend fun countByStatus(status: String): Int

    @Query("UPDATE game_sessions SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long)

    @Query("DELETE FROM game_sessions WHERE sessionKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM game_sessions WHERE status != 'IN_PROGRESS'")
    suspend fun deleteFinishedSessions()
}

@Dao
interface CompletedGameDao {
    // --- Owner-scoped production queries ---------------------------------
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(game: CompletedGameEntity): Long

    @Update
    suspend fun update(game: CompletedGameEntity)

    @Query("SELECT * FROM completed_games WHERE ownerUid = :ownerUid ORDER BY completedAt DESC")
    suspend fun getAllForOwner(ownerUid: String): List<CompletedGameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(game: CompletedGameEntity): Long

    @Query(
        """
        SELECT * FROM completed_games
        WHERE ownerUid = :ownerUid AND sessionKey = :key LIMIT 1
        """
    )
    suspend fun getBySessionKeyForOwner(key: String, ownerUid: String): CompletedGameEntity?

    @Query(
        """
        SELECT MAX(level) FROM completed_games
        WHERE ownerUid = :ownerUid AND difficulty = :difficulty AND level IS NOT NULL
        """
    )
    suspend fun maxCompletedLevelForOwner(difficulty: String, ownerUid: String): Int?

    @Query(
        """
        SELECT DISTINCT level FROM completed_games
        WHERE ownerUid = :ownerUid AND difficulty = :difficulty AND level IS NOT NULL
        ORDER BY level ASC
        """
    )
    suspend fun completedLevelsForOwner(difficulty: String, ownerUid: String): List<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT level) FROM completed_games
        WHERE ownerUid = :ownerUid AND difficulty = :difficulty AND level IS NOT NULL
        """
    )
    suspend fun distinctCompletedLevelCountForOwner(
        difficulty: String,
        ownerUid: String
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM completed_games
        WHERE ownerUid = :ownerUid AND isDaily = 1
        """
    )
    suspend fun dailyCompletionCountForOwner(ownerUid: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM completed_games
        WHERE ownerUid = :ownerUid AND isDaily = 0
        """
    )
    suspend fun levelCompletionCountForOwner(ownerUid: String): Int

    @Query(
        """
        SELECT sessionKey FROM completed_games
        WHERE ownerUid = :ownerUid AND sessionKey LIKE 'shop:%'
        """
    )
    suspend fun completedShopSessionKeysForOwner(ownerUid: String): List<String>

    @Query(
        """
        SELECT MAX(completedAt) FROM completed_games
        WHERE ownerUid = :ownerUid AND isDaily = 1
        """
    )
    suspend fun latestDailyCompletedAtForOwner(ownerUid: String): Long?

    @Query("DELETE FROM completed_games WHERE ownerUid = :ownerUid")
    suspend fun deleteAllForOwner(ownerUid: String)

    @Query("SELECT COUNT(*) FROM completed_games WHERE ownerUid = :ownerUid")
    suspend fun countForOwner(ownerUid: String): Int

    @Query("SELECT DISTINCT ownerUid FROM completed_games")
    suspend fun distinctOwners(): List<String>

    /**
     * Accounts that hold an exact copy of a guest completion. Used once, on the
     * upgrade that introduces guest ownership, to attribute guests that were
     * already imported by the previous build. Exact field matching avoids
     * treating an independently earned completion as an imported one.
     */
    @Query(
        """
        SELECT DISTINCT account.ownerUid
        FROM completed_games AS account
        JOIN completed_games AS guest ON guest.ownerUid = 'guest'
        WHERE account.ownerUid != 'guest'
          AND account.sessionKey = guest.sessionKey
          AND account.completedAt = guest.completedAt
          AND account.durationMillis = guest.durationMillis
          AND account.mistakes = guest.mistakes
          AND account.hintsUsed = guest.hintsUsed
          AND account.score = guest.score
          AND account.finalScore = guest.finalScore
          AND account.originalGrid IS guest.originalGrid
          AND account.completedGrid IS guest.completedGrid
        """
    )
    suspend fun ownersWithCopiedGuestCompletions(): List<String>

    /** Re-attributes legacy rows after the one-time ownership migration. */
    @Query("UPDATE OR IGNORE completed_games SET ownerUid = :to WHERE ownerUid = :from")
    suspend fun reassignOwner(from: String, to: String)

    /** Copies completion rows without deleting the source partition. */
    @Query(
        """
        INSERT OR IGNORE INTO completed_games
            (ownerUid, sessionKey, puzzleId, difficulty, level, dailyDate, isDaily,
             durationMillis, mistakes, hintsUsed, completedAt, wasPerfect, score,
             originalGrid, completedGrid, manualEntryPoints, rowBonusPoints,
             columnBonusPoints, boxBonusPoints, puzzleCompletionBonus,
             difficultyMultiplier, finalScore, futureSight)
        SELECT :to, sessionKey, puzzleId, difficulty, level, dailyDate, isDaily,
               durationMillis, mistakes, hintsUsed, completedAt, wasPerfect, score,
               originalGrid, completedGrid, manualEntryPoints, rowBonusPoints,
               columnBonusPoints, boxBonusPoints, puzzleCompletionBonus,
               difficultyMultiplier, finalScore, futureSight
        FROM completed_games WHERE ownerUid = :from
        """
    )
    suspend fun copyPartition(from: String, to: String)

    // --- Legacy/global helpers used by tests and maintenance -------------
    @Query("SELECT * FROM completed_games ORDER BY completedAt DESC")
    suspend fun getAll(): List<CompletedGameEntity>

    @Query("SELECT * FROM completed_games WHERE sessionKey = :key LIMIT 1")
    suspend fun getBySessionKey(key: String): CompletedGameEntity?

    @Query("SELECT MAX(level) FROM completed_games WHERE difficulty = :difficulty AND level IS NOT NULL")
    suspend fun maxCompletedLevel(difficulty: String): Int?

    @Query(
        """
        SELECT DISTINCT level FROM completed_games
        WHERE difficulty = :difficulty AND level IS NOT NULL
        ORDER BY level ASC
        """
    )
    suspend fun completedLevels(difficulty: String): List<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT level) FROM completed_games
        WHERE difficulty = :difficulty AND level IS NOT NULL
        """
    )
    suspend fun distinctCompletedLevelCount(difficulty: String): Int

    @Query("SELECT COUNT(*) FROM completed_games WHERE isDaily = 1")
    suspend fun dailyCompletionCount(): Int

    @Query("SELECT COUNT(*) FROM completed_games WHERE isDaily = 0")
    suspend fun levelCompletionCount(): Int

    @Query("SELECT sessionKey FROM completed_games WHERE sessionKey LIKE 'shop:%'")
    suspend fun completedShopSessionKeys(): List<String>

    @Query("SELECT MAX(completedAt) FROM completed_games WHERE isDaily = 1")
    suspend fun latestDailyCompletedAt(): Long?

    @Query("DELETE FROM completed_games")
    suspend fun deleteAll()
}
