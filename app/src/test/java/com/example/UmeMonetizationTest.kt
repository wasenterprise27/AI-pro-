package com.example

import com.example.data.admob.AdMobManager
import com.example.monetization.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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

    @Test
    fun backendRepository_handlesHtml404AndHttpErrorsWithoutJsonCrash() {
        val html404 = """
            <html><head>
            <meta http-equiv="content-type" content="text/html;charset=utf-8">
            <title>404 Page not found</title>
            </head><body><h1>Error: Page not found</h1></body></html>
        """.trimIndent()

        val res404 = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 404,
            contentType = "text/html; charset=UTF-8",
            rawBody = html404,
            functionName = "umeGetUserState"
        )
        assertTrue(res404 is UmeApiResult.Error)
        val err404 = res404 as UmeApiResult.Error
        assertEquals(404, err404.code)
        assertTrue(err404.message.contains("404"))
        assertFalse(err404.message.contains("cannot be converted to JSONObject"))

        val res401 = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 401,
            contentType = "application/json",
            rawBody = """{"ok":false,"error":{"code":"INVALID_TOKEN","message":"Invalid or expired Firebase ID token."}}""",
            functionName = "umeGetUserState"
        )
        assertTrue(res401 is UmeApiResult.Error)
        assertEquals(401, (res401 as UmeApiResult.Error).code)
        assertTrue(res401.message.contains("Invalid or expired Firebase ID token"))

        val res403 = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 403,
            contentType = "text/html",
            rawBody = "<html><head><title>403 Forbidden</title></head></html>",
            functionName = "umeGetAdminOverview"
        )
        assertTrue(res403 is UmeApiResult.Error)
        assertEquals(403, (res403 as UmeApiResult.Error).code)

        val res500 = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 500,
            contentType = "application/json",
            rawBody = """{"ok":false,"error":{"code":"INTERNAL_ERROR","message":"Internal server error."}}""",
            functionName = "umeVerifyRewardedAd"
        )
        assertTrue(res500 is UmeApiResult.Error)
        assertEquals(500, (res500 as UmeApiResult.Error).code)

        val resMalformed = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 200,
            contentType = "application/json",
            rawBody = """{"ok":true, broken""",
            functionName = "umeGetUserState"
        )
        assertTrue(resMalformed is UmeApiResult.Error)
        assertTrue((resMalformed as UmeApiResult.Error).message.contains("Malformed JSON"))
    }

    @Test
    fun backendRepository_parsesValidUserStateJsonAndDefaultBaseUrl() {
        assertEquals(
            "https://us-central1-project-72348341-7835-4323-a34.cloudfunctions.net",
            UmeBackendRepository.resolveFunctionsBaseUrl("")
        )
        assertEquals(
            "https://us-central1-project-72348341-7835-4323-a34.cloudfunctions.net",
            UmeBackendRepository.resolveFunctionsBaseUrl("http://insecure.example.com")
        )

        val validBody = """
            {
              "ok": true,
              "data": {
                "wallet": {
                  "userId": "user_1",
                  "availableCredits": 15,
                  "rewardCredits": 15,
                  "purchasedCredits": 0,
                  "lifetimeEarnedCredits": 15,
                  "lifetimeSpentCredits": 0,
                  "updatedAtMs": 1700000000000
                },
                "subscription": {
                  "userId": "user_1",
                  "planTier": "FREE",
                  "billingCycle": "NONE",
                  "status": "ACTIVE"
                },
                "transactions": [],
                "rewards": [],
                "purchases": [],
                "config": {
                  "rewardedAdCreditAmount": 5,
                  "freeDailyAiLimit": 10
                },
                "isAdmin": false,
                "dailyUsage": { "used": 2, "limit": 10 }
              }
            }
        """.trimIndent()

        val env = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 200,
            contentType = "application/json; charset=utf-8",
            rawBody = validBody,
            functionName = "umeGetUserState"
        )
        assertTrue(env is UmeApiResult.Success)
        val dataJson = (env as UmeApiResult.Success).data.getJSONObject("data")
        val parsed = UmeBackendRepository.parseUserStatePayload(dataJson)
        assertEquals(15, parsed.wallet.availableCredits)
        assertEquals(UmePlanTier.FREE, parsed.subscription.planTier)
        assertEquals(5, parsed.config.rewardedAdCreditAmount)
        assertEquals(2, parsed.dailyUsed)
        assertEquals(10, parsed.dailyLimit)
    }

    @Test
    fun usdSubscriptionTiers_computeEntitlementsLimitsAndRestrictionsCorrectly() {
        val now = 1_750_000_000_000L
        val config = UmeMonetizationConfig(
            freeDailyAiLimit = 10,
            basicDailyAiLimit = 50,
            standardDailyAiLimit = 250,
            premiumDailyAiLimit = 2000
        )

        assertEquals(10, UsageControlService.evaluateLocalQuota(UmePlanTier.FREE, 0, 10, 1, config).dailyLimit)
        assertEquals(50, UsageControlService.evaluateLocalQuota(UmePlanTier.BASIC, 0, 10, 1, config).dailyLimit)
        assertEquals(250, UsageControlService.evaluateLocalQuota(UmePlanTier.STANDARD, 0, 10, 1, config).dailyLimit)
        assertEquals(2000, UsageControlService.evaluateLocalQuota(UmePlanTier.PREMIUM, 0, 10, 1, config).dailyLimit)

        assertFalse(UmePlanTier.BASIC.supportsAdvancedContent)
        assertFalse(UmePlanTier.BASIC.supportsVideoGenerator)
        assertTrue(UmePlanTier.STANDARD.supportsAdvancedContent)
        assertTrue(UmePlanTier.STANDARD.supportsVideoGenerator)
        assertFalse(UmePlanTier.STANDARD.supportsVideoDirector)
        assertTrue(UmePlanTier.PREMIUM.supportsVideoDirector)
        assertTrue(UmePlanTier.PREMIUM.hasPriorityProcessing)

        val activeStandard = UmeSubscription(
            userId = "u1",
            planTier = UmePlanTier.STANDARD,
            billingCycle = UmeBillingCycle.MONTHLY,
            status = "ACTIVE",
            currentPeriodEndMs = now + 86_400_000L,
            priceUsdMonthly = 5.0
        )
        assertTrue(activeStandard.isEntitled(now))
        assertEquals(UmePlanTier.STANDARD, activeStandard.effectivePlanTier(now))

        val canceledStillInPeriod = activeStandard.copy(status = "CANCELED", autoRenewing = false)
        assertTrue(canceledStillInPeriod.isEntitled(now))
        assertEquals(UmePlanTier.STANDARD, canceledStillInPeriod.effectivePlanTier(now))

        val expired = activeStandard.copy(currentPeriodEndMs = now - 1000L)
        assertFalse(expired.isEntitled(now))
        assertEquals(UmePlanTier.FREE, expired.effectivePlanTier(now))

        val onHold = activeStandard.copy(status = "ON_HOLD", paymentIssue = true)
        assertFalse(onHold.isEntitled(now))
        assertEquals(UmePlanTier.FREE, onHold.effectivePlanTier(now))

        val revoked = activeStandard.copy(status = "REVOKED")
        assertFalse(revoked.isEntitled(now))
        assertEquals(UmePlanTier.FREE, revoked.effectivePlanTier(now))
    }

    @Test
    fun billingService_extractsOfferTrialOnlyWhenZeroMicrosAndSelectsReplacementMode() {
        val noTrialSummary = UmeBillingService.extractOfferSummaryFromPhases(
            phases = listOf(PlayPhaseInput("\$5.00", 5_000_000L, "USD", "P1M")),
            fallbackUsdPrice = "\$5.00 / month",
            fallbackUsdAmount = 5.0
        )
        assertFalse(noTrialSummary.hasFreeTrial)
        assertEquals("", noTrialSummary.freeTrialLabel)
        assertEquals(5.0, noTrialSummary.amountUsdEstimate, 0.001)

        val trialSummary = UmeBillingService.extractOfferSummaryFromPhases(
            phases = listOf(
                PlayPhaseInput("\$0.00", 0L, "USD", "P7D"),
                PlayPhaseInput("\$10.00", 10_000_000L, "USD", "P1M")
            ),
            fallbackUsdPrice = "\$10.00 / month",
            fallbackUsdAmount = 10.0
        )
        assertTrue(trialSummary.hasFreeTrial)
        assertTrue(trialSummary.freeTrialLabel.contains("7-day"))
        assertEquals(10.0, trialSummary.amountUsdEstimate, 0.001)

        // Upgrade Basic -> Premium uses CHARGE_PRORATED_PRICE
        assertEquals(
            com.android.billingclient.api.BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_PRORATED_PRICE,
            UmeBillingService.computeReplacementMode(UmePlanTier.BASIC, UmePlanTier.PREMIUM)
        )
        // Downgrade Premium -> Basic uses DEFERRED
        assertEquals(
            com.android.billingclient.api.BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.DEFERRED,
            UmeBillingService.computeReplacementMode(UmePlanTier.PREMIUM, UmePlanTier.BASIC)
        )
        assertNull(UmeBillingService.computeReplacementMode(UmePlanTier.FREE, UmePlanTier.STANDARD))
    }

    @Test
    fun adMobController_andInterstitialHelper_respectUsdTiers() {
        val cfg = UmeMonetizationConfig(adsReducedForPro = true, adsRemovedForBusiness = true)
        assertTrue(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.FREE, cfg))
        assertTrue(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.BASIC, cfg))
        assertFalse(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.STANDARD, cfg))
        assertFalse(UmeAdMobController.shouldShowAdsForTier(UmePlanTier.PREMIUM, cfg))

        assertTrue(com.example.data.admob.AdMobInterstitialHelper.isFreeTierUser("Free"))
        assertTrue(com.example.data.admob.AdMobInterstitialHelper.isFreeTierUser("Basic"))
        assertFalse(com.example.data.admob.AdMobInterstitialHelper.isFreeTierUser("Standard"))
        assertFalse(com.example.data.admob.AdMobInterstitialHelper.isFreeTierUser("Premium"))
    }

    @Test
    fun backendRepository_parsesWalletBalanceTransactionHistoryAndPlay503Error() {
        val balanceJson = """
            {
              "ok": true,
              "data": {
                "wallet": {
                  "userId": "user_abc",
                  "availableCredits": 115,
                  "rewardCredits": 15,
                  "purchasedCredits": 100,
                  "lifetimeEarnedCredits": 125,
                  "lifetimeSpentCredits": 10,
                  "updatedAtMs": 1700000000000
                },
                "subscription": {
                  "userId": "user_abc",
                  "planTier": "STANDARD",
                  "billingCycle": "MONTHLY",
                  "status": "ACTIVE"
                },
                "dailyUsage": { "used": 4, "limit": 250 },
                "config": {
                  "monetizationEnabled": true,
                  "rewardedAdCreditAmount": 5,
                  "dailyRewardedAdCap": 10
                }
              }
            }
        """.trimIndent()

        val balEnv = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 200,
            contentType = "application/json",
            rawBody = balanceJson,
            functionName = "getWalletBalance"
        )
        assertTrue(balEnv is UmeApiResult.Success)
        val balPayload = UmeBackendRepository.parseWalletBalancePayload(
            (balEnv as UmeApiResult.Success).data.getJSONObject("data")
        )
        assertEquals(115, balPayload.wallet.availableCredits)
        assertEquals(15, balPayload.wallet.rewardCredits)
        assertEquals(100, balPayload.wallet.purchasedCredits)
        assertEquals(UmePlanTier.STANDARD, balPayload.subscription.planTier)
        assertEquals(4, balPayload.dailyUsed)
        assertEquals(250, balPayload.dailyLimit)

        val historyJson = """
            {
              "ok": true,
              "data": {
                "wallet": {
                  "userId": "user_abc",
                  "availableCredits": 115,
                  "rewardCredits": 15,
                  "purchasedCredits": 100
                },
                "filter": "REWARD",
                "transactions": [
                  {
                    "txId": "wtx_1",
                    "userId": "user_abc",
                    "type": "REWARD_CREDIT",
                    "amountDelta": 5,
                    "creditBucket": "REWARD",
                    "balanceAfter": 15,
                    "source": "admob_rewarded_video",
                    "referenceId": "rew_1",
                    "createdAtMs": 1700000000000
                  }
                ],
                "rewards": [
                  {
                    "rewardId": "rew_1",
                    "userId": "user_abc",
                    "nonce": "nonce_ssv_001",
                    "ssvTransactionId": "ssv_tx_001",
                    "adUnitId": "ca-app-pub-3940256099942544/5224354917",
                    "rewardAmount": 5,
                    "status": "VERIFIED",
                    "verificationMethod": "ADMOB_SSV_ECDSA",
                    "createdAtMs": 1700000000000,
                    "verifiedAtMs": 1700000001000
                  }
                ],
                "purchases": []
              }
            }
        """.trimIndent()

        val histEnv = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 200,
            contentType = "application/json",
            rawBody = historyJson,
            functionName = "getTransactionHistory"
        )
        assertTrue(histEnv is UmeApiResult.Success)
        val histPayload = UmeBackendRepository.parseTransactionHistoryPayload(
            (histEnv as UmeApiResult.Success).data.getJSONObject("data")
        )
        assertEquals("REWARD", histPayload.filter)
        assertEquals(1, histPayload.transactions.size)
        assertEquals("REWARD_CREDIT", histPayload.transactions[0].type)
        assertEquals(1, histPayload.rewards.size)
        assertEquals("nonce_ssv_001", histPayload.rewards[0].nonce)
        assertEquals("ADMOB_SSV_ECDSA", histPayload.rewards[0].verificationMethod)

        val play503 = UmeBackendRepository.parseBackendEnvelope(
            statusCode = 503,
            contentType = "application/json",
            rawBody = """{"ok":false,"error":{"code":"PLAY_API_VERIFICATION_REQUIRED","message":"Google Play Developer API credentials (ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON) must be configured on Cloud Functions before purchased credits or plans can be granted."}}""",
            functionName = "purchaseCredits"
        )
        assertTrue(play503 is UmeApiResult.Error)
        assertEquals(503, (play503 as UmeApiResult.Error).code)
        assertTrue(play503.message.contains("ANDROID_PUBLISHER_SERVICE_ACCOUNT_JSON"))
    }
}
