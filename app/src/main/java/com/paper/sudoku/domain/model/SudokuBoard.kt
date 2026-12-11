package com.paper.sudoku.domain.model

/**
 * Immutable 9x9 Sudoku grid. Empty cells are represented by 0.
 *
 * This type is deliberately free of Android and Compose dependencies so that the
 * engine can be unit-tested on the JVM.
 */
class SudokuBoard private constructor(private val cells: IntArray) {

    init {
        require(cells.size == SIZE * SIZE) { "A Sudoku board must have exactly 81 cells." }
        require(cells.all { it in 0..9 }) { "Cell values must be between 0 and 9." }
    }

    val values: List<Int> get() = cells.toList()

    operator fun get(row: Int, col: Int): Int = cells[index(row, col)]

    operator fun get(index: Int): Int = cells[index]

    fun withValue(row: Int, col: Int, value: Int): SudokuBoard =
        withValue(index(row, col), value)

    fun withValue(index: Int, value: Int): SudokuBoard {
        require(index in cells.indices)
        require(value in 0..9)
        if (cells[index] == value) return this
        val copy = cells.copyOf()
        copy[index] = value
        return SudokuBoard(copy)
    }

    fun isEmpty(index: Int): Boolean = cells[index] == 0

    val filledCount: Int get() = cells.count { it != 0 }

    val isEmptyBoard: Boolean get() = cells.none { it != 0 }

    val isComplete: Boolean get() = cells.none { it == 0 }

    fun row(row: Int): List<Int> = (0 until SIZE).map { cells[index(row, it)] }

    fun column(col: Int): List<Int> = (0 until SIZE).map { cells[index(it, col)] }

    fun box(box: Int): List<Int> = boxIndices(box).map { cells[it] }

    fun boxOf(row: Int, col: Int): Int = (row / 3) * 3 + (col / 3)

    fun cellsInRow(row: Int): List<Int> = (0 until SIZE).map { index(row, it) }

    fun cellsInColumn(col: Int): List<Int> = (0 until SIZE).map { index(it, col) }

    fun cellsInBox(box: Int): List<Int> = boxIndices(box)

    fun toGridString(): String = cells.joinToString("")

    fun copy(): SudokuBoard = SudokuBoard(cells.copyOf())

    /** All duplicates in a unit are considered conflicting, not just later entries. */
    fun duplicateIndices(): Set<Int> {
        val conflicts = mutableSetOf<Int>()
        for (unit in units()) {
            val seen = HashMap<Int, MutableList<Int>>()
            for (index in unit) {
                val value = cells[index]
                if (value != 0) seen.getOrPut(value) { mutableListOf() }.add(index)
            }
            seen.values.filter { it.size > 1 }.forEach { conflicts.addAll(it) }
        }
        return conflicts
    }

    fun isValidPlacement(row: Int, col: Int, value: Int): Boolean {
        if (value !in 1..9) return false
        if (cells[index(row, col)] != 0) return false
        if (row(row).contains(value)) return false
        if (column(col).contains(value)) return false
        if (box(boxOf(row, col)).contains(value)) return false
        return true
    }

    fun isSolvedAs(solution: SudokuBoard): Boolean {
        if (!isComplete) return false
        return cells.contentEquals(solution.cells)
    }

    fun cluesMatch(solution: SudokuBoard): Boolean =
        cells.indices.all { cells[it] == 0 || cells[it] == solution.cells[it] }

    fun indicesWhere(predicate: (Int) -> Boolean): List<Int> =
        cells.indices.filter { predicate(cells[it]) }

    override fun equals(other: Any?): Boolean =
        this === other || (other is SudokuBoard && cells.contentEquals(other.cells))

    override fun hashCode(): Int = cells.contentHashCode()

    override fun toString(): String {
        return (0 until SIZE).joinToString("\n") { row ->
            (0 until SIZE).joinToString(" ") { col ->
                cells[index(row, col)].let { if (it == 0) "." else it.toString() }
            }
        }
    }

    companion object {
        const val SIZE = 9
        const val CELL_COUNT = SIZE * SIZE
        const val BOX_COUNT = SIZE

        fun empty(): SudokuBoard = SudokuBoard(IntArray(CELL_COUNT))

        fun fromGridString(value: String): SudokuBoard {
            val cleaned = value.filter { it in '0'..'9' }
            require(cleaned.length == CELL_COUNT) {
                "A Sudoku board string must contain exactly 81 digits."
            }
            return SudokuBoard(IntArray(CELL_COUNT) { cleaned[it] - '0' })
        }

        fun fromValues(values: List<Int>): SudokuBoard {
            require(values.size == CELL_COUNT) { "A Sudoku board needs 81 values." }
            return SudokuBoard(values.toIntArray())
        }

        fun index(row: Int, col: Int): Int {
            require(row in 0 until SIZE && col in 0 until SIZE) { "Cell ($row, $col) is out of range." }
            return row * SIZE + col
        }

        fun rowOf(index: Int): Int = index / SIZE

        fun columnOf(index: Int): Int = index % SIZE

        fun boxOf(index: Int): Int = (rowOf(index) / 3) * 3 + columnOf(index) / 3

        fun boxIndices(box: Int): List<Int> {
            require(box in 0 until BOX_COUNT)
            val startRow = (box / 3) * 3
            val startCol = (box % 3) * 3
            return buildList(9) {
                for (r in 0 until 3) for (c in 0 until 3) add(index(startRow + r, startCol + c))
            }
        }

        /** All 27 units: nine rows, nine columns and nine boxes. */
        fun units(): List<List<Int>> {
            val rowUnits = (0 until SIZE).map { row -> (0 until SIZE).map { index(row, it) } }
            val colUnits = (0 until SIZE).map { col -> (0 until SIZE).map { index(it, col) } }
            val boxUnits = (0 until SIZE).map { boxIndices(it) }
            return rowUnits + colUnits + boxUnits
        }

        /** The 20 peers of a cell: same row, column or box, excluding itself. */
        fun peers(index: Int): List<Int> {
            val row = rowOf(index)
            val col = columnOf(index)
            val box = boxOf(index)
            val result = LinkedHashSet<Int>()
            for (c in 0 until SIZE) result.add(SudokuBoard.index(row, c))
            for (r in 0 until SIZE) result.add(SudokuBoard.index(r, col))
            result.addAll(boxIndices(box))
            result.remove(index)
            return result.toList()
        }
    }
}
