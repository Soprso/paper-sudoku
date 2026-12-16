package com.paper.sudoku.data.retention

import com.paper.sudoku.data.preferences.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The single gameplay boundary used by every board mode. */
class GameplayActivityTracker(
    private val settings: SettingsRepository,
    private val scheduler: ReminderScheduler,
    private val scope: CoroutineScope
) {
    fun record(mode: String) {
        scope.launch {
            settings.recordMeaningfulActivity(mode)
            scheduler.reschedule()
        }
    }
}
