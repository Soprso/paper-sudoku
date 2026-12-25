package com.paper.sudoku.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.paper.sudoku.data.dao.CompletedGameDao
import com.paper.sudoku.data.dao.DailyPuzzleDao
import com.paper.sudoku.data.dao.GameSessionDao
import com.paper.sudoku.data.dao.PuzzleDao
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.entity.PuzzleEntity
import com.paper.sudoku.data.repository.PencilDao
import com.paper.sudoku.data.repository.PencilOperation
import com.paper.sudoku.data.repository.PencilPurchase
import com.paper.sudoku.data.repository.PencilPurchaseDao

@Database(
    entities = [
        PuzzleEntity::class,
        DailyPuzzleEntity::class,
        GameSessionEntity::class,
        PencilOperation::class,
        PencilPurchase::class,
        CompletedGameEntity::class
    ],
    version = 12,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun puzzleDao(): PuzzleDao
    abstract fun dailyPuzzleDao(): DailyPuzzleDao
    abstract fun gameSessionDao(): GameSessionDao
    abstract fun completedGameDao(): CompletedGameDao
    abstract fun pencilDao(): PencilDao
    abstract fun pencilPurchaseDao(): PencilPurchaseDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        /**
         * v1 -> v2: capture the original (givens) and solved boards for every
         * completed game so a finished page can be re-rendered read-only. Both
         * columns are nullable so existing rows keep working untouched.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE completed_games ADD COLUMN originalGrid TEXT"
                )
                database.execSQL(
                    "ALTER TABLE completed_games ADD COLUMN completedGrid TEXT"
                )
            }
        }

        /**
         * v2 -> v3: add score column to completed_games for scoring system.
         * Default is 0 for legacy rows.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE completed_games ADD COLUMN score INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /**
         * v3 -> v4: add score column to game_sessions for persisting score during
         * in-progress games so scores are restored on app restart.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE game_sessions ADD COLUMN score INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /** v4 -> v5: persist the authoritative score breakdown on sessions and completions. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                val columns = listOf(
                    "manualEntryPoints",
                    "rowBonusPoints",
                    "columnBonusPoints",
                    "boxBonusPoints",
                    "puzzleCompletionBonus"
                )
                for (table in listOf("game_sessions", "completed_games")) {
                    columns.forEach { column ->
                        database.execSQL(
                            "ALTER TABLE $table ADD COLUMN $column INTEGER NOT NULL DEFAULT 0"
                        )
                    }
                }
                // Preserve old totals and represent their historical scoring
                // breakdown as the point components awarded by the shipped rules.
                database.execSQL(
                    """
                    UPDATE completed_games SET
                      rowBonusPoints = CASE WHEN score > 0 THEN 450 ELSE 0 END,
                      columnBonusPoints = CASE WHEN score > 0 THEN 450 ELSE 0 END,
                      boxBonusPoints = CASE WHEN score > 0 THEN 450 ELSE 0 END,
                      puzzleCompletionBonus = CASE WHEN score > 0 THEN 200 ELSE 0 END,
                      manualEntryPoints = CASE WHEN score > 1550 THEN score - 1550 ELSE 0 END
                    """.trimIndent()
                )
            }
        }

        /**
         * v5 -> v6: add difficulty multiplier and final score columns to
         * completed_games for the difficulty-aware scoring system.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE completed_games ADD COLUMN difficultyMultiplier REAL NOT NULL DEFAULT 1.0"
                )
                database.execSQL(
                    "ALTER TABLE completed_games ADD COLUMN finalScore INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /** v6 -> v7: persist locked cells for correctly accepted entries. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE game_sessions ADD COLUMN lockedCells TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        /**
         * v7 -> v8: account-partitioned local storage.
         *
         * Every player row is stamped with an `ownerUid`. Pre-migration rows
         * start in the guest partition and are re-attributed to the last
         * signed-in account by the one-time ownership migration once the
         * DataStore is available. Daily puzzle completion moves to a composite
         * (date, ownerUid) primary key so it is no longer globally shared.
         *
         * No user data is deleted or recreated: session/completion rows only
         * gain a column, and the daily table is rebuilt with an INSERT..SELECT
         * that preserves every existing row.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE game_sessions ADD COLUMN ownerUid TEXT NOT NULL DEFAULT 'guest'"
                )
                database.execSQL(
                    "ALTER TABLE completed_games ADD COLUMN ownerUid TEXT NOT NULL DEFAULT 'guest'"
                )

                // daily_puzzles needs a new composite primary key, so rebuild it
                // while copying every row verbatim into the guest partition.
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS daily_puzzles_new (
                        date TEXT NOT NULL,
                        ownerUid TEXT NOT NULL DEFAULT 'guest',
                        puzzle TEXT NOT NULL,
                        solution TEXT NOT NULL,
                        difficulty TEXT NOT NULL,
                        seed INTEGER NOT NULL,
                        generatedAt INTEGER NOT NULL,
                        completed INTEGER NOT NULL,
                        completedAt INTEGER,
                        elapsedMillis INTEGER NOT NULL,
                        PRIMARY KEY(date, ownerUid)
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    """
                    INSERT INTO daily_puzzles_new
                        (date, ownerUid, puzzle, solution, difficulty, seed,
                         generatedAt, completed, completedAt, elapsedMillis)
                    SELECT date, 'guest', puzzle, solution, difficulty, seed,
                           generatedAt, completed, completedAt, elapsedMillis
                    FROM daily_puzzles
                    """.trimIndent()
                )
                database.execSQL("DROP TABLE daily_puzzles")
                database.execSQL("ALTER TABLE daily_puzzles_new RENAME TO daily_puzzles")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_daily_puzzles_ownerUid " +
                        "ON daily_puzzles(ownerUid)"
                )

                // Replace the globally unique session/completion keys with
                // partition-scoped keys and mirrored owner-first indexes.
                database.execSQL("DROP INDEX IF EXISTS index_game_sessions_sessionKey")
                database.execSQL("DROP INDEX IF EXISTS index_game_sessions_status_updatedAt")
                database.execSQL(
                    "DROP INDEX IF EXISTS index_game_sessions_mode_puzzleId_status"
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "index_game_sessions_ownerUid_sessionKey " +
                        "ON game_sessions(ownerUid, sessionKey)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "index_game_sessions_ownerUid_status_updatedAt " +
                        "ON game_sessions(ownerUid, status, updatedAt)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "index_game_sessions_ownerUid_mode_puzzleId_status " +
                        "ON game_sessions(ownerUid, mode, puzzleId, status)"
                )

                database.execSQL("DROP INDEX IF EXISTS index_completed_games_sessionKey")
                database.execSQL("DROP INDEX IF EXISTS index_completed_games_completedAt")
                database.execSQL("DROP INDEX IF EXISTS index_completed_games_dailyDate")
                database.execSQL(
                    "DROP INDEX IF EXISTS index_completed_games_difficulty_level"
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "index_completed_games_ownerUid_sessionKey " +
                        "ON completed_games(ownerUid, sessionKey)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "index_completed_games_ownerUid_completedAt " +
                        "ON completed_games(ownerUid, completedAt)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "index_completed_games_ownerUid_dailyDate " +
                        "ON completed_games(ownerUid, dailyDate)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "index_completed_games_ownerUid_difficulty_level " +
                        "ON completed_games(ownerUid, difficulty, level)"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE game_sessions ADD COLUMN fastPencilUses INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE game_sessions ADD COLUMN fastPencilBonus INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""CREATE TABLE pencil_outbox (
                    uid TEXT NOT NULL PRIMARY KEY, id TEXT NOT NULL, attempt TEXT NOT NULL,
                    board TEXT NOT NULL, input TEXT NOT NULL, result TEXT NOT NULL, phase TEXT NOT NULL)""")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("""CREATE TABLE pencil_purchases (
                    uid TEXT NOT NULL, token TEXT NOT NULL, product TEXT NOT NULL,
                    quantity INTEGER NOT NULL, state TEXT NOT NULL,
                    createdAt INTEGER NOT NULL, PRIMARY KEY(uid, token))""")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE completed_games ADD COLUMN futureSight INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "paper-sudoku.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
                    .addMigrations(MIGRATION_9_10)
                    .addMigrations(MIGRATION_10_11, MIGRATION_11_12)
                    .build()
                    .also { instance = it }
            }
    }
}
