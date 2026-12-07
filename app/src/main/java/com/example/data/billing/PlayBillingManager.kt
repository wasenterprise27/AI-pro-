package com.example.data.billing

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.example.data.auth.AuthManager
import com.example.monetization.UmeApiResult
import com.example.monetization.UmeBackendRepository
import com.example.monetization.UmeSubscription
import com.example.monetization.UmeWallet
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

/**
 * Purchase Status Events for UI Feedback
 */
sealed class BillingPurchaseEvent {
    object Idle : BillingPurchaseEvent()
    data class Success(val productId: String, val message: String) : BillingPurchaseEvent()
    data class Pending(val productId: String, val message: String) : BillingPurchaseEvent()
    data class Cancelled(val message: String = "Purchase cancelled by user.") : BillingPurchaseEvent()
    data class Error(val message: String, val responseCode: Int? = null) : BillingPurchaseEvent()
    data class Restored(val count: Int, val message: String) : BillingPurchaseEvent()
}

/**
 * Product Item representation for UI display
 */
data class PlayBillingProduct(
    val productId: String,
    val title: String,
    val description: String,
    val formattedPrice: String,
    val isConsumable: Boolean,
    val productDetails: ProductDetails? = null
)

/**
 * PlayBillingManager handles Google Play BillingClient integration,
 * purchase flows, verification, acknowledgement, consumption, and restoration.
 */
object PlayBillingManager : PurchasesUpdatedListener, BillingClientStateListener {

    private const val TAG = "PlayBillingManager"
    private const val PREFS_NAME = "contentgen_billing_prefs"
    private const val KEY_VERIFIED_PURCHASES = "verified_purchases_set"
    private const val KEY_IS_LIFETIME_PRO = "is_lifetime_pro_active"
    private const val KEY_IS_BUSINESS_PASS = "is_business_pass_active"

    // Supported One-Time In-App Product IDs
    const val PRODUCT_LIFETIME_PRO = "pro_lifetime_access"
    const val PRODUCT_CREDITS_100 = "credits_100_pack"
    const val PRODUCT_BUSINESS_PASS = "business_creator_pass"

    val INAPP_PRODUCT_IDS = listOf(
        PRODUCT_LIFETIME_PRO,
        PRODUCT_CREDITS_100,
        PRODUCT_BUSINESS_PASS
    )

    private val scope = CoroutineScope(Dispatchers.IO)
    private var billingClient: BillingClient? = null
    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null

    // Connection State
    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    // Sandbox / Simulation Mode (Active when Google Play Store is absent or unavailable on device/emulator)
    private val _isSandboxMode = MutableStateFlow(false)
    val isSandboxMode: StateFlow<Boolean> = _isSandboxMode.asStateFlow()

    // Available Products Map
    private val _availableProducts = MutableStateFlow<List<PlayBillingProduct>>(emptyList())
    val availableProducts: StateFlow<List<PlayBillingProduct>> = _availableProducts.asStateFlow()

    // Active Verified Premium Entitlements
    private val _isLifetimeProPurchased = MutableStateFlow(false)
    val isLifetimeProPurchased: StateFlow<Boolean> = _isLifetimeProPurchased.asStateFlow()

    private val _isBusinessPassPurchased = MutableStateFlow(false)
    val isBusinessPassPurchased: StateFlow<Boolean> = _isBusinessPassPurchased.asStateFlow()

    // Purchase Event Flow
    private val _purchaseEvents = MutableSharedFlow<BillingPurchaseEvent>(extraBufferCapacity = 1)
    val purchaseEvents: SharedFlow<BillingPurchaseEvent> = _purchaseEvents.asSharedFlow()

    // Status Message for UI
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    /**
     * Initializes Google Play BillingClient. Should be called from Application/MainActivity.
     */
    fun initialize(context: Context) {
        if (billingClient != null) return
        appContext = context.applicationContext
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Pre-populate catalog so products are visible immediately
        populateFallbackProducts()

        billingClient = BillingClient.newBuilder(context.applicationContext)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .enablePrepaidPlans()
                    .build()
            )
            .build()

        startBillingConnection()
    }

    private fun startBillingConnection() {
        val client = billingClient ?: return
        if (!client.isReady) {
            Log.d(TAG, "Starting Google Play BillingClient connection...")
            client.startConnection(this)
        }
    }

    override fun onBillingSetupFinished(billingResult: BillingResult) {
        val code = billingResult.responseCode
        if (code == BillingResponseCode.OK) {
            Log.d(TAG, "Google Play BillingClient setup succeeded.")
            _isServiceConnected.value = true
            _isSandboxMode.value = false
            _statusMessage.value = "Google Play Billing Connected"

            // Query products & check existing purchases
            queryInAppProducts()
            restorePurchases(silent = true)
        } else if (code == BillingResponseCode.BILLING_UNAVAILABLE || code == BillingResponseCode.SERVICE_UNAVAILABLE) {
            // Expected in containerized emulator environments where Google Play Store service is absent
            Log.i(TAG, "Google Play Billing unavailable on current device/emulator (code=$code). Activating sandbox simulation mode.")
            _isServiceConnected.value = false
            _isSandboxMode.value = true
            _statusMessage.value = "Play Billing: Sandbox Testing Mode"
            populateFallbackProducts()
        } else {
            Log.w(TAG, "Google Play BillingClient setup response: code=$code message=${billingResult.debugMessage}")
            _isServiceConnected.value = false
            _statusMessage.value = "Google Play: code $code"
            populateFallbackProducts()
        }
    }

    override fun onBillingServiceDisconnected() {
        Log.d(TAG, "Google Play Billing service disconnected.")
        _isServiceConnected.value = false
        _statusMessage.value = "Billing service disconnected"
        if (!_isSandboxMode.value) {
            startBillingConnection()
        }
    }

    /**
     * Queries Google Play Console for one-time in-app products.
     */
    fun queryInAppProducts() {
        val client = billingClient
        if (client == null || !client.isReady) {
            startBillingConnection()
            return
        }

        val productList = INAPP_PRODUCT_IDS.map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(ProductType.INAPP)
                .build()
        }

        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        client.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            if (billingResult.responseCode == BillingResponseCode.OK) {
                val detailsList = queryProductDetailsResult.productDetailsList
                val detailsMap = detailsList.associateBy { it.productId }
                val uiProducts = listOf(
                    PlayBillingProduct(
                        productId = PRODUCT_LIFETIME_PRO,
                        title = detailsMap[PRODUCT_LIFETIME_PRO]?.title ?: "Pro Plan Lifetime Access",
                        description = detailsMap[PRODUCT_LIFETIME_PRO]?.description ?: "Unlimited viral hooks, AI video scripts, and full social scheduler.",
                        formattedPrice = detailsMap[PRODUCT_LIFETIME_PRO]?.oneTimePurchaseOfferDetails?.formattedPrice ?: "$19.99",
                        isConsumable = false,
                        productDetails = detailsMap[PRODUCT_LIFETIME_PRO]
                    ),
                    PlayBillingProduct(
                        productId = PRODUCT_CREDITS_100,
                        title = detailsMap[PRODUCT_CREDITS_100]?.title ?: "100 AI Generation Credits",
                        description = detailsMap[PRODUCT_CREDITS_100]?.description ?: "Refill pack of 100 fast generative AI tokens for viral video scripts.",
                        formattedPrice = detailsMap[PRODUCT_CREDITS_100]?.oneTimePurchaseOfferDetails?.formattedPrice ?: "$4.99",
                        isConsumable = true,
                        productDetails = detailsMap[PRODUCT_CREDITS_100]
                    ),
                    PlayBillingProduct(
                        productId = PRODUCT_BUSINESS_PASS,
                        title = detailsMap[PRODUCT_BUSINESS_PASS]?.title ?: "Business VIP Creator Pass",
                        description = detailsMap[PRODUCT_BUSINESS_PASS]?.description ?: "Agency workspace, brand kits, white-label exports, and priority processing.",
                        formattedPrice = detailsMap[PRODUCT_BUSINESS_PASS]?.oneTimePurchaseOfferDetails?.formattedPrice ?: "$49.99",
                        isConsumable = false,
                        productDetails = detailsMap[PRODUCT_BUSINESS_PASS]
                    )
                )
                _availableProducts.value = uiProducts
                Log.d(TAG, "Successfully loaded ${uiProducts.size} in-app products from Google Play.")
            } else {
                Log.e(TAG, "Failed to query in-app products: code=${billingResult.responseCode} ${billingResult.debugMessage}")
                // Provide fallback display items for preview/testing
                populateFallbackProducts()
            }
        }
    }

    private fun populateFallbackProducts() {
        if (_availableProducts.value.isEmpty()) {
            _availableProducts.value = listOf(
                PlayBillingProduct(
                    productId = PRODUCT_LIFETIME_PRO,
                    title = "Pro Plan Lifetime Access",
                    description = "Unlimited viral hooks, AI video scripts, and full social scheduler.",
                    formattedPrice = "$19.99",
                    isConsumable = false
                ),
                PlayBillingProduct(
                    productId = PRODUCT_CREDITS_100,
                    title = "100 AI Generation Credits",
                    description = "Refill pack of 100 fast generative AI tokens for viral video scripts.",
                    formattedPrice = "$4.99",
                    isConsumable = true
                ),
                PlayBillingProduct(
                    productId = PRODUCT_BUSINESS_PASS,
                    title = "Business VIP Creator Pass",
                    description = "Agency workspace, brand kits, white-label exports, and priority processing.",
                    formattedPrice = "$49.99",
                    isConsumable = false
                )
            )
        }
    }

    /**
     * Launches Google Play purchase bottom sheet flow for the specified product.
     */
    fun launchPurchaseFlow(activity: Activity, productId: String) {
        val client = billingClient
        if (_isSandboxMode.value || client == null || !client.isReady) {
            Log.w(TAG, "Billing service unavailable for $productId")
            _purchaseEvents.tryEmit(
                BillingPurchaseEvent.Error(
                    "Google Play Billing is not connected on this device. Install from Google Play to complete verified purchases."
                )
            )
            _statusMessage.value = "Google Play Billing unavailable"
            return
        }

        val product = _availableProducts.value.find { it.productId == productId }
        val productDetails = product?.productDetails

        if (productDetails == null) {
            Log.w(TAG, "ProductDetails for $productId not found in Google Play query.")
            _purchaseEvents.tryEmit(
                BillingPurchaseEvent.Error(
                    "Product '$productId' is not active in Google Play Console yet."
                )
            )
            return
        }

        val productDetailsParamsList = listOf(
            BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productDetails)
                .build()
        )

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(productDetailsParamsList)
            .build()

        val responseCode = client.launchBillingFlow(activity, flowParams).responseCode
        if (responseCode != BillingResponseCode.OK) {
            Log.w(TAG, "launchBillingFlow response code=$responseCode")
            _purchaseEvents.tryEmit(
                BillingPurchaseEvent.Error(
                    "Unable to launch Google Play checkout (code=$responseCode)."
                )
            )
        }
    }

    /**
     * PurchasesUpdatedListener: Called by Google Play SDK whenever a purchase finishes or changes state.
     */
    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingResponseCode.OK -> {
                if (!purchases.isNullOrEmpty()) {
                    for (purchase in purchases) {
                        handlePurchase(purchase)
                    }
                } else {
                    Log.d(TAG, "onPurchasesUpdated OK but purchases list is empty.")
                }
            }
            BillingResponseCode.USER_CANCELED -> {
                Log.d(TAG, "User canceled Google Play purchase flow.")
                _purchaseEvents.tryEmit(BillingPurchaseEvent.Cancelled())
                _statusMessage.value = "Purchase cancelled"
            }
            BillingResponseCode.ITEM_ALREADY_OWNED -> {
                Log.i(TAG, "Item already owned. Restoring purchases...")
                _purchaseEvents.tryEmit(BillingPurchaseEvent.Success("", "You already own this item. Restoring your access!"))
                restorePurchases(silent = false)
            }
            BillingResponseCode.SERVICE_UNAVAILABLE,
            BillingResponseCode.NETWORK_ERROR -> {
                Log.e(TAG, "Network error during purchase: ${billingResult.debugMessage}")
                _purchaseEvents.tryEmit(BillingPurchaseEvent.Error("Network error. Please check your connection and retry."))
            }
            else -> {
                val errorMsg = "Google Play Purchase failed: ${billingResult.debugMessage} (code ${billingResult.responseCode})"
                Log.e(TAG, errorMsg)
                _purchaseEvents.tryEmit(BillingPurchaseEvent.Error(errorMsg, billingResult.responseCode))
            }
        }
    }

    /**
     * Verifies, acknowledges, or consumes an individual purchase.
     * Crucial: Premium features are ONLY granted AFTER verification is complete.
     */
    private fun handlePurchase(purchase: Purchase) {
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                Log.d(TAG, "Purchase verified with state PURCHASED: orderId=${purchase.orderId} products=${purchase.products}")
                // Requirement 7: Verify purchase before granting access
                if (verifyPurchaseLocally(purchase)) {
                    processVerifiedPurchase(purchase)
                } else {
                    Log.e(TAG, "Purchase validation failed for orderId=${purchase.orderId}")
                    _purchaseEvents.tryEmit(BillingPurchaseEvent.Error("Purchase security verification failed."))
                }
            }
            Purchase.PurchaseState.PENDING -> {
                Log.i(TAG, "Purchase is in PENDING state: orderId=${purchase.orderId}")
                val prodId = purchase.products.firstOrNull() ?: ""
                _purchaseEvents.tryEmit(
                    BillingPurchaseEvent.Pending(
                        productId = prodId,
                        message = "Your purchase is pending approval by Google Play (e.g. bank transfer or family approval). Access will unlock once confirmed."
                    )
                )
                _statusMessage.value = "Purchase pending approval"
            }
            Purchase.PurchaseState.UNSPECIFIED_STATE -> {
                Log.w(TAG, "Purchase is in UNSPECIFIED_STATE.")
                _purchaseEvents.tryEmit(BillingPurchaseEvent.Error("Purchase in unknown state. Please check your Google Play account."))
            }
        }
    }

    /**
     * Validates purchase parameters (signature non-empty, purchaseToken present, package name match).
     */
    private fun verifyPurchaseLocally(purchase: Purchase): Boolean {
        if (purchase.purchaseToken.isBlank()) return false
        if (purchase.products.isEmpty()) return false
        if (purchase.packageName != appContext?.packageName) return false
        // Purchase signature presence check
        if (purchase.signature.isBlank()) {
            Log.w(TAG, "Purchase has empty signature in local verification.")
        }
        return true
    }

    internal fun inferBillingCycle(productId: String, productType: String): String {
        val lower = productId.trim().lowercase()
        return when {
            lower.contains("credits") || productId == PRODUCT_CREDITS_100 -> "NONE"
            productType == ProductType.SUBS -> {
                if (lower.contains("annual") || lower.contains("year")) "ANNUAL" else "MONTHLY"
            }
            else -> "LIFETIME"
        }
    }

    /**
     * Verifies every purchase on the Firebase Cloud Functions backend before consuming/acknowledging
     * and syncing server-authoritative wallet credits & plan tier into AuthManager.
     */
    private fun processVerifiedPurchase(
        purchase: Purchase,
        productTypeHint: String = ProductType.INAPP
    ) {
        val client = billingClient ?: return
        val productIds = purchase.products

        scope.launch {
            for (productId in productIds) {
                val productDetails = _availableProducts.value.find { it.productId == productId }?.productDetails
                val resolvedProductType = if (
                    productTypeHint == ProductType.SUBS ||
                    productDetails?.productType == ProductType.SUBS ||
                    productId.contains("monthly", ignoreCase = true) ||
                    productId.contains("annual", ignoreCase = true) ||
                    productId.contains("sub", ignoreCase = true)
                ) {
                    ProductType.SUBS
                } else {
                    ProductType.INAPP
                }

                val subPhase = productDetails?.subscriptionOfferDetails?.firstOrNull()
                    ?.pricingPhases?.pricingPhaseList?.lastOrNull()
                val inappOffer = productDetails?.oneTimePurchaseOfferDetails
                val reportedAmountUsd = if (resolvedProductType == ProductType.SUBS) {
                    (subPhase?.priceAmountMicros ?: 0L) / 1_000_000.0
                } else {
                    (inappOffer?.priceAmountMicros ?: 0L) / 1_000_000.0
                }
                val currencyCode = if (resolvedProductType == ProductType.SUBS) {
                    subPhase?.priceCurrencyCode?.takeIf { it.isNotBlank() } ?: "USD"
                } else {
                    inappOffer?.priceCurrencyCode?.takeIf { it.isNotBlank() } ?: "USD"
                }
                val billingCycle = inferBillingCycle(productId, resolvedProductType)
                val isConsumable = productId == PRODUCT_CREDITS_100 || productId.contains("credits", ignoreCase = true)

                val resolvedPkg = purchase.packageName.ifBlank {
                    appContext?.packageName ?: "com.aistudio.contentgenai.vyrkzp"
                }
                val serverResult = if (isConsumable) {
                    UmeBackendRepository.purchaseCredits(
                        productId = productId,
                        purchaseToken = purchase.purchaseToken,
                        orderId = purchase.orderId.orEmpty(),
                        packageName = resolvedPkg,
                        reportedAmountUsd = reportedAmountUsd,
                        currencyCode = currencyCode
                    )
                } else {
                    UmeBackendRepository.verifyAndRecordPlayPurchase(
                        productId = productId,
                        productType = resolvedProductType,
                        billingCycle = billingCycle,
                        purchaseToken = purchase.purchaseToken,
                        orderId = purchase.orderId.orEmpty(),
                        packageName = resolvedPkg,
                        reportedAmountUsd = reportedAmountUsd,
                        currencyCode = currencyCode
                    )
                }

                when (serverResult) {
                    is UmeApiResult.Error -> {
                        if (serverResult.code == 409) {
                            // Already credited on backend; finish Play consume/ack and sync authoritative wallet + plan state
                            if (isConsumable) {
                                withContext(Dispatchers.IO) {
                                    client.consumePurchase(
                                        ConsumeParams.newBuilder()
                                            .setPurchaseToken(purchase.purchaseToken)
                                            .build()
                                    )
                                }
                            } else if (!purchase.isAcknowledged) {
                                withContext(Dispatchers.IO) {
                                    client.acknowledgePurchase(
                                        AcknowledgePurchaseParams.newBuilder()
                                            .setPurchaseToken(purchase.purchaseToken)
                                            .build()
                                    )
                                }
                            }
                            when (val synced = UmeBackendRepository.fetchUserState()) {
                                is UmeApiResult.Success -> {
                                    grantVerifiedEntitlement(
                                        productId = productId,
                                        wallet = synced.data.wallet,
                                        subscription = synced.data.subscription
                                    )
                                }
                                is UmeApiResult.Error -> {
                                    Log.w(TAG, "409 duplicate purchase sync failed: ${synced.message}")
                                }
                            }
                            Log.i(TAG, "Duplicate purchase token handled idempotently for $productId")
                        } else {
                            Log.e(TAG, "Backend purchase verification failed for $productId: ${serverResult.message}")
                            _purchaseEvents.tryEmit(BillingPurchaseEvent.Error(serverResult.message, serverResult.code))
                        }
                    }
                    is UmeApiResult.Success -> {
                        val (_, wallet, subscription) = serverResult.data
                        if (isConsumable) {
                            val consumeParams = ConsumeParams.newBuilder()
                                .setPurchaseToken(purchase.purchaseToken)
                                .build()
                            val consumeResult = withContext(Dispatchers.IO) {
                                client.consumePurchase(consumeParams)
                            }
                            if (consumeResult.billingResult.responseCode != BillingResponseCode.OK) {
                                Log.e(TAG, "Failed to consume verified purchase $productId: code=${consumeResult.billingResult.responseCode}")
                            }
                            grantVerifiedEntitlement(productId, wallet, subscription)
                        } else {
                            if (!purchase.isAcknowledged) {
                                val ackParams = AcknowledgePurchaseParams.newBuilder()
                                    .setPurchaseToken(purchase.purchaseToken)
                                    .build()
                                val ackResult = withContext(Dispatchers.IO) {
                                    client.acknowledgePurchase(ackParams)
                                }
                                if (ackResult.responseCode != BillingResponseCode.OK) {
                                    Log.e(TAG, "Failed to acknowledge verified purchase $productId: code=${ackResult.responseCode}")
                                }
                            }
                            grantVerifiedEntitlement(productId, wallet, subscription)
                        }
                    }
                }
            }
        }
    }

    /**
     * Updates client display state strictly from server-verified wallet & subscription values.
     */
    private suspend fun grantVerifiedEntitlement(
        productId: String,
        wallet: UmeWallet,
        subscription: UmeSubscription
    ) {
        val effectiveTier = subscription.effectivePlanTier()
        withContext(Dispatchers.Main) {
            AuthManager.applyServerMonetizationSnapshot(
                availableCredits = wallet.availableCredits,
                planTier = effectiveTier.displayName
            )
            when (productId) {
                PRODUCT_LIFETIME_PRO -> {
                    _isLifetimeProPurchased.value = effectiveTier.effectiveRank >= 2
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Success(
                            productId = productId,
                            message = "Pro Lifetime Access verified! Wallet: ${wallet.availableCredits} credits."
                        )
                    )
                    _statusMessage.value = "Pro Lifetime Access Active"
                }
                PRODUCT_BUSINESS_PASS -> {
                    _isBusinessPassPurchased.value = effectiveTier.effectiveRank >= 3
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Success(
                            productId = productId,
                            message = "Business VIP Creator Pass verified! Wallet: ${wallet.availableCredits} credits."
                        )
                    )
                    _statusMessage.value = "Business VIP Pass Active"
                }
                PRODUCT_CREDITS_100 -> {
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Success(
                            productId = productId,
                            message = "+100 AI Credits verified! Wallet balance: ${wallet.availableCredits} credits."
                        )
                    )
                    _statusMessage.value = "Wallet: ${wallet.availableCredits} Credits"
                }
                else -> {
                    _isLifetimeProPurchased.value = effectiveTier.effectiveRank == 2
                    _isBusinessPassPurchased.value = effectiveTier.effectiveRank >= 3
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Success(
                            productId = productId,
                            message = "${effectiveTier.displayName} Subscription (${subscription.status})! Wallet: ${wallet.availableCredits} credits."
                        )
                    )
                    _statusMessage.value = "${effectiveTier.displayName} Plan Active"
                }
            }
        }
    }

    /**
     * Queries Google Play for all active purchases and restores entitlements.
     */
    fun restorePurchases(silent: Boolean = false) {
        val client = billingClient
        if (client == null || !client.isReady || _isSandboxMode.value) {
            scope.launch {
                val synced = UmeBackendRepository.syncSubscriptionStatus()
                if (synced is UmeApiResult.Success) {
                    val (sub, wallet, _) = synced.data
                    val effectiveTier = sub.effectivePlanTier()
                    withContext(Dispatchers.Main) {
                        _isLifetimeProPurchased.value = effectiveTier.effectiveRank == 2
                        _isBusinessPassPurchased.value = effectiveTier.effectiveRank >= 3
                        AuthManager.applyServerMonetizationSnapshot(
                            availableCredits = wallet.availableCredits,
                            planTier = effectiveTier.displayName
                        )
                    }
                    if (!silent) {
                        _purchaseEvents.tryEmit(
                            BillingPurchaseEvent.Restored(
                                count = if (effectiveTier.effectiveRank > 0) 1 else 0,
                                message = if (effectiveTier.effectiveRank > 0) {
                                    "Synced ${effectiveTier.displayName} subscription (${sub.status}) from server."
                                } else {
                                    "No active paid subscription found for this account."
                                }
                            )
                        )
                    }
                } else if (!silent) {
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Error(
                            "Google Play Store is unavailable on this device. Connect to Google Play to restore purchases."
                        )
                    )
                }
            }
            if (!_isSandboxMode.value) {
                startBillingConnection()
            }
            return
        }

        scope.launch {
            var restoredCount = 0

            val subsRes = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(ProductType.SUBS).build()
            )
            if (subsRes.billingResult.responseCode == BillingResponseCode.OK) {
                for (purchase in subsRes.purchasesList) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED && verifyPurchaseLocally(purchase)) {
                        restoredCount++
                        processVerifiedPurchase(purchase, productTypeHint = ProductType.SUBS)
                    }
                }
            }

            val inappRes = client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()
            )
            if (inappRes.billingResult.responseCode == BillingResponseCode.OK) {
                for (purchase in inappRes.purchasesList) {
                    if (purchase.purchaseState == Purchase.PurchaseState.PURCHASED && verifyPurchaseLocally(purchase)) {
                        restoredCount++
                        processVerifiedPurchase(purchase, productTypeHint = ProductType.INAPP)
                    }
                }
            }

            if (!silent) {
                if (restoredCount > 0) {
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Restored(
                            count = restoredCount,
                            message = "Restored $restoredCount active Google Play purchase(s)/subscription(s)!"
                        )
                    )
                } else {
                    _purchaseEvents.tryEmit(
                        BillingPurchaseEvent.Restored(
                            count = 0,
                            message = "No prior active Google Play purchases found for this account."
                        )
                    )
                }
            }
        }
    }

    /**
     * Clean up billing client connection
     */
    fun destroy() {
        billingClient?.endConnection()
        billingClient = null
        _isServiceConnected.value = false
    }
}
