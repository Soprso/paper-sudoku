package com.paper.sudoku.data.repository

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import com.paper.sudoku.data.cloud.Connectivity
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

enum class PencilPack(val product: String, val count: Int, val title: String) {
    SMALL("fast_pencil_5", 5, "Small Pack"),
    MEDIUM("fast_pencil_10", 10, "Medium Pack"),
    LARGE("fast_pencil_20", 20, "Large Pack")
}

internal fun playAccount(uid: String) = MessageDigest.getInstance("SHA-256")
    .digest("paper-sudoku:$uid".toByteArray()).joinToString("") { "%02x".format(it) }

internal enum class Checkout { CANCELLED, FAILED, PENDING, VERIFY, OTHER_ACCOUNT }

internal fun checkout(code: Int, state: Int, account: String?, uid: String?): Checkout = when {
    code == BillingClient.BillingResponseCode.USER_CANCELED -> Checkout.CANCELLED
    code != BillingClient.BillingResponseCode.OK -> Checkout.FAILED
    uid == null || account != playAccount(uid) -> Checkout.OTHER_ACCOUNT
    state == Purchase.PurchaseState.PENDING -> Checkout.PENDING
    state == Purchase.PurchaseState.PURCHASED -> Checkout.VERIFY
    else -> Checkout.FAILED
}

internal class PurchaseFlight {
    class Lease internal constructor(internal val token: String)
    private val owners = mutableMapOf<String, Lease>()

    @Synchronized fun acquire(token: String): Lease? =
        if (owners.containsKey(token)) null else Lease(token).also { owners[token] = it }

    @Synchronized fun release(lease: Lease) {
        if (owners[lease.token] === lease) owners.remove(lease.token)
    }
}

/** Callback boundary shared by production Play and deterministic local fakes.
 * A timed-out callback may arrive later; it must never complete another attempt. */
internal class PurchaseConsumption(
    private val start: (String, (Int) -> Unit) -> Unit,
    private val timeoutMillis: Long = 30_000L
) {
    suspend fun await(token: String): Int = withTimeout(timeoutMillis) {
        val reply = CompletableDeferred<Int>()
        start(token) { code -> reply.complete(code) }
        reply.await()
    }

    suspend fun <T> withAttempt(
        flight: PurchaseFlight, lease: PurchaseFlight.Lease, block: suspend (Int) -> T
    ): T = try {
        block(await(lease.token))
    } finally {
        flight.release(lease)
    }
}

/** One process-wide Play connection. Both updates and owned-item queries use the same fulfillment path. */
class PencilBilling(
    context: Context,
    private val inventory: PencilRepository,
    private val scope: CoroutineScope,
    private val purchases: PencilPurchaseDao? = null
) {
    private val client = BillingClient.newBuilder(context)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .setListener { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh()
            else receive(result, purchases.orEmpty())
        }.build()
    private val details = mutableMapOf<String, ProductDetails>()
    private val inFlight = PurchaseFlight()
    private val recoveryWake = Channel<Unit>(Channel.CONFLATED)
    private val recoveryLock = Mutex()
    private val consumption = PurchaseConsumption(start = { token, callback ->
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build()) { result, _ ->
            callback(result.responseCode)
        }
    })
    private var connecting = false
    private var started = false
    val prices = MutableStateFlow<Map<String, String>>(emptyMap())
    val message = MutableStateFlow<String?>(null)

    fun start(connectivity: Connectivity? = null) {
        if (started) return
        started = true
        scope.launch(Dispatchers.Main.immediate) {
            inventory.balance.map { it?.takeIf { w -> w.shop }?.uid }.distinctUntilChanged().collect {
                message.value = null
                if (it != null) {
                    refresh()
                    recoveryWake.trySend(Unit)
                }
            }
        }
        connectivity?.let { source ->
            scope.launch(Dispatchers.Main.immediate) {
                source.isOnline.collect { online ->
                    if (online) {
                        refresh()
                        recoveryWake.trySend(Unit)
                    }
                }
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            var backoff = 2_000L
            while (isActive) {
                val uid = inventory.owner.value
                if (uid != null && inventory.balance.value?.shop == true) {
                    try {
                        if (!client.isReady) refresh() else recover(uid)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (inventory.owner.value == uid) message.value = "Purchase recovery pending. Retrying."
                    }
                }
                if (withTimeoutOrNull(backoff) { recoveryWake.receive() } != null) {
                    backoff = 2_000L
                } else {
                    backoff = (backoff * 2L).coerceAtMost(60_000L)
                }
            }
        }
    }

    private suspend fun recover(uid: String) = recoveryLock.withLock {
        val dao = purchases ?: return
        dao.pending(uid).forEach { pending ->
            if (inventory.owner.value != uid) return@forEach
            val pack = PencilPack.entries.firstOrNull { it.product == pending.product } ?: return@forEach
            try {
                recoverOne(pending, uid, pack)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (inventory.owner.value == uid) message.value = "Purchase recovery pending. Retrying."
            }
        }
    }

    private suspend fun recoverOne(
        pending: PencilPurchase, uid: String, pack: PencilPack,
        owned: PurchaseFlight.Lease? = null
    ): Boolean {
        val dao = purchases ?: return false
        if (inventory.owner.value != uid) return false
        if (pending.state == "CREDIT_PENDING") {
            try {
                inventory.redeem(uid, pack.product, pending.token)
                if (dao.transition(uid, pending.token, "CREDIT_PENDING", "CREDITED") != 1 &&
                        dao.pending(uid).none { it.token == pending.token && it.state == "CREDITED" }) return false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (inventory.owner.value == uid) message.value = "Purchase verification pending. Retry when online."
                return false
            }
        }
        if (dao.pending(uid).any { it.token == pending.token && it.state == "CREDITED" }) {
            val lease = owned ?: inFlight.acquire(pending.token) ?: return false
            launchConsumption(pending.copy(state = "CREDITED"), uid, pack, lease)
            return true
        }
        return false
    }

    private fun launchConsumption(purchase: PencilPurchase, uid: String, pack: PencilPack,
                                  lease: PurchaseFlight.Lease) {
        val job = scope.launch(Dispatchers.Main.immediate) {
            consume(purchase, uid, pack, lease)
        }
        // Also release when cancellation happens before the coroutine starts.
        job.invokeOnCompletion { inFlight.release(lease) }
    }

    fun refresh() {
        if (inventory.balance.value?.shop != true || connecting) return
        if (client.isReady) return query()
        connecting = true
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                connecting = false
                if (result.responseCode == 0) {
                    recoveryWake.trySend(Unit)
                    query()
                } else unavailable()
            }
            override fun onBillingServiceDisconnected() {
                connecting = false
                unavailable()
            }
        })
    }

    private fun unavailable() {
        prices.value = emptyMap()
        message.value = "Google Play is unavailable. Please retry."
    }

    private fun query() {
        val products = PencilPack.entries.map {
            QueryProductDetailsParams.Product.newBuilder().setProductType(BillingClient.ProductType.INAPP)
                .setProductId(it.product).build()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { r, data ->
            scope.launch(Dispatchers.Main.immediate) {
                details.clear()
                if (r.responseCode != 0 || data.productDetailsList.isEmpty()) unavailable()
                else {
                    data.productDetailsList.forEach { details[it.productId] = it }
                    prices.value = details.mapNotNull { (id, d) ->
                        d.oneTimePurchaseOfferDetails?.formattedPrice?.let { id to it }
                    }.toMap()
                }
                inventory.owner.value?.let { uid ->
                    try { recover(uid) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { message.value = "Purchase recovery pending. Retrying." }
                }
            }
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP)
            .build()) { r, purchases -> receive(r, purchases) }
    }

    fun buy(activity: Activity, pack: PencilPack) {
        val wallet = inventory.balance.value ?: return
        if (!wallet.shop || wallet.uid != inventory.owner.value) return
        val detail = details[pack.product] ?: return unavailable()
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(detail)
        detail.oneTimePurchaseOfferDetails?.offerToken?.takeIf { it.isNotEmpty() }?.let { item.setOfferToken(it) }
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item.build()))
            .setObfuscatedAccountId(playAccount(wallet.uid)).build()
        message.value = null
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh()
        else if (result.responseCode != 0) receive(result, emptyList())
    }

    private fun receive(result: BillingResult, purchases: List<Purchase>) {
        scope.launch(Dispatchers.Main.immediate) {
            val uid = inventory.owner.value
            if (result.responseCode != 0) {
                message.value = if (checkout(result.responseCode, 0, null, uid) == Checkout.CANCELLED)
                    "Purchase cancelled." else "Purchase unavailable. Retry with Google Play."
                return@launch
            }
            if (purchases.isEmpty() && uid != null) {
                try { recover(uid) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { message.value = "Purchase recovery pending. Retrying." }
            }
            for (purchase in purchases) {
                val pack = PencilPack.entries.find { it.product == purchase.products.singleOrNull() } ?: continue
                val token = purchase.purchaseToken
                when (checkout(result.responseCode, purchase.purchaseState,
                    purchase.accountIdentifiers?.obfuscatedAccountId, uid)) {
                    Checkout.PENDING -> message.value = "Payment pending. Pencils arrive after verification."
                    Checkout.OTHER_ACCOUNT -> message.value = "Sign in with the account that bought this pack."
                    Checkout.VERIFY -> process(PencilPurchase(
                        checkNotNull(uid), token, pack.product, pack.count
                    ), uid, pack)
                    else -> Unit
                }
            }
        }
    }

    private fun process(purchase: PencilPurchase, uid: String, pack: PencilPack) {
        val dao = purchases
        scope.launch(Dispatchers.Main.immediate) {
            val lease = inFlight.acquire(purchase.token) ?: return@launch
            var handedOff = false
            try {
                if (dao != null) {
                    dao.insert(purchase)
                    handedOff = recoverOne(purchase, uid, pack, lease)
                } else {
                    inventory.redeem(uid, pack.product, purchase.token)
                    launchConsumption(purchase.copy(state = "CREDITED"), uid, pack, lease)
                    handedOff = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (inventory.owner.value == uid) message.value = "Purchase recovery pending. Retrying."
            } finally {
                if (!handedOff) inFlight.release(lease)
            }
        }
    }

    private suspend fun consume(
        purchase: PencilPurchase,
        uid: String,
        pack: PencilPack,
        lease: PurchaseFlight.Lease
    ) {
        try {
            consumption.withAttempt(inFlight, lease) { result ->
                if (consumeResult(result)) {
                    purchases?.remove(uid, purchase.token)
                    if (inventory.owner.value == uid) {
                        message.value = "${pack.count} Fast Pencils credited."
                    }
                } else {
                    if (inventory.owner.value == uid) {
                        message.value = "Credited. Retry to finish with Google Play."
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            // Our watchdog elapsed, not a request to cancel the worker.
            // The deferred callback is now inert; the durable row is retried.
            if (inventory.owner.value == uid) message.value = "Credited. Retrying Google Play confirmation."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (inventory.owner.value == uid) message.value = "Credited. Retry to finish with Google Play."
        }
    }
}
