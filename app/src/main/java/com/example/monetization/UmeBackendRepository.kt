package com.example.monetization

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UmeUserStatePayload(
    val wallet: UmeWallet,
    val subscription: UmeSubscription,
    val transactions: List<UmeWalletTransaction>,
    val rewards: List<UmeRewardTransaction>,
    val purchases: List<UmePurchaseTransaction>,
    val config: UmeMonetizationConfig,
    val isAdmin: Boolean,
    val dailyUsed: Int,
    val dailyLimit: Int
)

/**
 * Repository for Universal Monetization Engine 1.0 Firebase Cloud Functions.
 * - Authenticates every request using the signed-in user's Firebase ID token.
 * - Keeps all wallet credits, purchase verification, and admin actions server-side.
 * - Uses the existing Firebase project (`project-72348341-7835-4323-a34`) without replacing it.
 */
object UmeBackendRepository {
    private const val TAG = "UmeBackendRepository"
    private const val FUNCTIONS_BASE_URL = "https://us-central1-project-72348341-7835-4323-a34.cloudfunctions.net"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private suspend fun getIdToken(): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return try {
            user.getIdToken(false).await()?.token
        } catch (e: Exception) {
            Log.w(TAG, "Unable to obtain Firebase ID token: ${e.message}")
            null
        }
    }

    private suspend fun postFunction(functionName: String, payload: JSONObject = JSONObject()): UmeApiResult<JSONObject> {
        return withContext(Dispatchers.IO) {
            val idToken = getIdToken()
                ?: return@withContext UmeApiResult.Error("Sign in with Google/Firebase to sync live server monetization.")

            val url = "$FUNCTIONS_BASE_URL/$functionName"
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    val rawBody = resp.body?.string().orEmpty()
                    val json = if (rawBody.isNotBlank()) JSONObject(rawBody) else JSONObject()
                    if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                        val errObj = json.optJSONObject("error")
                        val errMsg = errObj?.optString("message")?.ifBlank { null }
                            ?: "Server returned HTTP ${resp.code}"
                        return@withContext UmeApiResult.Error(errMsg, resp.code)
                    }
                    val data = json.optJSONObject("data") ?: JSONObject()
                    UmeApiResult.Success(data)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Function call $functionName failed: ${e.message}")
                UmeApiResult.Error("Cloud Functions unreachable (${e.message ?: "offline"})")
            }
        }
    }

    private suspend fun postFunctionArray(functionName: String, payload: JSONObject = JSONObject()): UmeApiResult<JSONArray> {
        return withContext(Dispatchers.IO) {
            val idToken = getIdToken()
                ?: return@withContext UmeApiResult.Error("Sign in with Google/Firebase to load campaigns.")

            val url = "$FUNCTIONS_BASE_URL/$functionName"
            val req = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("Accept", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                client.newCall(req).execute().use { resp ->
                    val rawBody = resp.body?.string().orEmpty()
                    val json = if (rawBody.isNotBlank()) JSONObject(rawBody) else JSONObject()
                    if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                        val errMsg = json.optJSONObject("error")?.optString("message")
                            ?: "Server returned HTTP ${resp.code}"
                        return@withContext UmeApiResult.Error(errMsg, resp.code)
                    }
                    val arr = json.optJSONArray("data") ?: JSONArray()
                    UmeApiResult.Success(arr)
                }
            } catch (e: Exception) {
                UmeApiResult.Error("Cloud Functions unreachable (${e.message ?: "offline"})")
            }
        }
    }

    suspend fun fetchUserState(): UmeApiResult<UmeUserStatePayload> {
        return when (val res = postFunction("umeGetUserState")) {
            is UmeApiResult.Success -> {
                val d = res.data
                val usage = d.optJSONObject("dailyUsage") ?: JSONObject()
                UmeApiResult.Success(
                    UmeUserStatePayload(
                        wallet = parseWallet(d.optJSONObject("wallet")),
                        subscription = parseSubscription(d.optJSONObject("subscription")),
                        transactions = parseWalletTxList(d.optJSONArray("transactions")),
                        rewards = parseRewardList(d.optJSONArray("rewards")),
                        purchases = parsePurchaseList(d.optJSONArray("purchases")),
                        config = parseConfig(d.optJSONObject("config")),
                        isAdmin = d.optBoolean("isAdmin", false),
                        dailyUsed = usage.optInt("used", 0),
                        dailyLimit = usage.optInt("limit", 10)
                    )
                )
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun issueRewardNonce(adUnitId: String): UmeApiResult<Pair<String, Int>> {
        val body = JSONObject().put("adUnitId", adUnitId)
        return when (val res = postFunction("umeIssueRewardNonce", body)) {
            is UmeApiResult.Success -> {
                val nonce = res.data.optString("nonce")
                val amount = res.data.optInt("rewardAmount", 5)
                if (nonce.isBlank()) {
                    UmeApiResult.Error("Backend did not return a reward nonce.")
                } else {
                    UmeApiResult.Success(nonce to amount)
                }
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun verifyAndCreditRewardedAd(
        nonce: String,
        adUnitId: String,
        adPlaybackCompleted: Boolean,
        estimatedRevenueUsd: Double = 0.0
    ): UmeApiResult<Pair<UmeWallet, UmeRewardTransaction>> {
        val body = JSONObject().apply {
            put("nonce", nonce)
            put("adUnitId", adUnitId)
            put("adPlaybackCompleted", adPlaybackCompleted)
            put("estimatedRevenueUsd", estimatedRevenueUsd)
        }
        return when (val res = postFunction("umeVerifyRewardedAd", body)) {
            is UmeApiResult.Success -> {
                val wallet = parseWallet(res.data.optJSONObject("wallet"))
                val reward = parseReward(res.data.optJSONObject("reward"))
                UmeApiResult.Success(wallet to reward)
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun verifyAndRecordPlayPurchase(
        productId: String,
        productType: String,
        billingCycle: String,
        purchaseToken: String,
        orderId: String,
        packageName: String,
        reportedAmountUsd: Double,
        currencyCode: String
    ): UmeApiResult<Triple<UmePurchaseTransaction, UmeWallet, UmeSubscription>> {
        val body = JSONObject().apply {
            put("productId", productId)
            put("productType", productType)
            put("billingCycle", billingCycle)
            put("purchaseToken", purchaseToken)
            put("orderId", orderId)
            put("packageName", packageName)
            put("reportedAmountUsd", reportedAmountUsd)
            put("currencyCode", currencyCode)
        }
        return when (val res = postFunction("umeVerifyPlayPurchase", body)) {
            is UmeApiResult.Success -> {
                val purchase = parsePurchase(res.data.optJSONObject("purchase"))
                val wallet = parseWallet(res.data.optJSONObject("wallet"))
                val sub = parseSubscription(res.data.optJSONObject("subscription"))
                UmeApiResult.Success(Triple(purchase, wallet, sub))
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun recordAdEvent(
        adFormat: String,
        adUnitId: String,
        eventType: String,
        estimatedRevenueUsd: Double = 0.0,
        errorCode: Int = 0,
        errorMessage: String = ""
    ) {
        val body = JSONObject().apply {
            put("adFormat", adFormat)
            put("adUnitId", adUnitId)
            put("eventType", eventType)
            put("estimatedRevenueUsd", estimatedRevenueUsd)
            put("errorCode", errorCode)
            put("errorMessage", errorMessage.take(250))
        }
        postFunction("umeRecordAdEvent", body)
    }

    suspend fun checkAndConsumeAiUsage(
        featureType: String,
        creditCost: Int = 1
    ): UmeApiResult<UmeUsageCheckResult> {
        val body = JSONObject().apply {
            put("featureType", featureType)
            put("creditCost", creditCost)
        }
        return when (val res = postFunction("umeCheckAndConsumeAiUsage", body)) {
            is UmeApiResult.Success -> {
                val d = res.data
                val wallet = parseWallet(d.optJSONObject("wallet"))
                UmeApiResult.Success(
                    UmeUsageCheckResult(
                        allowed = d.optBoolean("allowed", false),
                        remainingToday = d.optInt("remainingToday", 0),
                        dailyLimit = d.optInt("dailyLimit", 10),
                        planTier = UmePlanTier.fromString(d.optString("planTier")),
                        availableCredits = wallet.availableCredits,
                        reason = d.optString("reason", ""),
                        verifiedOnServer = true
                    )
                )
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun fetchRevenueDashboard(period: UmeReportPeriod): UmeApiResult<UmeRevenueDashboardData> {
        val body = JSONObject().put("periodType", period.apiKey)
        return when (val res = postFunction("umeGetRevenueDashboard", body)) {
            is UmeApiResult.Success -> {
                val d = res.data
                val summary = d.optJSONObject("userSummary") ?: JSONObject()
                UmeApiResult.Success(
                    UmeRevenueDashboardData(
                        currentPeriod = parseReport(d.optJSONObject("currentPeriod"), period),
                        dailyReport = parseReport(d.optJSONObject("dailyReport"), UmeReportPeriod.DAILY),
                        weeklyReport = parseReport(d.optJSONObject("weeklyReport"), UmeReportPeriod.WEEKLY),
                        monthlyReport = parseReport(d.optJSONObject("monthlyReport"), UmeReportPeriod.MONTHLY),
                        activeUsers = d.optInt("activeUsers", 0),
                        premiumSubscribers = d.optInt("premiumSubscribers", 0),
                        userAdImpressions = summary.optInt("userAdImpressions", 0),
                        userRewardedCompletions = summary.optInt("userRewardedCompletions", 0),
                        userVerifiedPurchasesUsd = summary.optDouble("userVerifiedPurchasesUsd", 0.0),
                        userAffiliateClicks = summary.optInt("userAffiliateClicks", 0),
                        userAffiliateCommissionUsd = summary.optDouble("userAffiliateCommissionUsd", 0.0),
                        isConnectedToCloud = true
                    )
                )
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun listAffiliateCampaigns(): UmeApiResult<List<UmeAffiliateCampaign>> {
        return when (val res = postFunctionArray("umeListAffiliateCampaigns")) {
            is UmeApiResult.Success -> {
                val list = mutableListOf<UmeAffiliateCampaign>()
                for (i in 0 until res.data.length()) {
                    res.data.optJSONObject(i)?.let { list.add(parseAffiliateCampaign(it)) }
                }
                UmeApiResult.Success(list)
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun createAffiliateCampaign(
        title: String,
        productUrl: String,
        affiliateTag: String
    ): UmeApiResult<UmeAffiliateCampaign> {
        val body = JSONObject().apply {
            put("title", title)
            put("productUrl", productUrl)
            put("affiliateTag", affiliateTag)
        }
        return when (val res = postFunction("umeCreateAffiliateCampaign", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(parseAffiliateCampaign(res.data))
            is UmeApiResult.Error -> res
        }
    }

    suspend fun trackAffiliateClick(campaignId: String): UmeApiResult<UmeAffiliateCampaign> {
        val body = JSONObject().put("campaignId", campaignId)
        return when (val res = postFunction("umeTrackAffiliateClick", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(parseAffiliateCampaign(res.data))
            is UmeApiResult.Error -> res
        }
    }

    suspend fun adminRecordAffiliateCommission(
        campaignId: String,
        verifiedCommissionUsd: Double,
        providerRef: String
    ): UmeApiResult<UmeAffiliateCampaign> {
        val body = JSONObject().apply {
            put("campaignId", campaignId)
            put("verifiedCommissionUsd", verifiedCommissionUsd)
            put("providerRef", providerRef)
        }
        return when (val res = postFunction("umeAdminRecordAffiliateCommission", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(parseAffiliateCampaign(res.data))
            is UmeApiResult.Error -> res
        }
    }

    suspend fun fetchAdminOverview(): UmeApiResult<UmeAdminOverview> {
        return when (val res = postFunction("umeGetAdminOverview")) {
            is UmeApiResult.Success -> {
                val d = res.data
                UmeApiResult.Success(
                    UmeAdminOverview(
                        config = parseConfig(d.optJSONObject("config")),
                        dailyReport = parseReport(d.optJSONObject("dailyReport"), UmeReportPeriod.DAILY),
                        weeklyReport = parseReport(d.optJSONObject("weeklyReport"), UmeReportPeriod.WEEKLY),
                        monthlyReport = parseReport(d.optJSONObject("monthlyReport"), UmeReportPeriod.MONTHLY),
                        activeUsers = d.optInt("activeUsers", 0),
                        premiumSubscribers = d.optInt("premiumSubscribers", 0),
                        recentPurchases = parsePurchaseList(d.optJSONArray("recentPurchases")),
                        recentRewards = parseRewardList(d.optJSONArray("recentRewards")),
                        recentWalletTransactions = parseWalletTxList(d.optJSONArray("recentWalletTransactions")),
                        subscriptions = parseSubscriptionList(d.optJSONArray("subscriptions")),
                        wallets = parseWalletList(d.optJSONArray("wallets"))
                    )
                )
            }
            is UmeApiResult.Error -> res
        }
    }

    suspend fun updateMonetizationConfig(config: UmeMonetizationConfig): UmeApiResult<UmeMonetizationConfig> {
        val body = JSONObject().apply {
            put("monetizationEnabled", config.monetizationEnabled)
            put("adTestModeEnabled", config.adTestModeEnabled)
            put("admobAppId", config.admobAppId)
            put("bannerAdUnitId", config.bannerAdUnitId)
            put("interstitialAdUnitId", config.interstitialAdUnitId)
            put("rewardedAdUnitId", config.rewardedAdUnitId)
            put("nativeAdUnitId", config.nativeAdUnitId)
            put("interstitialCooldownSeconds", config.interstitialCooldownSeconds)
            put("interstitialEveryNGenerations", config.interstitialEveryNGenerations)
            put("adsReducedForPro", config.adsReducedForPro)
            put("adsRemovedForBusiness", config.adsRemovedForBusiness)
            put("rewardedAdCreditAmount", config.rewardedAdCreditAmount)
            put("dailyRewardedAdCap", config.dailyRewardedAdCap)
            put("freeDailyAiLimit", config.freeDailyAiLimit)
            put("proDailyAiLimit", config.proDailyAiLimit)
            put("businessDailyAiLimit", config.businessDailyAiLimit)
            put(
                "subscriptionProducts",
                JSONObject().apply {
                    put("proMonthlyProductId", config.subscriptionProducts.proMonthlyProductId)
                    put("proAnnualProductId", config.subscriptionProducts.proAnnualProductId)
                    put("businessMonthlyProductId", config.subscriptionProducts.businessMonthlyProductId)
                    put("businessAnnualProductId", config.subscriptionProducts.businessAnnualProductId)
                }
            )
            put(
                "iapProducts",
                JSONObject().apply {
                    put("credits100ProductId", config.iapProducts.credits100ProductId)
                    put("proLifetimeProductId", config.iapProducts.proLifetimeProductId)
                    put("businessPassProductId", config.iapProducts.businessPassProductId)
                }
            )
            put("amazonAffiliateTag", config.amazonAffiliateTag)
        }
        return when (val res = postFunction("umeUpdateMonetizationConfig", body)) {
            is UmeApiResult.Success -> UmeApiResult.Success(parseConfig(res.data))
            is UmeApiResult.Error -> res
        }
    }

    suspend fun adminAdjustUser(
        targetUserId: String,
        creditDelta: Int,
        planTier: UmePlanTier?,
        reason: String
    ): UmeApiResult<Pair<UmeWallet, UmeSubscription>> {
        val body = JSONObject().apply {
            put("targetUserId", targetUserId)
            put("creditDelta", creditDelta)
            if (planTier != null) put("planTier", planTier.name)
            put("reason", reason)
        }
        return when (val res = postFunction("umeAdminAdjustUser", body)) {
            is UmeApiResult.Success -> {
                val w = parseWallet(res.data.optJSONObject("wallet"))
                val s = parseSubscription(res.data.optJSONObject("subscription"))
                UmeApiResult.Success(w to s)
            }
            is UmeApiResult.Error -> res
        }
    }

    // --- JSON Parsers ---

    private fun parseWallet(obj: JSONObject?): UmeWallet {
        if (obj == null) return UmeWallet()
        return UmeWallet(
            userId = obj.optString("userId"),
            availableCredits = obj.optInt("availableCredits", 0),
            rewardCredits = obj.optInt("rewardCredits", 0),
            purchasedCredits = obj.optInt("purchasedCredits", 0),
            lifetimeEarnedCredits = obj.optInt("lifetimeEarnedCredits", 0),
            lifetimeSpentCredits = obj.optInt("lifetimeSpentCredits", 0),
            updatedAtMs = obj.optLong("updatedAtMs", 0L)
        )
    }

    private fun parseWalletList(arr: JSONArray?): List<UmeWallet> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseWallet(it)) }
            }
        }
    }

    private fun parseWalletTxList(arr: JSONArray?): List<UmeWalletTransaction> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { o ->
                    add(
                        UmeWalletTransaction(
                            txId = o.optString("txId"),
                            userId = o.optString("userId"),
                            type = o.optString("type"),
                            amountDelta = o.optInt("amountDelta", 0),
                            creditBucket = o.optString("creditBucket"),
                            balanceAfter = o.optInt("balanceAfter", 0),
                            source = o.optString("source"),
                            referenceId = o.optString("referenceId"),
                            createdAtMs = o.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }
    }

    private fun parseSubscription(obj: JSONObject?): UmeSubscription {
        if (obj == null) return UmeSubscription()
        return UmeSubscription(
            userId = obj.optString("userId"),
            planTier = UmePlanTier.fromString(obj.optString("planTier")),
            billingCycle = UmeBillingCycle.fromString(obj.optString("billingCycle")),
            status = obj.optString("status", "ACTIVE"),
            productId = obj.optString("productId"),
            autoRenewing = obj.optBoolean("autoRenewing", false),
            currentPeriodEndMs = obj.optLong("currentPeriodEndMs", 0L),
            lastVerifiedAtMs = obj.optLong("lastVerifiedAtMs", 0L),
            purchaseTokenHash = obj.optString("purchaseTokenHash")
        )
    }

    private fun parseSubscriptionList(arr: JSONArray?): List<UmeSubscription> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseSubscription(it)) }
            }
        }
    }

    private fun parseReward(o: JSONObject?): UmeRewardTransaction {
        if (o == null) return UmeRewardTransaction()
        return UmeRewardTransaction(
            rewardId = o.optString("rewardId"),
            userId = o.optString("userId"),
            nonce = o.optString("nonce"),
            ssvTransactionId = o.optString("ssvTransactionId"),
            adUnitId = o.optString("adUnitId"),
            rewardAmount = o.optInt("rewardAmount", 0),
            status = o.optString("status", "PENDING"),
            verificationMethod = o.optString("verificationMethod"),
            createdAtMs = o.optLong("createdAtMs", 0L),
            verifiedAtMs = o.optLong("verifiedAtMs", 0L)
        )
    }

    private fun parseRewardList(arr: JSONArray?): List<UmeRewardTransaction> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseReward(it)) }
            }
        }
    }

    private fun parsePurchase(o: JSONObject?): UmePurchaseTransaction {
        if (o == null) return UmePurchaseTransaction()
        return UmePurchaseTransaction(
            txId = o.optString("txId"),
            userId = o.optString("userId"),
            productId = o.optString("productId"),
            productType = o.optString("productType", "INAPP"),
            billingCycle = o.optString("billingCycle", "NONE"),
            orderId = o.optString("orderId"),
            purchaseTokenHash = o.optString("purchaseTokenHash"),
            amountUsd = o.optDouble("amountUsd", 0.0),
            currencyCode = o.optString("currencyCode", "USD"),
            creditsGranted = o.optInt("creditsGranted", 0),
            planGranted = o.optString("planGranted", "NONE"),
            verificationStatus = o.optString("verificationStatus"),
            verifiedAtMs = o.optLong("verifiedAtMs", 0L),
            createdAtMs = o.optLong("createdAtMs", 0L)
        )
    }

    private fun parsePurchaseList(arr: JSONArray?): List<UmePurchaseTransaction> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parsePurchase(it)) }
            }
        }
    }

    private fun parseReport(o: JSONObject?, defaultPeriod: UmeReportPeriod): UmeRevenueReport {
        if (o == null) return UmeRevenueReport(periodType = defaultPeriod)
        val type = when (o.optString("periodType").uppercase()) {
            "WEEKLY" -> UmeReportPeriod.WEEKLY
            "MONTHLY" -> UmeReportPeriod.MONTHLY
            else -> UmeReportPeriod.DAILY
        }
        return UmeRevenueReport(
            reportId = o.optString("reportId"),
            periodType = type,
            periodKey = o.optString("periodKey"),
            estimatedAdMobRevenueUsd = o.optDouble("estimatedAdMobRevenueUsd", 0.0),
            verifiedSubscriptionRevenueUsd = o.optDouble("verifiedSubscriptionRevenueUsd", 0.0),
            verifiedIapRevenueUsd = o.optDouble("verifiedIapRevenueUsd", 0.0),
            verifiedAffiliateCommissionUsd = o.optDouble("verifiedAffiliateCommissionUsd", 0.0),
            adImpressions = o.optInt("adImpressions", 0),
            rewardedCompletions = o.optInt("rewardedCompletions", 0),
            subscriptionPurchases = o.optInt("subscriptionPurchases", 0),
            inAppPurchases = o.optInt("inAppPurchases", 0),
            aiCreditsConsumed = o.optInt("aiCreditsConsumed", 0),
            updatedAtMs = o.optLong("updatedAtMs", 0L)
        )
    }

    private fun parseConfig(o: JSONObject?): UmeMonetizationConfig {
        if (o == null) return UmeMonetizationConfig()
        val subs = o.optJSONObject("subscriptionProducts") ?: JSONObject()
        val iaps = o.optJSONObject("iapProducts") ?: JSONObject()
        return UmeMonetizationConfig(
            monetizationEnabled = o.optBoolean("monetizationEnabled", true),
            adTestModeEnabled = o.optBoolean("adTestModeEnabled", true),
            admobAppId = o.optString("admobAppId", "ca-app-pub-2572430667748626~1973658266"),
            bannerAdUnitId = o.optString("bannerAdUnitId", ""),
            interstitialAdUnitId = o.optString("interstitialAdUnitId", ""),
            rewardedAdUnitId = o.optString("rewardedAdUnitId", ""),
            nativeAdUnitId = o.optString("nativeAdUnitId", ""),
            interstitialCooldownSeconds = o.optInt("interstitialCooldownSeconds", 120),
            interstitialEveryNGenerations = o.optInt("interstitialEveryNGenerations", 2),
            adsReducedForPro = o.optBoolean("adsReducedForPro", true),
            adsRemovedForBusiness = o.optBoolean("adsRemovedForBusiness", true),
            rewardedAdCreditAmount = o.optInt("rewardedAdCreditAmount", 5),
            dailyRewardedAdCap = o.optInt("dailyRewardedAdCap", 10),
            freeDailyAiLimit = o.optInt("freeDailyAiLimit", 10),
            proDailyAiLimit = o.optInt("proDailyAiLimit", 250),
            businessDailyAiLimit = o.optInt("businessDailyAiLimit", 2000),
            subscriptionProducts = UmeSubscriptionProductsConfig(
                proMonthlyProductId = subs.optString("proMonthlyProductId", ""),
                proAnnualProductId = subs.optString("proAnnualProductId", ""),
                businessMonthlyProductId = subs.optString("businessMonthlyProductId", ""),
                businessAnnualProductId = subs.optString("businessAnnualProductId", "")
            ),
            iapProducts = UmeIapProductsConfig(
                credits100ProductId = iaps.optString("credits100ProductId", "credits_100_pack"),
                proLifetimeProductId = iaps.optString("proLifetimeProductId", "pro_lifetime_access"),
                businessPassProductId = iaps.optString("businessPassProductId", "business_creator_pass")
            ),
            amazonAffiliateTag = o.optString("amazonAffiliateTag", ""),
            updatedAtMs = o.optLong("updatedAtMs", 0L),
            updatedByUid = o.optString("updatedByUid", "")
        )
    }

    private fun parseAffiliateCampaign(o: JSONObject): UmeAffiliateCampaign {
        return UmeAffiliateCampaign(
            campaignId = o.optString("campaignId"),
            userId = o.optString("userId"),
            title = o.optString("title"),
            productUrl = o.optString("productUrl"),
            affiliateTag = o.optString("affiliateTag"),
            trackedUrl = o.optString("trackedUrl"),
            clicks = o.optInt("clicks", 0),
            verifiedConversions = o.optInt("verifiedConversions", 0),
            verifiedCommissionUsd = o.optDouble("verifiedCommissionUsd", 0.0),
            createdAtMs = o.optLong("createdAtMs", 0L),
            updatedAtMs = o.optLong("updatedAtMs", 0L)
        )
    }
}
