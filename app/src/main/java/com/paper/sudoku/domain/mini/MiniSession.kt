package com.paper.sudoku.domain.mini

import com.paper.sudoku.domain.game.MoveOutcome
import com.paper.sudoku.domain.game.PlaySession
import com.paper.sudoku.domain.game.PlaySnapshot
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.game.ScoringConfig
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.model.BoardGeometry.MINI
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuCell
import java.util.UUID

data class MiniSnapshot(
    val puzzle: MiniPuzzle,
    override val grid: List<Int> = puzzle.clues,
    val notes: Map<Int, Set<Int>> = emptyMap(),
    val hinted: Set<Int> = emptySet(),
    val removed: Map<Int, Set<Int>> = emptyMap(),
    override val mistakes: Int = 0,
    override val hintsUsed: Int = 0,
    override val status: GameStatus = GameStatus.IN_PROGRESS,
    val score: Int = 0
) : PlaySnapshot {
    init {
        require(grid.size == puzzle.clues.size && grid.all { it in 0..MINI.size })
        require(grid.indices.all { puzzle.clues[it] == 0 || grid[it] == puzzle.clues[it] })
        require(hinted.all { puzzle.clues[it] == 0 && correct(it) } && hintsUsed >= hinted.size)
        require(notes.all { (i, digits) -> grid[i] == 0 && digits.all { it in MINI.digits } })
        require(removed.all { (i, digits) -> puzzle.solution[i] !in digits && digits.all { it in MINI.digits } })
        require((grid == puzzle.solution) == (status == GameStatus.COMPLETED))
    }

    fun correct(i: Int) = grid[i] == puzzle.solution[i]

    /** Locked entries and hinted cells are permanent, so the score can be
     * checked on restore without replaying moves or awarding anything. */
    internal fun hasEarnedScore(): Boolean {
        fun eligible(units: List<List<Int>>) = units.count { unit ->
            unit.any { puzzle.clues[it] == 0 } && unit.all { correct(it) && it !in hinted }
        }
        val manual = MINI.indices.count { puzzle.clues[it] == 0 && correct(it) && it !in hinted }
        return score == manual * ScoringConfig.CORRECT_ENTRY +
            eligible(MINI.rows) * ScoringConfig.ROW_COMPLETION +
            eligible(MINI.columns) * ScoringConfig.COLUMN_COMPLETION +
            eligible(MINI.boxes) * ScoringConfig.SUBGRID_COMPLETION +
            (if (status == GameStatus.COMPLETED) ScoringConfig.PUZZLE_COMPLETION else 0)
    }

    override fun cell(index: Int) = SudokuCell(
        MINI.row(index), MINI.col(index), grid[index], given = puzzle.clues[index] != 0,
        hinted = index in hinted,
        locked = correct(index) && puzzle.clues[index] == 0 && index !in hinted,
        notes = notes[index].orEmpty(), boardSize = MINI.size,
        isError = grid[index] != 0 && !correct(index)
    )
}

class MiniSession(
    private var state: MiniSnapshot,
    override var mistakeLimit: Int = 3,
    override var autoRemoveConflictingNotes: Boolean = true
) : PlaySession {
    private val history = ArrayDeque<Pair<Int, MiniSnapshot>>()
    override var selectedIndex: Int? = null
        private set
    override val currentStatus get() = state.status
    override val currentScore get() = state.score
    override val canUndo get() = history.isNotEmpty() && currentStatus == GameStatus.IN_PROGRESS
    override fun snapshot() = state
    override fun conflictIndices() = MiniRules.conflicts(state.grid)
    override fun incorrectIndices() = MINI.indices.filterTo(mutableSetOf()) {
        state.grid[it] != 0 && !state.correct(it)
    }
    override fun isNumberComplete(digit: Int) = digit in MINI.digits &&
        MINI.indices.count { state.grid[it] == digit && state.correct(it) } == MINI.size

    override fun selectCell(index: Int?) {
        selectedIndex = index?.takeIf { it in MINI.indices }
    }

    private inline fun edit(action: (Int) -> MoveOutcome): MoveOutcome {
        val i = selectedIndex ?: return MoveOutcome()
        if (currentStatus != GameStatus.IN_PROGRESS) return MoveOutcome()
        val cell = state.cell(i)
        if (!cell.isEditable) return MoveOutcome(lockedCellBlocked = i.takeIf { cell.locked })
        return action(i)
    }

    override fun togglePencilNote(digit: Int) = edit { i ->
        val notes = state.notes[i].orEmpty()
        if (state.grid[i] != 0 || digit !in MINI.digits ||
            (digit !in notes && digit !in MiniRules.candidates(state.grid, i))) return@edit MoveOutcome()
        history.addLast(i to state)
        val next = if (digit in notes) notes - digit else notes + digit
        state = state.copy(notes = if (next.isEmpty()) state.notes - i else state.notes + (i to next))
        MoveOutcome(changed = true)
    }

    override fun eraseSelected() = edit { i ->
        if (state.grid[i] == 0 && i !in state.notes) return@edit MoveOutcome()
        history.addLast(i to state)
        state = state.copy(grid = state.grid.toMutableList().apply { this[i] = 0 }, notes = state.notes - i)
        MoveOutcome(changed = true)
    }

    override fun undo(): MoveOutcome {
        if (!canUndo) return MoveOutcome()
        val (i, before) = history.removeLast()
        selectedIndex = i
        state = before.copy(removed = state.removed, hintsUsed = state.hintsUsed)
        return MoveOutcome(changed = true)
    }

    fun position() = MiniPosition(state.grid, state.removed, selectedIndex)
    fun hint() = MiniHints.find(position(), state.puzzle.solution)

    fun eliminate(hint: SudokuHint.Elimination): MoveOutcome {
        if (currentStatus != GameStatus.IN_PROGRESS ||
            hint != (hint() as? HintResult.HintAvailable)?.hint) return MoveOutcome()
        val removed = state.removed.toMutableMap()
        for ((i, digits) in hint.eliminations) removed[i] = removed[i].orEmpty() + digits
        state = state.copy(removed = removed, hintsUsed = state.hintsUsed + 1)
        return MoveOutcome(changed = true)
    }

    override fun useHint(hint: SudokuHint.Placement): MoveOutcome {
        if (currentStatus != GameStatus.IN_PROGRESS ||
            hint != (hint() as? HintResult.HintAvailable)?.hint) return MoveOutcome()
        return place(hint.targetIndex, hint.answer, assisted = true)
    }

    override fun enterValue(digit: Int) = edit { i ->
        if (digit !in MINI.digits || state.grid[i] == digit) MoveOutcome()
        else place(i, digit, assisted = false)
    }

    private fun place(i: Int, d: Int, assisted: Boolean): MoveOutcome {
        val puzzle = state.puzzle
        val grid = state.grid.toMutableList().apply { this[i] = d }
        val notes = (state.notes - i).mapValues { (peer, marks) ->
            if (autoRemoveConflictingNotes && peer in MINI.peers[i]) marks - d else marks
        }.filterValues { it.isNotEmpty() }
        if (d != puzzle.solution[i]) {
            history.addLast(i to state)
            val mistakes = state.mistakes + 1
            val lost = mistakeLimit > 0 && mistakes >= mistakeLimit
            state = state.copy(grid = grid, notes = notes, mistakes = mistakes,
                status = if (lost) GameStatus.FAILED else GameStatus.IN_PROGRESS)
            return MoveOutcome(changed = true, mistakeAdded = true, outOfMistakes = lost)
        }

        // Correct placements are irreversible. A previously incomplete unit
        // through this cell can therefore be awarded at most once.
        history.clear()
        val hinted = if (assisted) state.hinted + i else state.hinted
        val events = mutableListOf<ScoreEvent>()
        fun award(type: ScoreEventType, amount: Int, unit: Int? = null) {
            events += ScoreEvent(UUID.randomUUID().toString(), puzzle.key, amount, type,
                sourceCell = i.takeIf { type == ScoreEventType.CORRECT_ENTRY }, structureIndex = unit)
        }
        if (!assisted) award(ScoreEventType.CORRECT_ENTRY, ScoringConfig.CORRECT_ENTRY)
        fun finish(units: List<List<Int>>, index: Int, type: ScoreEventType, points: Int): Set<Int> {
            val unit = units[index]
            if (unit.any { grid[it] != puzzle.solution[it] }) return emptySet()
            if (unit.none { it in hinted }) award(type, points, index)
            return setOf(index)
        }
        val rows = finish(MINI.rows, MINI.row(i), ScoreEventType.ROW_COMPLETION, ScoringConfig.ROW_COMPLETION)
        val cols = finish(MINI.columns, MINI.col(i), ScoreEventType.COLUMN_COMPLETION, ScoringConfig.COLUMN_COMPLETION)
        val boxes = finish(MINI.boxes, MINI.box(i), ScoreEventType.SUBGRID_COMPLETION, ScoringConfig.SUBGRID_COMPLETION)
        val won = grid == puzzle.solution
        if (won) {
            award(ScoreEventType.PUZZLE_COMPLETION, ScoringConfig.PUZZLE_COMPLETION)
            selectedIndex = null
        }
        val earned = events.sumOf { it.amount }
        state = state.copy(grid = grid, notes = notes, hinted = hinted, removed = state.removed - i,
            hintsUsed = state.hintsUsed + if (assisted) 1 else 0, score = state.score + earned,
            status = if (won) GameStatus.COMPLETED else GameStatus.IN_PROGRESS)
        return MoveOutcome(changed = true, completed = won, scoreEarned = earned,
            completedRows = rows, completedColumns = cols, completedSubgrids = boxes, scoreEvents = events)
    }
}
