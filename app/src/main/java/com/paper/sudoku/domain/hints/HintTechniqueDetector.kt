package com.paper.sudoku.domain.hints

/**
 * A detector for a single hint technique.
 *
 * Each detector encapsulates the logic for one Sudoku technique and is registered
 * with the [HintTechniqueRegistry] at a specific priority. The engine evaluates
 * detectors in priority order and stops at the first valid deduction.
 */
interface HintTechniqueDetector {

    /** Unique identifier for this technique. */
    val id: String

    /** Human-readable name. */
    val displayName: String

    /** Lower values run first. */
    val priority: Int

    /**
     * Attempts to find a deduction on the current board.
     *
     * @param board The current board state.
     * @param analyzer Shared candidate analyzer (includes temporary eliminations).
     * @param preferredCell Optional cell index to bias selection when multiple
     *        valid deductions of this technique exist.
     * @return A verified deduction, or null if this technique finds nothing.
     */
    fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): Deduction?
}

/**
 * Base type for all deductions produced by technique detectors.
 */
sealed interface Deduction {
    val technique: HintTechnique
}

/** A placement deduction (Last Remaining Cell, Naked Single, Hidden Single). */
data class PlacementDeduction(
    override val technique: HintTechnique,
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
) : Deduction

/** An elimination deduction (pair, triple, pointing or claiming technique). */
data class EliminationDeduction(
    override val technique: HintTechnique,
    /**
     * The unit that carries the pattern. For pointing techniques this is the
     * row or column that receives the eliminations; for claiming techniques it
     * is the source line; for naked/hidden triples it is the shared unit.
     */
    val unit: HintUnit,
    val patternIndices: Set<Int>,
    /** The technique's key digits: one pointing digit, or the pair/triple digits. */
    val pairDigits: Set<Int>,
    val eliminations: List<CellElimination>,
    val candidateEvidence: Map<Int, Set<Int>>,
    /** Base lines followed by cover lines for fish; linking units for a wing. */
    val patternUnits: List<HintUnit> = listOf(unit),
    val pivot: Int? = null
) : Deduction
