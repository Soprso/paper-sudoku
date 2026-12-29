package com.paper.sudoku.partition

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.PartitionIds
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * The v7 -> v8 migration must preserve every existing row and stamp it with the
 * guest partition. Data is re-attributed to the last signed-in account later,
 * by the one-time DataStore ownership migration, not by deleting or recreating
 * tables.
 *
 * The test builds a real v7 database file from the v7 schema, opens it with the
 * production Room configuration at version 12, and reads the rows back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseMigrationTest {

    @Test
    fun `migration 7 to 8 keeps sessions completions and daily rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test-${UUID.randomUUID()}.db"
        createVersion7Database(context, name)

        val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12
            )
            .allowMainThreadQueries()
            .build()

        try {
            val session = kotlinx.coroutines.runBlocking {
                database.gameSessionDao().getAll()
            }.single()
            assertEquals(PartitionIds.GUEST, session.ownerUid)
            assertEquals("level:EASY:1", session.sessionKey)
            assertEquals(1, session.mistakes)
            assertEquals(0, session.fastPencilUses)
            assertEquals(false, session.fastPencilBonus)

            val completed = kotlinx.coroutines.runBlocking {
                database.completedGameDao().getAll()
            }.single()
            assertEquals(PartitionIds.GUEST, completed.ownerUid)
            assertEquals(500, completed.finalScore)
            assertEquals(false, completed.futureSight)

            val daily = kotlinx.coroutines.runBlocking {
                database.dailyPuzzleDao().getByDate("2026-12-14")
            }
            assertEquals(PartitionIds.GUEST, daily?.ownerUid)
            assertEquals(true, daily?.completed)
            assertEquals(3000L, daily?.elapsedMillis)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    private fun createVersion7Database(context: Context, name: String) {
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null)
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `puzzles` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `puzzle` TEXT NOT NULL, `solution` TEXT NOT NULL,
                `difficulty` TEXT NOT NULL, `level` INTEGER NOT NULL,
                `seed` INTEGER NOT NULL, `classifiedDifficulty` TEXT,
                `createdAt` INTEGER NOT NULL)
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_puzzles_difficulty_level` " +
                "ON `puzzles` (`difficulty`, `level`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `daily_puzzles` (
                `date` TEXT NOT NULL, `puzzle` TEXT NOT NULL,
                `solution` TEXT NOT NULL, `difficulty` TEXT NOT NULL,
                `seed` INTEGER NOT NULL, `generatedAt` INTEGER NOT NULL,
                `completed` INTEGER NOT NULL, `completedAt` INTEGER,
                `elapsedMillis` INTEGER NOT NULL, PRIMARY KEY(`date`))
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `game_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionKey` TEXT NOT NULL, `mode` TEXT NOT NULL,
                `puzzleId` INTEGER, `dailyDate` TEXT,
                `difficulty` TEXT NOT NULL, `level` INTEGER,
                `initialGrid` TEXT NOT NULL, `solution` TEXT NOT NULL,
                `playerGrid` TEXT NOT NULL, `notes` TEXT NOT NULL,
                `hintedCells` TEXT NOT NULL, `lockedCells` TEXT NOT NULL,
                `mistakes` INTEGER NOT NULL, `hintsUsed` INTEGER NOT NULL,
                `elapsedMillis` INTEGER NOT NULL, `status` TEXT NOT NULL,
                `startedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                `completedAt` INTEGER, `score` INTEGER NOT NULL,
                `manualEntryPoints` INTEGER NOT NULL,
                `rowBonusPoints` INTEGER NOT NULL,
                `columnBonusPoints` INTEGER NOT NULL,
                `boxBonusPoints` INTEGER NOT NULL,
                `puzzleCompletionBonus` INTEGER NOT NULL)
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_game_sessions_sessionKey` " +
                "ON `game_sessions` (`sessionKey`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_game_sessions_status_updatedAt` " +
                "ON `game_sessions` (`status`, `updatedAt`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_game_sessions_mode_puzzleId_status` " +
                "ON `game_sessions` (`mode`, `puzzleId`, `status`)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `completed_games` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sessionKey` TEXT NOT NULL, `puzzleId` INTEGER,
                `difficulty` TEXT NOT NULL, `level` INTEGER,
                `dailyDate` TEXT, `isDaily` INTEGER NOT NULL,
                `durationMillis` INTEGER NOT NULL, `mistakes` INTEGER NOT NULL,
                `hintsUsed` INTEGER NOT NULL, `completedAt` INTEGER NOT NULL,
                `wasPerfect` INTEGER NOT NULL, `score` INTEGER NOT NULL,
                `originalGrid` TEXT, `completedGrid` TEXT,
                `manualEntryPoints` INTEGER NOT NULL,
                `rowBonusPoints` INTEGER NOT NULL,
                `columnBonusPoints` INTEGER NOT NULL,
                `boxBonusPoints` INTEGER NOT NULL,
                `puzzleCompletionBonus` INTEGER NOT NULL,
                `difficultyMultiplier` REAL NOT NULL,
                `finalScore` INTEGER NOT NULL)
            """.trimIndent()
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_completed_games_sessionKey` " +
                "ON `completed_games` (`sessionKey`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_completed_games_completedAt` " +
                "ON `completed_games` (`completedAt`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_completed_games_dailyDate` " +
                "ON `completed_games` (`dailyDate`)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_completed_games_difficulty_level` " +
                "ON `completed_games` (`difficulty`, `level`)"
        )

        db.execSQL(
            """
            INSERT INTO game_sessions
                (sessionKey, mode, puzzleId, dailyDate, difficulty, level,
                 initialGrid, solution, playerGrid, notes, hintedCells,
                 lockedCells, mistakes, hintsUsed, elapsedMillis, status,
                 startedAt, updatedAt, completedAt, score, manualEntryPoints,
                 rowBonusPoints, columnBonusPoints, boxBonusPoints,
                 puzzleCompletionBonus)
            VALUES
                ('level:EASY:1', 'LEVEL', 1, NULL, 'EASY', 1,
                 'grid', 'solution', 'player', '', '', '', 1, 2, 3000,
                 'IN_PROGRESS', 100, 200, NULL, 0, 0, 0, 0, 0, 0)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO completed_games
                (sessionKey, puzzleId, difficulty, level, dailyDate, isDaily,
                 durationMillis, mistakes, hintsUsed, completedAt, wasPerfect,
                 score, originalGrid, completedGrid, manualEntryPoints,
                 rowBonusPoints, columnBonusPoints, boxBonusPoints,
                 puzzleCompletionBonus, difficultyMultiplier, finalScore)
            VALUES
                ('level:EASY:1', 1, 'EASY', 1, NULL, 0, 3000, 1, 2, 200,
                 0, 500, 'grid', 'solution', 500, 0, 0, 0, 0, 1.0, 500)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO daily_puzzles
                (date, puzzle, solution, difficulty, seed, generatedAt,
                 completed, completedAt, elapsedMillis)
            VALUES ('2026-12-14', 'grid', 'solution', 'EASY', 7, 100,
                    1, 200, 3000)
            """.trimIndent()
        )
        db.version = 7
        db.close()
    }
}
