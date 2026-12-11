package com.paper.sudoku.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "puzzles",
    indices = [Index(value = ["difficulty", "level"], unique = true)]
)
data class PuzzleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val puzzle: String,
    val solution: String,
    val difficulty: String,
    val level: Int,
    val seed: Long,
    val classifiedDifficulty: String?,
    val createdAt: Long
)

@Entity(tableName = "daily_puzzles")
data class DailyPuzzleEntity(
    @PrimaryKey val date: String,
    val puzzle: String,
    val solution: String,
    val difficulty: String,
    val seed: Long,
    val generatedAt: Long,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val elapsedMillis: Long = 0L
)
