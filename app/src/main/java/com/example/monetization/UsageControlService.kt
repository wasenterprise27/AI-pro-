package com.example.monetization

import com.example.data.auth.AuthManager

/**
 * Independent UsageControlService (UME Requirement #10):
 * Checks plan quotas and deducts AI usage credits via UME Cloud Functions without
 * modifying or replacing the protected Gemini API webhook (`/api/gemini-webhook`) or
 * `GeminiWebhookClient`.
 */
object UsageControlService {

    fun dailyLimitForTier(tier: UmePlanTier, config: UmeMonetizationConfig): Int {
        return when (tier) {
            UmePlanTier.PREMIUM -> config.premiumDailyAiLimit
            UmePlanTier.BUSINESS -> config.businessDailyAiLimit
            UmePlanTier.STANDARD -> config.standardDailyAiLimit
            UmePlanTier.PRO -> config.proDailyAiLimit
            UmePlanTier.BASIC -> config.basicDailyAiLimit
            UmePlanTier.FREE -> config.freeDailyAiLimit
        }
    }

    fun evaluateLocalQuota(
        tier: UmePlanTier,
        usedToday: Int,
        availableCredits: Int,
        creditCost: Int,
        config: UmeMonetizationConfig
    ): UmeUsageCheckResult {
        val dailyLimit = dailyLimitForTier(tier, config)
        if (usedToday >= dailyLimit) {
            return UmeUsageCheckResult(
                allowed = false,
                remainingToday = 0,
                dailyLimit = dailyLimit,
                planTier = tier,
                availableCredits = availableCredits,
                reason = "Daily ${tier.displayName} limit ($dailyLimit) reached.",
                verifiedOnServer = false
            )
        }
        if (availableCredits < creditCost) {
            return UmeUsageCheckResult(
                allowed = false,
                remainingToday = (dailyLimit - usedToday).coerceAtLeast(0),
                dailyLimit = dailyLimit,
                planTier = tier,
                availableCredits = availableCredits,
                reason = "Insufficient credits ($availableCredits available, $creditCost needed).",
                verifiedOnServer = false
            )
        }
        return UmeUsageCheckResult(
            allowed = true,
            remainingToday = (dailyLimit - (usedToday + 1)).coerceAtLeast(0),
            dailyLimit = dailyLimit,
            planTier = tier,
            availableCredits = availableCredits - creditCost,
            reason = "Approved locally",
            verifiedOnServer = false
        )
    }

    suspend fun authorizeAndConsumeUsage(
        featureType: String,
        creditCost: Int = 1,
        config: UmeMonetizationConfig = UmeMonetizationConfig(),
        fallbackUsedToday: Int = 0
    ): UmeUsageCheckResult {
        return when (val remote = UmeBackendRepository.checkAndConsumeAiUsage(featureType, creditCost)) {
            is UmeApiResult.Success -> remote.data
            is UmeApiResult.Error -> {
                val user = AuthManager.currentUser.value
                val tier = UmePlanTier.fromString(user?.planTier)
                val credits = user?.aiCredits ?: 0
                evaluateLocalQuota(
                    tier = tier,
                    usedToday = fallbackUsedToday,
                    availableCredits = credits,
                    creditCost = creditCost,
                    config = config
                )
            }
        }
    }
}
