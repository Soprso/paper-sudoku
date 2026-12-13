package com.paper.sudoku.domain.shop

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.domain.model.SudokuPuzzle

/**
 * The techniques a curated shop puzzle is documented to exercise.
 *
 * Only techniques that appear on the puzzle's verified hint-engine solving
 * path are listed; merely being present in the opening candidate grid is not
 * enough. [id] matches the detector id in `HintTechniqueRegistry`.
 */
enum class ShopTechnique(
    val id: String,
    val displayName: String
) {
    LAST_REMAINING_CELL("last_remaining_cell", "Last Remaining Cell"),
    NAKED_SINGLE("naked_single", "Naked Single"),
    HIDDEN_SINGLE("hidden_single", "Hidden Single"),
    POINTING_PAIR("pointing_pair", "Pointing Pair"),
    NAKED_PAIR("naked_pair", "Naked Pair"),
    HIDDEN_PAIR("hidden_pair", "Hidden Pair"),
    POINTING_TRIPLE("pointing_triple", "Pointing Triple"),
    BOX_LINE_REDUCTION("box_line_reduction", "Box-Line Reduction"),
    NAKED_TRIPLE("naked_triple", "Naked Triple"),
    HIDDEN_TRIPLE("hidden_triple", "Hidden Triple");

    /** True for the four advanced techniques this collection showcases. */
    val isAdvanced: Boolean
        get() = this == POINTING_TRIPLE ||
            this == BOX_LINE_REDUCTION ||
            this == NAKED_TRIPLE ||
            this == HIDDEN_TRIPLE

    companion object {
        fun fromId(id: String): ShopTechnique? = entries.firstOrNull { it.id == id }
    }
}

/**
 * One handpicked, precomputed Puzzle Shop challenge.
 *
 * [grid] and [solution] are immutable 81-character digit strings (0 = empty).
 * The puzzle is stored verbatim — never regenerated at runtime — so its
 * identity, difficulty evidence and technique coverage stay exactly as
 * validated. The solution lives here only so the existing game session can
 * judge entries; it is never used to produce a hint.
 */
data class ShopPuzzle(
    val id: String,
    val title: String,
    val difficulty: Difficulty,
    val description: String,
    val grid: String,
    val solution: String,
    val techniques: List<ShopTechnique>,
    val complexity: Int? = null
) {
    init {
        require(id.isNotBlank()) { "A shop puzzle needs a stable id." }
        require(title.isNotBlank()) { "A shop puzzle needs a title." }
        require(description.isNotBlank()) { "A shop puzzle needs a description." }
        require(grid.length == SudokuBoard.CELL_COUNT) {
            "A shop puzzle grid must contain exactly 81 digits."
        }
        require(solution.length == SudokuBoard.CELL_COUNT) {
            "A shop puzzle solution must contain exactly 81 digits."
        }
        require(techniques.isNotEmpty()) { "Document at least one used technique." }
        require(techniques.distinct().size == techniques.size) {
            "Technique tags must be unique."
        }
    }

    val clues: Int get() = grid.count { it in '1'..'9' }

    val advancedTechniques: List<ShopTechnique>
        get() = techniques.filter { it.isAdvanced }

    /**
     * Builds the domain puzzle consumed by the existing game/session flow.
     *
     * `sourceId = 0`, no level and no daily date keep shop play completely
     * separate from stored level and daily puzzles; the shop session key is
     * derived from the givens instead.
     */
    fun toPuzzle(): SudokuPuzzle = SudokuPuzzle(
        sourceId = 0,
        initial = SudokuBoard.fromGridString(grid),
        solution = SudokuBoard.fromGridString(solution),
        difficulty = difficulty,
        level = null,
        dailyDate = null
    )
}
