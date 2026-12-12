package com.paper.sudoku.domain.hints

/**
 * Deterministic, offline Sudoku hint engine.
 *
 * Stage 1 and Stage 2 techniques only:
 *  - Last Remaining Cell
 *  - Naked Single
 *  - Hidden Single
 *  - Naked Pair
 *  - Hidden Pair
 *
 * Every hint is derived from candidate analysis on the player's current board.
 * When no supported technique applies, the engine says so instead of guessing.
 * The stored solution is used only to classify entries as correct/incorrect and
 * to sanity-check a deduction; it is never used as the source of an answer.
 */
class SudokuHintEngine {

    fun findHint(
        board: HintBoard,
        eliminatedCandidates: Map<Int, Set<Int>> = emptyMap(),
        preferredCell: Int? = null
    ): HintResult {
        if (board.isFull) {
            return if (board.isSolved()) {
                HintResult.Unavailable(
                    HintUnavailableReason.BOARD_COMPLETED,
                    "This page is already complete. Nothing left to solve."
                )
            } else {
                HintResult.Unavailable(
                    HintUnavailableReason.BOARD_FULL_WITH_ERRORS,
                    "The board is full, but not every entry fits. Erase the incorrect numbers and ask again."
                )
            }
        }

        if (hasConflicts(board.values)) {
            return HintResult.Unavailable(
                HintUnavailableReason.CONFLICTING_ENTRIES,
                "Some numbers are repeated in a row, column, or 3×3 box. Resolve those duplicates first, then I can help."
            )
        }

        val analyzer = SudokuCandidateAnalyzer(board, eliminatedCandidates)

        lastRemainingCell(board, analyzer)?.let { deduction ->
            if (isVerified(deduction, board)) return HintResult.HintAvailable(toHint(deduction))
        }
        nakedSingle(board, analyzer)?.let { deduction ->
            if (isVerified(deduction, board)) return HintResult.HintAvailable(toHint(deduction))
        }
        hiddenSingle(board, analyzer)?.let { deduction ->
            if (isVerified(deduction, board)) return HintResult.HintAvailable(toHint(deduction))
        }
        PairTechniques.findNakedPair(board, analyzer, preferredCell)?.let { deduction ->
            return HintResult.HintAvailable(toEliminationHint(deduction))
        }
        PairTechniques.findHiddenPair(board, analyzer, preferredCell)?.let { deduction ->
            return HintResult.HintAvailable(toEliminationHint(deduction))
        }

        val incorrect = board.incorrectIndices
        val message = buildString {
            append("I can't find a Naked Single, Hidden Single, Naked Pair, or Hidden Pair on this board. ")
            if (incorrect.isNotEmpty()) {
                append("There are also incorrect entries on the board; correcting them may reveal a simpler step. ")
            }
            append("A more advanced technique may be needed, and I won't guess.")
        }
        return HintResult.Unavailable(HintUnavailableReason.NO_DEDUCTION, message)
    }

    // ────────────────────────────────────────────────────────────────────────
    // Techniques
    // ────────────────────────────────────────────────────────────────────────

    private fun lastRemainingCell(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer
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

    private fun nakedSingle(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer
    ): PlacementDeduction? {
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

    private fun hiddenSingle(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer
    ): PlacementDeduction? {
        for (unit in HintUnit.all()) {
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

    // ────────────────────────────────────────────────────────────────────────
    // Evidence → presentation
    // ────────────────────────────────────────────────────────────────────────

    private fun toHint(deduction: PlacementDeduction): SudokuHint.Placement {
        val target = deduction.targetIndex
        val cellName = cellDisplayName(target)
        val answer = deduction.answer
        val focusUnit = deduction.focusUnits.firstOrNull()
        val presentation = when (deduction.technique) {
            HintTechnique.LAST_REMAINING_CELL -> {
                val unit = requireNotNull(focusUnit)
                val values = formatDigits(deduction.unitValues.sorted())
                HintPresentation(
                    gentle = "Take a closer look at ${unit.title}. It is almost complete.",
                    technique = "This is a Last Remaining Cell. ${unit.title} has only one empty cell left.",
                    reasoning = "Look at $cellName. ${unit.title} already contains $values. " +
                        "The only digit missing is $answer, so $cellName must be $answer.",
                    answer = "$cellName is $answer. ${unit.title} is now complete."
                )
            }

            HintTechnique.NAKED_SINGLE -> {
                val rowPhrase = valuePhrase("row", deduction.rowValues.sorted())
                val columnPhrase = valuePhrase("column", deduction.columnValues.sorted())
                val boxPhrase = valuePhrase("3×3 box", deduction.boxValues.sorted())
                HintPresentation(
                    gentle = "Take a closer look at ${focusUnit?.title ?: "the board"}. " +
                        "One cell there is down to a single possibility.",
                    technique = "This is a Naked Single. One cell has only one possible number left, " +
                        "because its row, column, and 3×3 box rule out the other eight.",
                    reasoning = "Look at $cellName. $rowPhrase, $columnPhrase, and $boxPhrase. " +
                        "Together they rule out every digit except $answer, so $cellName must be $answer.",
                    answer = "$cellName is $answer."
                )
            }

            HintTechnique.HIDDEN_SINGLE -> {
                val unit = requireNotNull(focusUnit)
                val evidence = if (deduction.exclusionNotes.isNotEmpty()) {
                    deduction.exclusionNotes.joinToString("; ") + "."
                } else {
                    "Every other empty cell in ${unit.title} cannot take $answer."
                }
                HintPresentation(
                    gentle = "Take a closer look at ${unit.title}. One number has only one possible place left.",
                    technique = "This is a Hidden Single. In ${unit.title}, the number $answer has only one possible position.",
                    reasoning = "Look at $cellName. In ${unit.title}, $answer has only one possible position. " +
                        "$evidence Therefore $cellName must be $answer.",
                    answer = "$cellName is $answer."
                )
            }

            else -> error("PlacementDeduction cannot carry ${deduction.technique}.")
        }

        return SudokuHint.Placement(
            technique = deduction.technique,
            targetIndex = target,
            answer = answer,
            candidates = deduction.candidates,
            focusUnits = deduction.focusUnits,
            focusIndices = deduction.focusIndices,
            patternIndices = deduction.patternIndices,
            presentation = presentation
        )
    }

    private fun toEliminationHint(deduction: PairDeduction): SudokuHint.Elimination {
        val unit = deduction.unit
        val digitPhrase = formatDigits(deduction.pairDigits.sorted())
        val patternNames = cellDisplayNames(deduction.patternIndices)
        val targetNames = cellDisplayNames(deduction.eliminations.map { it.index })
        val removalList = deduction.eliminations.joinToString("; ") { elimination ->
            "remove ${formatDigits(elimination.digits.sorted())} from " +
                cellDisplayName(elimination.index)
        }
        val removalSentence = removalList.replaceFirstChar { it.uppercase() } + "."
        val removedDigits = deduction.eliminations
            .flatMap { it.digits }
            .toSet()
            .sorted()

        val presentation = when (deduction.technique) {
            HintTechnique.NAKED_PAIR -> HintPresentation(
                gentle = "Two cells in ${unit.title} have something important in common. " +
                    "Take a closer look.",
                technique = "This is called a Naked Pair. Two cells in ${unit.title} can contain " +
                    "only $digitPhrase, so those two numbers must occupy those two cells.",
                reasoning = "Look at $patternNames. Each can contain only $digitPhrase. " +
                    "Since these two cells must hold those two digits, neither can appear in " +
                    "any other cell in ${unit.title}. $removalSentence",
                answer = "Remove $digitPhrase from $targetNames. " +
                    "$patternNames stay as they are."
            )

            HintTechnique.HIDDEN_PAIR -> HintPresentation(
                gentle = "Two numbers in ${unit.title} have only two possible homes. " +
                    "Take a closer look.",
                technique = "This is called a Hidden Pair. Two numbers can appear in only the " +
                    "same two cells, so those two cells must hold them.",
                reasoning = "In ${unit.title}, $digitPhrase can appear only in $patternNames. " +
                    "Therefore those two cells must contain $digitPhrase, even though they also " +
                    "show other candidates. $removalSentence",
                answer = "Remove the extra candidates: $removalList. " +
                    "Keep $digitPhrase in $patternNames."
            )

            else -> error("PairTechniques returned an unsupported technique.")
        }

        return SudokuHint.Elimination(
            technique = deduction.technique,
            eliminations = deduction.eliminations,
            candidateEvidence = deduction.candidateEvidence,
            focusUnits = listOf(unit),
            focusIndices = unit.cells.toSet(),
            patternIndices = deduction.patternIndices,
            presentation = presentation,
            targetLabel = "Remove " + formatDigits(removedDigits)
        )
    }

    private fun valuePhrase(label: String, values: List<Int>): String = when (values.size) {
        0 -> "its $label is still empty"
        else -> "its $label already contains ${formatDigits(values)}"
    }

    private fun formatDigits(values: List<Int>): String = when (values.size) {
        0 -> "no digits yet"
        1 -> values.first().toString()
        else -> values.dropLast(1).joinToString(", ") + " and " + values.last()
    }

    /**
     * The deduction must agree with the puzzle's unique solution. This is a
     * guard against ever presenting a fabricated or contradictory answer; if it
     * ever failed we would silently fall through to the next technique.
     */
    private fun isVerified(deduction: PlacementDeduction, board: HintBoard): Boolean =
        SudokuHintVerification.verifyPlacement(
            board = board,
            targetIndex = deduction.targetIndex,
            answer = deduction.answer,
            candidates = deduction.candidates
        )

    private fun hasConflicts(values: List<Int>): Boolean {
        for (unit in HintUnit.all()) {
            val seen = HashSet<Int>(9)
            for (index in unit.cells) {
                val value = values[index]
                if (value != 0 && !seen.add(value)) return true
            }
        }
        return false
    }

    private data class PlacementDeduction(
        val technique: HintTechnique,
        val targetIndex: Int,
        val answer: Int,
        val focusUnits: List<HintUnit>,
        val focusIndices: Set<Int>,
        val patternIndices: Set<Int> = emptySet(),
        val candidates: Set<Int>,
        val unitValues: Set<Int> = emptySet(),
        val rowValues: Set<Int> = emptySet(),
        val columnValues: Set<Int> = emptySet(),
        val boxValues: Set<Int> = emptySet(),
        val exclusionNotes: List<String> = emptyList()
    )
}
