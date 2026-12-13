package com.paper.sudoku.domain.hints

/**
 * Naked Single: an empty cell has exactly one candidate.
 */
class NakedSingleDetector : HintTechniqueDetector {
    override val id = "naked_single"
    override val displayName = "Naked Single"
    override val priority = 20

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): PlacementDeduction? {
        // If a preferred cell is given and it's a naked single, return it first
        if (preferredCell != null && preferredCell in board.emptyIndices) {
            val candidates = analyzer.candidatesMap()[preferredCell].orEmpty()
            if (candidates.size == 1) {
                val answer = candidates.single()
                val row = preferredCell / 9
                val column = preferredCell % 9
                val box = HintUnit.boxOf(preferredCell)
                val focusUnit = listOf(
                    HintUnit(HintUnitType.ROW, row),
                    HintUnit(HintUnitType.COLUMN, column),
                    HintUnit(HintUnitType.BOX, box)
                ).minWithOrNull(
                    compareBy(
                        { unit -> unit.cells.count { board.values[it] == 0 } },
                        { unit -> unit.type.ordinal }
                    )
                ) ?: HintUnit(HintUnitType.BOX, box)

                return PlacementDeduction(
                    technique = HintTechnique.NAKED_SINGLE,
                    targetIndex = preferredCell,
                    answer = answer,
                    focusUnits = listOf(focusUnit),
                    focusIndices = focusUnit.cells.toSet(),
                    candidates = candidates,
                    rowValues = analyzer.rowValues(row),
                    columnValues = analyzer.columnValues(column),
                    boxValues = analyzer.boxValues(box),
                    exclusionNotes = emptyList()
                )
            }
        }

        // Otherwise scan all empty cells in order
        for (index in board.emptyIndices) {
            val candidates = analyzer.candidatesMap()[index].orEmpty()
            if (candidates.size != 1) continue
            val answer = candidates.single()
            val row = index / 9
            val column = index % 9
            val box = HintUnit.boxOf(index)
            val focusUnit = listOf(
                HintUnit(HintUnitType.ROW, row),
                HintUnit(HintUnitType.COLUMN, column),
                HintUnit(HintUnitType.BOX, box)
            ).minWithOrNull(
                compareBy(
                    { unit -> unit.cells.count { board.values[it] == 0 } },
                    { unit -> unit.type.ordinal }
                )
            ) ?: HintUnit(HintUnitType.BOX, box)

            return PlacementDeduction(
                technique = HintTechnique.NAKED_SINGLE,
                targetIndex = index,
                answer = answer,
                focusUnits = listOf(focusUnit),
                focusIndices = focusUnit.cells.toSet(),
                candidates = candidates,
                rowValues = analyzer.rowValues(row),
                columnValues = analyzer.columnValues(column),
                boxValues = analyzer.boxValues(box),
                exclusionNotes = emptyList()
            )
        }
        return null
    }
}