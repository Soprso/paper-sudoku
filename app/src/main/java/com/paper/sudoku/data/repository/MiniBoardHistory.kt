package com.paper.sudoku.data.repository

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameStatus

data class MiniBoardEntry(
    val key: String,
    val number: Int,
    val difficulty: Difficulty,
    val status: GameStatus?,
    val progress: Int,
    val score: Int?
)

/** One collection across difficulties. Missing legacy history is not fabricated. */
data class MiniBoardHistory(
    val owner: String,
    val boards: List<MiniBoardEntry>,
    val next: MiniBoardEntry,
    val current: MiniBoardEntry,
    val completed: Int,
    val legacyCompleted: Int,
    val showNew: Boolean
) {
    val chapter get() = (current.number - 1) / 10 + 1
    val chapterPercent: Int get() {
        val start = (chapter - 1) * 10 + 1
        return (boards.count { it.number in start until start + 10 && it.status == GameStatus.COMPLETED } +
            (start until start + 10).count { it <= legacyCompleted }) * 10
    }
}
