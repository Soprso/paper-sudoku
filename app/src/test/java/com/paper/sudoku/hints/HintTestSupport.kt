package com.paper.sudoku.hints

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import org.junit.Assert.assertTrue

internal object HintTestSupport {

    const val SOLVED: String = TestPuzzles.SOLVED

    // Naked Pair fixtures (no Stage 1 deduction is available in these boards).
    const val NAKED_PAIR_ROW =
        "500600000070195300108040507059001420000000000000004050000000000087400630345006070"
    const val NAKED_PAIR_COLUMN =
        "504000900600095000090300007800000420400003700010024006960507084000000000045286009"
    const val NAKED_PAIR_BOX =
        "534070912600195340100300060800001003006003000010000800901500200080009000000000000"
    const val NAKED_PAIR_NO_EFFECT_ROW =
        "504608910672195348198302567859761020406053701003924856961537080207419600345086079"

    // Hidden Pair fixtures (no Stage 1 deduction is available in these boards).
    const val HIDDEN_PAIR_ROW =
        "000070010670005040100000507800000403006003090003920056060530084000400005300280000"
    const val HIDDEN_PAIR_COLUMN =
        "030600910000090000098002507000000403020050791710000000000007204000010000305206109"
    const val HIDDEN_PAIR_BOX =
        "534670010000000040090340567800700020000803791710024000000000000080000600300080100"

    // Row 1 has three empty cells, all with the same three candidates.
    const val THREE_CANDIDATE_ROW =
        "500678012670195008100340067850061023426853001700924050961537284287419635305286170"

    // Row 1 has two two-candidate cells with different candidate sets.
    const val DIFFERENT_SETS_ROW =
        "034078012072100348098302007859060403426853791010024856961007084287400635345206179"

    fun board(
        values: String,
        solution: String = SOLVED,
        givens: Set<Int> = emptySet()
    ): HintBoard = HintBoard(
        values = values.map { it - '0' },
        solution = solution.map { it - '0' },
        givenIndices = givens
    )

    fun solvedWithEmpty(vararg indices: Int): String {
        val chars = SOLVED.toCharArray()
        indices.forEach { chars[it] = '0' }
        return String(chars)
    }

    fun available(result: HintResult): SudokuHint {
        assertTrue("Expected an available hint but was $result", result is HintResult.HintAvailable)
        return (result as HintResult.HintAvailable).hint
    }

    fun placement(result: HintResult): SudokuHint.Placement =
        available(result) as SudokuHint.Placement

    fun elimination(result: HintResult): SudokuHint.Elimination =
        available(result) as SudokuHint.Elimination

    fun identity(
        puzzleKey: String = "pair-session",
        difficulty: String = "EASY"
    ): com.paper.sudoku.domain.hints.HintSessionIdentity =
        com.paper.sudoku.domain.hints.HintSessionIdentity(
            puzzleKey = puzzleKey,
            difficulty = difficulty
        )
}
