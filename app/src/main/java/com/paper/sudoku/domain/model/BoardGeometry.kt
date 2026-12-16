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
}
