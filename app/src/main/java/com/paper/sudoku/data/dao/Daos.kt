package com.paper.sudoku.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.entity.PuzzleEntity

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
}

@Dao
interface DailyPuzzleDao {
    @Query("SELECT * FROM daily_puzzles WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): DailyPuzzleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(puzzle: DailyPuzzleEntity): Long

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
    @Query("SELECT * FROM game_sessions WHERE sessionKey = :key LIMIT 1")
    suspend fun getByKey(key: String): GameSessionEntity?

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(session: GameSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(session: GameSessionEntity): Long

    @Update
    suspend fun update(session: GameSessionEntity)

    @Query("UPDATE game_sessions SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long)

    @Query("DELETE FROM game_sessions WHERE sessionKey = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM game_sessions WHERE status != 'IN_PROGRESS'")
    suspend fun deleteFinishedSessions()
}

@Dao
interface CompletedGameDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(game: CompletedGameEntity): Long

    @Update
    suspend fun update(game: CompletedGameEntity)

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

    /**
     * Permanent completion records for curated Puzzle Shop challenges. Shop
     * sessions use a `shop:` key prefix, so this never returns Daily, level or
     * replay rows.
     */
    @Query("SELECT sessionKey FROM completed_games WHERE sessionKey LIKE 'shop:%'")
    suspend fun completedShopSessionKeys(): List<String>

    @Query("SELECT MAX(completedAt) FROM completed_games WHERE isDaily = 1")
    suspend fun latestDailyCompletedAt(): Long?

    @Query("DELETE FROM completed_games")
    suspend fun deleteAll()
}
