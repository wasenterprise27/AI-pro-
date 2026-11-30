package com.example

import com.example.data.admob.AdMobManager
import com.example.monetization.*
import org.junit.Assert.*
import org.junit.Test

class UmeMonetizationTest {

    @Test
    fun defaultModels_neverInventEarningsOrProductionSubscriptionSkus() {
        val dashboard = UmeRevenueDashboardData()
        assertEquals(0.0, dashboard.dailyReport.estimatedAdMobRevenueUsd, 0.0001)
        assertEquals(0.0, dashboard.dailyReport.verifiedSubscriptionRevenueUsd, 0.0001)
        assertEquals(0.0, dashboard.dailyReport.verifiedIapRevenueUsd, 0.0001)
        assertEquals(0.0, dashboard.dailyReport.verifiedAffiliateCommissionUsd, 0.0001)

        val config = UmeMonetizationConfig()
        assertTrue(config.adTestModeEnabled)
        assertEquals(AdMobManager.LIVE_APP_ID, config.admobAppId)
        assertEquals("", config.subscriptionProducts.proMonthlyProductId)
        assertEquals("", config.subscriptionProducts.proAnnualProductId)
        assertEquals("", config.subscriptionProducts.businessMonthlyProductId)
        assertEquals("", config.subscriptionProducts.businessAnnualProductId)
    }

    @Test
    fun usageControlService_enforcesTierQuotasAndWalletBalance() {
        val config = UmeMonetizationConfig(freeDailyAiLimit = 10, proDailyAiLimit = 250, businessDailyAiLimit = 2000)

        val okResult = UsageControlService.evaluateLocalQuota(
            tier = UmePlanTier.FREE,
            usedToday = 4,
            availableCredits = 8,
            creditCost = 2,
            config = config
        )
        assertTrue(okResult.allowed)
        assertEquals(5, okResult.remainingToday)
        assertEquals(6, okResult.availableCredits)

        val limitHit = UsageControlService.evaluateLocalQuota(
            tier = UmePlanTier.FREE,
            usedToday = 10,
            availableCredits = 50,
            creditCost = 1,
            config = config
        )
        assertFalse(limitHit.allowed)
        assertEquals(0, limitHit.remainingToday)

        val noCredits = UsageControlService.evaluateLocalQuota(
            tier = UmePlanTier.PRO,
            usedToday = 2,
            availableCredits = 0,
            creditCost = 1,
            config = config
        )
        assertFalse(noCredits.allowed)
    }

    @Test
    fun adMobController_usesTestIdsWhenTestModeEnabledAndRespectsPlanReduction() {
        val testConfig = UmeMonetizationConfig(
            adTestModeEnabled = true,
            bannerAdUnitId = "ca-app-pub-custom/111",
            rewardedAdUnitId = "ca-app-pub-custom/222",
            adsReducedForPro = true,
            adsRemovedForBusiness = true
        )
        assertEquals(AdMobManager.TEST_BANNER_AD_UNIT_ID, UmeAdMobController.resolveBannerUnitId(testConfig))
        assertEquals(AdMobManager.TEST_REWARDED_AD_UNIT_ID, UmeAdMobController.resolveRewardedUnitId(testConfig))

        assertTrue(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.FREE, testConfig))
        assertFalse(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.PRO, testConfig))
        assertFalse(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.BUSINESS, testConfig))

        val liveConfig = testConfig.copy(adTestModeEnabled = false)
        assertEquals("ca-app-pub-custom/111", UmeAdMobController.resolveBannerUnitId(liveConfig))
        assertEquals("ca-app-pub-custom/222", UmeAdMobController.resolveRewardedUnitId(liveConfig))
    }

    @Test
    fun billingService_buildsCorrectPlaySubscriptionManagementUrl() {
        val url = UmeBillingService.buildManageSubscriptionUrl("pro_monthly_sub")
        assertEquals(
            "https://play.google.com/store/account/subscriptions?sku=pro_monthly_sub&package=com.aistudio.contentgenai.vyrkzp",
            url
        )
    }
}
