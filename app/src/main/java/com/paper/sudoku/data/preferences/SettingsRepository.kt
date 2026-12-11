package com.paper.sudoku.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalDate

val Context.sudokuSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "paper_sudoku_settings"
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    private val preferences: Flow<Preferences> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }

    val settings: Flow<AppSettings> = preferences.map { prefs ->
        AppSettings(
            soundEnabled = prefs[Keys.SOUND] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            highlightMatchingNumbers = prefs[Keys.HIGHLIGHT_MATCHING] ?: true,
            highlightMistakes = prefs[Keys.HIGHLIGHT_MISTAKES] ?: true,
            immediateConflictWarnings = prefs[Keys.CONFLICT_WARNINGS] ?: true,
            autoRemoveConflictingNotes = prefs[Keys.AUTO_REMOVE_NOTES] ?: true,
            mistakeLimit = (prefs[Keys.MISTAKE_LIMIT] ?: 3).coerceIn(0, 5),
            themeMode = ThemeMode.fromStorage(prefs[Keys.THEME_MODE])
        )
    }

    /** Last local date on which the daily invitation was displayed. */
    val dailyPromptLastShownDate: Flow<LocalDate?> = preferences.map { prefs ->
        prefs[Keys.DAILY_PROMPT_DATE]?.let { stored ->
            runCatching { LocalDate.parse(stored) }.getOrNull()
        }
    }

    suspend fun setSoundEnabled(enabled: Boolean) = edit { it[Keys.SOUND] = enabled }

    suspend fun setHapticsEnabled(enabled: Boolean) = edit { it[Keys.HAPTICS] = enabled }

    suspend fun setHighlightMatchingNumbers(enabled: Boolean) =
        edit { it[Keys.HIGHLIGHT_MATCHING] = enabled }

    suspend fun setHighlightMistakes(enabled: Boolean) =
        edit { it[Keys.HIGHLIGHT_MISTAKES] = enabled }

    suspend fun setImmediateConflictWarnings(enabled: Boolean) =
        edit { it[Keys.CONFLICT_WARNINGS] = enabled }

    suspend fun setAutoRemoveConflictingNotes(enabled: Boolean) =
        edit { it[Keys.AUTO_REMOVE_NOTES] = enabled }

    suspend fun setMistakeLimit(limit: Int) =
        edit { it[Keys.MISTAKE_LIMIT] = limit.coerceIn(0, 5) }

    suspend fun setThemeMode(mode: ThemeMode) =
        edit { it[Keys.THEME_MODE] = mode.name }

    /** Remembers that the daily invitation was seen on [date]. */
    suspend fun markDailyPromptShown(date: LocalDate) =
        edit { it[Keys.DAILY_PROMPT_DATE] = date.toString() }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit { block(it) }
    }

    private object Keys {
        val SOUND = booleanPreferencesKey("sound_enabled")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val HIGHLIGHT_MATCHING = booleanPreferencesKey("highlight_matching")
        val HIGHLIGHT_MISTAKES = booleanPreferencesKey("highlight_mistakes")
        val CONFLICT_WARNINGS = booleanPreferencesKey("conflict_warnings")
        val AUTO_REMOVE_NOTES = booleanPreferencesKey("auto_remove_notes")
        val MISTAKE_LIMIT = intPreferencesKey("mistake_limit")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DAILY_PROMPT_DATE = stringPreferencesKey("daily_prompt_shown_date")
    }
}
