package com.paper.sudoku.domain.game

import com.paper.sudoku.domain.engine.SudokuValidator
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameMove
import com.paper.sudoku.domain.model.GameSnapshot
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.domain.model.SudokuPuzzle
import com.paper.sudoku.domain.model.ScoreBreakdown
import java.util.UUID

enum class ScoreEventType {
    CORRECT_ENTRY,
    ROW_COMPLETION,
    COLUMN_COMPLETION,
    SUBGRID_COMPLETION,
    PUZZLE_COMPLETION
}

data class ScoreEvent(
    val id: String,
    val puzzleId: String,
    val amount: Int,
    val type: ScoreEventType,
    val sourceCell: Int? = null,
    val structureIndex: Int? = null
)

data class MoveOutcome(
    val changed: Boolean = false,
    val mistakeAdded: Boolean = false,
    val completed: Boolean = false,
    val outOfMistakes: Boolean = false,
    val scoreEarned: Int = 0,
    val completedRows: Set<Int> = emptySet(),
    val completedColumns: Set<Int> = emptySet(),
    val completedSubgrids: Set<Int> = emptySet(),
    val scoreEvents: List<ScoreEvent> = emptyList(),
    /**
     * Set (with the cell index) when the move was rejected because it touched
     * a locked cell, so the UI can explain why nothing happened.
     */
    val lockedCellBlocked: Int? = null
)

/**
 * Pure gameplay state machine. All UI interactions (except the timer, which is a
 * presentation concern) are implemented here and can be tested on the JVM.
 */
class SudokuGameSession(
    val puzzle: SudokuPuzzle,
    restoredSnapshot: GameSnapshot? = null,
    override var mistakeLimit: Int = 3,
    override var autoRemoveConflictingNotes: Boolean = true,
    mode: GameMode = GameMode.LEVEL
) : PlaySession {
    private val values = IntArray(SudokuBoard.CELL_COUNT)
    private val notes = HashMap<Int, MutableSet<Int>>()
    private val hinted = mutableSetOf<Int>()
    private val history = ArrayDeque<GameMove>()

    // Cells whose accepted correct values are locked in place. The lock is an
    // explicit, persisted set (not derived from the current values) so that
    // undo can never silently unlock a cell the player already earned.
    private val locked = mutableSetOf<Int>()

    private var mistakes = 0
    private var hintsUsed = 0
    private var fastPencilUses = restoredSnapshot?.fastPencilUses?.coerceAtLeast(0) ?: 0
    private val pencilAllowance = if ((mode == GameMode.LEVEL || mode == GameMode.REPLAY) &&
        puzzle.dailyDate == null && puzzle.level != null &&
        (puzzle.difficulty == Difficulty.EASY || puzzle.difficulty == Difficulty.MEDIUM)
    ) RewardedHintAllowance(restoredBonus = restoredSnapshot?.fastPencilBonus == true) else null

    val fastPencilAllowance: HintAllowanceUi?
        get() = pencilAllowance?.takeIf { isInProgress }?.snapshot(fastPencilUses)
    private var status = GameStatus.IN_PROGRESS
    private var score = 0
    private var scoreBreakdown = ScoreBreakdown()
    private val completedRows = mutableSetOf<Int>()
    private val completedColumns = mutableSetOf<Int>()
    private val completedSubgrids = mutableSetOf<Int>()
    // Cells that have already earned entry points, so erasing and re-entering a
    // correct value cannot farm points.
    private val scoredCells = mutableSetOf<Int>()

    override var selectedIndex: Int? = null
        private set

    val isInProgress: Boolean get() = status == GameStatus.IN_PROGRESS
    override val canUndo: Boolean get() = history.isNotEmpty() && status == GameStatus.IN_PROGRESS
    val currentMistakes: Int get() = mistakes
    val currentHintsUsed: Int get() = hintsUsed
    override val currentStatus: GameStatus get() = status
    override val currentScore: Int get() = score

    init {
        for (index in 0 until SudokuBoard.CELL_COUNT) {
            values[index] = if (puzzle.isGiven(index)) {
                puzzle.initial[index]
            } else {
                restoredSnapshot?.grid?.get(index) ?: 0
            }
        }

        if (restoredSnapshot != null) {
            if (restoredSnapshot.puzzle.solution != puzzle.solution) {
                throw IllegalArgumentException("Restored snapshot belongs to another puzzle.")
            }
            restoredSnapshot.notes.forEach { (index, digits) ->
                if (index in 0 until 81 && values[index] == 0 && !puzzle.isGiven(index)) {
                    val sanitized = digits.filter { it in 1..9 }.toSet()
                    if (sanitized.isNotEmpty()) notes[index] = sanitized.toMutableSet()
                }
            }
            restoredSnapshot.hintedIndices.forEach { index ->
                if (index in 0 until 81 && !puzzle.isGiven(index) &&
                    values[index] == puzzle.solution[index]
                ) {
                    hinted.add(index)
                }
            }
            // Locked cells only: a lock belongs to a non-given, non-hinted
            // cell that still holds its accepted correct value.
            restoredSnapshot.lockedIndices.forEach { index ->
                if (index in 0 until 81 && !puzzle.isGiven(index) && index !in hinted &&
                    values[index] == puzzle.solution[index]
                ) {
                    locked.add(index)
                }
            }
            // Reconstruct which cells already earned entry points. A correct,
            // non-given, non-hinted cell can only have been filled by the player.
            for (index in 0 until SudokuBoard.CELL_COUNT) {
                if (!puzzle.isGiven(index) && index !in hinted &&
                    values[index] == puzzle.solution[index]
                ) {
                    scoredCells.add(index)
                }
            }
            mistakes = restoredSnapshot.mistakes.coerceAtLeast(0)
            hintsUsed = restoredSnapshot.hintsUsed.coerceAtLeast(0)
            status = restoredSnapshot.status
            score = restoredSnapshot.score
            scoreBreakdown = restoredSnapshot.scoreBreakdown
            initializeCompletedUnits()
            normalizeStatusAfterRestore()
        }
    }

    override fun selectCell(index: Int?) {
        selectedIndex = index?.takeIf { it in 0 until 81 }
    }

    override fun togglePencilNote(digit: Int): MoveOutcome {
        if (digit !in 1..9 || status != GameStatus.IN_PROGRESS) return MoveOutcome()
        val index = selectedIndex ?: return MoveOutcome()
        if (puzzle.isGiven(index) || index in hinted) return MoveOutcome()
        if (index in locked) return MoveOutcome(lockedCellBlocked = index)
        if (values[index] != 0) return MoveOutcome()

        val previous = notes[index]?.toSet().orEmpty()
        val updated = previous.toMutableSet()
        if (!updated.add(digit)) updated.remove(digit)
        if (updated.isEmpty()) notes.remove(index) else notes[index] = updated
        history.addLast(GameMove.NotesChanged(index, previous))
        return MoveOutcome(changed = true)
    }

    // Use every displayed value, including incorrect entries. The Hint analyzer
    // intentionally ignores some of those, so it isn't the rule for pencil marks.
    private fun additions(index: Int): Set<Int> {
        if (values[index] != 0 || puzzle.isGiven(index) || index in locked || index in hinted) return emptySet()
        val present = SudokuBoard.peers(index).mapTo(mutableSetOf()) { values[it] }
        return (1..9).filterTo(linkedSetOf()) { it !in present && notes[index]?.contains(it) != true }
    }

    fun hasMissingCandidates() = fastPencilAllowance != null && values.indices.any { additions(it).isNotEmpty() }

    fun fastPencil(): MoveOutcome {
        val allowance = fastPencilAllowance ?: return MoveOutcome()
        if (allowance.requiresReward) return MoveOutcome()
        val changes = values.indices.associateWith(::additions).filterValues { it.isNotEmpty() }
        if (changes.isEmpty()) return MoveOutcome()
        if (allowance.freeHintsExhausted && pencilAllowance?.consumeBonusHint() != true) return MoveOutcome()
        changes.forEach { (index, digits) -> notes.getOrPut(index) { mutableSetOf() }.addAll(digits) }
        history.addLast(GameMove.CandidatesAdded(selectedIndex, changes))
        fastPencilUses++
        return MoveOutcome(changed = true)
    }

    /** Only one ad can be active. A dismissal without an earned callback is final. */
    fun beginFastPencilAd(): FastPencilAd? {
        val allowance = pencilAllowance ?: return null
        if (!allowance.requiresReward(fastPencilUses) || !hasMissingCandidates() || !allowance.beginAd()) return null
        return FastPencilAd(allowance)
    }

    class FastPencilAd internal constructor(private val allowance: RewardedHintAllowance) {
        private var closed = false
        private var rewardConfirmed = false

        fun earned() {
            if (!closed) rewardConfirmed = true
        }

        fun close(failed: Boolean = false): Boolean {
            if (closed) return false
            closed = true
            if (!failed && rewardConfirmed) allowance.onRewardEarned()
            if (!failed && allowance.onAdClosed()) return true
            allowance.reset()
            return false
        }
    }

    override fun enterValue(digit: Int): MoveOutcome {
        if (digit !in 1..9 || status != GameStatus.IN_PROGRESS) return MoveOutcome()
        val index = selectedIndex ?: return MoveOutcome()
        if (puzzle.isGiven(index) || index in hinted) return MoveOutcome()
        // A locked cell is never re-entered, re-noted, or erased; every attempt
        // is reported so the UI can explain the block.
        if (index in locked) return MoveOutcome(lockedCellBlocked = index)
        if (values[index] == digit) return MoveOutcome()

        val previousValue = values[index]
        val previousNotes = notes[index]?.toSet().orEmpty()
        val mistakesBefore = mistakes
        val scoreBreakdownBefore = scoreBreakdown
        val peerNotesBefore = LinkedHashMap<Int, Set<Int>>()

        values[index] = digit
        notes.remove(index)
        if (autoRemoveConflictingNotes) {
            for (peer in SudokuBoard.peers(index)) {
                val peerNotes = notes[peer] ?: continue
                if (digit in peerNotes) {
                    peerNotesBefore[peer] = peerNotes.toSet()
                    peerNotes.remove(digit)
                    if (peerNotes.isEmpty()) notes.remove(peer)
                }
            }
        }

        history.addLast(
            GameMove.ValuePlaced(
                index = index,
                value = digit,
                previousValue = previousValue,
                previousNotes = previousNotes,
                peerNotesBefore = peerNotesBefore,
                mistakesBefore = mistakesBefore,
                scoreBefore = score,
                scoreBreakdownBefore = scoreBreakdownBefore
            )
        )

        val wrong = digit != puzzle.solution[index]
        if (wrong) mistakes++

        // Calculate scoring
        var scoreEarned = 0
        val scoreEvents = mutableListOf<ScoreEvent>()
        var newRows = emptySet<Int>()
        var newColumns = emptySet<Int>()
        var newSubgrids = emptySet<Int>()

        if (!wrong) {
            // An accepted correct value is locked in place immediately: it can
            // no longer be edited, erased, noted, or undone, and it survives
            // across sessions.
            locked.add(index)
            // Points for the first correct entry in this cell only.
            if (scoredCells.add(index)) {
                scoreEarned += ScoringConfig.CORRECT_ENTRY
                scoreBreakdown = scoreBreakdown.copy(
                    manualEntryPoints = scoreBreakdown.manualEntryPoints + ScoringConfig.CORRECT_ENTRY
                )
                scoreEvents += scoreEvent(ScoringConfig.CORRECT_ENTRY, ScoreEventType.CORRECT_ENTRY, cell = index)
            }

            // Check for newly completed rows, columns, subgrids
            val (rows, columns, subgrids) = checkNewlyCompleted(index)
            newRows = rows
            newColumns = columns
            newSubgrids = subgrids

            completedRows.addAll(newRows)
            completedColumns.addAll(newColumns)
            completedSubgrids.addAll(newSubgrids)

            val eligibleRows = newRows.filterNot(::rowContainsHint)
            val eligibleColumns = newColumns.filterNot(::columnContainsHint)
            val eligibleBoxes = newSubgrids.filterNot(::subgridContainsHint)
            scoreEarned += eligibleRows.size * ScoringConfig.ROW_COMPLETION
            scoreEarned += eligibleColumns.size * ScoringConfig.COLUMN_COMPLETION
            scoreEarned += eligibleBoxes.size * ScoringConfig.SUBGRID_COMPLETION
            scoreBreakdown = scoreBreakdown.copy(
                rowBonusPoints = scoreBreakdown.rowBonusPoints + eligibleRows.size * ScoringConfig.ROW_COMPLETION,
                columnBonusPoints = scoreBreakdown.columnBonusPoints + eligibleColumns.size * ScoringConfig.COLUMN_COMPLETION,
                boxBonusPoints = scoreBreakdown.boxBonusPoints + eligibleBoxes.size * ScoringConfig.SUBGRID_COMPLETION
            )
            eligibleRows.forEach { scoreEvents += scoreEvent(ScoringConfig.ROW_COMPLETION, ScoreEventType.ROW_COMPLETION, structure = it) }
            eligibleColumns.forEach { scoreEvents += scoreEvent(ScoringConfig.COLUMN_COMPLETION, ScoreEventType.COLUMN_COMPLETION, structure = it) }
            eligibleBoxes.forEach { scoreEvents += scoreEvent(ScoringConfig.SUBGRID_COMPLETION, ScoreEventType.SUBGRID_COMPLETION, structure = it) }
        }

        val completedNow = checkForCompletion()
        if (completedNow && !wrong) {
            // Bonus for completing the puzzle
            scoreEarned += ScoringConfig.PUZZLE_COMPLETION
            scoreBreakdown = scoreBreakdown.copy(
                puzzleCompletionBonus = scoreBreakdown.puzzleCompletionBonus + ScoringConfig.PUZZLE_COMPLETION
            )
            scoreEvents += scoreEvent(ScoringConfig.PUZZLE_COMPLETION, ScoreEventType.PUZZLE_COMPLETION)
        }

        score += scoreEarned

        val outOfMistakes = !completedNow && mistakeLimit > 0 && mistakes >= mistakeLimit
        if (outOfMistakes) status = GameStatus.FAILED
        if (completedNow) {
            status = GameStatus.COMPLETED
            selectedIndex = null
        }
        return MoveOutcome(
            changed = true,
            mistakeAdded = wrong,
            completed = completedNow,
            outOfMistakes = outOfMistakes,
            scoreEarned = scoreEarned,
            completedRows = newRows,
            completedColumns = newColumns,
            completedSubgrids = newSubgrids,
            scoreEvents = scoreEvents
        )
    }

    override fun eraseSelected(): MoveOutcome {
        if (status != GameStatus.IN_PROGRESS) return MoveOutcome()
        val index = selectedIndex ?: return MoveOutcome()
        if (puzzle.isGiven(index) || index in hinted) return MoveOutcome()
        if (index in locked) return MoveOutcome(lockedCellBlocked = index)
        val previousValue = values[index]
        val previousNotes = notes[index]?.toSet().orEmpty()
        if (previousValue == 0 && previousNotes.isEmpty()) return MoveOutcome()

        values[index] = 0
        notes.remove(index)
        history.addLast(
            GameMove.Erased(
                index = index,
                previousValue = previousValue,
                previousNotes = previousNotes,
                mistakesBefore = mistakes,
                scoreBefore = score,
                scoreBreakdownBefore = scoreBreakdown
            )
        )
        return MoveOutcome(changed = true)
    }

    override fun undo(): MoveOutcome {
        if (status != GameStatus.IN_PROGRESS) return MoveOutcome()
        val move = history.removeLastOrNull() ?: return MoveOutcome()
        when (move) {
            is GameMove.CandidatesAdded -> {
                // Remove only our additions: a later non-undoable hint may
                // already have removed notes or filled one of these cells.
                move.additions.forEach { (index, digits) ->
                    notes[index]?.let {
                        it.removeAll(digits)
                        if (it.isEmpty()) notes.remove(index)
                    }
                }
            }

            is GameMove.ValuePlaced -> {
                // Rewinding this move would clear a locked, accepted value,
                // which is never allowed. Put the move back and report the
                // blocked cell so the UI can explain why undo did nothing.
                if (move.index in locked) {
                    history.addLast(move)
                    return MoveOutcome(lockedCellBlocked = move.index)
                }
                values[move.index] = move.previousValue
                if (move.previousNotes.isEmpty()) notes.remove(move.index)
                else notes[move.index] = move.previousNotes.toMutableSet()
                move.peerNotesBefore.forEach { (index, digits) ->
                    if (digits.isEmpty()) notes.remove(index)
                    else notes[index] = digits.toMutableSet()
                }
                mistakes = move.mistakesBefore
                score = move.scoreBefore
                scoreBreakdown = move.scoreBreakdownBefore
                // Rewinding a placement also rewinds its entry points so the
                // move can be scored again if it is replayed.
                scoredCells.remove(move.index)
            }

            is GameMove.NotesChanged -> {
                if (move.previousNotes.isEmpty()) notes.remove(move.index)
                else notes[move.index] = move.previousNotes.toMutableSet()
            }

            is GameMove.Erased -> {
                values[move.index] = move.previousValue
                if (move.previousNotes.isEmpty()) notes.remove(move.index)
                else notes[move.index] = move.previousNotes.toMutableSet()
                mistakes = move.mistakesBefore
                score = move.scoreBefore
                scoreBreakdown = move.scoreBreakdownBefore
                // Restore the "already scored" marker for a correct value that
                // had earned points before it was erased.
                if (move.previousValue == puzzle.solution[move.index] &&
                    move.index !in hinted
                ) {
                    scoredCells.add(move.index)
                }
            }
        }
        selectedIndex = move.index
        if (status == GameStatus.FAILED) status = GameStatus.IN_PROGRESS
        // Recalculate completed units after undo
        initializeCompletedUnits()
        return MoveOutcome(changed = true)
    }

    override fun useHint(hint: SudokuHint.Placement): MoveOutcome {
        if (status != GameStatus.IN_PROGRESS) return MoveOutcome()
        val target = hint.targetIndex
        val digit = hint.answer
        if (target !in 0..80 || values[target] != 0 || puzzle.isGiven(target) ||
            digit !in hint.candidates || digit != puzzle.solution[target]
        ) return MoveOutcome()

        values[target] = digit
        notes.remove(target)
        hinted.add(target)
        hintsUsed++
        if (autoRemoveConflictingNotes) {
            for (peer in SudokuBoard.peers(target)) {
                val peerNotes = notes[peer] ?: continue
                peerNotes.remove(digit)
                if (peerNotes.isEmpty()) notes.remove(peer)
            }
        }

        // Mark finished units for feedback, excluding every unit containing a hint
        // from manual bonuses. The separate puzzle completion award still applies.
        var scoreEarned = 0
        val scoreEvents = mutableListOf<ScoreEvent>()
        val (rows, columns, subgrids) = checkNewlyCompleted(target)
        completedRows.addAll(rows)
        completedColumns.addAll(columns)
        completedSubgrids.addAll(subgrids)

        val completedNow = checkForCompletion()
        if (completedNow) {
            scoreEarned += ScoringConfig.PUZZLE_COMPLETION
            scoreBreakdown = scoreBreakdown.copy(
                puzzleCompletionBonus = scoreBreakdown.puzzleCompletionBonus + ScoringConfig.PUZZLE_COMPLETION
            )
            scoreEvents += scoreEvent(ScoringConfig.PUZZLE_COMPLETION, ScoreEventType.PUZZLE_COMPLETION)
            status = GameStatus.COMPLETED
            selectedIndex = null
        }
        score += scoreEarned
        return MoveOutcome(
            changed = true,
            completed = completedNow,
            scoreEarned = scoreEarned,
            completedRows = rows,
            completedColumns = columns,
            completedSubgrids = subgrids,
            scoreEvents = scoreEvents
        )
    }

    /**
     * Counts a hint that does not fill a cell, such as a verified Naked Pair or
     * Hidden Pair elimination. It never writes to the board or notes, never
     * awards entry points or completion bonuses, and never adds an undo step.
     */
    fun recordEliminationHint(): MoveOutcome {
        if (status != GameStatus.IN_PROGRESS) return MoveOutcome()
        hintsUsed++
        return MoveOutcome(changed = true)
    }

    override fun conflictIndices(): Set<Int> {
        val board = SudokuBoard.fromValues(values.toList())
        return SudokuValidator.conflictIndices(board)
    }

    override fun incorrectIndices(): Set<Int> = SudokuValidator.incorrectIndices(
        SudokuBoard.fromValues(values.toList()),
        puzzle
    )

    override fun isNumberComplete(digit: Int): Boolean =
        digit in 1..9 && values.count { it == digit } == 9

    override fun snapshot(): GameSnapshot = GameSnapshot(
        puzzle = puzzle,
        grid = values.toList(),
        notes = notes.mapValues { it.value.toSet() },
        hintedIndices = hinted.toSet(),
        lockedIndices = locked.toSet(),
        mistakes = mistakes,
        hintsUsed = hintsUsed,
        fastPencilUses = fastPencilUses,
        fastPencilBonus = pencilAllowance?.bonusHintsAvailable() == 1,
        status = status,
        moveCount = history.size,
        score = score,
        scoreBreakdown = scoreBreakdown
    )

    private fun scoreEvent(
        amount: Int,
        type: ScoreEventType,
        cell: Int? = null,
        structure: Int? = null
    ) = ScoreEvent(
        id = UUID.randomUUID().toString(),
        puzzleId = buildString {
            append(puzzle.sourceId)
            append(':')
            append(puzzle.difficulty.name)
            append(':')
            append(puzzle.level ?: puzzle.dailyDate?.toString().orEmpty())
        },
        amount = amount,
        type = type,
        sourceCell = cell,
        structureIndex = structure
    )

    private fun checkForCompletion(): Boolean {
        for (index in 0 until SudokuBoard.CELL_COUNT) {
            if (values[index] != puzzle.solution[index]) return false
        }
        return true
    }

    private fun rowContainsHint(row: Int): Boolean =
        (0..8).any { col -> row * 9 + col in hinted }

    private fun columnContainsHint(column: Int): Boolean =
        (0..8).any { row -> row * 9 + column in hinted }

    private fun subgridContainsHint(subgrid: Int): Boolean {
        val startRow = (subgrid / 3) * 3
        val startCol = (subgrid % 3) * 3
        return (startRow until startRow + 3).any { row ->
            (startCol until startCol + 3).any { col -> row * 9 + col in hinted }
        }
    }

    /**
     * Checks for newly completed rows, columns, and subgrids after a move.
     * Returns the sets of newly completed units.
     */
    private fun checkNewlyCompleted(index: Int): Triple<Set<Int>, Set<Int>, Set<Int>> {
        val newRows = mutableSetOf<Int>()
        val newColumns = mutableSetOf<Int>()
        val newSubgrids = mutableSetOf<Int>()

        val row = index / 9
        val col = index % 9
        val subgrid = (row / 3) * 3 + (col / 3)

        // Check row completion
        if (row !in completedRows) {
            var rowComplete = true
            for (c in 0..8) {
                val idx = row * 9 + c
                if (values[idx] != puzzle.solution[idx]) {
                    rowComplete = false
                    break
                }
            }
            if (rowComplete) newRows.add(row)
        }

        // Check column completion
        if (col !in completedColumns) {
            var colComplete = true
            for (r in 0..8) {
                val idx = r * 9 + col
                if (values[idx] != puzzle.solution[idx]) {
                    colComplete = false
                    break
                }
            }
            if (colComplete) newColumns.add(col)
        }

        // Check subgrid completion
        if (subgrid !in completedSubgrids) {
            var subgridComplete = true
            val startRow = (subgrid / 3) * 3
            val startCol = (subgrid % 3) * 3
            for (r in startRow until startRow + 3) {
                for (c in startCol until startCol + 3) {
                    val idx = r * 9 + c
                    if (values[idx] != puzzle.solution[idx]) {
                        subgridComplete = false
                        break
                    }
                }
                if (!subgridComplete) break
            }
            if (subgridComplete) newSubgrids.add(subgrid)
        }

        return Triple(newRows, newColumns, newSubgrids)
    }

    /**
     * Initializes the completed units tracking from the current board state.
     * Called during restore to avoid re-awarding bonuses for already-completed units.
     */
    private fun initializeCompletedUnits() {
        completedRows.clear()
        completedColumns.clear()
        completedSubgrids.clear()

        // Check all rows
        for (row in 0..8) {
            var complete = true
            for (col in 0..8) {
                if (values[row * 9 + col] != puzzle.solution[row * 9 + col]) {
                    complete = false
                    break
                }
            }
            if (complete) completedRows.add(row)
        }

        // Check all columns
        for (col in 0..8) {
            var complete = true
            for (row in 0..8) {
                if (values[row * 9 + col] != puzzle.solution[row * 9 + col]) {
                    complete = false
                    break
                }
            }
            if (complete) completedColumns.add(col)
        }

        // Check all subgrids
        for (subgrid in 0..8) {
            var complete = true
            val startRow = (subgrid / 3) * 3
            val startCol = (subgrid % 3) * 3
            for (r in startRow until startRow + 3) {
                for (c in startCol until startCol + 3) {
                    if (values[r * 9 + c] != puzzle.solution[r * 9 + c]) {
                        complete = false
                        break
                    }
                }
                if (!complete) break
            }
            if (complete) completedSubgrids.add(subgrid)
        }
    }

    private fun normalizeStatusAfterRestore() {
        val solved = checkForCompletion()
        if (solved) {
            status = GameStatus.COMPLETED
            selectedIndex = null
        } else if (status == GameStatus.COMPLETED) {
            status = GameStatus.IN_PROGRESS
        }
        if (mistakeLimit > 0 && mistakes >= mistakeLimit && status == GameStatus.IN_PROGRESS) {
            status = GameStatus.FAILED
        }
    }
}
