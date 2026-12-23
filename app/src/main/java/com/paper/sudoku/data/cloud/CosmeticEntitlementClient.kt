package com.paper.sudoku.data.cloud

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.paper.sudoku.data.championship.ChampionshipApiClient
import com.paper.sudoku.data.championship.ContestIdentity
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.BoardWallpaper
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.json.JSONObject

/** Process-owned, independent of the gameplay backup and its guest-import prompt. */
internal class CosmeticEntitlementClient(
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val identity: ContestIdentity,
    origin: String,
    private val unit: String,
    private val read: suspend (String) -> Map<String, Any>? = { uid ->
        val doc = FirebaseFirestore.getInstance().document("users/$uid/cosmetics/entitlements")
            .get(Source.SERVER).awaitResult()
        check(!doc.metadata.hasPendingWrites() && !doc.metadata.isFromCache)
        doc.data
    }
) {
    private val api = origin.takeIf { it.isNotBlank() }?.let { ChampionshipApiClient(it, identity) }
    private val requests = Channel<String>(Channel.CONFLATED)

    fun current(owner: String) = settings.activeCosmeticOwner(owner) &&
        (identity.uid ?: PartitionIds.GUEST) == owner

    fun start(connectivity: Connectivity) {
        scope.launch {
            combine(settings.activePartition, connectivity.isOnline) { uid, online ->
                uid.takeIf { online && it != PartitionIds.GUEST }
            }.distinctUntilChanged().collect { it?.let(::retry) }
        }
        scope.launch {
            requests.receiveAsFlow().collectLatest { uid ->
                for (wait in listOf(0L, 3_000L, 12_000L, 45_000L)) {
                    delay(wait)
                    if (!current(uid) || !connectivity.isCurrentlyOnline()) break
                    try {
                        if (!refresh(uid)) break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Never discard cached items or pending sessions on transport failure.
                    }
                }
            }
        }
    }

    fun retry(uid: String) {
        if (uid != PartitionIds.GUEST && current(uid)) requests.trySend(uid)
    }

    internal suspend fun refresh(uid: String): Boolean {
        if (uid == PartitionIds.GUEST || !current(uid)) return false
        val doc = serverRequest("Read cosmetic entitlements") { read(uid) }
        if (!current(uid)) return false
        if (doc != null) check(doc["schemaVersion"] == 1L && doc["skins"] is List<*> && doc["wallpapers"] is List<*>)
        val skins = (doc?.get("skins") as? List<*>).orEmpty()
        val walls = (doc?.get("wallpapers") as? List<*>).orEmpty()
        return settings.replaceCloudCosmeticEntitlements(uid,
            BoardSkinId.entries.filterTo(mutableSetOf()) { it.requiresReward && it.storageKey in skins },
            BoardWallpaper.entries.filterTo(mutableSetOf()) { it != BoardWallpaper.ORIGINAL && it.storageKey in walls })
    }

    /** A null response means the server already granted this item on another device. */
    suspend fun prepare(uid: String, id: String): String? {
        check(current(uid) && uid != PartitionIds.GUEST && unit.isNotBlank())
        val reply = checkNotNull(api).request("/cosmetics/reward-session", uid, "POST",
            JSONObject().put("cosmeticId", id))
        check(current(uid))
        if (reply.json.getBoolean("alreadyUnlocked")) {
            retry(uid)
            return null
        }
        check(reply.json.getString("adUnit") == unit.substringAfterLast('/'))
        val nonce = reply.json.getString("sessionId")
        check(nonce.matches(Regex("[A-Za-z0-9_-]{43}")))
        val remaining = reply.json.getLong("expiresAt") - reply.serverNow
        check(remaining in 60_000L..900_000L)
        settings.recordCosmeticSession(uid, id, nonce, System.currentTimeMillis() + remaining)
        return nonce
    }

    fun finish(uid: String, id: String, nonce: String, earned: Boolean) {
        scope.launch {
            try {
                if (earned) settings.recordCosmeticSession(uid, id, nonce, 0L)
                else settings.cancelCosmeticSession(uid, nonce)
            } catch (_: java.io.IOException) {
                // The pre-show journal and the Admin grant are independent of this update.
            }
            if (earned) retry(uid)
        }
    }
}
