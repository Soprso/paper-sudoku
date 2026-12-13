package com.paper.sudoku.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.PlayerProfile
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

    /**
     * The locally stored profile identity. Missing or blank values fall back to
     * the friendly defaults, so a fresh install always has a usable profile.
     */
    val playerProfile: Flow<PlayerProfile> = preferences.map { prefs ->
        PlayerProfile(
            name = prefs[Keys.PLAYER_NAME]
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: PlayerProfile.DEFAULT_NAME,
            avatarId = prefs[Keys.PLAYER_AVATAR]
                ?.takeIf { it.isNotBlank() }
                ?: PlayerProfile.DEFAULT_AVATAR_ID
        )
    }

    /**
     * Session keys of classic gameplay sessions that became active but whose
     * normal exit has not yet been confirmed. A non-empty set means the last
     * run may have ended without a clean save, so the next launch can offer
     * to continue.
     */
    val activeInterruptions: Flow<Set<String>> = preferences.map { prefs ->
        prefs[Keys.INTERRUPTED_SESSIONS] ?: emptySet()
    }

    /** Achievement badges whose conditions have already been satisfied. */
    val unlockedAchievementIds: Flow<Set<String>> = preferences.map { prefs ->
        prefs[Keys.UNLOCKED_ACHIEVEMENTS] ?: emptySet()
    }

    /** Unlock badges waiting to be shown once in the Profile notification. */
    val pendingAchievementNotifications: Flow<Set<String>> = preferences.map { prefs ->
        prefs[Keys.PENDING_ACHIEVEMENT_NOTIFICATIONS] ?: emptySet()
    }

    /**
     * False until the first achievement evaluation seeds historical unlocks.
     * Seeding deliberately does not queue notifications, so a long-time player
     * is not flooded with old badges on the first launch after this feature.
     */
    val achievementSystemInitialized: Flow<Boolean> = preferences.map { prefs ->
        prefs[Keys.ACHIEVEMENTS_INITIALIZED] ?: false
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

    /**
     * Stores the display name. Blank names clear the key so the default is shown;
     * names are trimmed and capped to keep the header layout safe.
     */
    suspend fun setPlayerName(name: String) = edit { prefs ->
        val clean = name.trim().take(PlayerProfile.MAX_NAME_LENGTH)
        if (clean.isEmpty()) {
            prefs.remove(Keys.PLAYER_NAME)
        } else {
            prefs[Keys.PLAYER_NAME] = clean
        }
    }

    suspend fun setPlayerAvatar(avatarId: String) = edit { prefs ->
        if (avatarId.isBlank()) {
            prefs.remove(Keys.PLAYER_AVATAR)
        } else {
            prefs[Keys.PLAYER_AVATAR] = avatarId
        }
    }

    /** Idempotently records achievement badges that have been earned. */
    suspend fun mergeUnlockedAchievements(ids: Set<String>) = edit { prefs ->
        if (ids.isEmpty()) return@edit
        val current = prefs[Keys.UNLOCKED_ACHIEVEMENTS] ?: emptySet()
        prefs[Keys.UNLOCKED_ACHIEVEMENTS] = current + ids
    }

    /** Queues newly earned badges for a single unlock notification. */
    suspend fun addPendingAchievementNotifications(ids: Set<String>) = edit { prefs ->
        if (ids.isEmpty()) return@edit
        val current = prefs[Keys.PENDING_ACHIEVEMENT_NOTIFICATIONS] ?: emptySet()
        prefs[Keys.PENDING_ACHIEVEMENT_NOTIFICATIONS] = current + ids
    }

    /** Removes a badge after its notification has been dismissed. */
    suspend fun removePendingAchievementNotification(id: String) = edit { prefs ->
        val current = prefs[Keys.PENDING_ACHIEVEMENT_NOTIFICATIONS] ?: emptySet()
        val remaining = current - id
        if (remaining.isEmpty()) {
            prefs.remove(Keys.PENDING_ACHIEVEMENT_NOTIFICATIONS)
        } else {
            prefs[Keys.PENDING_ACHIEVEMENT_NOTIFICATIONS] = remaining
        }
    }

    suspend fun markAchievementSystemInitialized() =
        edit { it[Keys.ACHIEVEMENTS_INITIALIZED] = true }

    /** Remembers that the daily invitation was seen on [date]. */
    suspend fun markDailyPromptShown(date: LocalDate) =
        edit { it[Keys.DAILY_PROMPT_DATE] = date.toString() }

    /**
     * Records that classic gameplay for [sessionKey] is active. Called when an
     * IN_PROGRESS session loads and its timer starts. The entry stays until
     * the session exits normally, so a process that dies in between leaves it
     * behind as the interruption signal.
     */
    suspend fun markGameplayActive(sessionKey: String) =
        edit { prefs ->
            val current = prefs[Keys.INTERRUPTED_SESSIONS] ?: emptySet()
            prefs[Keys.INTERRUPTED_SESSIONS] = current + sessionKey
        }

    /**
     * Forgets [sessionKey] once it has exited and its final save succeeded.
     * Only called on a confirmed normal exit, so a failed save keeps the
     * marker in place and the interruption is still reported.
     */
    suspend fun clearInterruptionMarker(sessionKey: String) =
        edit { prefs ->
            val current = prefs[Keys.INTERRUPTED_SESSIONS] ?: emptySet()
            val remaining = current - sessionKey
            if (remaining.isEmpty()) {
                prefs.remove(Keys.INTERRUPTED_SESSIONS)
            } else {
                prefs[Keys.INTERRUPTED_SESSIONS] = remaining
            }
        }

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
        val INTERRUPTED_SESSIONS = stringSetPreferencesKey("interrupted_sessions")
        val PLAYER_NAME = stringPreferencesKey("player_name")
        val PLAYER_AVATAR = stringPreferencesKey("player_avatar")
        val UNLOCKED_ACHIEVEMENTS = stringSetPreferencesKey("unlocked_achievements")
        val PENDING_ACHIEVEMENT_NOTIFICATIONS =
            stringSetPreferencesKey("pending_achievement_notifications")
        val ACHIEVEMENTS_INITIALIZED = booleanPreferencesKey("achievements_initialized")
    }
}
