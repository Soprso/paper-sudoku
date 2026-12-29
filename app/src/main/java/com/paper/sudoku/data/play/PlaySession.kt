package com.paper.sudoku.data.play

import android.util.Log
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.games.GamesActivityResultCodes
import com.google.android.gms.games.GamesClientStatusCodes
import com.google.android.gms.games.PlayGames
import com.google.android.gms.games.achievement.Achievement
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.MainActivity
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.cloud.awaitResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal class PlaySession(private val activity: MainActivity, private val app: SudokuApplication) {
    private val progress get() = app.playProgress
    private val players get() = PlayGames.getPlayersClient(activity)
    private val auth get() = PlayGames.getGamesSignInClient(activity)
    private val achievements get() = PlayGames.getAchievementsClient(activity)
    private val refresh = MutableStateFlow(0)
    data class Status(val owner: String? = null, val text: String = "Checking connection…",
                      val name: String? = null, val busy: Boolean = false, val failed: Boolean = false)
    private val state = MutableStateFlow(Status())
    val status = state.asStateFlow()
    val viewerError = MutableStateFlow<String?>(null)
    private val viewer = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        debug("Native achievements result=${it.resultCode}")
        viewerError.value = when (it.resultCode) {
            GamesActivityResultCodes.RESULT_APP_MISCONFIGURED -> "Check the Play Games configuration for this app."
            GamesActivityResultCodes.RESULT_NETWORK_FAILURE -> "Google Play couldn't connect. Try again online."
            GamesActivityResultCodes.RESULT_RECONNECT_REQUIRED, GamesActivityResultCodes.RESULT_SIGN_IN_FAILED ->
                "Sign in to Play Games again."
            GamesActivityResultCodes.RESULT_LICENSE_FAILED -> "Google Play couldn't verify access to this game."
            else -> null
        }
    }

    private fun current(owner: String) = app.partitionState.current == owner &&
        app.authRepository.currentAccount.value?.uid == owner && !app.partitionState.retired(owner) &&
        app.deletion.acceptedUid != owner

    private fun debug(text: String) { if (BuildConfig.DEBUG) Log.d("PaperGames", text) }
    private fun failure(stage: String, e: Exception) {
        Log.w("PaperGames", "$stage: ${(e as? ApiException)?.statusCode ?: e.javaClass.simpleName}")
    }
    fun retry() { refresh.update { it + 1 } }

    fun start() = activity.lifecycleScope.launch {
        app.partitionState.awaitReady()
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            combine(app.partitionState.active, app.authRepository.currentAccount,
                app.connectivityMonitor.isOnline, refresh) { owner, account, online, _ ->
                Triple(owner, account?.uid, online)
            }.collectLatest { (owner, uid, online) ->
                val name = if (owner == uid) progress.name(owner) else null
                state.value = Status(uid, name = name)
                if (!online) {
                    state.value = Status(uid, "Offline · Sync resumes automatically", name)
                    return@collectLatest
                }
                try {
                    val authenticated = auth.isAuthenticated.awaitResult().isAuthenticated
                    debug("Platform authenticated=$authenticated")
                    if (!authenticated || uid == null || owner != uid || !current(owner)) {
                        state.value = Status(uid, if (uid == null) "Sign in to Sudoku to sync" else "Sign in to Play Games", name)
                        return@collectLatest
                    }
                    progress.changes(owner).conflate().collect { (bound, wanted) ->
                        if (bound == null) {
                            state.value = Status(uid, "Link your Play Games profile")
                            return@collect
                        }
                        for (delayMs in listOf(0L, 5_000L, 30_000L)) {
                            delay(delayMs)
                            try {
                                val player = checkedPlayer(owner, bound)
                                val label = player.displayName
                                if (progress.name(owner) != label) progress.confirm(owner, bound, label)
                                val pending = progress.pending(owner)
                                state.value = Status(uid, "Connected", label)
                                if (wanted.isNullOrEmpty()) break
                                if (pending.isNotEmpty()) {
                                    state.value = Status(uid, "Synchronizing · ${pending.size} pending", label, busy = true)
                                    sync(owner, bound)
                                }
                                val left = progress.pending(owner).size
                                debug("Pending after verification=$left")
                                if (left > 0) throw Unconfirmed()
                                state.value = Status(uid, "Synchronized", label)
                                break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                failure("Sync", e)
                                if (!current(owner)) break
                                val count = progress.pending(owner).size
                                val reason = when (e) {
                                    is ProfileMismatch -> "Switch to the linked Play Games profile"
                                    is StaleCatalog -> "Sync paused · Google Play returned cached data only"
                                    is CatalogUnavailable -> "Google Play couldn't load this game's achievements"
                                    is ApiException -> if (e.statusCode == GamesClientStatusCodes.APP_MISCONFIGURED)
                                        "Sync blocked · Check Play Games setup (26508)"
                                    else "Sync failed (Google Play ${e.statusCode})"
                                    else -> "Sync failed"
                                }
                                state.value = Status(uid, "$reason · $count pending", progress.name(owner), failed = true)
                                if (e is ApiException && e.statusCode in listOf(10, 26502, 26508)) break
                                if (e !is ApiException && e !is Unconfirmed) break
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure("Authentication", e)
                    state.value = Status(uid, "Couldn't connect to Play Games", name, failed = true)
                }
            }
        }
    }

    // Compare the same Player field used at pairing, never another ID namespace.
    private suspend fun checkedPlayer(owner: String, bound: String) = players.currentPlayer.awaitResult().also {
        currentCoroutineContext().ensureActive()
        if (!current(owner) || it.playerId != bound) throw ProfileMismatch()
    }

    private val targets by lazy { playTargets.values.associateBy { activity.getString(it.resource) } }

    private suspend fun readBack(owner: String, bound: String): Map<PlayTarget, Int> {
        checkedPlayer(owner, bound)
        val result = achievements.load(true).awaitResult()
        val buffer = result.get() ?: throw CatalogUnavailable()
        val values = mutableMapOf<PlayTarget, Int>()
        try {
            debug("Google catalog count=${buffer.count} stale=${result.isStale}")
            for (item in buffer) {
                val target = targets[item.achievementId] ?: continue
                if (item.type == Achievement.TYPE_INCREMENTAL) {
                    if (target.steps != item.totalSteps) continue
                } else if (target.steps != 0) continue
                values[target] = when {
                    item.state == Achievement.STATE_UNLOCKED -> target.steps.coerceAtLeast(1)
                    target.steps > 0 -> item.currentSteps.coerceAtMost(target.steps - 1)
                    else -> 0
                }
            }
        } finally {
            buffer.release()
        }
        checkedPlayer(owner, bound)
        debug("Matched=${values.size} standardUnlocked=${values.count { it.key.steps == 0 && it.value == 1 }} " +
            "incremental=${values.filter { it.key.steps > 0 && it.value > 0 }.map { "${it.value}/${it.key.steps}" }}")
        if (values.isEmpty()) throw CatalogUnavailable()
        if (result.isStale) throw StaleCatalog()
        return values
    }

    private suspend fun sync(owner: String, bound: String) {
        // Unauthorized writes can still change the SDK cache. Require a fresh catalog
        // before submitting work and verify the resulting values before saving receipts.
        val before = readBack(owner, bound)
        var attempted = false
        progress.drain(owner, bound, { current(owner) },
            verify = { if (attempted) readBack(owner, bound) else before }) { target, value ->
            if ((before[target] ?: return@drain) >= value) return@drain
            val incremental = target.steps > 0
            checkedPlayer(owner, bound)
            val id = activity.getString(target.resource)
            attempted = true
            try {
                if (target.steps == 0) achievements.unlockImmediate(id).awaitResult()
                else achievements.setStepsImmediate(id, value).awaitResult()
                debug("SDK completed ${activity.resources.getResourceEntryName(target.resource)} value=$value")
            } catch (e: ApiException) {
                failure(if (incremental) "setStepsImmediate" else "unlockImmediate", e)
                throw e
            }
        }
    }

    data class Pairing(val owner: String, val player: String, val label: String, val account: String)

    suspend fun open(owner: String?, confirmation: Pairing? = null): Pairing? {
        viewerError.value = null
        try {
            if (!auth.isAuthenticated.awaitResult().isAuthenticated && !auth.signIn().awaitResult().isAuthenticated)
                error("Not authenticated")
            val player = players.currentPlayer.awaitResult()
            val id = requireNotNull(player.playerId)
            if (owner != null) {
                check(current(owner))
                when (progress.link(owner, id)) {
                    PlayProgress.Link.CONFLICT -> throw ProfileMismatch()
                    PlayProgress.Link.NEW -> {
                        val account = app.authRepository.currentAccount.value
                        check(account?.uid == owner)
                        if (confirmation == null) return Pairing(owner, id, player.displayName,
                            account.email ?: account.displayName ?: "this Sudoku account")
                        if (confirmation.owner != owner || confirmation.player != id || !current(owner) ||
                            !progress.confirm(owner, id, player.displayName)) throw ProfileMismatch()
                    }
                    PlayProgress.Link.MATCH -> Unit
                }
            }
            // Launch independently of network write completion. Resume will reconcile the queue.
            val intent = achievements.achievementsIntent.awaitResult()
            if (owner != null) checkedPlayer(owner, id)
            activity.lifecycle.withResumed { viewer.launch(intent) }
            debug("Native achievements launched")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure("Open achievements", e)
            viewerError.value = if (e is ProfileMismatch) "Switch to the linked Play Games profile or Sudoku account."
                else "Couldn't open Google Play achievements. Check your connection and try again."
        }
        return null
    }

    private class ProfileMismatch : Exception()
    private class CatalogUnavailable : Exception()
    private class StaleCatalog : Exception()
    private class Unconfirmed : Exception()
}
