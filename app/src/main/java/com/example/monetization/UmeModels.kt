package com.example.monetization

enum class UmePlanTier(val displayName: String) {
    FREE("Free"),
    PRO("Pro"),
    BUSINESS("Business");

    companion object {
        fun fromString(raw: String?): UmePlanTier {
            return when (raw?.trim()?.uppercase()) {
                "BUSINESS", "ENTERPRISE" -> BUSINESS
                "PRO" -> PRO
                else -> FREE
            }
        }
    }
}

enum class UmeBillingCycle(val label: String) {
    NONE("Free"),
    MONTHLY("Monthly"),
    ANNUAL("Annual"),
    LIFETIME("Lifetime");

    companion object {
        fun fromString(raw: String?): UmeBillingCycle {
            return when (raw?.trim()?.uppercase()) {
                "MONTHLY" -> MONTHLY
                "ANNUAL" -> ANNUAL
                "LIFETIME" -> LIFETIME
                else -> NONE
            }
        }
    }
}

enum class UmeReportPeriod(val label: String, val apiKey: String) {
    DAILY("Daily", "DAILY"),
    WEEKLY("Weekly", "WEEKLY"),
    MONTHLY("Monthly", "MONTHLY")
}

data class UmeWallet(
    val userId: String = "",
    val availableCredits: Int = 0,
    val rewardCredits: Int = 0,
    val purchasedCredits: Int = 0,
    val lifetimeEarnedCredits: Int = 0,
    val lifetimeSpentCredits: Int = 0,
    val updatedAtMs: Long = 0L
)

data class UmeWalletTransaction(
    val txId: String = "",
    val userId: String = "",
    val type: String = "",
    val amountDelta: Int = 0,
    val creditBucket: String = "",
    val balanceAfter: Int = 0,
    val source: String = "",
    val referenceId: String = "",
    val createdAtMs: Long = 0L
)

data class UmeSubscription(
    val userId: String = "",
    val planTier: UmePlanTier = UmePlanTier.FREE,
    val billingCycle: UmeBillingCycle = UmeBillingCycle.NONE,
    val status: String = "ACTIVE",
    val productId: String = "",
    val autoRenewing: Boolean = false,
    val currentPeriodEndMs: Long = 0L,
    val lastVerifiedAtMs: Long = 0L,
    val purchaseTokenHash: String = ""
)

data class UmeRewardTransaction(
    val rewardId: String = "",
    val userId: String = "",
    val nonce: String = "",
    val ssvTransactionId: String = "",
    val adUnitId: String = "",
    val rewardAmount: Int = 0,
    val status: String = "PENDING",
    val verificationMethod: String = "",
    val createdAtMs: Long = 0L,
    val verifiedAtMs: Long = 0L
)

data class UmePurchaseTransaction(
    val txId: String = "",
    val userId: String = "",
    val productId: String = "",
    val productType: String = "INAPP",
    val billingCycle: String = "NONE",
    val orderId: String = "",
    val purchaseTokenHash: String = "",
    val amountUsd: Double = 0.0,
    val currencyCode: String = "USD",
    val creditsGranted: Int = 0,
    val planGranted: String = "NONE",
    val verificationStatus: String = "PENDING_PLAY_API_CREDENTIALS",
    val verifiedAtMs: Long = 0L,
    val createdAtMs: Long = 0L
)

data class UmeRevenueReport(
    val reportId: String = "",
    val periodType: UmeReportPeriod = UmeReportPeriod.DAILY,
    val periodKey: String = "",
    val estimatedAdMobRevenueUsd: Double = 0.0,
    val verifiedSubscriptionRevenueUsd: Double = 0.0,
    val verifiedIapRevenueUsd: Double = 0.0,
    val verifiedAffiliateCommissionUsd: Double = 0.0,
    val adImpressions: Int = 0,
    val rewardedCompletions: Int = 0,
    val subscriptionPurchases: Int = 0,
    val inAppPurchases: Int = 0,
    val aiCreditsConsumed: Int = 0,
    val updatedAtMs: Long = 0L
)

data class UmeRevenueDashboardData(
    val currentPeriod: UmeRevenueReport = UmeRevenueReport(),
    val dailyReport: UmeRevenueReport = UmeRevenueReport(periodType = UmeReportPeriod.DAILY),
    val weeklyReport: UmeRevenueReport = UmeRevenueReport(periodType = UmeReportPeriod.WEEKLY),
    val monthlyReport: UmeRevenueReport = UmeRevenueReport(periodType = UmeReportPeriod.MONTHLY),
    val activeUsers: Int = 0,
    val premiumSubscribers: Int = 0,
    val userAdImpressions: Int = 0,
    val userRewardedCompletions: Int = 0,
    val userVerifiedPurchasesUsd: Double = 0.0,
    val userAffiliateClicks: Int = 0,
    val userAffiliateCommissionUsd: Double = 0.0,
    val isConnectedToCloud: Boolean = false
)

data class UmeSubscriptionProductsConfig(
    val proMonthlyProductId: String = "",
    val proAnnualProductId: String = "",
    val businessMonthlyProductId: String = "",
    val businessAnnualProductId: String = ""
)

data class UmeIapProductsConfig(
    val credits100ProductId: String = "credits_100_pack",
    val proLifetimeProductId: String = "pro_lifetime_access",
    val businessPassProductId: String = "business_creator_pass"
)

data class UmeVideoStudioCosts(
    val textToVideoCredits: Int = 10,
    val imageToVideoCredits: Int = 12,
    val scriptToVideoCredits: Int = 12,
    val productToVideoCredits: Int = 12,
    val advertisementToVideoCredits: Int = 15,
    val storyToVideoCredits: Int = 12,
    val storyboardDirectorCredits: Int = 3,
    val voiceoverSynthesisCredits: Int = 2,
    val projectExportCredits: Int = 0,
    val freeDailyVideoLimit: Int = 2,
    val proDailyVideoLimit: Int = 30,
    val businessDailyVideoLimit: Int = 200
)

data class UmeMonetizationConfig(
    val monetizationEnabled: Boolean = true,
    val adTestModeEnabled: Boolean = true,
    val admobAppId: String = "ca-app-pub-2572430667748626~1973658266",
    val bannerAdUnitId: String = "",
    val interstitialAdUnitId: String = "",
    val rewardedAdUnitId: String = "",
    val nativeAdUnitId: String = "",
    val interstitialCooldownSeconds: Int = 120,
    val interstitialEveryNGenerations: Int = 2,
    val adsReducedForPro: Boolean = true,
    val adsRemovedForBusiness: Boolean = true,
    val rewardedAdCreditAmount: Int = 5,
    val dailyRewardedAdCap: Int = 10,
    val freeDailyAiLimit: Int = 10,
    val proDailyAiLimit: Int = 250,
    val businessDailyAiLimit: Int = 2000,
    val subscriptionProducts: UmeSubscriptionProductsConfig = UmeSubscriptionProductsConfig(),
    val iapProducts: UmeIapProductsConfig = UmeIapProductsConfig(),
    val amazonAffiliateTag: String = "",
    val videoStudioCosts: UmeVideoStudioCosts = UmeVideoStudioCosts(),
    val updatedAtMs: Long = 0L,
    val updatedByUid: String = ""
)

data class UmeAffiliateCampaign(
    val campaignId: String = "",
    val userId: String = "",
    val title: String = "",
    val productUrl: String = "",
    val affiliateTag: String = "",
    val trackedUrl: String = "",
    val clicks: Int = 0,
    val verifiedConversions: Int = 0,
    val verifiedCommissionUsd: Double = 0.0,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class UmeAdminOverview(
    val config: UmeMonetizationConfig = UmeMonetizationConfig(),
    val dailyReport: UmeRevenueReport = UmeRevenueReport(periodType = UmeReportPeriod.DAILY),
    val weeklyReport: UmeRevenueReport = UmeRevenueReport(periodType = UmeReportPeriod.WEEKLY),
    val monthlyReport: UmeRevenueReport = UmeRevenueReport(periodType = UmeReportPeriod.MONTHLY),
    val activeUsers: Int = 0,
    val premiumSubscribers: Int = 0,
    val recentPurchases: List<UmePurchaseTransaction> = emptyList(),
    val recentRewards: List<UmeRewardTransaction> = emptyList(),
    val recentWalletTransactions: List<UmeWalletTransaction> = emptyList(),
    val subscriptions: List<UmeSubscription> = emptyList(),
    val wallets: List<UmeWallet> = emptyList()
)

data class UmeUsageCheckResult(
    val allowed: Boolean,
    val remainingToday: Int,
    val dailyLimit: Int,
    val planTier: UmePlanTier,
    val availableCredits: Int,
    val reason: String,
    val verifiedOnServer: Boolean
)

sealed class UmeApiResult<out T> {
    data class Success<T>(val data: T) : UmeApiResult<T>()
    data class Error(val message: String, val code: Int? = null) : UmeApiResult<Nothing>()
}
