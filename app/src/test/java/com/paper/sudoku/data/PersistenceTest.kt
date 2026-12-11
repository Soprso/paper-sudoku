package com.paper.sudoku.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.engine.PuzzleSource
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.GeneratedPuzzle
import com.paper.sudoku.domain.model.SudokuBoard
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PersistenceTest {

    private lateinit var database: AppDatabase

    private val fixedSource = PuzzleSource { difficulty, _ ->
        GeneratedPuzzle(
            initial = TestPuzzles.easyInitial,
            solution = TestPuzzles.solvedBoard,
            difficulty = difficulty,
            classifiedDifficulty = difficulty
        )
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun puzzleRepository(clock: () -> Long = { 1_000L }) =
        PuzzleRepository(
            puzzleDao = database.puzzleDao(),
            dailyPuzzleDao = database.dailyPuzzleDao(),
            source = fixedSource,
            clock = clock
        )

    private fun gameRepository(clock: () -> Long = { 5_000L }) =
        GameRepository(database, clock)

    @Test
    fun levelPuzzleIsStoredAndReused() = runTest {
        val repository = puzzleRepository()
        val first = repository.getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val second = repository.getOrCreateLevelPuzzle(Difficulty.EASY, 1)

        assertEquals(first.initial, second.initial)
        assertEquals(first.solution, second.solution)
        assertEquals(first.sourceId, second.sourceId)
        assertTrue(second.sourceId > 0)
        assertNotNull(database.puzzleDao().getLevelPuzzle(Difficulty.EASY.name, 1))
        assertNull(database.puzzleDao().getLevelPuzzle(Difficulty.EASY.name, 2))
    }

    @Test
    fun dailyPuzzleIsStablePerDateAndPersisted() = runTest {
        val repository = puzzleRepository()
        val date = LocalDate.of(2026, 3, 14)
        val first = repository.getOrCreateDailyPuzzle(date)
        val second = repository.getOrCreateDailyPuzzle(date)
        val other = repository.getOrCreateDailyPuzzle(date.plusDays(1))

        assertEquals(first.initial, second.initial)
        assertEquals(date, second.dailyDate)
        assertNotNull(database.dailyPuzzleDao().getByDate(date.toString()))
        assertEquals(date.plusDays(1), other.dailyDate)
        assertNotNull(database.dailyPuzzleDao().getByDate(date.plusDays(1).toString()))
    }

    @Test
    fun levelSessionProgressSurvivesNewRepositoryInstance() = runTest {
        val puzzles = puzzleRepository()
        val puzzle = puzzles.getOrCreateLevelPuzzle(Difficulty.EASY, 1)

        val session = SudokuGameSessionFactory.create(puzzle)
        session.selectCell(2)
        session.enterValue(4)
        session.selectCell(3)
        session.togglePencilNote(7)
        val snapshot = session.snapshot()

        val first = gameRepository()
        val stored = first.ensureSession(puzzle, GameMode.LEVEL)
        first.saveProgress(stored, snapshot, elapsedMillis = 42_000L)

        // A brand-new repository simulates process death.
        val second = gameRepository()
        val restored = second.ensureSession(puzzle, GameMode.LEVEL)
        assertEquals(4, restored.snapshot.grid[2])
        assertEquals(setOf(7), restored.snapshot.notes[3])
        assertEquals(42_000L, restored.elapsedMillis)
        assertEquals(GameStatus.IN_PROGRESS, restored.snapshot.status)
    }

    @Test
    fun notesEncodeAndDecodeRoundTrip() {
        val notes = mapOf(2 to setOf(4, 5), 80 to setOf(1, 9))
        val encoded = GameRepository.encodeNotes(notes)
        assertEquals(notes, GameRepository.decodeNotes(encoded))
        assertEquals(emptyMap<Int, Set<Int>>(), GameRepository.decodeNotes(""))
    }

    @Test
    fun completingGameUpdatesStatisticsAndLevelProgress() = runTest {
        val puzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val session = SudokuGameSessionFactory.solvedSession(puzzle)
        val snapshot = session.snapshot()
        assertTrue(snapshot.isComplete)

        val games = gameRepository(clock = { 99_000L })
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)
        val result = games.completeSession(stored, snapshot, elapsedMillis = 61_000L)

        assertEquals(61_000L, result.durationMillis)
        assertTrue(result.isPersonalBest)
        assertNull(result.previousBestMillis)

        val stats = StatisticsRepository(database, clock = { 99_000L })
        val overview = stats.overview(LocalDate.of(2026, 1, 1))
        assertEquals(1, overview.totalCompleted)
        assertEquals(61_000L, overview.bestTimes[Difficulty.EASY])
        assertEquals(0, overview.totalHintsUsed)

        val progress = stats.levelProgress(Difficulty.EASY)
        assertEquals(2, progress.currentLevel)
        assertEquals(setOf(1), progress.completedLevels)
    }

    @Test
    fun completingSameSessionTwiceIsIdempotent() = runTest {
        val puzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val snapshot = SudokuGameSessionFactory.solvedSession(puzzle).snapshot()
        val games = gameRepository(clock = { 12_345L })
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)

        val first = games.completeSession(stored, snapshot, elapsedMillis = 30_000L)
        val second = games.completeSession(stored, snapshot, elapsedMillis = 30_000L)

        assertEquals(first.completedAt, second.completedAt)
        assertFalse(second.isPersonalBest)
        assertEquals(1, database.completedGameDao().getAll().size)
    }

    @Test
    fun completingDailyMarksDailyRecord() = runTest {
        val date = LocalDate.of(2026, 5, 20)
        val puzzle = puzzleRepository().getOrCreateDailyPuzzle(date)
        val snapshot = SudokuGameSessionFactory.solvedSession(puzzle).snapshot()
        val games = gameRepository(clock = { 777_000L })
        val stored = games.ensureSession(puzzle, GameMode.DAILY)

        games.completeSession(stored, snapshot, elapsedMillis = 45_000L)

        val daily = database.dailyPuzzleDao().getByDate(date.toString())
        assertNotNull(daily)
        assertTrue(daily!!.completed)
        assertEquals(45_000L, daily.elapsedMillis)

        val overview = StatisticsRepository(database).overview(date)
        assertEquals(1, overview.currentStreak)
        assertEquals(1, overview.longestStreak)
    }

    @Test
    fun failedSessionsAreResetOnNextEntry() = runTest {
        val puzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val games = gameRepository()
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)

        val session = SudokuGameSessionFactory.create(puzzle, mistakeLimit = 1)
        session.selectCell(2)
        session.enterValue(1)
        assertEquals(GameStatus.FAILED, session.currentStatus)
        games.saveProgress(stored, session.snapshot(), elapsedMillis = 12_000L)

        val reentered = games.ensureSession(puzzle, GameMode.LEVEL)
        assertEquals(GameStatus.IN_PROGRESS, reentered.snapshot.status)
        assertEquals(0L, reentered.elapsedMillis)
        assertEquals(0, reentered.snapshot.mistakes)
    }

    @Test
    fun latestActiveNonDailyFindsMostRecentlyUpdatedSession() = runTest {
        val puzzles = puzzleRepository()
        val easy = puzzles.getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val medium = puzzles.getOrCreateLevelPuzzle(Difficulty.MEDIUM, 1)
        var now = 1_000L
        val games = gameRepository(clock = { now })

        val easyStored = games.ensureSession(easy, GameMode.LEVEL)
        games.saveProgress(
            easyStored,
            SudokuGameSessionFactory.create(easy).snapshot(),
            elapsedMillis = 10_000L
        )

        now = 2_000L
        val mediumStored = games.ensureSession(medium, GameMode.LEVEL)
        games.saveProgress(
            mediumStored,
            SudokuGameSessionFactory.create(medium).snapshot(),
            elapsedMillis = 20_000L
        )

        val latest = games.getLatestActiveNonDaily()
        assertNotNull(latest)
        assertEquals(GameRepository.levelSessionKey(Difficulty.MEDIUM, 1), latest!!.sessionKey)
    }

    @Test
    fun corruptedSessionDataIsDiscardedAndRecreated() = runTest {
        val puzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val games = gameRepository()
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)

        database.gameSessionDao().update(
            stored.entity.copy(playerGrid = "not-a-grid", solution = "invalid")
        )

        val recovered = games.ensureSession(puzzle, GameMode.LEVEL)
        assertEquals(TestPuzzles.EASY_PUZZLE, recovered.snapshot.grid.joinToString(""))
        assertEquals(GameStatus.IN_PROGRESS, recovered.snapshot.status)
    }

    @Test
    fun clearStatisticsRemovesCompletionsButKeepsActiveGames() = runTest {
        val puzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val games = gameRepository()
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)
        games.saveProgress(stored, SudokuGameSessionFactory.solvedSession(puzzle).snapshot(), 10_000L)
        games.completeSession(stored, SudokuGameSessionFactory.solvedSession(puzzle).snapshot(), 10_000L)

        val otherPuzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.HARD, 1)
        games.ensureSession(otherPuzzle, GameMode.LEVEL)

        val stats = StatisticsRepository(database)
        stats.clearStatistics()

        assertEquals(0, stats.overview().totalCompleted)
        assertEquals(0, database.completedGameDao().getAll().size)
        assertNotNull(games.getSessionByKey(GameRepository.levelSessionKey(Difficulty.HARD, 1)))
    }

    @Test
    fun dailyStreaksAreCalculatedFromCompletedDailyDates() = runTest {
        val today = LocalDate.of(2026, 6, 10)
        val dao = database.completedGameDao()
        suspend fun insertDaily(date: LocalDate, key: String, score: Int = 0) {
            dao.insertIfAbsent(
                com.paper.sudoku.data.entity.CompletedGameEntity(
                    sessionKey = key,
                    puzzleId = null,
                    difficulty = Difficulty.EASY.name,
                    level = null,
                    dailyDate = date.toString(),
                    isDaily = true,
                    durationMillis = 60_000L,
                    mistakes = 0,
                    hintsUsed = 0,
                    completedAt = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    wasPerfect = true,
                    score = score
                )
            )
        }

        insertDaily(today, "daily:$today")
        insertDaily(today.minusDays(1), "daily:${today.minusDays(1)}")
        insertDaily(today.minusDays(2), "daily:${today.minusDays(2)}")
        insertDaily(today.minusDays(5), "daily:${today.minusDays(5)}")

        val stats = StatisticsRepository(database)
        assertEquals(3, stats.currentStreak(today))
        assertEquals(3, stats.overview(today).longestStreak)
        assertEquals(0, stats.currentStreak(today.plusDays(2)))
    }

    @Test
    fun dailySessionKeyAndLevelSessionKeyAreStable() {
        val date = LocalDate.of(2026, 12, 10)
        assertEquals("daily:2026-12-10", GameRepository.dailySessionKey(date))
        assertEquals(
            "level:DIABOLICAL:7",
            GameRepository.levelSessionKey(Difficulty.DIABOLICAL, 7)
        )
    }

    @Test
    fun achievementTracksCountDistinctLevelsPerDifficultyAndExcludeDailies() = runTest {
        val dao = database.completedGameDao()
        suspend fun insert(key: String, difficulty: Difficulty, level: Int?, daily: Boolean, score: Int = 0) {
            dao.insertIfAbsent(
                CompletedGameEntity(
                    sessionKey = key,
                    puzzleId = null,
                    difficulty = difficulty.name,
                    level = level,
                    dailyDate = if (daily) "2026-12-10" else null,
                    isDaily = daily,
                    durationMillis = 60_000L,
                    mistakes = 0,
                    hintsUsed = 0,
                    completedAt = key.hashCode().toLong(),
                    wasPerfect = true,
                    score = score,
                    originalGrid = TestPuzzles.EASY_PUZZLE,
                    completedGrid = TestPuzzles.SOLVED
                )
            )
        }

        repeat(20) { insert("easy:$it", Difficulty.EASY, it + 1, false) }
        // A replay row with another session key must not double-count level 1.
        insert("easy:replay", Difficulty.EASY, 1, false)
        repeat(10) { insert("hard:$it", Difficulty.HARD, it + 1, false) }
        repeat(12) { insert("daily:$it", Difficulty.EASY, null, true) }

        val achievements = AchievementsRepository(database).achievements()
        val easy = achievements.tracks.first { it.difficulty == Difficulty.EASY }
        val hard = achievements.tracks.first { it.difficulty == Difficulty.HARD }
        val medium = achievements.tracks.first { it.difficulty == Difficulty.MEDIUM }
        assertEquals(20, easy.completedDistinctLevels)
        assertEquals(listOf(10, 20), easy.unlocked.map { it.threshold })
        assertEquals(30, easy.next?.threshold)
        assertEquals(0, easy.nextProgress)
        assertEquals(10, hard.completedDistinctLevels)
        assertEquals(listOf(10), hard.unlocked.map { it.threshold })
        assertEquals(0, medium.completedDistinctLevels)
        assertEquals(12, achievements.dailyCompleted)
    }

    @Test
    fun scoreIsPersistedAcrossGameSessionSaveAndRestore() = runTest {
        val puzzles = puzzleRepository()
        val puzzle = puzzles.getOrCreateLevelPuzzle(Difficulty.EASY, 1)

        val session = SudokuGameSessionFactory.create(puzzle)
        // Make some correct moves to earn score
        val solution = puzzle.solution
        for (index in 0 until 10) {
            if (puzzle.isGiven(index)) continue
            session.selectCell(index)
            session.enterValue(solution[index])
        }

        val snapshot = session.snapshot()
        val scoreEarned = snapshot.score
        assertTrue(scoreEarned > 0)

        // Save progress to database
        val repository = gameRepository()
        val stored = repository.ensureSession(puzzle, GameMode.LEVEL)
        repository.saveProgress(stored, snapshot, elapsedMillis = 15_000L)

        // Simulate app restart / new repository instance
        val newRepo = gameRepository()
        val restored = newRepo.ensureSession(puzzle, GameMode.LEVEL)

        // Verify score is preserved
        assertEquals(scoreEarned, restored.snapshot.score)
    }

    @Test
    fun scoreIsPersistedInCompletedGameRecord() = runTest {
        val puzzles = puzzleRepository()
        val puzzle = puzzles.getOrCreateLevelPuzzle(Difficulty.EASY, 1)

        val session = SudokuGameSessionFactory.solvedSession(puzzle)
        val snapshot = session.snapshot()
        val finalScore = snapshot.score
        assertTrue(finalScore > 0)

        val repository = gameRepository(clock = { 50_000L })
        val stored = repository.ensureSession(puzzle, GameMode.LEVEL)
        repository.completeSession(stored, snapshot, elapsedMillis = 120_000L)

        // Verify score is in completed_games table
        val completedGames = database.completedGameDao().getAll()
        val completed = completedGames.find { it.sessionKey == stored.entity.sessionKey }
        assertNotNull(completed)
        assertEquals(finalScore, completed?.score)

        // The session row must keep the final score too, so opening the finished
        // page in review mode shows the same number.
        val sessionRow = database.gameSessionDao().getByKey(stored.entity.sessionKey)
        assertEquals(finalScore, sessionRow?.score)

        // Verify total score is computed in statistics overview
        val statsRepo = StatisticsRepository(database)
        val overview = statsRepo.overview()
        assertEquals(finalScore, overview.totalScore)
    }

    @Test
    fun legacyZeroScoreCompletionsAreBackfilledConsistently() = runTest {
        val puzzles = puzzleRepository()
        val games = gameRepository(clock = { 75_000L })
        val date = LocalDate.of(2026, 7, 4)
        val levelPuzzle = puzzles.getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val dailyPuzzle = puzzles.getOrCreateDailyPuzzle(date)
        val solved = SudokuGameSessionFactory.solvedSession(levelPuzzle).snapshot()

        // These rows mimic the old build: board solved, but the persisted score
        // is zero even though hints/manual entries were recorded.
        val levelStored = games.ensureSession(levelPuzzle, GameMode.LEVEL)
        games.completeSession(
            levelStored,
            solved.copy(score = 0, hintsUsed = 48),
            elapsedMillis = 60_000L,
            finalScore = 0
        )
        val dailyStored = games.ensureSession(dailyPuzzle, GameMode.DAILY)
        games.completeSession(
            dailyStored,
            solved.copy(score = 0, hintsUsed = 51),
            elapsedMillis = 70_000L,
            finalScore = 0
        )

        assertEquals(2, games.backfillLegacyScores())

        val completed = database.completedGameDao().getAll()
        val level = completed.first { it.sessionKey == levelStored.entity.sessionKey }
        val daily = completed.first { it.sessionKey == dailyStored.entity.sessionKey }
        // 3 player entries + 27 unit bonuses + puzzle bonus.
        assertEquals(1580, level.score)
        // Hint-only completion: no entry points, all unit/puzzle bonuses remain.
        assertEquals(1550, daily.score)
        assertEquals(
            level.score,
            database.gameSessionDao().getByKey(levelStored.entity.sessionKey)?.score
        )
        assertEquals(
            daily.score,
            database.gameSessionDao().getByKey(dailyStored.entity.sessionKey)?.score
        )
        assertEquals(level.score + daily.score, StatisticsRepository(database).overview().totalScore)
        // A second pass is a no-op and never changes the authoritative score.
        assertEquals(0, games.backfillLegacyScores())
    }

    // ============== REGRESSION TESTS ==============

    // 2026-01-15: epochDay=19788 -> floorMod(19788*7919+104729, 3)=floorMod(156,684,143,3)=0 -> EASY
    private val FIXED_DAILY_DATE = LocalDate.of(2026, 1, 15)
    // 2026-03-14: epochDay=19947 -> floorMod(19947*7919+104729, 3)=floorMod(157,945,743,3)=2 -> HARD
    private val FIXED_DAILY_DATE_2 = LocalDate.of(2026, 3, 14)

    @Test
    fun dailyCompletionIsPersistedByLocalDate() = runTest {
        // Regression: daily puzzle completion registered by local date, not session key
        val date = FIXED_DAILY_DATE
        val puzzle = puzzleRepository().getOrCreateDailyPuzzle(date)
        val statsRepo = StatisticsRepository(database)
        val games = gameRepository(clock = { 1_000_000L })

        // Verify puzzle difficulty is EASY for this date
        assertEquals(Difficulty.EASY, puzzle.difficulty)

        // Verify no completion exists yet
        val existingDaily = database.dailyPuzzleDao().getByDate(date.toString())
        assertTrue(existingDaily?.completed == false || existingDaily?.completed == null)

        // Complete the daily puzzle
        val stored = games.ensureSession(puzzle, GameMode.DAILY)
        val snapshot = SudokuGameSessionFactory.solvedSession(puzzle).snapshot()
        games.completeSession(stored, snapshot, elapsedMillis = 120_000L)

        // Verify daily puzzle marked as completed
        val dailyAfter = database.dailyPuzzleDao().getByDate(date.toString())
        assertTrue(dailyAfter?.completed == true)
        assertEquals(120_000L, dailyAfter?.elapsedMillis)

        // Verify completion record exists in completed_games table
        val completed = database.completedGameDao().getAll()
        val todayCompletion = completed.find { it.dailyDate == date.toString() }
        assertNotNull("Daily completion should be in completed_games table", todayCompletion)
        assertEquals(Difficulty.EASY.name, todayCompletion?.difficulty)

        // Verify Statistics shows the completion
        val overview = statsRepo.overview(date)
        assertEquals(1, overview.totalCompleted)
        assertEquals(1, overview.completionsByDifficulty[Difficulty.EASY])
    }

    @Test
    fun completingDailyOnNewDateCreatesNewRecord() = runTest {
        // Regression: new date should allow new daily completion regardless of previous
        val yesterday = FIXED_DAILY_DATE.minusDays(1)
        val today = FIXED_DAILY_DATE

        val puzzleRepo = puzzleRepository()
        val games = gameRepository(clock = { 2_000_000L })

        // Complete yesterday's daily
        val yesterdayPuzzle = puzzleRepo.getOrCreateDailyPuzzle(yesterday)
        val yesterdayStored = games.ensureSession(yesterdayPuzzle, GameMode.DAILY)
        games.completeSession(yesterdayStored, SudokuGameSessionFactory.solvedSession(yesterdayPuzzle).snapshot(), 100_000L)

        // Verify yesterday is complete
        var daily = database.dailyPuzzleDao().getByDate(yesterday.toString())
        assertTrue(daily?.completed == true)

        // Complete today's daily
        val todayPuzzle = puzzleRepo.getOrCreateDailyPuzzle(today)
        val todayStored = games.ensureSession(todayPuzzle, GameMode.DAILY)
        games.completeSession(todayStored, SudokuGameSessionFactory.solvedSession(todayPuzzle).snapshot(), 150_000L)

        // Verify today is complete
        daily = database.dailyPuzzleDao().getByDate(today.toString())
        assertTrue(daily?.completed == true)
        assertEquals(150_000L, daily?.elapsedMillis)

        // Verify both dates show in statistics
        val statsRepo = StatisticsRepository(database)
        val overview = statsRepo.overview(today)
        assertEquals(2, overview.totalCompleted)
    }

    @Test
    fun dailyCompletionSurvivesForceStopAndReboot() = runTest {
        // Regression: completion records persist across process death
        val date = FIXED_DAILY_DATE_2
        val puzzleRepo = puzzleRepository()
        val games = gameRepository(clock = { 3_000_000L })

        val puzzle = puzzleRepo.getOrCreateDailyPuzzle(date)
        val stored = games.ensureSession(puzzle, GameMode.DAILY)
        games.completeSession(stored, SudokuGameSessionFactory.solvedSession(puzzle).snapshot(), 200_000L)

        // Simulate process death by checking database directly
        val completed = database.completedGameDao().getAll()
        val todayCompletion = completed.find { it.dailyDate == date.toString() }
        assertNotNull("Completion should be persisted", todayCompletion)
        assertEquals(200_000L, todayCompletion?.durationMillis)

        // Verify statistics still works without fresh repository instance
        val statsRepo = StatisticsRepository(database, clock = { 3_000_000L })
        val overview = statsRepo.overview(date)
        assertEquals(1, overview.totalCompleted)
    }

    @Test
    fun dailyAndLevelCompletionsAreIsolated() = runTest {
        // Regression: daily completions don't affect level progress, and vice versa
        val date = FIXED_DAILY_DATE
        val puzzleRepo = puzzleRepository()

        // Complete a level puzzle (EASY level 1)
        val levelPuzzle = puzzleRepo.getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val games = gameRepository(clock = { 4_000_000L })
        val levelStored = games.ensureSession(levelPuzzle, GameMode.LEVEL)
        games.completeSession(levelStored, SudokuGameSessionFactory.solvedSession(levelPuzzle).snapshot(), 90_000L)

        // Complete the corresponding daily (EASY tier for this date)
        val dailyPuzzle = puzzleRepo.getOrCreateDailyPuzzle(date)
        val dailyStored = games.ensureSession(dailyPuzzle, GameMode.DAILY)
        games.completeSession(dailyStored, SudokuGameSessionFactory.solvedSession(dailyPuzzle).snapshot(), 110_000L)

        // Verify level progress counts only level completions
        val statsRepo = StatisticsRepository(database, clock = { 4_000_000L })
        val easyProgress = statsRepo.levelProgress(Difficulty.EASY)
        assertEquals(1, easyProgress.completedLevels.size)
        assertTrue(easyProgress.completedLevels.contains(1))
        assertEquals(2, easyProgress.currentLevel) // Next level is 2

        // Verify completions counted separately
        val overview = statsRepo.overview(date)
        assertEquals(2, overview.totalCompleted) // Total includes both
        assertEquals(2, overview.completionsByDifficulty[Difficulty.EASY]) // Both EASY
    }

    @Test
    fun levelPuzzleLoadsCorrectDifficultyAndLevel() = runTest {
        // Regression test: navigating to specific level loads that puzzle, not default level 1 EASY
        val games = gameRepository(clock = { 5_000_000L })

        // Request HARD level 5
        val hardPuzzle = puzzleRepository().getOrCreateLevelPuzzle(Difficulty.HARD, 5)
        val stored = games.ensureSession(hardPuzzle, GameMode.LEVEL)

        assertEquals(Difficulty.HARD, stored.puzzle.difficulty)
        assertEquals(5, stored.puzzle.level)
        assertEquals(GameMode.LEVEL, GameMode.fromStorage(stored.entity.mode))
    }

    @Test
    fun replayDoesNotIncrementLevelProgress() = runTest {
        // Regression test: replay of completed level doesn't count toward level progression
        val puzzleRepo = puzzleRepository()
        val games = gameRepository(clock = { 1_000_000L })

        // Complete level 1 EASY
        val puzzle = puzzleRepo.getOrCreateLevelPuzzle(Difficulty.EASY, 1)
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)
        games.completeSession(stored, SudokuGameSessionFactory.solvedSession(puzzle).snapshot(), 50_000L)

        // Verify level 1 is completed
        val statsRepo = StatisticsRepository(database)
        val progress = statsRepo.levelProgress(Difficulty.EASY)
        assertTrue(progress.completedLevels.contains(1))

        // Start and complete a replay
        val replayStored = games.ensureSession(puzzle, GameMode.REPLAY)
        games.completeSession(replayStored, SudokuGameSessionFactory.solvedSession(puzzle).snapshot(), 60_000L)

        // Verify level progress still shows only 1 completed level
        val progressAfterReplay = statsRepo.levelProgress(Difficulty.EASY)
        assertEquals(1, progressAfterReplay.completedLevels.size)
        assertEquals(setOf(1), progressAfterReplay.completedLevels)
    }
}

/** Small helpers that mirror what the ViewModel does, without Android dependencies. */
private object SudokuGameSessionFactory {

    fun create(
        puzzle: com.paper.sudoku.domain.model.SudokuPuzzle,
        mistakeLimit: Int = 3
    ): com.paper.sudoku.domain.game.SudokuGameSession =
        com.paper.sudoku.domain.game.SudokuGameSession(
            puzzle = puzzle,
            mistakeLimit = mistakeLimit
        )

    fun solvedSession(
        puzzle: com.paper.sudoku.domain.model.SudokuPuzzle
    ): com.paper.sudoku.domain.game.SudokuGameSession {
        val session = create(puzzle)
        val solution = puzzle.solution
        for (index in 0 until SudokuBoard.CELL_COUNT) {
            if (puzzle.isGiven(index)) continue
            session.selectCell(index)
            session.enterValue(solution[index])
        }
        return session
    }
}
