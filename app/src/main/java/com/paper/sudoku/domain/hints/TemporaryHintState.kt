package com.paper.sudoku.domain.hints

/**
 * Stable identity for one in-memory hint conversation.
 *
 * [puzzleKey] is the caller's stable puzzle/session key. [difficulty] is kept
 * explicit so a temporary state can never leak into a puzzle of another
 * difficulty even if a numeric puzzle id is reused.
 */
data class HintSessionIdentity(
    val puzzleKey: String,
    val difficulty: String,
    val level: Int? = null,
    val dailyDate: String? = null
) {
    init {
        require(puzzleKey.isNotBlank()) { "A hint session needs a puzzle key." }
        require(difficulty.isNotBlank()) { "A hint session needs a difficulty." }
    }
}

/**
 * In-memory-only logical candidates that a hint conversation has already
 * established but the player has not necessarily written down.
 *
 * [SudokuCandidateAnalyzer] consumes [eliminatedCandidates] for the next hint,
 * but the state is never written to the board, the player's pencil notes, Room
 * or DataStore.
 *
 * Lifecycle contract:
 *  - create with [start] when a puzzle/session is loaded;
 *  - use only while [matches] the current identity and board values;
 *  - discard the whole state when the puzzle changes, restarts, completes, or
 *    the game session ends;
 *  - call [cleared] when only the accumulated eliminations should be dropped;
 *  - never persist it in Room or DataStore.
 */
class TemporaryHintState private constructor(
    val identity: HintSessionIdentity,
    boardValues: List<Int>,
    eliminations: Map<Int, Set<Int>>
) {

    /** Immutable copy of the board against which these eliminations were derived. */
    val boardValues: List<Int> = boardValues.toList()

    /** Temporary eliminated digits per empty cell. Never written to the board. */
    val eliminatedCandidates: Map<Int, Set<Int>> = buildMap {
        eliminations.forEach { (index, digits) -> put(index, digits.toSet()) }
    }

    init {
        require(this.boardValues.size == 81) { "A temporary hint state needs 81 board values." }
        require(this.boardValues.all { it in 0..9 }) {
            "Temporary hint board values must be between 0 and 9."
        }
        require(this.eliminatedCandidates.keys.all { it in 0 until 81 }) {
            "Temporary elimination indices must be between 0 and 80."
        }
        require(this.eliminatedCandidates.all { (index, digits) ->
            this.boardValues[index] == 0 && digits.isNotEmpty() && digits.all { it in 1..9 }
        }) {
            "Temporary eliminations must target empty cells with valid digits."
        }
    }

    /** True when this state still belongs to the given puzzle and board. */
    fun matches(identity: HintSessionIdentity, boardValues: List<Int>): Boolean =
        this.identity == identity && this.boardValues == boardValues

    /** A proven placement only narrows the solution space. Keep earlier proofs
     * for other cells, but discard everything on an edit, undo or puzzle switch. */
    fun afterPlacement(
        identity: HintSessionIdentity, board: HintBoard, placement: SudokuHint.Placement
    ): TemporaryHintState? {
        val target = placement.targetIndex
        if (this.identity != identity || target !in 0..80 || boardValues[target] != 0 ||
            board.values[target] != placement.answer || !board.isTrusted(target) ||
            boardValues.indices.any { it != target && boardValues[it] != board.values[it] }
        ) return null
        return TemporaryHintState(identity, board.values, eliminatedCandidates - target)
    }

    /**
     * Returns a new state with [digits] added to [index]'s temporary
     * eliminations. The receiver is unchanged.
     */
    fun withElimination(index: Int, digits: Set<Int>): TemporaryHintState {
        require(index in 0 until 81) { "An elimination cell index must be between 0 and 80." }
        require(digits.isNotEmpty()) { "An elimination must remove at least one digit." }
        require(digits.all { it in 1..9 }) { "Elimination digits must be between 1 and 9." }
        require(this.boardValues[index] == 0) { "Eliminations can only target empty cells." }

        val updated = buildMap {
            eliminatedCandidates.forEach { (cell, existing) -> put(cell, existing) }
            put(index, eliminatedCandidates[index].orEmpty() + digits)
        }
        return TemporaryHintState(identity, this.boardValues, updated)
    }

    /** Drops accumulated eliminations but keeps the same puzzle/board identity. */
    fun cleared(): TemporaryHintState =
        TemporaryHintState(identity, boardValues, emptyMap())

    companion object {
        /** Starts an empty temporary state for a loaded puzzle/session. */
        fun start(
            identity: HintSessionIdentity,
            boardValues: List<Int>
        ): TemporaryHintState = TemporaryHintState(identity, boardValues, emptyMap())
    }
}

/**
 * Applies a verified elimination hint to a [TemporaryHintState].
 *
 * Returns the updated state, or null when nothing can be applied: the state
 * belongs to another board, the deduction is already present, or every digit
 * has stopped being a real candidate. The verified solution digit is never
 * removed. This is the single place the UI and tests need to use; it can never
 * touch the board or the player's notes.
 */
object EliminationHintApplier {

    fun apply(
        board: HintBoard,
        state: TemporaryHintState,
        hint: SudokuHint.Elimination
    ): TemporaryHintState? {
        if (!state.matches(state.identity, board.values)) return null

        // Validate against one immutable candidate snapshot. Never apply just part
        // of an old deduction after another step has changed its premises.
        val analyzer = SudokuCandidateAnalyzer(board, state.eliminatedCandidates)
        if (!SudokuHintVerification.verifyEliminationStructure(board, analyzer, hint.eliminations) ||
            !SudokuHintVerification.verifyEliminationSolution(board, hint.eliminations) ||
            (hint.patternIndices + hint.eliminationIndices).any {
                analyzer.candidates(it) != hint.candidateEvidence[it]
            }
        ) return null
        return hint.eliminations.fold(state) { updated, removal ->
            updated.withElimination(removal.index, removal.digits)
        }
    }
}
