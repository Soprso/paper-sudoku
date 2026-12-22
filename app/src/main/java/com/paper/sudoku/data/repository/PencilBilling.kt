package com.paper.sudoku.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.*
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.cloud.Connectivity
import com.paper.sudoku.data.preferences.SettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

enum class PencilPack(val product: String, val count: Int, val title: String) {
    SMALL("fast_pencil_5", 5, "Small Pack"),
    MEDIUM("fast_pencil_10", 10, "Medium Pack"),
    LARGE("fast_pencil_20", 20, "Large Pack")
}

internal fun playAccount(uid: String) = MessageDigest.getInstance("SHA-256")
    .digest("paper-sudoku:$uid".toByteArray()).joinToString("") { "%02x".format(it) }

internal enum class Checkout { FAILED, PENDING, VERIFY, OTHER_ACCOUNT }

private suspend inline fun attempt(block: () -> Boolean): Boolean = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

internal fun checkout(state: Int, account: String?, uid: String?): Checkout = when {
    uid == null || account != playAccount(uid) -> Checkout.OTHER_ACCOUNT
    state == Purchase.PurchaseState.PENDING -> Checkout.PENDING
    state == Purchase.PurchaseState.PURCHASED -> Checkout.VERIFY
    else -> Checkout.FAILED
}

internal fun isVaultOwnershipConflict(
    purchaseOwner: String?,
    vaultUid: String?,
    currentUid: String?
): Boolean =
    currentUid != null &&
        vaultUid == currentUid &&
        purchaseOwner != null &&
        purchaseOwner != playAccount(currentUid)

/** Only the single outbox reader calls this. Each attempt has its own callback. */
internal suspend fun PencilPurchaseDao.fulfill(
    purchase: PencilPurchase,
    owner: () -> String?,
    redeem: suspend (String, String, String) -> Unit,
    consume: (String, (Int) -> Unit) -> Unit,
    timeoutMillis: Long = 30_000L
): Boolean {
    val (uid, token, product) = purchase
    if (owner() != uid || PencilPack.entries.none { it.product == product }) return false
    if (purchase.state == "CREDIT_PENDING") {
        redeem(uid, product, token)
        check(transition(uid, token, "CREDIT_PENDING", "CREDITED") == 1)
    } else check(purchase.state == "CREDITED")
    if (owner() != uid) return false
    val result = withTimeoutOrNull(timeoutMillis) {
        val reply = CompletableDeferred<Int>()
        consume(token) { reply.complete(it) }
        reply.await()
    } ?: return false
    if (!consumeResult(result)) return false
    remove(uid, token)
    return true
}

/** One process-wide Play connection. Both updates and owned-item queries use the same fulfillment path. */
class PencilBilling(
    context: Context,
    private val inventory: PencilRepository,
    private val scope: CoroutineScope,
    private val purchases: PencilPurchaseDao,
    private val vaultSettings: SettingsRepository? = null,
    private val vaultOwner: StateFlow<String?>? = null,
    private val redeemVault: (suspend (String, String) -> Boolean)? = null,
    private val recoverVault: (suspend (String, String) -> Boolean)? = null
) {
    private val playPackage = context.packageName == "com.paper.sudoku"
    private val client = BillingClient.newBuilder(context)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .setListener { result, purchases ->
            Log.d("PencilBilling", "Purchase update code=${result.responseCode}")
            scope.launch(Dispatchers.Main.immediate) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) showFailure(result)
                else if (enqueue(purchases.orEmpty())) recoveryWake.trySend(Unit)
                else refresh()
            }
        }.build()
    private val details = mutableMapOf<String, ProductDetails>()
    private val recoveryWake = Channel<Unit>(Channel.CONFLATED)
    private var checkOwned = false
    private var catalogRequested = false
    private var catalogGeneration = 0L
    private var querying = false
    private var started = false
    val prices = MutableStateFlow<Map<String, String>>(emptyMap())
    val catalogMessage = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    private val _vaultOwnershipConflict = MutableStateFlow(false)
    val vaultOwnershipConflict: StateFlow<Boolean> = _vaultOwnershipConflict.asStateFlow()

    fun start(connectivity: Connectivity) {
        if (started || !playPackage) return
        started = true
        val ownerFlow: StateFlow<String?> = vaultOwner ?: MutableStateFlow<String?>(null)
        scope.launch(Dispatchers.Main.immediate) {
            inventory.owner.collect {
                message.value = null
                _vaultOwnershipConflict.value = false
                recoveryWake.trySend(Unit)
            }
        }
        scope.launch(Dispatchers.Main.immediate) {
            combine(inventory.balance, ownerFlow, connectivity.isOnline) { wallet, vault, online ->
                if (!online) null else vault ?: wallet?.takeIf { it.shop }?.uid
            }.distinctUntilChanged().collect { if (it != null) refresh() }
        }
        scope.launch(Dispatchers.Main.immediate) {
            for (wake in recoveryWake) {
                var wait = 2_000L
                while (isActive) {
                    val uid = inventory.owner.value ?: break
                    if (attempt { recover(uid) }) break
                    if (withTimeoutOrNull(wait) { recoveryWake.receive() } != null) wait = 2_000L
                    else wait = (wait * 2).coerceAtMost(60_000L)
                }
            }
        }
    }

    private suspend fun recover(uid: String): Boolean {
        if (!client.isReady) {
            if (!checkOwned && purchases.pending(uid).isEmpty()) return true
            connect()
            return false
        }
        var done = true
        if (checkOwned && (checkoutReady() || vaultOwner?.value == uid)) {
            checkOwned = false
            done = attempt { queryOwned(uid) }
            if (!done) checkOwned = true
        }
        for (row in purchases.pending(uid)) {
            if (inventory.owner.value != uid) break
            val success = attempt {
                purchases.fulfill(row, { inventory.owner.value }, { user, product, token ->
                    inventory.redeem(user, product, token)
                }, { token, reply ->
                    client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build()) { result, _ ->
                        reply(result.responseCode)
                    }
                })
            }
            if (!success) done = false
            if (inventory.owner.value == uid) message.value =
                if (success) "Purchase complete. Fast Pencil balance updated."
                else "Purchase pending. Retrying automatically."
        }
        return done
    }

    private fun checkoutReady() = inventory.balance.value?.let {
        it.uid == inventory.owner.value && it.shop
    } == true

    // Play prices are public to the Play account. Only fulfillment needs a verified wallet.
    fun refresh(showCatalog: Boolean = false) {
        if (!playPackage) return
        if (showCatalog) _vaultOwnershipConflict.value = false
        if (checkoutReady() || vaultOwner?.value != null) {
            checkOwned = true
            recoveryWake.trySend(Unit)
        }
        if (!showCatalog) return
        if (client.isReady) query() else {
            catalogRequested = true
            connect()
        }
    }

    private fun connect() {
        if (client.connectionState == BillingClient.ConnectionState.CONNECTING) return
        Log.d("PencilBilling", "Connecting state=${client.connectionState}")
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                Log.d("PencilBilling", "Setup code=${result.responseCode} ready=${client.isReady}")
                if (result.responseCode == BillingClient.BillingResponseCode.OK && client.isReady) {
                    recoveryWake.trySend(Unit)
                    if (catalogRequested) query()
                } else clearCatalog("Cannot connect to Google Play (${result.responseCode}). Check the Play Store and retry.")
            }
            override fun onBillingServiceDisconnected() {
                Log.w("PencilBilling", "Disconnected state=${client.connectionState}")
                clearCatalog("Google Play disconnected. Retry to reconnect.")
                refresh()
            }
        })
    }

    private fun clearCatalog(reason: String?) {
        catalogGeneration++
        querying = false
        details.clear()
        prices.value = emptyMap()
        catalogMessage.value = reason
    }

    private fun query() {
        if (querying) return
        catalogRequested = false
        if (!client.isReady) return clearCatalog("Google Play disconnected. Retry to reconnect.")
        querying = true
        val generation = ++catalogGeneration
        catalogMessage.value = null
        Log.d("PencilBilling", "Query INAPP state=${client.connectionState}")
        val products = (PencilPack.entries.map {
            QueryProductDetailsParams.Product.newBuilder().setProductType(BillingClient.ProductType.INAPP)
                .setProductId(it.product).build()
        } + QueryProductDetailsParams.Product.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .setProductId(CHALLENGE_VAULT_PRODUCT_ID).build())
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { r, data ->
            scope.launch(Dispatchers.Main.immediate) {
                if (generation != catalogGeneration) return@launch
                querying = false
                details.clear()
                if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                    data.productDetailsList.filter { it.oneTimePurchaseOfferDetails != null }
                        .associateByTo(details) { it.productId }
                }
                prices.value = details.mapValues { checkNotNull(it.value.oneTimePurchaseOfferDetails).formattedPrice }
                val missingPacks = PencilPack.entries.map { it.product } - details.keys
                val missingProducts = (PencilPack.entries.map { it.product } + CHALLENGE_VAULT_PRODUCT_ID) - details.keys
                val unfetched = data.unfetchedProductList.associate { it.productId to it.statusCode }
                Log.d("PencilBilling", "INAPP code=${r.responseCode} returned=${data.productDetailsList.map { it.productId }} " +
                    "missingOrNoOffer=$missingProducts unfetched=$unfetched")
                catalogMessage.value = when {
                    r.responseCode != BillingClient.BillingResponseCode.OK ->
                        "Google Play couldn't load prices (${r.responseCode}). Retry."
                    data.productDetailsList.isEmpty() -> "Google Play returned no eligible products for this app and Play account."
                    details.isEmpty() -> "Google Play returned no eligible purchase offers."
                    missingPacks.isNotEmpty() -> "Some packs are unavailable for this Play account."
                    else -> null
                }
            }
        }
    }

    suspend fun restoreVault(uid: String): Boolean {
        check(playPackage && BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED && vaultOwner?.value == uid)
        if (!client.isReady) {
            connect()
            withTimeout(15_000) { while (!client.isReady) delay(200) }
        }
        return queryOwned(uid, recovery = true)
    }

    private suspend fun queryOwned(uid: String, recovery: Boolean = false): Boolean {
        val reply = CompletableDeferred<Pair<BillingResult, List<Purchase>>>()
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP)
            .build()) { result, owned -> reply.complete(result to owned) }
        val (result, owned) = withTimeoutOrNull(30_000L) { reply.await() } ?: return false
        if (inventory.owner.value != uid) return !recovery
        if (result.responseCode != BillingClient.BillingResponseCode.OK) return false
        if (recovery) {
            val vault = owned.singleOrNull { it.products.singleOrNull() == CHALLENGE_VAULT_PRODUCT_ID &&
                it.purchaseState == Purchase.PurchaseState.PURCHASED } ?: return false
            return enqueue(listOf(vault), recoveryUid = uid)
        }
        return enqueue(owned)
    }

    fun buy(activity: Activity, pack: PencilPack) {
        val wallet = inventory.balance.value ?: return
        if (!wallet.shop || wallet.uid != inventory.owner.value) return
        if (!client.isReady) return refresh(showCatalog = true)
        val detail = details[pack.product] ?: return refresh(showCatalog = true)
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(detail)
        detail.oneTimePurchaseOfferDetails?.offerToken?.takeIf { it.isNotEmpty() }?.let { item.setOfferToken(it) }
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item.build()))
            .setObfuscatedAccountId(playAccount(wallet.uid)).build()
        message.value = null
        val result = client.launchBillingFlow(activity, params)
        Log.d("PencilBilling", "Launch product=${pack.product} code=${result.responseCode}")
        if (result.responseCode != BillingClient.BillingResponseCode.OK) showFailure(result)
    }

    fun buyChallengeVault(activity: Activity) {
        if (!BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED) {
            message.value = "Purchases are temporarily unavailable. Please try again later."
            return
        }
        val uid = vaultOwner?.value
        val settings = vaultSettings
        if (uid == null || settings == null) {
            message.value = "Sign in to unlock the Challenge Vault."
            return
        }
        if (!client.isReady) return refresh(showCatalog = true)
        val detail = details[CHALLENGE_VAULT_PRODUCT_ID] ?: return refresh(showCatalog = true)
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(detail)
        detail.oneTimePurchaseOfferDetails?.offerToken?.takeIf { it.isNotEmpty() }?.let { item.setOfferToken(it) }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(item.build()))
            .setObfuscatedAccountId(playAccount(uid))
            .build()
        message.value = null
        val result = client.launchBillingFlow(activity, params)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) showFailure(result)
    }

    private fun showFailure(result: BillingResult) {
        if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) return refresh()
        message.value = if (result.responseCode == BillingClient.BillingResponseCode.USER_CANCELED)
            "Purchase cancelled." else "Purchase unavailable. Retry with Google Play."
    }

    private val callbackLock = kotlinx.coroutines.sync.Mutex()
    internal suspend fun drainCallbacks() = callbackLock.withLock { Unit }

    private suspend fun enqueue(owned: List<Purchase>, recoveryUid: String? = null): Boolean = callbackLock.withLock {
        val uid = inventory.owner.value
        if (recoveryUid != null && (uid != recoveryUid || vaultOwner?.value != uid)) return false
        var saved = true
        for (purchase in owned) {
            if (inventory.owner.value != uid) return false
            if (purchase.products.singleOrNull() == CHALLENGE_VAULT_PRODUCT_ID) {
                if (!BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED) {
                    message.value = "Challenge Vault purchases require verification setup."
                    continue
                }
                val vaultUid = vaultOwner?.value
                val settings = vaultSettings
                val purchaseOwner = purchase.accountIdentifiers?.obfuscatedAccountId
                when {
                    vaultUid == null || vaultUid != uid ->
                        message.value = "Sign in with the account that bought this Vault."
                    purchase.purchaseState == Purchase.PurchaseState.PENDING ->
                        message.value = "Payment pending. Vault access arrives after verification."
                    purchase.purchaseState == Purchase.PurchaseState.PURCHASED && settings != null -> {
                    val account = vaultUid ?: continue
                        val verified = runCatching {
                            val verify = if (recoveryUid == null) redeemVault else recoverVault
                            verify?.invoke(account, purchase.purchaseToken) == true
                        }.getOrDefault(false)
                        if (!verified) {
                            if (isVaultOwnershipConflict(purchaseOwner, vaultUid, uid)) {
                                _vaultOwnershipConflict.value = true
                                message.value = "Purchase linked to another profile."
                                if (recoveryUid != null) return false
                                continue
                            }
                            saved = false
                            message.value = "Purchase pending verification. Retrying automatically."
                            continue
                        }
                        // The backend has verified permanent ownership. Persist the
                        // account-partitioned offline cache before acknowledgement so
                        // an interruption at either boundary remains recoverable.
                        val persisted = runCatching {
                            settings.grantChallengeVaultPurchaseFor(account)
                        }.isSuccess
                        if (!persisted) {
                            saved = false
                            message.value = "Purchase pending. Retrying automatically."
                            continue
                        }
                        if (!purchase.isAcknowledged) {
                            val acknowledged = withTimeoutOrNull(30_000L) {
                                val reply = CompletableDeferred<Int>()
                                client.acknowledgePurchase(
                                    AcknowledgePurchaseParams.newBuilder()
                                        .setPurchaseToken(purchase.purchaseToken).build()
                                ) { result -> reply.complete(result.responseCode) }
                                reply.await()
                            } == BillingClient.BillingResponseCode.OK
                            if (!acknowledged) {
                                saved = false
                                message.value = "Purchase pending. Retrying automatically."
                                continue
                            }
                        }
                        if (vaultOwner?.value == vaultUid) {
                            _vaultOwnershipConflict.value = false
                            message.value = "Challenge Vault unlocked."
                        } else {
                            saved = false
                        }
                    }
                }
                continue
            }
            val pack = PencilPack.entries.find { it.product == purchase.products.singleOrNull() } ?: continue
            when (checkout(purchase.purchaseState,
                purchase.accountIdentifiers?.obfuscatedAccountId, uid)) {
                Checkout.PENDING -> message.value = "Payment pending. Pencils arrive after verification."
                Checkout.OTHER_ACCOUNT -> message.value = "Sign in with the account that bought this pack."
                Checkout.VERIFY -> {
                    val row = PencilPurchase(checkNotNull(uid), purchase.purchaseToken, pack.product, pack.count)
                    // INSERT IGNORE never resets a previously credited token.
                    if (!attempt { purchases.insert(row); true }) saved = false
                }
                else -> Unit
            }
        }
        saved
    }
}
