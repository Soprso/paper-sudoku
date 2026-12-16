package com.paper.sudoku.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.board.BoardPuzzle
import com.paper.sudoku.domain.mini.MiniDifficulty
import com.paper.sudoku.domain.mini.MiniGenerator
import com.paper.sudoku.domain.model.BoardGeometry

private val Context.miniGames by preferencesDataStore("mini_sudoku")

class MiniRepository internal constructor(store: DataStore<Preferences>, partitions: PartitionState) :
    BoardRepository(store, partitions, BoardGeometry.MINI) {
    constructor(context: Context, partitions: PartitionState) : this(context.applicationContext.miniGames, partitions)

    override fun generate(history: Set<String>) = MiniGenerator().generate(history)
    override fun evaluate(puzzle: BoardPuzzle) = MiniDifficulty.evaluate(puzzle)
}
