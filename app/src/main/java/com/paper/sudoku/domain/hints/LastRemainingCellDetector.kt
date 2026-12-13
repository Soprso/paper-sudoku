package com.paper.sudoku.domain.hints

/**
 * Last Remaining Cell: a unit (row, column, or box) has exactly one empty cell.
 * That cell must contain the missing digit.
 */
class LastRemainingCellDetector : HintTechniqueDetector {
    override val id = "last_remaining_cell"
    override val displayName = "Last Remaining Cell"
    override val priority = 10

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): PlacementDeduction? {
        for (unit in HintUnit.all()) {
            val cells = unit.cells
            val empty = analyzer.unitEmptyCells(unit)
            if (empty.size != 1) continue
            // A unit that contains a wrong entry is not "complete except for one
            // cell"; labeling it that way would be misleading. Naked Single will
            // still find the cell honestly if it is forced.
            if (cells.any { board.isIncorrect(it) }) continue

            val target = empty.single()
            val candidates = analyzer.candidatesMap()[target].orEmpty()
            if (candidates.size != 1) continue
            val answer = candidates.single()
            return PlacementDeduction(
                technique = HintTechnique.LAST_REMAINING_CELL,
                targetIndex = target,
                answer = answer,
                focusUnits = listOf(unit),
                focusIndices = cells.toSet(),
                candidates = candidates,
                unitValues = analyzer.unitValues(unit),
                exclusionNotes = emptyList()
            )
        }
        return null
    }
}