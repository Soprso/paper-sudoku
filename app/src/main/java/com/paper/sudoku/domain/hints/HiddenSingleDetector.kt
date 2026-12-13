package com.paper.sudoku.domain.hints

/**
 * Hidden Single: a digit has exactly one possible position in a unit.
 */
class HiddenSingleDetector : HintTechniqueDetector {
    override val id = "hidden_single"
    override val displayName = "Hidden Single"
    override val priority = 30

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): PlacementDeduction? {
        // If preferred cell is given, check units containing that cell first
        val unitsToCheck = if (preferredCell != null && preferredCell in 0 until 81) {
            val row = preferredCell / 9
            val column = preferredCell % 9
            val box = HintUnit.boxOf(preferredCell)
            // Check units containing preferred cell first, then others
            val preferredUnits = listOf(
                HintUnit(HintUnitType.ROW, row),
                HintUnit(HintUnitType.COLUMN, column),
                HintUnit(HintUnitType.BOX, box)
            )
            preferredUnits + HintUnit.all().filter { it !in preferredUnits }
        } else {
            HintUnit.all()
        }

        for (unit in unitsToCheck) {
            val emptyCells = analyzer.unitEmptyCells(unit)
            if (emptyCells.isEmpty()) continue
            val unitValues = analyzer.unitValues(unit)
            for (digit in 1..9) {
                if (digit in unitValues) continue
                val positions = analyzer.positions(unit, digit)
                if (positions.size != 1) continue
                val target = positions.single()
                val candidates = analyzer.candidatesMap()[target].orEmpty()
                // A cell with a single candidate is a Naked Single and is handled
                // (and better explained) before this technique.
                if (candidates.size <= 1) continue

                val notes = emptyCells
                    .filter { it != target }
                    .mapNotNull { other ->
                        analyzer.exclusionReason(other, digit)?.let { reasonUnit ->
                            "${cellDisplayName(other)} can't be $digit because " +
                                "${reasonUnit.title} already contains $digit"
                        }
                    }

                return PlacementDeduction(
                    technique = HintTechnique.HIDDEN_SINGLE,
                    targetIndex = target,
                    answer = digit,
                    focusUnits = listOf(unit),
                    focusIndices = unit.cells.toSet(),
                    candidates = candidates,
                    unitValues = unitValues,
                    exclusionNotes = notes
                )
            }
        }
        return null
    }
}