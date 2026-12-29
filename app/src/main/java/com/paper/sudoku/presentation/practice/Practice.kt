package com.paper.sudoku.presentation.practice

import com.paper.sudoku.domain.game.RewardedHintAllowance
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.SudokuCell

private val geometry = BoardGeometry.CLASSIC
private val solution = geometry.decode(
    "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
)

internal enum class Tool { NOTES, FAST, ERASE, UNDO, HINT }

internal sealed interface Task {
    data class Select(val index: Int) : Task
    data class Place(val index: Int) : Task
    data class Mark(val digit: Int) : Task
    data class TryRepeat(val digit: Int) : Task
    data class Use(val tool: Tool) : Task
}

internal data class Step(val prompt: String, val task: Task)

internal data class Lesson(
    val title: String,
    val success: String,
    val steps: List<Step>,
    val blanks: Set<Int> = setOf(0),
    val focus: List<Int> = emptyList()
)

private fun place(prompt: String, index: Int = 0) = Step(prompt, Task.Place(index))
private fun use(prompt: String, tool: Tool) = Step(prompt, Task.Use(tool))
private val noteBlanks = setOf(0, 1, 72, 73)

internal val lessons = listOf(
    Lesson("Welcome to Sudoku", "That’s your selected square. The shaded lines show its row and column.",
        listOf(Step("Fill the grid with digits 1–9. Tap the empty square at the top left to begin.", Task.Select(0)))),
    Lesson("Across a row", "Exactly! 5 completes the row without a repeat.",
        listOf(place("Each row needs 1–9 once. Read the top row from left to right. Tap the missing digit below.")),
        focus = geometry.rows.first()),
    Lesson("Down a column", "6 was the only digit missing from this column.",
        listOf(place("Columns follow the same rule. Look down the first column. What belongs in the gap?", 9)),
        setOf(9), geometry.columns.first()),
    Lesson("Inside a box", "8 completes this box. Every thick-bordered box needs all nine digits.",
        listOf(place("Each 3 × 3 box also needs 1–9 once. Find the missing digit in the top left box.", 20)),
        setOf(20), geometry.boxes.first()),
    Lesson("Rule out a digit", "5 fits. Checking another direction turns two choices into one.",
        listOf(place("The top row needs 3 and 5. The first column already has a 3 at the bottom. Which digit is left for the top left square?")),
        setOf(0, 1)),
    Lesson("Spot a mistake", "You fixed the repeat! Practice mistakes never cost a life.",
        listOf(Step("Try entering 4 in the top left square. See what happens when a digit repeats.", Task.TryRepeat(4)),
            place("There’s already a 4 in this row. Replace the red 4 with the missing digit."))),
    Lesson("Make a note", "Small digits are possibilities, not answers. Tap Notes again in a game to return to full digits.",
        listOf(use("When more than one digit fits, save possibilities as small marks. Turn on Notes.", Tool.NOTES),
            Step("The top row is missing 3 and 5. Tap 3 to pencil it in.", Task.Mark(3)),
            Step("Now tap 5 to keep both possibilities in this square.", Task.Mark(5))), noteBlanks),
    Lesson("Fast Pencil", "Each mark fits its row, column and box. A single mark gives you a place to start.",
        listOf(use("Fast Pencil adds possible digits across the board. Try it here for free. No inventory is used.", Tool.FAST)),
        noteBlanks + setOf(10, 20, 27, 40, 41, 50, 65, 79)),
    Lesson("Erase and undo", "Undo brought back the note. Erase clears an editable square; Undo reverses the last move.",
        listOf(use("There’s a small 3 in the selected square. Tap Erase to clear it.", Tool.ERASE),
            use("Changed your mind? Tap Undo to restore the note.", Tool.UNDO)), noteBlanks),
    Lesson("Ask for a hint", "The row lacked 5, so the hint filled it. The badge went from 3 to 2 in practice only.",
        listOf(use("The badge counts free hints left. Tap Hint to see a practice solve without using a real hint.", Tool.HINT))),
    Lesson("Your final challenge", "All nine rows, columns and boxes are complete!",
        listOf(place("Three gaps left. Start at the top left: check the first column to decide between 3 and 5."),
            place("Now finish the top row. Which digit is missing?", 1),
            place("One last gap! Check the top left box for the missing digit.", 10)), setOf(0, 1, 10))
)

/** Replay just the completed instructions. Only the two cursors need saving. */
internal data class Practice(val lessonIndex: Int = 0, val step: Int = 0) {
    fun milestone(finish: Boolean = false): String? {
        if (current != null) return null
        if (finish) return if (lessonIndex == lessons.lastIndex) "guide_finish" else null
        return when (lessonIndex) {
            3 -> "guide_box"
            5 -> "guide_fix"
            6 -> "guide_notes"
            else -> null
        }
    }
    val lesson = lessons[lessonIndex]
    val current = lesson.steps.getOrNull(step)
    val task = current?.task
    private val done = lesson.steps.take(step).map { it.task }
    val selected = when (task) {
        is Task.Select -> null
        is Task.Place -> task.index
        else -> done.filterIsInstance<Task.Place>().lastOrNull()?.index ?: 0
    }
    val tools = lesson.steps.mapNotNull { (it.task as? Task.Use)?.tool }
    fun used(tool: Tool) = Task.Use(tool) in done
    val hints = RewardedHintAllowance.DEFAULT_FREE_HINTS - (if (used(Tool.HINT)) 1 else 0)
    private val repeat = done.filterIsInstance<Task.TryRepeat>().firstOrNull()
    val mistake = repeat != null && task is Task.Place
    private val grid = solution.mapIndexed { i, digit ->
        when {
            i !in lesson.blanks || Task.Place(i) in done || used(Tool.HINT) -> digit
            i == 0 && repeat != null -> repeat.digit
            else -> 0
        }
    }
    val cells = grid.mapIndexed { i, digit ->
        val notes = when {
            used(Tool.FAST) -> geometry.missingMarks(grid, i, emptySet())
            i != 0 -> emptySet()
            used(Tool.NOTES) -> done.filterIsInstance<Task.Mark>().map { it.digit }.toSet()
            Tool.ERASE in tools && (!used(Tool.ERASE) || used(Tool.UNDO)) -> setOf(3)
            else -> emptySet()
        }
        SudokuCell(i / 9, i % 9, digit, given = i !in lesson.blanks,
            hinted = used(Tool.HINT) && i == 0, notes = notes, isError = mistake && i == 0)
    }

    fun advance(input: Task): Practice = if (input == task) copy(step = step + 1) else this

    fun number(digit: Int): Practice = when (task) {
        is Task.Place -> if (digit == solution[task.index]) advance(task) else this
        is Task.Mark -> advance(Task.Mark(digit))
        is Task.TryRepeat -> advance(Task.TryRepeat(digit))
        else -> this
    }

    fun explain(digit: Int): String {
        if (task !is Task.Place) return "Try the digit in the instruction."
        val i = task.index
        val unit = when {
            geometry.rows[i / 9].any { grid[it] == digit } -> "row"
            geometry.columns[i % 9].any { grid[it] == digit } -> "column"
            else -> "box"
        }
        return "$digit is already in this $unit. Try again."
    }
}
