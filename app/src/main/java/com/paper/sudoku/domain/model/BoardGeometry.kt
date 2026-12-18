package com.paper.sudoku.domain.model

private const val SYMBOLS = "0123456789ABCDEFG"

enum class BoardGeometry(val boxHeight: Int, val boxWidth: Int) {
    CLASSIC(3, 3), MINI(2, 3), HEX(4, 4);

    fun symbol(value: Int): String {
        require(value in 0..size)
        return SYMBOLS[value].toString()
    }

    fun encode(values: Iterable<Int>) = values.joinToString("") { symbol(it) }
    fun decode(text: String) = text.map { char ->
        SYMBOLS.indexOf(char).also { require(it in 0..size) }
    }

    val size = boxHeight * boxWidth
    val across = size / boxWidth
    val digits = 1..size
    val indices = 0 until size * size
    fun row(i: Int) = i / size
    fun col(i: Int) = i % size
    fun box(i: Int) = row(i) / boxHeight * across + col(i) / boxWidth
    fun boxTop(b: Int) = b / across * boxHeight
    fun boxLeft(b: Int) = b % across * boxWidth

    val rows = List(size) { r -> List(size) { r * size + it } }
    val columns = List(size) { c -> List(size) { it * size + c } }
    val boxes = List(size) { b -> indices.filter { box(it) == b } }
    val units = rows + columns + boxes
    val peers = indices.map { i -> (rows[row(i)] + columns[col(i)] + boxes[box(i)]).toSet() - i }

    /** Shared by local play and the durable receipt calculator. No solution required. */
    fun missingMarks(grid: List<Int>, index: Int, notes: Set<Int>): Set<Int> {
        if (grid[index] != 0) return emptySet()
        val present = peers[index].mapTo(mutableSetOf()) { grid[it] }
        return digits.filterTo(linkedSetOf()) { it !in present && it !in notes }
    }

    /** Canonical wire format: visible symbols followed by one 16-bit mask per cell. */
    fun pencilResult(input: String): String {
        val count = indices.count()
        require(input.length == count * 5)
        val visible = input.take(count)
        val grid = decode(visible)
        val marks = input.drop(count).chunked(4)
        return visible + indices.joinToString("") { i ->
            val mask = marks[i].toInt(16)
            require(mask in 0 until (1 shl size) && (grid[i] == 0 || mask == 0) &&
                marks[i] == mask.toString(16).uppercase().padStart(4, '0'))
            missingMarks(grid, i, emptySet()).fold(mask) { bits, n -> bits or (1 shl (n - 1)) }
                .toString(16).uppercase().padStart(4, '0')
        }
    }
}
