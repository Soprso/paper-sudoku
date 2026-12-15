package com.paper.sudoku.mini

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.mini.MiniSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MiniRepositoryTest {
    @Test fun `resume saves locks notes hints time and scores only for original owner`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val partitions = PartitionState.readyGuest()
        val repo = MiniRepository(context, partitions)
        val guest = repo.open()
        val game = MiniSession(guest.snapshot)
        val puzzle = guest.snapshot.puzzle
        when (val hint = (game.hint() as HintResult.HintAvailable).hint) {
            is SudokuHint.Placement -> game.useHint(hint)
            is SudokuHint.Elimination -> game.eliminate(hint)
        }
        val spaces = game.snapshot().grid.indices.filter { game.snapshot().grid[it] == 0 }
        game.selectCell(spaces.first())
        game.enterValue(puzzle.solution[spaces.first()])
        game.selectCell(spaces.last())
        game.togglePencilNote(puzzle.solution[spaces.last()])
        partitions.activate("account_a")
        repo.save(guest, game.snapshot(), 7600L)
        assertFalse(repo.resumable.first())
        val account = repo.open()
        assertEquals(0, account.snapshot.score)
        partitions.activate(null)
        val restored = MiniRepository(context, partitions).open()
        assertEquals(game.snapshot(), restored.snapshot)
        assertEquals(7600L, restored.elapsed)
        repo.save(guest, guest.snapshot, 0L) // stale screen
        assertEquals(restored.snapshot, repo.open().snapshot)
        val current = repo.open()
        val resumed = MiniSession(current.snapshot)
        for (i in current.snapshot.grid.indices) if (current.snapshot.grid[i] == 0) {
            resumed.selectCell(i)
            resumed.enterValue(puzzle.solution[i])
        }
        repo.save(current, resumed.snapshot(), 9000L)
        assertFalse(repo.resumable.first())
        val next = repo.open()
        assertEquals(9000L, next.previousBest)
        assertNotEquals(puzzle.key, next.snapshot.puzzle.key)
        partitions.activate("account_a")
        val again = repo.open()
        assertEquals(account.snapshot, again.snapshot)
        assertNull(again.previousBest)
    }
}
