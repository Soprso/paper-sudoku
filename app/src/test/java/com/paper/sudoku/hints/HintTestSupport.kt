package com.paper.sudoku.hints

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import org.junit.Assert.assertTrue

internal object HintTestSupport {

    const val SOLVED: String = TestPuzzles.SOLVED
    const val EASY_PUZZLE: String = TestPuzzles.EASY_PUZZLE

    // Naked Pair fixtures (no Stage 1 deduction is available in these boards).
    // NP row: row 0, cells 0 and 2 with digits {4,5}, eliminates from cells 3,5,6,7
    const val NAKED_PAIR_ROW =
        "030070002672100008198040000809700020020000000710020856901037080087410000040000000"
    // NP column: column 6, cells 69 and 78 with digits {6,1}, eliminates from cell 33
    const val NAKED_PAIR_COLUMN =
        "000000900670105000100040560000060000420000790700024850900000284000400035340080079"
    // NP box: box 7, cells 58 and 76 with digits {3,8}, eliminates from cells 59,68,75,77
    const val NAKED_PAIR_BOX =
        "004070002670095300000340060059060020400053090000020850061500000207410635040000000"
    const val NAKED_PAIR_NO_EFFECT_ROW =
        "504608910672195348198302567859761020406053701003924856961537080207419600345086079"

    // Hidden Pair fixtures (no Stage 1 deduction is available in these boards).
    // HP row: row 9 (index 8), cells 73 and 74 with digits {4,5},
    // eliminating {1,9} and {1,7,9} from those two cells.
    const val HIDDEN_PAIR_ROW =
        "000070010670005040100000507800000403006003090003920056060530084000400005300280000"
    // HP column: column 5 (index 4), cells 31 and 49 with digits {2,6},
    // eliminating {7,8} and {3,4,8} from those two cells.
    const val HIDDEN_PAIR_COLUMN =
        "030600910000090000098002507050000403020050791710000000961007204200010000305206109"
    // HP box: box 4 (index 3), cells 29 and 47 with digits {3,9}, eliminating
    // {5,6} from each. This board also contains a Pointing Pair, which has a
    // higher priority than a Hidden Pair, so it is asserted through
    // HiddenPairDetector.findInUnit rather than the engine's priority chain.
    const val HIDDEN_PAIR_BOX =
        "534670010000000040090340567800700020000803791710024000000000000080000600300080100"

    // Row 1 has three empty cells, all with the same three candidates.
    const val THREE_CANDIDATE_ROW =
        "500678012670195008100340067850061023426853001700924050961537284287419635305286170"

    // Row 1 has two two-candidate cells with different candidate sets.
    const val DIFFERENT_SETS_ROW =
        "034078012072100348098302007859060403426853791010024856961007084287400635345206179"

    // Pointing Pair fixtures (no Stage 1 deduction is available in these boards).
    // Pointing Pair Row: In box 0, digit 9 appears only in cells 18 and 19 (row 2).
    // This allows eliminating 9 from row 2 outside box 0 (cells 22, 24, 25, 26).
    const val POINTING_PAIR_ROW =
        "530608010670105300000002000009000403020000000703904000000000284207009635045006070"

    // Pointing Pair Column: In box 0, digit 3 appears only in cells 1 and 10 (column 1).
    // This allows eliminating 3 from column 1 outside box 0 (cells 28, 46, 55, 73).
    const val POINTING_PAIR_COLUMN =
        "504608000602090048090342560009000000026053790700900006900007200000409035000000070"

    // Phase 4 fixtures. All values are subsets of the verified solution, so the
    // detector tests only exercise candidate logic, not recovery from errors.
    //
    // Pointing Triple row: box 9 (index 8), digit 7 at cells 78, 79, 80,
    // eliminating 7 from cells 76 and 77.
    const val POINTING_TRIPLE_ROW =
        "530600900000005048000000060800700023000003000700900856061000284087000630300200000"
    // Pointing Triple column: box 5 (index 4), digit 4 at cells 32, 41, 50,
    // eliminating 4 from cell 23.
    const val POINTING_TRIPLE_COLUMN =
        "004008000602005348000300500800060000026050000000020050001530280280409000040000100"

    // Box-Line Reduction row: row 1 (index 0), digit 4 at cells 0 and 2,
    // eliminating 4 from cell 20.
    const val BOX_LINE_REDUCTION_ROW =
        "030670912070105340190000007050000000026853001010004000901500280207000035300206009"
    // Box-Line Reduction column: column 4 (index 3), digit 1 at cells 3 and 12,
    // eliminating 1 from cells 4, 5, 22 and 23.
    const val BOX_LINE_REDUCTION_COLUMN =
        "000000900070095040008300507000700400020000701010924050000500004080400035005280009"

    // Naked Triple row: row 4 (index 3), cells 27, 34 and 35 with digits {2,3,8},
    // eliminating 8 from cell 28 and {2,8} from cell 31.
    const val NAKED_TRIPLE_ROW =
        "530070900600105040098342507009701400026053790010900056061000080007409600040206170"
    // Naked Triple column: column 6 (index 5), cells 14, 50 and 77 with digits {4,5,6},
    // eliminating {4,6} from cell 68.
    const val NAKED_TRIPLE_COLUMN =
        "530008000070090348008342500059061420006803791703920800001007080007010035305200179"
    // Naked Triple box: box 4 (index 3), cells 27, 36 and 45 with digits {4,7,8},
    // eliminating {4,8} from cell 29 and 8 from cell 47.
    const val NAKED_TRIPLE_BOX = BOX_LINE_REDUCTION_ROW

    // Hidden Triple row: row 3 (index 2), digits {2,4,8} at cells 20, 22 and 23,
    // eliminating {5,6}, {5,6,7} and {5,6} respectively.
    const val HIDDEN_TRIPLE_ROW =
        "000000002002000048190300000050700400000800701000000800000037200207010000000080000"
    // Hidden Triple column: column 8 (index 7), digits {2,5,6} at cells 25, 34 and 52,
    // eliminating {7,9} from cells 34 and 52.
    const val HIDDEN_TRIPLE_COLUMN = BOX_LINE_REDUCTION_ROW
    // Hidden Triple box: box 5 (index 4), digits {1,2,6} at cells 31, 32 and 49,
    // eliminating 9 from cell 31, {7,9} from cell 32 and 9 from cell 49.
    const val HIDDEN_TRIPLE_BOX = BOX_LINE_REDUCTION_ROW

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
