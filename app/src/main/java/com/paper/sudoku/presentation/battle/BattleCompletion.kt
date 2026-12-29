package com.paper.sudoku.presentation.battle

import com.paper.sudoku.domain.battle.Section
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.presentation.game.LineCompletionEvent

/** Adapt one accepted blank-to-locked move to Classic's single, ordered combo event. */
internal fun battleCompletion(key: String, index: Int, grid: String, done: Boolean): LineCompletionEvent {
    val geometry = BoardGeometry.CLASSIC
    val bonuses = mutableListOf<ScoreEvent>()
    fun unit(section: Section, type: ScoreEventType, number: Int): Int? {
        if (!section.complete(index) { grid[it] != '0' }) return null
        bonuses += ScoreEvent("$key:$section:$number", key, section.points, type, structureIndex = number)
        return number
    }
    return LineCompletionEvent(
        puzzleKey = key, sourceCell = index, celebrateBoard = done,
        row = unit(Section.ROW, ScoreEventType.ROW_COMPLETION, geometry.row(index)),
        column = unit(Section.COLUMN, ScoreEventType.COLUMN_COMPLETION, geometry.col(index)),
        subgrid = unit(Section.BOX, ScoreEventType.SUBGRID_COMPLETION, geometry.box(index)),
        scoreEvents = bonuses
    )
}
