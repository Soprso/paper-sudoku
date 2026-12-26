package com.paper.sudoku.data.retention

import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.championship.ContestError
import com.paper.sudoku.data.championship.Event
import com.paper.sudoku.data.championship.Phase
import kotlinx.coroutines.launch

/** Observe only successful existing requests. Never predict an event from the device clock. */
internal fun SudokuApplication.observeContest(uid: String, event: Event) {
    if (authRepository.currentAccount.value?.uid != uid) return
    sight?.championship?.value = true
    val active = when (event.phase) {
        Phase.REGISTRATION -> event.remainingSeats > 0
        Phase.PLAYING, Phase.PUBLISHED -> true
        else -> false
    }
    applicationScope.launch {
        settingsRepository.updateLocal(uid) {
            val key = "${event.id}:${event.phase.name}"
            val last = value("contest")
            if (last != null && last.substringBefore(':') > event.id) this
            else if (key == last && !active) viewed("contest", key)
            else put("contest", key, active)
        }
    }
}

internal fun SudokuApplication.contestFailure(error: Throwable) {
    if ((error as? ContestError)?.code == "CHAMPIONSHIP_DISABLED") sight?.championship?.value = false
}

internal fun SudokuApplication.observeAwards(uid: String, medal: String?, reward: String?) {
    if (authRepository.currentAccount.value?.uid != uid || sight?.championship?.value != true) return
    applicationScope.launch {
        settingsRepository.updateLocal(uid) {
            var next = this
            if (medal != null && medal > value("medal").orEmpty()) next = next.put("medal", medal)
            val latest = listOfNotNull(medal, reward).maxOrNull()
            if (latest != null && latest > value("reward").orEmpty()) next = next.put("reward", latest)
            next
        }
    }
}
