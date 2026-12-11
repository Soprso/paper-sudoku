package com.paper.sudoku.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "game_sessions",
    indices = [
        Index(value = ["sessionKey"], unique = true),
        Index(value = ["status", "updatedAt"]),
        Index(value = ["mode", "puzzleId", "status"])
    ]
)
data class GameSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionKey: String,
    val mode: String,
    val puzzleId: Long?,
    val dailyDate: String?,
    val difficulty: String,
    val level: Int?,
    val initialGrid: String,
    val solution: String,
    val playerGrid: String,
    val notes: String,
    val hintedCells: String,
    /** Comma-joined indices of cells whose accepted correct values are locked. */
    val lockedCells: String = "",
    val mistakes: Int,
    val hintsUsed: Int,
    val elapsedMillis: Long,
    val status: String,
    val startedAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val score: Int = 0,
    val manualEntryPoints: Int = 0,
    val rowBonusPoints: Int = 0,
    val columnBonusPoints: Int = 0,
    val boxBonusPoints: Int = 0,
    val puzzleCompletionBonus: Int = 0
)

@Entity(
    tableName = "completed_games",
    indices = [
        Index(value = ["sessionKey"], unique = true),
        Index(value = ["completedAt"]),
        Index(value = ["dailyDate"]),
        Index(value = ["difficulty", "level"])
    ]
)
data class CompletedGameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionKey: String,
    val puzzleId: Long?,
    val difficulty: String,
    val level: Int?,
    val dailyDate: String?,
    val isDaily: Boolean,
    val durationMillis: Long,
    val mistakes: Int,
    val hintsUsed: Int,
    val completedAt: Long,
    val wasPerfect: Boolean,
    val score: Int = 0,
    /** The 81-char givens string of the puzzle as played. Null on legacy v1 rows. */
    val originalGrid: String? = null,
    /** The 81-char solved string of the puzzle as played. Null on legacy v1 rows. */
    val completedGrid: String? = null,
    val manualEntryPoints: Int = 0,
    val rowBonusPoints: Int = 0,
    val columnBonusPoints: Int = 0,
    val boxBonusPoints: Int = 0,
    val puzzleCompletionBonus: Int = 0,
    /** The difficulty multiplier applied at completion (1.0 for legacy pre-multiplier rows). */
    val difficultyMultiplier: Double = 1.0,
    /** The final difficulty-adjusted score (base × multiplier). 0 for legacy rows. */
    val finalScore: Int = 0
)
