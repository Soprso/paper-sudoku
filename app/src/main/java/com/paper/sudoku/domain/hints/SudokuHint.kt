package com.paper.sudoku.domain.hints

import com.paper.sudoku.domain.model.Difficulty

/**
 * Pure, UI-independent models for the educational hint system.
 *
 * A hint is only ever produced from a verified logical deduction on the
 * player's current board. Nothing here knows about Compose, Android or the
 * database, so the engine can be reasoned about (and tested) on the JVM.
 */

/** The logical technique that produced a hint. */
enum class HintTechnique(val displayName: String) {
    LAST_REMAINING_CELL("Last Remaining Cell"),
    NAKED_SINGLE("Naked Single"),
    HIDDEN_SINGLE("Hidden Single"),
    POINTING_PAIR("Pointing Pair"),
    NAKED_PAIR("Naked Pair"),
    HIDDEN_PAIR("Hidden Pair"),
    POINTING_TRIPLE("Pointing Triple"),
    BOX_LINE_REDUCTION("Box-Line Reduction"),
    NAKED_TRIPLE("Naked Triple"),
    HIDDEN_TRIPLE("Hidden Triple"),
    X_WING("X-Wing"),
    SWORDFISH("Swordfish"),
    XY_WING("XY-Wing"),
    MINI_BAND_TRANSFER("Two-row band transfer"),
    MINI_CONTRADICTION("Proof by contradiction");

    val difficulty: Difficulty
        get() = when (this) {
            LAST_REMAINING_CELL, NAKED_SINGLE, HIDDEN_SINGLE -> Difficulty.EASY
            NAKED_PAIR, HIDDEN_PAIR -> Difficulty.MEDIUM
            POINTING_PAIR, POINTING_TRIPLE, BOX_LINE_REDUCTION, NAKED_TRIPLE,
            HIDDEN_TRIPLE -> Difficulty.HARD
            MINI_BAND_TRANSFER -> Difficulty.HARD
            X_WING, SWORDFISH, XY_WING, MINI_CONTRADICTION -> Difficulty.DIABOLICAL
        }
}

/** The kind of Sudoku unit a deduction refers to. */
enum class HintUnitType {
    ROW,
    COLUMN,
    BOX
}

/**
 * One of the 27 Sudoku units: a row, a column, or a 3×3 box.
 * [index] is zero-based (0..8) for every type.
 */
data class HintUnit(
    val type: HintUnitType,
    val index: Int
) {
    init {
        require(index in 0..8) { "A unit index must be between 0 and 8." }
    }

    /** Human label such as "Row 4", "Column 6" or "Box 5". */
    val title: String
        get() = when (type) {
            HintUnitType.ROW -> "Row ${index + 1}"
            HintUnitType.COLUMN -> "Column ${index + 1}"
            HintUnitType.BOX -> "Box ${index + 1}"
        }

    /** Unit type in prose, e.g. "row" or "3×3 box". */
    val typeLabel: String
        get() = when (type) {
            HintUnitType.ROW -> "row"
            HintUnitType.COLUMN -> "column"
            HintUnitType.BOX -> "3×3 box"
        }

    /** The nine cell indices that make up this unit. */
    val cells: List<Int> = when (type) {
            HintUnitType.ROW -> (0 until 9).map { index * 9 + it }
            HintUnitType.COLUMN -> (0 until 9).map { it * 9 + index }
            HintUnitType.BOX -> {
                val startRow = (index / 3) * 3
                val startCol = (index % 3) * 3
                buildList(9) {
                    for (r in 0 until 3) {
                        for (c in 0 until 3) {
                            add((startRow + r) * 9 + startCol + c)
                        }
                    }
                }
            }
        }

    companion object {
        /** All 27 units in a stable order: rows, then columns, then boxes. */
        fun all(): List<HintUnit> = units
        private val units = buildList(27) {
            for (row in 0..8) add(HintUnit(HintUnitType.ROW, row))
            for (column in 0..8) add(HintUnit(HintUnitType.COLUMN, column))
            for (box in 0..8) add(HintUnit(HintUnitType.BOX, box))
        }

        fun boxOf(index: Int): Int = (index / 9 / 3) * 3 + (index % 9 / 3)
    }
}

/**
 * Text for each progressive hint level. All strings are generated from the
 * deduction's evidence (units, values, exclusions), never hardcoded to a
 * particular puzzle.
 */
data class HintPresentation(
    /** Level 1: a direction without revealing the number or cell. */
    val gentle: String,
    /** Level 2: names the technique and says where to look. */
    val technique: String,
    /** Level 3: points at the target cell and explains the deduction. */
    val reasoning: String,
    /** Level 4: states the answer. */
    val answer: String
) {
    fun textAt(level: Int): String = when (level) {
        1 -> gentle
        2 -> technique
        3 -> reasoning
        4 -> answer
        else -> error("Invalid hint step $level")
    }
}

/**
 * Beginner-friendly display name for a cell index.
 *
 * Internal cell indices are zero-based (0..80) and are kept unchanged for all
 * logic and board identification. Only the player-visible label is converted to
 * the one-based "Row [number], Column [number]" format. This is the single
 * source of truth for user-visible hint coordinates; never inline R/C notation
 * elsewhere in the hint presentation.
 */
fun cellDisplayName(index: Int): String = cellDisplayName(index, 9)

fun cellDisplayName(index: Int, size: Int): String =
    "Row ${index / size + 1}, Column ${index % size + 1}"

/** Beginner-friendly list of cell names, ordered by row then column. */
fun cellDisplayNames(indices: Collection<Int>): String {
    val ordered = indices.distinct().sorted()
    return when (ordered.size) {
        0 -> "the board"
        1 -> cellDisplayName(ordered.first())
        2 -> "${cellDisplayName(ordered[0])} and ${cellDisplayName(ordered[1])}"
        else -> ordered.dropLast(1).joinToString(", ") { cellDisplayName(it) } +
            ", and " + cellDisplayName(ordered.last())
    }
}

/**
 * One cell and the candidates a deduction removes from it.
 *
 * This is evidence only. It never represents a board mutation or a change to
 * the player's pencil notes.
 */
data class CellElimination(
    val index: Int,
    /** Digits that can be eliminated from this cell. Never empty. */
    val digits: Set<Int>,
    val boardSize: Int = 9
) {
    init {
        require(boardSize in setOf(6, 9, 16) && index in 0 until boardSize * boardSize)
        require(digits.isNotEmpty()) { "An elimination must remove at least one digit." }
        require(digits.all { it in 1..boardSize })
    }
}

/**
 * A verified logical deduction for the current board.
 *
 * A hint is either a [Placement] of one digit in one cell, or an [Elimination]
 * of candidates from one or more cells. Elimination hints deliberately have no
 * target cell and no answer; they must never invent one.
 *
 * The stored solution is only used defensively to classify player entries as
 * correct/incorrect and to verify a deduction. It is never the source of an
 * answer or elimination.
 */
sealed interface SudokuHint {
    val technique: HintTechnique

    /** Units the player should examine, when the technique has any. */
    val focusUnits: List<HintUnit>

    /** Cells of the focus units, for board highlighting. */
    val focusIndices: Set<Int>

    /** Cells that form the logical pattern, when applicable. */
    val patternIndices: Set<Int>

    /** Short beginner-friendly target summary for the reasoning step. */
    val targetLabel: String

    val presentation: HintPresentation

    /**
     * A deduction that identifies one empty cell and its correct number.
     */
    data class Placement(
        override val technique: HintTechnique,
        val targetIndex: Int,
        val answer: Int,
        /** Mathematically valid candidates for the target cell. */
        val candidates: Set<Int>,
        override val focusUnits: List<HintUnit>,
        override val focusIndices: Set<Int>,
        override val patternIndices: Set<Int> = emptySet(),
        override val presentation: HintPresentation,
        val boardSize: Int = 9
    ) : SudokuHint {
        val row: Int get() = targetIndex / boardSize + 1
        val column: Int get() = targetIndex % boardSize + 1
        val cellName: String get() = "Row $row, Column $column"
        override val targetLabel: String get() = cellName
    }

    /**
     * A deduction that removes candidates from one or more empty cells.
     *
     * [candidateEvidence] is the mathematical candidate set for each affected
     * cell at the time of the deduction. It is evidence only and is never
     * written back to the board or the player's notes.
     */
    data class Elimination(
        override val technique: HintTechnique,
        val eliminations: List<CellElimination>,
        val candidateEvidence: Map<Int, Set<Int>>,
        override val focusUnits: List<HintUnit>,
        override val focusIndices: Set<Int>,
        override val patternIndices: Set<Int>,
        override val presentation: HintPresentation,
        override val targetLabel: String = cellDisplayNames(
            eliminations.map { it.index }
        ),
        val patternDigits: Set<Int> = emptySet(),
        val pivot: Int? = null,
        val boardSize: Int = 9
    ) : SudokuHint {
        init {
            require(eliminations.isNotEmpty()) {
                "An elimination hint needs at least one elimination."
            }
        }

        /** Cells where at least one candidate can be removed. */
        val eliminationIndices: Set<Int> get() = eliminations.map { it.index }.toSet()

        /** Beginner-friendly per-cell list of the candidates being removed. */
        val eliminationSummary: String
            get() = if (boardSize == 9) eliminationSentence(eliminations) else presentation.answer
    }
}

/** "2", "2 and 7", or "2, 5 and 9" — used inside hint explanations. */
fun formatDigitList(digits: List<Int>): String = when (digits.size) {
    0 -> "no digits"
    1 -> digits.first().toString()
    2 -> "${digits[0]} and ${digits[1]}"
    else -> digits.dropLast(1).joinToString(", ") + " and " + digits.last()
}

/** "candidate 5" or "candidates 4 and 5" — keeps placement and candidate wording distinct. */
fun candidateLabel(digits: Collection<Int>): String {
    val ordered = digits.distinct().sorted()
    return when (ordered.size) {
        0 -> "no candidates"
        1 -> "candidate ${ordered.first()}"
        else -> "candidates ${formatDigitList(ordered)}"
    }
}

/**
 * One exact clause per affected cell, for example:
 * "Remove candidate 5 from Row 1, Column 4; remove candidates 4 and 5 from Row 1, Column 7."
 *
 * A clause only ever mentions digits that are actually candidates in that cell.
 */
fun eliminationSentence(eliminations: List<CellElimination>): String =
    eliminations.joinToString("; ") { elimination ->
        "Remove ${candidateLabel(elimination.digits)} from " +
            cellDisplayName(elimination.index)
    } + "."

/** Why a hint could not be produced. Each state is distinct and honest. */
enum class HintUnavailableReason {
    /** The puzzle is already solved. */
    BOARD_COMPLETED,
    /** Every cell is filled, but the board does not match the solution. */
    BOARD_FULL_WITH_ERRORS,
    /** A row, column or box contains duplicate numbers. */
    CONFLICTING_ENTRIES,
    INCORRECT_ENTRY,
    /** The board is valid and unfinished, but no supported technique applies. */
    NO_DEDUCTION
}

sealed interface HintResult {
    data class HintAvailable(val hint: SudokuHint) : HintResult

    data class Unavailable(
        val reason: HintUnavailableReason,
        val message: String
    ) : HintResult
}

/**
 * The logical view of the current game state.
 *
 * [values] is the board as displayed. [solution] is used only to decide which
 * player entries are trustworthy Sudoku constraints: correct entries and givens
 * constrain candidates, while incorrect entries do not (and can never be the
 * target of a deduction). Pencil notes are deliberately not part of the engine.
 */
data class HintBoard(
    val values: List<Int>,
    val solution: List<Int>,
    val givenIndices: Set<Int> = emptySet()
) : HintPosition {
    init {
        require(values.size == 81) { "A hint board needs 81 values." }
        require(solution.size == 81) { "A hint board needs an 81-cell solution." }
    }

    fun isGiven(index: Int): Boolean = index in givenIndices

    fun isFilled(index: Int): Boolean = values[index] != 0

    /** A given, a correct player entry or a hint-filled cell. */
    fun isTrusted(index: Int): Boolean = isFilled(index) && values[index] == solution[index]

    fun isIncorrect(index: Int): Boolean = isFilled(index) && values[index] != solution[index]

    val emptyIndices: List<Int>
        get() = values.indices.filter { values[it] == 0 }

    val incorrectIndices: List<Int>
        get() = values.indices.filter { isIncorrect(it) }

    val isFull: Boolean
        get() = values.none { it == 0 }

    fun isSolved(): Boolean = values == solution
}

/** Immutable identity of the position that a progressive hint was computed for. */
interface HintPosition
