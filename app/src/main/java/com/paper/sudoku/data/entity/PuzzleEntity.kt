package com.paper.sudoku.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.paper.sudoku.data.partition.PartitionIds

/**
 * Generated puzzle content. Puzzles are deterministic and contain no player
 * data, so they are shared by every account partition. Only completion state
 * is partitioned.
 */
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

/**
 * The daily puzzle for one date and one local owner.
 *
 * The puzzle itself is deterministic for a date, but the completion columns are
 * player state. Partitioning the row (composite primary key) keeps "today is
 * solved" independent for the guest, Account A and Account B without
 * duplicating the generated grid logic.
 */
@Entity(
    tableName = "daily_puzzles",
    primaryKeys = ["date", "ownerUid"],
    indices = [Index(value = ["ownerUid"])]
)
data class DailyPuzzleEntity(
    val date: String,
    @ColumnInfo(defaultValue = "guest") val ownerUid: String = PartitionIds.GUEST,
    val puzzle: String,
    val solution: String,
    val difficulty: String,
    val seed: Long,
    val generatedAt: Long,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val elapsedMillis: Long = 0L
)
