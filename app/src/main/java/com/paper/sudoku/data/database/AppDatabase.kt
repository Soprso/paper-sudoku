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

@Database(
    entities = [
        PuzzleEntity::class,
        DailyPuzzleEntity::class,
        GameSessionEntity::class,
        CompletedGameEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun puzzleDao(): PuzzleDao
    abstract fun dailyPuzzleDao(): DailyPuzzleDao
    abstract fun gameSessionDao(): GameSessionDao
    abstract fun completedGameDao(): CompletedGameDao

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

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "paper-sudoku.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .build()
                    .also { instance = it }
            }
    }
}
