package com.paper.sudoku.domain.hints

/**
 * Deterministic, offline Sudoku hint engine.
 *
 * Stage 1: Last Remaining Cell, Naked Single, Hidden Single
 * Stage 2: Pointing Pair, Naked Pair, Hidden Pair
 * Stage 3: Pointing Triple, Box-Line Reduction, Naked Triple, Hidden Triple
 *
 * Every hint is derived from candidate analysis on the player's current board.
 * When no supported technique applies, the engine says so instead of guessing.
 * The stored solution is used only to classify entries as correct/incorrect and
 * to sanity-check a deduction; it is never used as the source of an answer.
 */
class SudokuHintEngine(
    private val registry: HintTechniqueRegistry = HintTechniqueRegistry.standard()
) {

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

        val deduction = registry.findHint(board, analyzer, preferredCell)
        return deduction?.let { ded ->
            when (ded) {
                is PlacementDeduction -> {
                    if (isVerified(ded, board)) HintResult.HintAvailable(toHint(ded, analyzer))
                    else null
                }
                is EliminationDeduction -> HintResult.HintAvailable(toEliminationHint(ded))
            }
        } ?: run {
            val incorrect = board.incorrectIndices
            val message = buildString {
                append("I can't find a supported hint technique on this board. ")
                if (incorrect.isNotEmpty()) {
                    append("There are also incorrect entries on the board; correcting them may reveal a simpler step. ")
                }
                append("A more advanced technique may be needed, and I won't guess.")
            }
            HintResult.Unavailable(HintUnavailableReason.NO_DEDUCTION, message)
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Verification & Presentation
    // ────────────────────────────────────────────────────────────────────────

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

    private fun toHint(
        deduction: PlacementDeduction,
        analyzer: SudokuCandidateAnalyzer
    ): SudokuHint.Placement {
        val target = deduction.targetIndex
        val cellName = cellDisplayName(target)
        val answer = deduction.answer
        val focusUnit = deduction.focusUnits.firstOrNull()
        val presentation = when (deduction.technique) {
            HintTechnique.LAST_REMAINING_CELL -> {
                val unit = requireNotNull(focusUnit)
                val values = formatDigits(deduction.unitValues.sorted())
                HintPresentation(
                    gentle = "Take a closer look at ${unit.title}. It's almost complete.",
                    technique = "This is a Last Remaining Cell. ${unit.title} has only one empty " +
                        "cell, so only one number is missing.",
                    reasoning = "Look at $cellName. ${unit.title} already contains $values. " +
                        "The only number missing from ${unit.title} is $answer, so $cellName must be $answer.",
                    answer = "I've placed $answer in $cellName. ${unit.title} is now complete."
                )
            }

            HintTechnique.NAKED_SINGLE -> {
                val ruledOut = (
                    deduction.rowValues +
                        deduction.columnValues +
                        deduction.boxValues
                    ).sorted()
                HintPresentation(
                    gentle = "Take a closer look at ${focusUnit?.title ?: "the board"}. " +
                        "One cell there has only one possible number left.",
                    technique = "This is a Naked Single. That cell's row, column and 3×3 box " +
                        "already rule out eight numbers, so only one candidate remains.",
                    reasoning = "Look at $cellName. Its row, column and 3×3 box together contain " +
                        "${formatDigits(ruledOut)}. That rules out every other number, so $answer " +
                        "is the only candidate left.",
                    answer = "I've placed $answer in $cellName."
                )
            }

            HintTechnique.HIDDEN_SINGLE -> {
                val unit = requireNotNull(focusUnit)
                // Group the blocked cells by the unit that already contains the
                // answer, so the explanation stays complete without repeating a
                // near-identical sentence for every cell.
                val blockedByUnit = LinkedHashMap<HintUnit, MutableList<Int>>()
                for (other in analyzer.unitEmptyCells(unit)) {
                    if (other == target) continue
                    val reason = analyzer.exclusionReason(other, answer) ?: continue
                    blockedByUnit.getOrPut(reason) { mutableListOf() }.add(other)
                }
                val evidence = if (blockedByUnit.isEmpty()) {
                    "Every other empty cell in ${unit.title} is already blocked for $answer."
                } else {
                    blockedByUnit.entries.joinToString(" ") { (reasonUnit, cells) ->
                        "${cellDisplayNames(cells)} can't take $answer because " +
                            "${reasonUnit.title} already contains $answer."
                    }
                }
                HintPresentation(
                    gentle = "Take a closer look at ${unit.title}. One number has only one possible place left.",
                    technique = "This is a Hidden Single. In ${unit.title}, every empty cell except one " +
                        "is already blocked for $answer, so $answer can go in only one cell.",
                    reasoning = "Look at $cellName. In ${unit.title}, $answer has only one possible cell. " +
                        "$evidence So $cellName must be $answer.",
                    answer = "I've placed $answer in $cellName."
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

    private fun toEliminationHint(deduction: EliminationDeduction): SudokuHint.Elimination {
        val unit = deduction.unit
        val digitPhrase = formatDigits(deduction.pairDigits.sorted())
        val candidate = candidateLabel(deduction.pairDigits)
        val patternNames = cellDisplayNames(deduction.patternIndices)
        val targetNames = cellDisplayNames(deduction.eliminations.map { it.index })
        val removalSentence = eliminationSentence(deduction.eliminations)
        val lineType = if (unit.type == HintUnitType.ROW) "row" else "column"
        val boxUnit = if (
            deduction.technique == HintTechnique.POINTING_PAIR ||
            deduction.technique == HintTechnique.POINTING_TRIPLE ||
            deduction.technique == HintTechnique.BOX_LINE_REDUCTION
        ) {
            HintUnit(HintUnitType.BOX, HintUnit.boxOf(deduction.patternIndices.first()))
        } else {
            null
        }

        val presentation = when (deduction.technique) {
            HintTechnique.NAKED_PAIR -> HintPresentation(
                gentle = "Two cells in ${unit.title} share the same two candidates. " +
                    "Take a closer look.",
                technique = "This is a Naked Pair. In ${unit.title}, $patternNames contain exactly " +
                    "the same two candidates: $digitPhrase. Those two numbers must fill those two " +
                    "cells, in some order.",
                reasoning = "Look at $patternNames. Each contains exactly $digitPhrase and nothing else. " +
                    "Since those two cells must hold both numbers, $digitPhrase cannot appear in any " +
                    "other cell of ${unit.title}.",
                answer = "$removalSentence Leave $patternNames unchanged—they still contain both " +
                    "$digitPhrase. We don't yet know which cell gets which number."
            )

            HintTechnique.NAKED_TRIPLE -> HintPresentation(
                gentle = "Three cells in ${unit.title} share only three candidates between them. " +
                    "Take a closer look.",
                technique = "This is a Naked Triple. In ${unit.title}, $patternNames contain only " +
                    "the candidates $digitPhrase between them. Those three numbers must occupy those " +
                    "three cells, in some order, so they cannot appear in any other cell of " +
                    "${unit.title}.",
                reasoning = "Look at $patternNames. Together, they contain exactly the candidates " +
                    "$digitPhrase and nothing else. Since those three cells must hold all three " +
                    "numbers, $digitPhrase cannot appear in any other cell of ${unit.title}.",
                answer = "$removalSentence Leave $patternNames unchanged—they still contain " +
                    "$digitPhrase between them. We don't yet know which cell gets which number."
            )

            HintTechnique.HIDDEN_PAIR -> HintPresentation(
                gentle = "Two numbers in ${unit.title} have only two possible cells. " +
                    "Take a closer look.",
                technique = "This is a Hidden Pair. In ${unit.title}, $digitPhrase can each go in only " +
                    "the same two cells: $patternNames. Those cells may also contain other candidates, " +
                    "but $digitPhrase must end up in them, so the other candidates there can be removed.",
                reasoning = "In ${unit.title}, $digitPhrase can appear only in $patternNames. " +
                    "That means those two cells must hold $digitPhrase, so every other candidate in " +
                    "them can be removed.",
                answer = "$removalSentence Keep $digitPhrase in $patternNames. We don't yet know " +
                    "which cell gets which number."
            )

            HintTechnique.HIDDEN_TRIPLE -> HintPresentation(
                gentle = "Three numbers in ${unit.title} have only three possible cells between " +
                    "them. Take a closer look.",
                technique = "This is a Hidden Triple. In ${unit.title}, $digitPhrase can each go in " +
                    "only the same three cells: $patternNames. Those cells may also contain other " +
                    "candidates, but $digitPhrase must end up in them, so the other candidates there " +
                    "can be removed.",
                reasoning = "In ${unit.title}, $digitPhrase can appear only in $patternNames. " +
                    "That means those three cells must hold $digitPhrase, so every other candidate " +
                    "in them can be removed.",
                answer = "$removalSentence Keep $digitPhrase in $patternNames. We don't yet know " +
                    "which cell gets which number."
            )

            HintTechnique.POINTING_PAIR -> {
                val box = requireNotNull(boxUnit)
                HintPresentation(
                    gentle = "Take a closer look at the highlighted $lineType. A number in one of " +
                        "the 3×3 boxes is trapped on this $lineType.",
                    technique = "This is a Pointing Pair. In ${box.title}, $digitPhrase has only " +
                        "two possible cells, and both are in the same $lineType. So the $digitPhrase " +
                        "for ${box.title} must be in one of those two cells, which means " +
                        "$digitPhrase cannot appear in any other cell of that $lineType.",
                    reasoning = "In ${box.title}, $digitPhrase can only go in $patternNames. Both are " +
                        "in the same $lineType. So the $digitPhrase for ${box.title} must be in one " +
                        "of them, and $digitPhrase cannot appear in any other cell of ${unit.title}.",
                    answer = "Rule out $candidate in $targetNames. Do not remove $candidate from " +
                        "$patternNames; this deduction only rules $digitPhrase out elsewhere in " +
                        "${unit.title}. The $digitPhrase for ${box.title} must be in one of those " +
                        "two cells."
                )
            }

            HintTechnique.POINTING_TRIPLE -> {
                val box = requireNotNull(boxUnit)
                HintPresentation(
                    gentle = "Take a closer look at the highlighted $lineType. Three cells in one " +
                        "3×3 box line up along this $lineType.",
                    technique = "This is a Pointing Triple. In ${box.title}, $digitPhrase has only " +
                        "three possible cells, and all three are in the same $lineType. So the " +
                        "$digitPhrase for ${box.title} must be in one of those three cells, which " +
                        "means $digitPhrase cannot appear in any other cell of that $lineType.",
                    reasoning = "In ${box.title}, $digitPhrase can only go in $patternNames. All " +
                        "three are in the same $lineType. So the $digitPhrase for ${box.title} must " +
                        "be in one of them, and $digitPhrase cannot appear in any other cell of " +
                        "${unit.title}.",
                    answer = "Rule out $candidate in $targetNames. Do not remove $candidate from " +
                        "$patternNames; this deduction only rules $digitPhrase out elsewhere in " +
                        "${unit.title}. The $digitPhrase for ${box.title} must be in one of those " +
                        "three cells."
                )
            }

            HintTechnique.BOX_LINE_REDUCTION -> {
                val box = requireNotNull(boxUnit)
                HintPresentation(
                    gentle = "Take a closer look at ${unit.title}. One number there is confined to " +
                        "a single 3×3 box.",
                    technique = "This is Box-Line Reduction. In ${unit.title}, $digitPhrase can " +
                        "only go in cells that belong to ${box.title}. So the $digitPhrase for " +
                        "${box.title} must be in one of those cells, which means $digitPhrase cannot " +
                        "appear in any other cell of ${box.title}.",
                    reasoning = "In ${unit.title}, $digitPhrase can only go in $patternNames, and " +
                        "every one of those cells is inside ${box.title}. So ${box.title} must get " +
                        "its $digitPhrase from one of those cells, and $digitPhrase cannot appear in " +
                        "any other cell of ${box.title}.",
                    answer = "Rule out $candidate in $targetNames. Do not remove $candidate from " +
                        "$patternNames; this deduction only rules $digitPhrase out elsewhere in " +
                        "${box.title}. The $digitPhrase for ${box.title} must be in one of those cells."
                )
            }

            else -> error("EliminationDeduction cannot carry ${deduction.technique}.")
        }

        val targetLabel = when (deduction.technique) {
            HintTechnique.NAKED_PAIR, HintTechnique.NAKED_TRIPLE ->
                "Remove candidates from ${cellCount(deduction.eliminations.size)}"
            HintTechnique.HIDDEN_PAIR, HintTechnique.HIDDEN_TRIPLE ->
                "Remove extra candidates from ${cellCount(deduction.eliminations.size)}"
            HintTechnique.POINTING_PAIR, HintTechnique.POINTING_TRIPLE ->
                "Rule out $candidate elsewhere in ${unit.title}"
            HintTechnique.BOX_LINE_REDUCTION ->
                "Rule out $candidate elsewhere in ${requireNotNull(boxUnit).title}"
            else -> error("EliminationDeduction cannot carry ${deduction.technique}.")
        }

        val focusUnits = if (deduction.technique == HintTechnique.BOX_LINE_REDUCTION) {
            // Show both the source line and the box that loses candidates.
            listOf(unit, requireNotNull(boxUnit))
        } else {
            listOf(unit)
        }

        return SudokuHint.Elimination(
            technique = deduction.technique,
            eliminations = deduction.eliminations,
            candidateEvidence = deduction.candidateEvidence,
            focusUnits = focusUnits,
            focusIndices = focusUnits.flatMap { it.cells }.toSet(),
            patternIndices = deduction.patternIndices,
            presentation = presentation,
            targetLabel = targetLabel
        )
    }

    private fun cellCount(count: Int): String =
        if (count == 1) "1 cell" else "$count cells"

    private fun formatDigits(values: List<Int>): String = when (values.size) {
        0 -> "no numbers yet"
        1 -> values.first().toString()
        else -> values.dropLast(1).joinToString(", ") + " and " + values.last()
    }
}