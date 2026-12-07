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
    val offerToken: String? = null,
    val planTier: UmePlanTier = UmePlanTier.FREE,
    val hasFreeTrial: Boolean = false,
    val freeTrialLabel: String = "",
    val fallbackUsdPrice: String = ""
)

internal data class PlayPhaseInput(
    val formattedPrice: String,
    val priceAmountMicros: Long,
    val priceCurrencyCode: String,
    val billingPeriod: String
)

internal data class ExtractedOfferSummary(
    val formattedPrice: String,
    val amountUsdEstimate: Double,
    val currencyCode: String,
    val hasFreeTrial: Boolean,
    val freeTrialLabel: String
)

internal data class SubscriptionProductSpec(
    val productId: String,
    val title: String,
    val billingCycle: UmeBillingCycle,
    val planTier: UmePlanTier,
    val fallbackUsdPrice: String,
    val fallbackUsdAmount: Double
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

    @Volatile
    private var latestActiveSubPurchaseToken: String? = null
    @Volatile
    private var latestActiveSubProductId: String? = null

    private fun configuredSubscriptionSpecs(config: UmeMonetizationConfig): List<SubscriptionProductSpec> {
        val subs = config.subscriptionProducts
        val basicId = subs.basicMonthlyProductId.trim().ifBlank { "basic_monthly_usd_3" }
        val standardId = subs.standardMonthlyProductId.trim().ifBlank { "standard_monthly_usd_5" }
        val premiumId = subs.premiumMonthlyProductId.trim().ifBlank { "premium_monthly_usd_10" }

        val list = mutableListOf(
            SubscriptionProductSpec(
                productId = basicId,
                title = "Basic Plan — \$3/month",
                billingCycle = UmeBillingCycle.MONTHLY,
                planTier = UmePlanTier.BASIC,
                fallbackUsdPrice = "\$3.00 / month",
                fallbackUsdAmount = 3.0
            ),
            SubscriptionProductSpec(
                productId = standardId,
                title = "Standard Plan — \$5/month",
                billingCycle = UmeBillingCycle.MONTHLY,
                planTier = UmePlanTier.STANDARD,
                fallbackUsdPrice = "\$5.00 / month",
                fallbackUsdAmount = 5.0
            ),
            SubscriptionProductSpec(
                productId = premiumId,
                title = "Premium Plan — \$10/month",
                billingCycle = UmeBillingCycle.MONTHLY,
                planTier = UmePlanTier.PREMIUM,
                fallbackUsdPrice = "\$10.00 / month",
                fallbackUsdAmount = 10.0
            )
        )
        if (subs.proMonthlyProductId.isNotBlank()) {
            list.add(
                SubscriptionProductSpec(
                    productId = subs.proMonthlyProductId.trim(),
                    title = "Pro Plan — Monthly",
                    billingCycle = UmeBillingCycle.MONTHLY,
                    planTier = UmePlanTier.PRO,
                    fallbackUsdPrice = "\$5.00 / month",
                    fallbackUsdAmount = 5.0
                )
            )
        }
        if (subs.proAnnualProductId.isNotBlank()) {
            list.add(
                SubscriptionProductSpec(
                    productId = subs.proAnnualProductId.trim(),
                    title = "Pro Plan — Annual",
                    billingCycle = UmeBillingCycle.ANNUAL,
                    planTier = UmePlanTier.PRO,
                    fallbackUsdPrice = "\$50.00 / year",
                    fallbackUsdAmount = 50.0
                )
            )
        }
        if (subs.businessMonthlyProductId.isNotBlank()) {
            list.add(
                SubscriptionProductSpec(
                    productId = subs.businessMonthlyProductId.trim(),
                    title = "Business Plan — Monthly",
                    billingCycle = UmeBillingCycle.MONTHLY,
                    planTier = UmePlanTier.BUSINESS,
                    fallbackUsdPrice = "\$10.00 / month",
                    fallbackUsdAmount = 10.0
                )
            )
        }
        if (subs.businessAnnualProductId.isNotBlank()) {
            list.add(
                SubscriptionProductSpec(
                    productId = subs.businessAnnualProductId.trim(),
                    title = "Business Plan — Annual",
                    billingCycle = UmeBillingCycle.ANNUAL,
                    planTier = UmePlanTier.BUSINESS,
                    fallbackUsdPrice = "\$100.00 / year",
                    fallbackUsdAmount = 100.0
                )
            )
        }
        return list.distinctBy { it.productId }
    }

    private fun configuredInAppSpecs(config: UmeMonetizationConfig): List<Triple<String, String, UmeBillingCycle>> {
        val iaps = config.iapProducts
        return listOf(
            Triple(iaps.credits100ProductId.trim(), "100 AI Generation Credits", UmeBillingCycle.NONE),
            Triple(iaps.proLifetimeProductId.trim(), "Pro Plan Lifetime Access", UmeBillingCycle.LIFETIME),
            Triple(iaps.businessPassProductId.trim(), "Business VIP Creator Pass", UmeBillingCycle.LIFETIME)
        )
    }

    internal fun formatIsoBillingPeriod(isoPeriod: String): String {
        val normalized = isoPeriod.trim().uppercase()
        return when {
            normalized == "P3D" -> "3-day"
            normalized == "P7D" || normalized == "P1W" -> "7-day"
            normalized == "P14D" || normalized == "P2W" -> "14-day"
            normalized == "P1M" -> "1-month"
            normalized.startsWith("P") && normalized.endsWith("D") -> {
                val days = normalized.removePrefix("P").removeSuffix("D").toIntOrNull()
                if (days != null && days > 0) "$days-day" else ""
            }
            normalized.startsWith("P") && normalized.endsWith("W") -> {
                val weeks = normalized.removePrefix("P").removeSuffix("W").toIntOrNull()
                if (weeks != null && weeks > 0) "${weeks * 7}-day" else ""
            }
            else -> ""
        }
    }

    internal fun extractOfferSummaryFromPhases(
        phases: List<PlayPhaseInput>,
        fallbackUsdPrice: String,
        fallbackUsdAmount: Double
    ): ExtractedOfferSummary {
        val recurringPhase = phases.lastOrNull() ?: phases.firstOrNull()
        val trialPhase = phases.firstOrNull { it.priceAmountMicros == 0L }
        val hasTrial = trialPhase != null
        val trialLabel = if (trialPhase != null) {
            val dur = formatIsoBillingPeriod(trialPhase.billingPeriod)
            if (dur.isNotBlank()) "Includes $dur free trial" else "Free trial available"
        } else {
            ""
        }
        return ExtractedOfferSummary(
            formattedPrice = recurringPhase?.formattedPrice?.takeIf { it.isNotBlank() } ?: fallbackUsdPrice,
            amountUsdEstimate = if (recurringPhase != null && recurringPhase.priceAmountMicros > 0L) {
                recurringPhase.priceAmountMicros / 1_000_000.0
            } else {
                fallbackUsdAmount
            },
            currencyCode = recurringPhase?.priceCurrencyCode?.takeIf { it.isNotBlank() } ?: "USD",
            hasFreeTrial = hasTrial,
            freeTrialLabel = trialLabel
        )
    }

    internal fun computeReplacementMode(currentTier: UmePlanTier, targetTier: UmePlanTier): Int? {
        if (currentTier == UmePlanTier.FREE || currentTier == targetTier) return null
        return if (targetTier.effectiveRank >= currentTier.effectiveRank) {
            BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_PRORATED_PRICE
        } else {
            BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.DEFERRED
        }
    }

    private fun rebuildUnqueriedCatalog(config: UmeMonetizationConfig) {
        val items = mutableListOf<UmePlayProductItem>()
        for (spec in configuredSubscriptionSpecs(config)) {
            items.add(
                UmePlayProductItem(
                    productId = spec.productId,
                    title = spec.title,
                    description = "Monthly auto-renewing Google Play subscription (${spec.productId})",
                    formattedPrice = spec.fallbackUsdPrice,
                    productType = ProductType.SUBS,
                    billingCycle = spec.billingCycle,
                    isConfigured = spec.productId.isNotBlank(),
                    amountUsdEstimate = spec.fallbackUsdAmount,
                    currencyCode = "USD",
                    planTier = spec.planTier,
                    hasFreeTrial = false,
                    freeTrialLabel = "",
                    fallbackUsdPrice = spec.fallbackUsdPrice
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

        val subSpecs = configuredSubscriptionSpecs(config)
        val subIds = subSpecs.map { it.productId }.filter { it.isNotBlank() }.distinct()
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
            for (spec in subSpecs) {
                val pd = detailsMap[spec.productId]
                val offer = pd?.subscriptionOfferDetails
                    ?.firstOrNull { !it.pricingPhases.pricingPhaseList.isNullOrEmpty() }
                    ?: pd?.subscriptionOfferDetails?.firstOrNull()
                val rawPhases = offer?.pricingPhases?.pricingPhaseList.orEmpty().map { p ->
                    PlayPhaseInput(
                        formattedPrice = p.formattedPrice,
                        priceAmountMicros = p.priceAmountMicros,
                        priceCurrencyCode = p.priceCurrencyCode,
                        billingPeriod = p.billingPeriod
                    )
                }
                val summary = extractOfferSummaryFromPhases(
                    phases = rawPhases,
                    fallbackUsdPrice = spec.fallbackUsdPrice,
                    fallbackUsdAmount = spec.fallbackUsdAmount
                )
                updated.add(
                    UmePlayProductItem(
                        productId = spec.productId,
                        title = pd?.title ?: spec.title,
                        description = pd?.description ?: "Monthly auto-renewing Google Play subscription (${spec.productId})",
                        formattedPrice = summary.formattedPrice,
                        productType = ProductType.SUBS,
                        billingCycle = spec.billingCycle,
                        isConfigured = spec.productId.isNotBlank(),
                        amountUsdEstimate = summary.amountUsdEstimate,
                        currencyCode = summary.currencyCode,
                        productDetails = pd,
                        offerToken = offer?.offerToken,
                        planTier = spec.planTier,
                        hasFreeTrial = summary.hasFreeTrial,
                        freeTrialLabel = summary.freeTrialLabel,
                        fallbackUsdPrice = spec.fallbackUsdPrice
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

    fun launchPurchase(
        activity: Activity,
        item: UmePlayProductItem,
        currentSubscription: UmeSubscription? = null
    ) {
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

        val flowBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))

        val oldToken = latestActiveSubPurchaseToken
        val oldProductId = latestActiveSubProductId
        if (item.productType == ProductType.SUBS &&
            !oldToken.isNullOrBlank() &&
            !oldProductId.isNullOrBlank() &&
            oldProductId != item.productId
        ) {
            val currentTier = currentSubscription?.effectivePlanTier() ?: UmePlanTier.FREE
            val replacementMode = computeReplacementMode(currentTier, item.planTier)
                ?: BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_PRORATED_PRICE
            flowBuilder.setSubscriptionUpdateParams(
                BillingFlowParams.SubscriptionUpdateParams.newBuilder()
                    .setOldPurchaseToken(oldToken)
                    .setSubscriptionReplacementMode(replacementMode)
                    .build()
            )
        }

        val result = client.launchBillingFlow(activity, flowBuilder.build())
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
            scope.launch {
                val synced = UmeBackendRepository.syncSubscriptionStatus()
                if (synced is UmeApiResult.Success) {
                    val (sub, wallet, _) = synced.data
                    withContext(Dispatchers.Main) {
                        AuthManager.applyServerMonetizationSnapshot(
                            availableCredits = wallet.availableCredits,
                            planTier = sub.effectivePlanTier().displayName
                        )
                    }
                    if (!silent) {
                        _events.tryEmit(
                            UmeBillingEvent.Info(
                                "Synced with backend (${sub.effectivePlanTier().displayName} • ${sub.status})."
                            )
                        )
                    }
                } else if (!silent) {
                    _events.tryEmit(UmeBillingEvent.Error("Google Play Store service is not available to restore purchases."))
                }
            }
            return
        }

        scope.launch {
            var verifiedCount = 0
            val subsRes = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
            )
            if (subsRes.billingResult.responseCode == BillingResponseCode.OK) {
                val activeSub = subsRes.purchasesList.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                latestActiveSubPurchaseToken = activeSub?.purchaseToken
                latestActiveSubProductId = activeSub?.products?.firstOrNull()
                for (p in subsRes.purchasesList) {
                    if (p.purchaseState == Purchase.PurchaseState.PURCHASED) {
                        verifyAndAcknowledgePurchase(p, ProductType.SUBS, silent = silent)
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
                        verifyAndAcknowledgePurchase(p, ProductType.INAPP, silent = silent)
                        verifiedCount++
                    }
                }
            }

            when (val synced = UmeBackendRepository.syncSubscriptionStatus()) {
                is UmeApiResult.Success -> {
                    val (sub, wallet, _) = synced.data
                    withContext(Dispatchers.Main) {
                        AuthManager.applyServerMonetizationSnapshot(
                            availableCredits = wallet.availableCredits,
                            planTier = sub.effectivePlanTier().displayName
                        )
                    }
                }
                is UmeApiResult.Error -> Unit
            }

            if (!silent) {
                _events.tryEmit(
                    UmeBillingEvent.Info(
                        if (verifiedCount > 0) "Synced $verifiedCount Play Store purchase(s) with server."
                        else "Subscription status synced. No active Play Store purchases found."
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

        val serverResult = if (isConsumable) {
            UmeBackendRepository.purchaseCredits(
                productId = productId,
                purchaseToken = purchase.purchaseToken,
                orderId = purchase.orderId.orEmpty(),
                packageName = purchase.packageName.ifBlank { PACKAGE_NAME },
                reportedAmountUsd = catalogItem?.amountUsdEstimate ?: 0.0,
                currencyCode = catalogItem?.currencyCode ?: "USD"
            )
        } else {
            UmeBackendRepository.verifyAndRecordPlayPurchase(
                productId = productId,
                productType = productType,
                billingCycle = cycle.name,
                purchaseToken = purchase.purchaseToken,
                orderId = purchase.orderId.orEmpty(),
                packageName = purchase.packageName.ifBlank { PACKAGE_NAME },
                reportedAmountUsd = catalogItem?.amountUsdEstimate ?: 0.0,
                currencyCode = catalogItem?.currencyCode ?: "USD"
            )
        }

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
                                    planTier = synced.data.subscription.effectivePlanTier().displayName
                                )
                            }
                            if (!silent) {
                                _events.tryEmit(
                                    UmeBillingEvent.VerifiedSuccess(
                                        productId = productId,
                                        message = "Subscription synced (${synced.data.subscription.effectivePlanTier().displayName} Plan). Wallet: ${synced.data.wallet.availableCredits} credits.",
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
                if (productType == ProductType.SUBS) {
                    latestActiveSubPurchaseToken = purchase.purchaseToken
                    latestActiveSubProductId = productId
                }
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
                        planTier = sub.effectivePlanTier().displayName
                    )
                }
                _events.tryEmit(
                    UmeBillingEvent.VerifiedSuccess(
                        productId = productId,
                        message = "Purchase verified (${sub.effectivePlanTier().displayName} • ${tx.verificationStatus}). Wallet: ${wallet.availableCredits} credits.",
                        wallet = wallet,
                        subscription = sub
                    )
                )
            }
        }
    }
}
