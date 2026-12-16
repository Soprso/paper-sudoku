package com.paper.sudoku.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.board.BoardPuzzle
import com.paper.sudoku.domain.hex.HexGenerator
import com.paper.sudoku.domain.hex.HexHints
import com.paper.sudoku.domain.model.BoardGeometry

private val Context.hexGames by preferencesDataStore("hex_sudoku")

class HexRepository internal constructor(store: DataStore<Preferences>, partitions: PartitionState) :
    BoardRepository(store, partitions, BoardGeometry.HEX) {
    constructor(context: Context, partitions: PartitionState) : this(context.applicationContext.hexGames, partitions)

    override fun generate(history: Set<String>) = HexGenerator().generate(history)
    override fun evaluate(puzzle: BoardPuzzle) = HexHints.evaluate(puzzle)
}
