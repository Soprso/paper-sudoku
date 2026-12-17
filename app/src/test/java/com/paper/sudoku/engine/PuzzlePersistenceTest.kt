package com.paper.sudoku.engine

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.PuzzleEntity
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.domain.engine.PuzzleGenerationException
import com.paper.sudoku.domain.engine.PuzzleSource
import com.paper.sudoku.domain.engine.SudokuGenerator
import com.paper.sudoku.domain.engine.puzzleFingerprint
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PuzzlePersistenceTest {
    private lateinit var db: AppDatabase
    private val owner = PartitionState.readyGuest()
    private val generator = SudokuGenerator()
    private val easy = Difficulty.EASY

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun close() = db.close()

    private fun repository(source: PuzzleSource = generator) =
        PuzzleRepository(db.puzzleDao(), db.dailyPuzzleDao(), source, partitionState = owner)

    @Test
    fun fastPencilNotesAndAllowanceResumeTogetherAndResetOnRestart() = runBlocking {
        val games = GameRepository(db)
        val puzzle = TestPuzzles.easyPuzzle
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)
        val game = SudokuGameSession(puzzle)
        repeat(3) { game.fastPencil(); game.undo() }
        val ad = game.beginFastPencilAd()!!
        ad.earned()
        ad.close()
        games.saveProgress(stored, game.snapshot(), 5000)
        val restored = games.ensureSession(puzzle, GameMode.LEVEL)
        assertTrue(restored.snapshot.fastPencilBonus)
        val resumed = SudokuGameSession(puzzle, restored.snapshot)
        assertTrue(resumed.fastPencil().changed)
        games.saveProgress(restored, resumed.snapshot(), 6000)
        val saved = GameRepository(db).ensureSession(puzzle, GameMode.LEVEL)
        assertEquals(resumed.snapshot().notes, saved.snapshot.notes)
        assertEquals(4, saved.snapshot.fastPencilUses)
        assertFalse(saved.snapshot.fastPencilBonus)
        assertEquals(0, saved.snapshot.hintsUsed)
        assertEquals(0, games.reset(saved).snapshot.fastPencilUses)
    }

    @Test
    fun legacyDuplicatesKeepTheirIdsGridsAndSessionWhileNewBoardsRetry() = runBlocking {
        val first = generator.generate(easy, 42L)
        val next = generator.generate(easy, 43L)
        val legacy = (1..2).map { level ->
            val row = PuzzleEntity(
                puzzle = first.initial.toGridString(), solution = first.solution.toGridString(),
                difficulty = easy.name, level = level, seed = level.toLong(),
                classifiedDifficulty = easy.name, createdAt = 123L
            )
            row.copy(id = db.puzzleDao().insert(row))
        }
        val seeds = mutableListOf<Long>()
        val repo = repository { _, seed ->
            seeds.add(seed)
            if (seeds.size == 1) first else next
        }
        val games = GameRepository(db)
        val original = repo.getOrCreateLevelPuzzle(easy, 2)
        val session = games.ensureSession(original, GameMode.LEVEL)
        val saved = games.saveProgress(session, session.snapshot, 98_765L)
        assertTrue(seeds.isEmpty())
        val created = repo.getOrCreateLevelPuzzle(easy, 3)
        assertEquals(next.initial, created.initial)
        assertEquals(2, seeds.distinct().size)
        assertEquals(created, repository().getOrCreateLevelPuzzle(easy, 3))
        assertEquals(created, repository().getPuzzleById(created.sourceId))
        assertEquals(legacy, db.puzzleDao().getPuzzlesForDifficulty(easy.name).take(2))
        assertEquals(saved, games.ensureSession(repository().getOrCreateLevelPuzzle(easy, 2), GameMode.LEVEL).entity)
    }

    @Test
    fun distinctGivensWithTheSameSolutionAreAllowedButAmbiguousGridsAreRejected() = runBlocking {
        val first = generator.generate(easy, 42L)
        val index = TestPuzzles.firstEmptyIndex(first.initial)
        val extraClue = first.copy(initial = first.initial.withValue(index, first.solution[index]))
        val ambiguous = first.copy(initial = com.paper.sudoku.domain.model.SudokuBoard.empty())
        val candidates = listOf(first, ambiguous, extraClue).iterator()
        val repo = repository { _, _ -> candidates.next() }
        val one = repo.getOrCreateLevelPuzzle(easy, 1)
        val two = repo.getOrCreateLevelPuzzle(easy, 2)
        assertEquals(extraClue.initial, two.initial)
        assertNotEquals(one.initial, two.initial)
        assertEquals(one.solution, two.solution)
    }

    @Test
    fun duplicateExhaustionDoesNotStoreAndDailyChecksAreOwnerScoped() = runBlocking {
        val first = generator.generate(easy, 42L)
        val repo = repository { _, _ -> first }
        val date = LocalDate.of(2026, 1, 3)
        val daily = repo.getOrCreateDailyPuzzle(date)
        assertEquals(daily, repository().getOrCreateDailyPuzzle(date))
        val later = date.plusDays(3)
        val failure = runCatching { repo.getOrCreateDailyPuzzle(later) }.exceptionOrNull()
        assertTrue(failure is PuzzleGenerationException)
        assertNull(repo.findDailyPuzzle(later))
        owner.activate("other")
        assertEquals(first.initial, repo.getOrCreateDailyPuzzle(later).initial)
        owner.activate(null)
        var calls = 0
        val retry = repository { _, _ -> if (++calls == 1) first else generator.generate(easy, 43L) }
        assertNotEquals(first.initial, retry.getOrCreateDailyPuzzle(later).initial)
        assertEquals(2, calls)
    }

    @Test
    fun concurrentRepositoriesCannotInsertTheSameGridForDifferentKeys() = runBlocking {
        val first = generator.generate(easy, 42L)
        val results = (1..2).map { level ->
            async {
                runCatching { repository { _, _ -> first }.getOrCreateLevelPuzzle(easy, level) }
            }
        }.awaitAll()
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, results.count { it.exceptionOrNull() is PuzzleGenerationException })
        assertEquals(1, db.puzzleDao().getPuzzlesForDifficulty(easy.name).size)
    }

    @Test
    fun restoredSessionsKeepTheirOwnGridEvenWithoutALocalPuzzleRow() = runBlocking {
        val games = GameRepository(db)
        val date = LocalDate.of(2026, 1, 3)
        for (mode in listOf(GameMode.LEVEL, GameMode.DAILY)) {
            val old = if (mode == GameMode.LEVEL) TestPuzzles.easyPuzzle
                else TestPuzzles.easyPuzzle.copy(sourceId = 0, level = null, dailyDate = date)
            val session = games.ensureSession(old, mode)
            val saved = games.saveProgress(session, session.snapshot, 12345L)
            val fresh = if (mode == GameMode.LEVEL) repository().getOrCreateLevelPuzzle(easy, 1)
                else repository().getOrCreateDailyPuzzle(date)
            assertNotEquals(old.initial, fresh.initial)
            val resumed = games.ensureSession(fresh, mode)
            assertFalse(resumed.quarantinedPrevious)
            assertEquals(saved, resumed.entity)
            assertEquals(old, resumed.puzzle)
        }
    }

    @Test
    fun fingerprintUsesNormalizedGivensNotSolution() {
        val grid = TestPuzzles.EASY_PUZZLE
        val fingerprint = puzzleFingerprint(grid)
        assertEquals(32, fingerprint.size)
        assertArrayEquals(fingerprint, puzzleFingerprint(grid.chunked(9).joinToString("\n")))
        assertArrayEquals(fingerprint, puzzleFingerprint(grid.replace('0', '.')))
        assertFalse(fingerprint.contentEquals(puzzleFingerprint(TestPuzzles.SOLVED)))
    }
}
