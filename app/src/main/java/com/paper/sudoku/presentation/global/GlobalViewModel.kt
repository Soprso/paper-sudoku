package com.paper.sudoku.presentation.global

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.data.cloud.LeaderboardRepository
import com.paper.sudoku.data.cloud.LeaderboardStore
import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.Standing
import com.paper.sudoku.domain.global.appendPage
import com.paper.sudoku.domain.model.AvatarCatalog
import com.paper.sudoku.presentation.navigation.Routes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class GlobalState(
    val owner: String? = null,
    val member: String? = null,
    val standing: Standing? = null,
    val rows: List<Standing> = emptyList(),
    val more: Boolean = false,
    val loading: Boolean = false,
    val avatarNotice: String? = null,
    val refreshNotice: String? = null,
    val error: String? = null
)

/** Scoped to a navigation entry. Only server-confirmed membership enables participant reads. */
internal class GlobalViewModel(
    private val repository: LeaderboardStore = LeaderboardRepository()
) : ViewModel() {
    var state by mutableStateOf(GlobalState())
        private set
    private var job: Job? = null
    private var lastStanding: Standing? = null

    fun reachedMilestone(current: Standing): Boolean {
        val prior = lastStanding
        lastStanding = current
        return prior?.player?.id == current.player.id && listOf(100L, 10L, 3L, 1L).any {
            prior.rank > it && current.rank <= it
        }
    }

    private var pageFetchedAt = 0L

    private fun run(uid: String, operation: suspend LeaderboardStore.() -> Unit) {
        if (state.loading || state.owner != uid) return
        state = state.copy(loading = true, error = null, avatarNotice = null, refreshNotice = null)
        job = viewModelScope.launch {
            try {
                repository.operation()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                state = state.copy(error = "Couldn’t confirm Global data. Check your connection and try again.")
            } finally {
                if (state.owner == uid) state = state.copy(loading = false)
            }
        }
    }

    fun load(uid: String?, route: String, playerId: String?, retry: Boolean = false) {
        if (uid != state.owner) {
            lastStanding = null
            job?.cancel()
            state = GlobalState(owner = uid)
        }
        if (uid == null) return
        run(uid) {
            val id = if (retry) try {
                publish(uid)
            } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                if (e.code != com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                // A denied write must not prevent a permitted read. Reconfirm membership first.
                val current = memberId(uid)
                state = state.copy(refreshNotice = "Couldn’t update your score. Showing the last published standings.")
                current
            } else memberId(uid)
            if (id != state.member) state = GlobalState(uid, id, loading = true)
            if (id != null) {
                val target = if (route == Routes.PUBLIC_PLAYER_PROFILE) requireNotNull(playerId) else id
                state = state.copy(standing = standing(target))
                // Keep loaded pages when returning from a profile, but always
                // recheck membership and the owner's current standing first.
                if (route != Routes.PUBLIC_PLAYER_PROFILE && (retry || state.rows.isEmpty() ||
                    System.nanoTime() - pageFetchedAt > 60_000_000_000L ||
                    state.rows.any { it.player.id == id && it != state.standing })) {
                    fetchPage(emptyList())
                }
            }
        }
    }

    fun join(uid: String, alias: String) = run(uid) {
        val id = requireNotNull(publish(uid, alias))
        state = GlobalState(uid, id, loading = true)
        state = state.copy(standing = standing(id))
        fetchPage(emptyList())
    }

    fun leave(uid: String) = run(uid) {
        withdraw(uid)
        state = GlobalState(owner = uid)
    }

    fun setAvatar(uid: String, member: String, avatar: String?) {
        if (state.member != member || state.standing?.player?.id != member ||
            (avatar != null && AvatarCatalog.publicId(avatar) == null) ||
            state.standing?.player?.avatarId == avatar) return
        run(uid) {
            try {
                shareAvatar(uid, member, avatar)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (state.owner == uid && state.member == member) {
                    state = state.copy(avatarNotice = "Avatar change not confirmed. Check your connection, sync Profile and refresh. Sharing requires updated Global rules.")
                }
                return@run
            }
            if (state.owner != uid || state.member != member) return@run
            fun updated(row: Standing) = if (row.player.id != member) row else
                row.copy(player = row.player.copy(avatarId = avatar))
            state = state.copy(standing = state.standing?.let(::updated), rows = state.rows.map(::updated))
        }
    }

    fun next(uid: String) = run(uid) { fetchPage(state.rows) }

    private suspend fun LeaderboardStore.fetchPage(previous: List<Standing>) {
        val page = page(previous.lastOrNull()?.player)
        if (previous.isEmpty()) pageFetchedAt = System.nanoTime()
        val rows = appendPage(previous, page)
        state = state.copy(rows = rows, more = page.size == LeaderboardRepository.PAGE_SIZE && rows.size > previous.size)
    }
}
