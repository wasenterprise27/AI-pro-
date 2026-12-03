package com.example.monetization

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.example.data.auth.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UmePlayProductItem(
    val productId: String,
    val title: String,
    val description: String,
    val formattedPrice: String,
    val productType: String, // "INAPP" or "SUBS"
    val billingCycle: UmeBillingCycle,
    val isConfigured: Boolean,
    val amountUsdEstimate: Double = 0.0,
    val currencyCode: String = "USD",
    val productDetails: ProductDetails? = null,
    val offerToken: String? = null
)

sealed class UmeBillingEvent {
    data class VerifiedSuccess(
        val productId: String,
        val message: String,
        val wallet: UmeWallet,
        val subscription: UmeSubscription
    ) : UmeBillingEvent()

    data class Pending(val productId: String, val message: String) : UmeBillingEvent()
    data class Info(val message: String) : UmeBillingEvent()
    data class Error(val message: String) : UmeBillingEvent()
    data class MusicPurchaseReady(
        val targetType: String,
        val targetId: String,
        val productId: String,
        val purchaseToken: String,
        val orderId: String,
        val packageName: String,
        val reportedAmountUsd: Double,
        val currencyCode: String,
        val alreadyAcknowledged: Boolean
    ) : UmeBillingEvent()
}

/**
 * UmeBillingService handles Google Play Billing 8.0.0 for BOTH:
 * - Subscriptions (ProductType.SUBS: Monthly / Annual for Pro & Business)
 * - In-App Purchases (ProductType.INAPP: Credit packs, Lifetime passes)
 * And sends every purchaseToken to Cloud Functions (`umeVerifyPlayPurchase`) for
 * deduplication and Google Play Developer API verification before granting entitlements.
 *
 * Does NOT invent production subscription SKUs; uses SKUs configured in Monetization Settings.
 */
object UmeBillingService : PurchasesUpdatedListener, BillingClientStateListener {
    private const val TAG = "UmeBillingService"
    private const val PACKAGE_NAME = "com.aistudio.contentgenai.vyrkzp"

    private val scope = CoroutineScope(Dispatchers.IO)
    private var billingClient: BillingClient? = null
    private var latestConfig: UmeMonetizationConfig = UmeMonetizationConfig()

    private val _isPlayReady = MutableStateFlow(false)
    val isPlayReady: StateFlow<Boolean> = _isPlayReady.asStateFlow()

    private val _catalog = MutableStateFlow<List<UmePlayProductItem>>(emptyList())
    val catalog: StateFlow<List<UmePlayProductItem>> = _catalog.asStateFlow()

    private val _events = MutableSharedFlow<UmeBillingEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UmeBillingEvent> = _events.asSharedFlow()

    private data class MusicPurchaseTarget(
        val targetType: String,
        val targetId: String,
        val priceUsd: Double
    )

    private val pendingMusicTargets = java.util.concurrent.ConcurrentHashMap<String, MusicPurchaseTarget>()

    fun buildManageSubscriptionUrl(productId: String, packageName: String = PACKAGE_NAME): String {
        return if (productId.isNotBlank()) {
            val encodedSku = java.net.URLEncoder.encode(productId, "UTF-8")
            val encodedPkg = java.net.URLEncoder.encode(packageName, "UTF-8")
            "https://play.google.com/store/account/subscriptions?sku=$encodedSku&package=$encodedPkg"
        } else {
            "https://play.google.com/store/account/subscriptions"
        }
    }

    fun openPlaySubscriptionManagement(context: Context, productId: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(buildManageSubscriptionUrl(productId))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun initialize(context: Context, config: UmeMonetizationConfig = UmeMonetizationConfig()) {
        latestConfig = config
        rebuildUnqueriedCatalog(config)
        if (billingClient != null) {
            if (billingClient?.isReady == true) {
                queryConfiguredProducts(config)
            }
            return
        }

        billingClient = BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .enablePrepaidPlans()
                    .build()
            )
            .build()

        billingClient?.startConnection(this)
    }

    fun updateConfigAndRefresh(context: Context, config: UmeMonetizationConfig) {
        latestConfig = config
        if (billingClient == null) {
            initialize(context, config)
            return
        }
        rebuildUnqueriedCatalog(config)
        if (billingClient?.isReady == true) {
            queryConfiguredProducts(config)
        }
    }

    override fun onBillingSetupFinished(result: BillingResult) {
        if (result.responseCode == BillingResponseCode.OK) {
            _isPlayReady.value = true
            queryConfiguredProducts(latestConfig)
            restoreAndSyncPurchases(silent = true)
        } else {
            _isPlayReady.value = false
            Log.i(TAG, "Google Play Billing unavailable (code=${result.responseCode}): ${result.debugMessage}")
        }
    }

    override fun onBillingServiceDisconnected() {
        _isPlayReady.value = false
    }

    private fun configuredSubscriptionSpecs(config: UmeMonetizationConfig): List<Triple<String, String, UmeBillingCycle>> {
        val subs = config.subscriptionProducts
        return listOf(
            Triple(subs.proMonthlyProductId.trim(), "Pro Plan — Monthly", UmeBillingCycle.MONTHLY),
            Triple(subs.proAnnualProductId.trim(), "Pro Plan — Annual", UmeBillingCycle.ANNUAL),
            Triple(subs.businessMonthlyProductId.trim(), "Business Plan — Monthly", UmeBillingCycle.MONTHLY),
            Triple(subs.businessAnnualProductId.trim(), "Business Plan — Annual", UmeBillingCycle.ANNUAL)
        )
    }

    private fun configuredInAppSpecs(config: UmeMonetizationConfig): List<Triple<String, String, UmeBillingCycle>> {
        val iaps = config.iapProducts
        return listOf(
            Triple(iaps.credits100ProductId.trim(), "100 AI Generation Credits", UmeBillingCycle.NONE),
            Triple(iaps.proLifetimeProductId.trim(), "Pro Plan Lifetime Access", UmeBillingCycle.LIFETIME),
            Triple(iaps.businessPassProductId.trim(), "Business VIP Creator Pass", UmeBillingCycle.LIFETIME)
        )
    }

    private fun rebuildUnqueriedCatalog(config: UmeMonetizationConfig) {
        val items = mutableListOf<UmePlayProductItem>()
        for ((id, label, cycle) in configuredSubscriptionSpecs(config)) {
            items.add(
                UmePlayProductItem(
                    productId = id,
                    title = label,
                    description = if (id.isBlank()) "Configure Google Play Subscription ID in Admin Settings" else "Google Play Subscription ($id)",
                    formattedPrice = if (id.isBlank()) "Not Configured" else "Play Store Price",
                    productType = ProductType.SUBS,
                    billingCycle = cycle,
                    isConfigured = id.isNotBlank()
                )
            )
        }
        for ((id, label, cycle) in configuredInAppSpecs(config)) {
            items.add(
                UmePlayProductItem(
                    productId = id,
                    title = label,
                    description = if (id.isBlank()) "Configure Google Play INAPP ID in Admin Settings" else "Google Play In-App Product ($id)",
                    formattedPrice = if (id.isBlank()) "Not Configured" else "Play Store Price",
                    productType = ProductType.INAPP,
                    billingCycle = cycle,
                    isConfigured = id.isNotBlank()
                )
            )
        }
        _catalog.value = items
    }

    fun queryConfiguredProducts(config: UmeMonetizationConfig = latestConfig) {
        val client = billingClient ?: return
        if (!client.isReady) return

        val subIds = configuredSubscriptionSpecs(config).map { it.first }.filter { it.isNotBlank() }.distinct()
        val inappIds = configuredInAppSpecs(config).map { it.first }.filter { it.isNotBlank() }.distinct()

        scope.launch {
            val detailsMap = mutableMapOf<String, ProductDetails>()

            if (subIds.isNotEmpty()) {
                val params = QueryProductDetailsParams.newBuilder()
                    .setProductList(
                        subIds.map { id ->
                            QueryProductDetailsParams.Product.newBuilder()
                                .setProductId(id)
                                .setProductType(ProductType.SUBS)
                                .build()
                        }
                    )
                    .build()
                val res = client.queryProductDetails(params)
                if (res.billingResult.responseCode == BillingResponseCode.OK) {
                    res.productDetailsList?.forEach { detailsMap[it.productId] = it }
                }
            }

            if (inappIds.isNotEmpty()) {
                val params = QueryProductDetailsParams.newBuilder()
                    .setProductList(
                        inappIds.map { id ->
                            QueryProductDetailsParams.Product.newBuilder()
                                .setProductId(id)
                                .setProductType(ProductType.INAPP)
                                .build()
                        }
                    )
                    .build()
                val res = client.queryProductDetails(params)
                if (res.billingResult.responseCode == BillingResponseCode.OK) {
                    res.productDetailsList?.forEach { detailsMap[it.productId] = it }
                }
            }

            val updated = mutableListOf<UmePlayProductItem>()
            for ((id, label, cycle) in configuredSubscriptionSpecs(config)) {
                val pd = detailsMap[id]
                val offer = pd?.subscriptionOfferDetails
                    ?.firstOrNull { !it.pricingPhases.pricingPhaseList.isNullOrEmpty() }
                    ?: pd?.subscriptionOfferDetails?.firstOrNull()
                val phases = offer?.pricingPhases?.pricingPhaseList.orEmpty()
                val phase = phases.lastOrNull() ?: phases.firstOrNull()
                val amountEstimate = (phase?.priceAmountMicros ?: 0L) / 1_000_000.0
                val currency = phase?.priceCurrencyCode?.takeIf { it.isNotBlank() } ?: "USD"
                updated.add(
                    UmePlayProductItem(
                        productId = id,
                        title = pd?.title ?: label,
                        description = pd?.description ?: if (id.isBlank()) "Set Play Console Subscription ID in Monetization Settings" else "Google Play Subscription ($id)",
                        formattedPrice = phase?.formattedPrice ?: if (id.isBlank()) "Not Configured" else "Awaiting Play Console",
                        productType = ProductType.SUBS,
                        billingCycle = cycle,
                        isConfigured = id.isNotBlank(),
                        amountUsdEstimate = amountEstimate,
                        currencyCode = currency,
                        productDetails = pd,
                        offerToken = offer?.offerToken
                    )
                )
            }
            for ((id, label, cycle) in configuredInAppSpecs(config)) {
                val pd = detailsMap[id]
                val offer = pd?.oneTimePurchaseOfferDetails
                val amountEstimate = (offer?.priceAmountMicros ?: 0L) / 1_000_000.0
                val currency = offer?.priceCurrencyCode?.takeIf { it.isNotBlank() } ?: "USD"
                updated.add(
                    UmePlayProductItem(
                        productId = id,
                        title = pd?.title ?: label,
                        description = pd?.description ?: if (id.isBlank()) "Set Play Console INAPP ID in Monetization Settings" else "Google Play One-Time Product ($id)",
                        formattedPrice = offer?.formattedPrice ?: if (id.isBlank()) "Not Configured" else "Awaiting Play Console",
                        productType = ProductType.INAPP,
                        billingCycle = cycle,
                        isConfigured = id.isNotBlank(),
                        amountUsdEstimate = amountEstimate,
                        currencyCode = currency,
                        productDetails = pd
                    )
                )
            }
            _catalog.value = updated
        }
    }

    fun launchPurchase(activity: Activity, item: UmePlayProductItem) {
        if (!item.isConfigured || item.productId.isBlank()) {
            _events.tryEmit(
                UmeBillingEvent.Error("Product ID is not configured yet. Set the Google Play SKU in Admin Monetization Settings.")
            )
            return
        }

        val client = billingClient
        if (client == null || !client.isReady) {
            _events.tryEmit(
                UmeBillingEvent.Error("Google Play Billing service is not connected on this device/emulator. Test purchases require Google Play Store.")
            )
            return
        }

        val details = item.productDetails
        if (details == null) {
            _events.tryEmit(
                UmeBillingEvent.Error("Product '${item.productId}' was not returned by Google Play Console. Ensure the SKU is active in Play Console.")
            )
            return
        }

        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
        if (item.productType == ProductType.SUBS) {
            val token = item.offerToken
            if (token.isNullOrBlank()) {
                _events.tryEmit(UmeBillingEvent.Error("No active base plan offer found for ${item.productId}."))
                return
            }
            productParamsBuilder.setOfferToken(token)
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
            .build()

        val result = client.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingResponseCode.OK) {
            _events.tryEmit(
                UmeBillingEvent.Error("Unable to open Google Play checkout (code=${result.responseCode}): ${result.debugMessage}")
            )
        }
    }

    /**
     * Queries a one-time INAPP SKU registered in Google Play Console for a paid Music track/album
     * and launches real Google Play Billing checkout. Unlocks happen ONLY after server verification.
     */
    fun launchMusicProductPurchase(
        activity: Activity,
        targetType: String,
        targetId: String,
        productId: String,
        expectedPriceUsd: Double
    ) {
        val sku = productId.trim()
        if (sku.isBlank()) {
            _events.tryEmit(
                UmeBillingEvent.Error("Track/album Google Play SKU is not configured yet.")
            )
            return
        }
        val client = billingClient
        if (client == null || !client.isReady) {
            _events.tryEmit(
                UmeBillingEvent.Error("Google Play Billing service is not connected on this device.")
            )
            return
        }
        pendingMusicTargets[sku] = MusicPurchaseTarget(targetType, targetId, expectedPriceUsd)
        scope.launch {
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(
                    listOf(
                        QueryProductDetailsParams.Product.newBuilder()
                            .setProductId(sku)
                            .setProductType(ProductType.INAPP)
                            .build()
                    )
                )
                .build()
            val res = client.queryProductDetails(params)
            val details = if (res.billingResult.responseCode == BillingResponseCode.OK) {
                res.productDetailsList?.firstOrNull()
            } else null

            if (details == null) {
                pendingMusicTargets.remove(sku)
                _events.tryEmit(
                    UmeBillingEvent.Error("Play Store SKU '$sku' was not found. Configure and activate this INAPP SKU in Play Console.")
                )
                return@launch
            }

            withContext(Dispatchers.Main) {
                val flowParams = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(
                        listOf(
                            BillingFlowParams.ProductDetailsParams.newBuilder()
                                .setProductDetails(details)
                                .build()
                        )
                    )
                    .build()
                val launchRes = client.launchBillingFlow(activity, flowParams)
                if (launchRes.responseCode != BillingResponseCode.OK) {
                    pendingMusicTargets.remove(sku)
                    _events.tryEmit(
                        UmeBillingEvent.Error("Unable to start Play checkout (${launchRes.responseCode}): ${launchRes.debugMessage}")
                    )
                }
            }
        }
    }

    suspend fun acknowledgePurchaseToken(purchaseToken: String) {
        val client = billingClient ?: return
        if (!client.isReady) return
        withContext(Dispatchers.IO) {
            client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchaseToken).build()
            )
        }
    }

    fun restoreAndSyncPurchases(silent: Boolean = false) {
        val client = billingClient
        if (client == null || !client.isReady) {
            if (!silent) {
                _events.tryEmit(UmeBillingEvent.Error("Google Play Store service is not available to restore purchases."))
            }
            return
        }

        scope.launch {
            var verifiedCount = 0
            val subsRes = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
            )
            if (subsRes.billingResult.responseCode == BillingResponseCode.OK) {
                for (p in subsRes.purchasesList) {
                    if (p.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        verifyAndAcknowledgePurchase(p, ProductType.SUBS)
                        verifiedCount++
                    }
                }
            }

            val inappRes = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()
            )
            if (inappRes.billingResult.responseCode == BillingResponseCode.OK) {
                for (p in inappRes.purchasesList) {
                    if (p.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        verifyAndAcknowledgePurchase(p, ProductType.INAPP)
                        verifiedCount++
                    }
                }
            }

            if (!silent) {
                _events.tryEmit(
                    UmeBillingEvent.Info(
                        if (verifiedCount > 0) "Synced $verifiedCount Play Store purchase(s) with server."
                        else "No active Google Play purchases found to restore."
                    )
                )
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    scope.launch {
                        for (purchase in purchases) {
                            when (purchase.purchaseState) {
                                Purchase.PurchaseState.PURCHASED -> {
                                    val productId = purchase.products.firstOrNull().orEmpty()
                                    val catalogItem = _catalog.value.find { it.productId == productId }
                                    val resolvedType = catalogItem?.productType ?: resolvePurchasedProductType(productId)
                                    verifyAndAcknowledgePurchase(
                                        purchase = purchase,
                                        productType = resolvedType,
                                        silent = false
                                    )
                                }
                                Purchase.PurchaseState.PENDING -> {
                                    _events.tryEmit(
                                        UmeBillingEvent.Pending(
                                            productId = purchase.products.firstOrNull().orEmpty(),
                                            message = "Purchase is pending Google Play confirmation."
                                        )
                                    )
                                }
                                else -> {
                                    _events.tryEmit(UmeBillingEvent.Error("Purchase state unspecified."))
                                }
                            }
                        }
                    }
                }
            }
            BillingResponseCode.USER_CANCELED -> {
                _events.tryEmit(UmeBillingEvent.Info("Purchase cancelled."))
            }
            BillingResponseCode.ITEM_ALREADY_OWNED -> {
                restoreAndSyncPurchases(silent = false)
            }
            else -> {
                _events.tryEmit(
                    UmeBillingEvent.Error("Google Play error (${billingResult.responseCode}): ${billingResult.debugMessage}")
                )
            }
        }
    }

    internal fun inferBillingCycle(productId: String, productType: String): UmeBillingCycle {
        val lower = productId.trim().lowercase()
        return when {
            lower.contains("credits") -> UmeBillingCycle.NONE
            productType == ProductType.SUBS -> {
                if (lower.contains("annual") || lower.contains("year")) UmeBillingCycle.ANNUAL
                else UmeBillingCycle.MONTHLY
            }
            lower.contains("lifetime") || lower.contains("pass") -> UmeBillingCycle.LIFETIME
            else -> UmeBillingCycle.NONE
        }
    }

    private suspend fun resolvePurchasedProductType(productId: String): String {
        val client = billingClient
        if (client != null && client.isReady) {
            val subsRes = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
            )
            if (subsRes.billingResult.responseCode == BillingResponseCode.OK &&
                subsRes.purchasesList.any { it.products.contains(productId) }
            ) {
                return ProductType.SUBS
            }
        }
        val lower = productId.lowercase()
        return if (lower.contains("monthly") || lower.contains("annual") || lower.contains("sub")) {
            ProductType.SUBS
        } else {
            ProductType.INAPP
        }
    }

    private suspend fun verifyAndAcknowledgePurchase(
        purchase: Purchase,
        productType: String,
        silent: Boolean = true
    ) {
        val client = billingClient ?: return
        val productId = purchase.products.firstOrNull() ?: return
        val musicTarget = pendingMusicTargets.remove(productId)
        if (musicTarget != null) {
            _events.tryEmit(
                UmeBillingEvent.MusicPurchaseReady(
                    targetType = musicTarget.targetType,
                    targetId = musicTarget.targetId,
                    productId = productId,
                    purchaseToken = purchase.purchaseToken,
                    orderId = purchase.orderId.orEmpty(),
                    packageName = purchase.packageName.ifBlank { PACKAGE_NAME },
                    reportedAmountUsd = musicTarget.priceUsd,
                    currencyCode = "USD",
                    alreadyAcknowledged = purchase.isAcknowledged
                )
            )
            return
        }
        val catalogItem = _catalog.value.find { it.productId == productId }
        val isConsumable = productId == latestConfig.iapProducts.credits100ProductId ||
            (productType == ProductType.INAPP && productId.contains("credits", ignoreCase = true))
        val cycle = catalogItem?.billingCycle ?: inferBillingCycle(productId, productType)

        val serverResult = UmeBackendRepository.verifyAndRecordPlayPurchase(
            productId = productId,
            productType = productType,
            billingCycle = cycle.name,
            purchaseToken = purchase.purchaseToken,
            orderId = purchase.orderId.orEmpty(),
            packageName = purchase.packageName.ifBlank { PACKAGE_NAME },
            reportedAmountUsd = catalogItem?.amountUsdEstimate ?: 0.0,
            currencyCode = catalogItem?.currencyCode ?: "USD"
        )

        when (serverResult) {
            is UmeApiResult.Error -> {
                if (serverResult.code == 409) {
                    // Already recorded on backend: still acknowledge/consume on Play Store so it is not auto-refunded!
                    if (isConsumable) {
                        withContext(Dispatchers.IO) {
                            client.consumePurchase(
                                ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                            )
                        }
                    } else if (!purchase.isAcknowledged) {
                        withContext(Dispatchers.IO) {
                            client.acknowledgePurchase(
                                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                            )
                        }
                    }
                    when (val synced = UmeBackendRepository.fetchUserState()) {
                        is UmeApiResult.Success -> {
                            withContext(Dispatchers.Main) {
                                AuthManager.applyServerMonetizationSnapshot(
                                    availableCredits = synced.data.wallet.availableCredits,
                                    planTier = synced.data.subscription.planTier.displayName
                                )
                            }
                            if (!silent) {
                                _events.tryEmit(
                                    UmeBillingEvent.VerifiedSuccess(
                                        productId = productId,
                                        message = "Subscription synced (${synced.data.subscription.planTier.displayName} Plan). Wallet: ${synced.data.wallet.availableCredits} credits.",
                                        wallet = synced.data.wallet,
                                        subscription = synced.data.subscription
                                    )
                                )
                            }
                        }
                        is UmeApiResult.Error -> {
                            if (!silent) {
                                _events.tryEmit(UmeBillingEvent.Error(synced.message))
                            }
                        }
                    }
                } else {
                    _events.tryEmit(UmeBillingEvent.Error(serverResult.message))
                }
                return
            }
            is UmeApiResult.Success -> {
                val (tx, wallet, sub) = serverResult.data
                if (isConsumable) {
                    withContext(Dispatchers.IO) {
                        client.consumePurchase(
                            ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                        )
                    }
                } else if (!purchase.isAcknowledged) {
                    withContext(Dispatchers.IO) {
                        client.acknowledgePurchase(
                            AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                        )
                    }
                }
                withContext(Dispatchers.Main) {
                    AuthManager.applyServerMonetizationSnapshot(
                        availableCredits = wallet.availableCredits,
                        planTier = sub.planTier.displayName
                    )
                }
                _events.tryEmit(
                    UmeBillingEvent.VerifiedSuccess(
                        productId = productId,
                        message = "Purchase verified (${sub.planTier.displayName} • ${tx.verificationStatus}). Wallet: ${wallet.availableCredits} credits.",
                        wallet = wallet,
                        subscription = sub
                    )
                )
            }
        }
    }
}
