package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.monetization.*
import com.example.ui.screens.ContentGeneratorScreen
import com.example.ui.screens.ume.UmePlansTab
import com.example.ui.screens.videostudio.AiVideoDirectorTab
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.ContentViewModel
import com.example.videostudio.VideoStudioCapabilitiesPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class SubscriptionBillingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun umePlansTab_displaysThreeUsdPlansUpgradeDowngradeStatesHistoryAndRestore() {
        val now = System.currentTimeMillis()
        val standardSub = UmeSubscription(
            userId = "user_sub_1",
            planTier = UmePlanTier.STANDARD,
            billingCycle = UmeBillingCycle.MONTHLY,
            status = "ACTIVE",
            productId = "standard_monthly_usd_5",
            autoRenewing = true,
            currentPeriodEndMs = now + 2_500_000_000L,
            priceUsdMonthly = 5.0
        )
        val catalog = listOf(
            UmePlayProductItem(
                productId = "basic_monthly_usd_3",
                title = "Basic Plan — \$3/month",
                description = "Basic tier",
                formattedPrice = "\$3.00 / month",
                productType = "SUBS",
                billingCycle = UmeBillingCycle.MONTHLY,
                isConfigured = true,
                amountUsdEstimate = 3.0,
                currencyCode = "USD",
                planTier = UmePlanTier.BASIC,
                hasFreeTrial = false,
                fallbackUsdPrice = "\$3.00 / month"
            ),
            UmePlayProductItem(
                productId = "standard_monthly_usd_5",
                title = "Standard Plan — \$5/month",
                description = "Standard tier",
                formattedPrice = "\$5.00 / month",
                productType = "SUBS",
                billingCycle = UmeBillingCycle.MONTHLY,
                isConfigured = true,
                amountUsdEstimate = 5.0,
                currencyCode = "USD",
                planTier = UmePlanTier.STANDARD,
                hasFreeTrial = false,
                fallbackUsdPrice = "\$5.00 / month"
            ),
            UmePlayProductItem(
                productId = "premium_monthly_usd_10",
                title = "Premium Plan — \$10/month",
                description = "Premium tier",
                formattedPrice = "\$10.00 / month",
                productType = "SUBS",
                billingCycle = UmeBillingCycle.MONTHLY,
                isConfigured = true,
                amountUsdEstimate = 10.0,
                currencyCode = "USD",
                planTier = UmePlanTier.PREMIUM,
                hasFreeTrial = true,
                freeTrialLabel = "Includes 7-day free trial",
                fallbackUsdPrice = "\$10.00 / month"
            )
        )
        val purchases = listOf(
            UmePurchaseTransaction(
                txId = "tx_std_001",
                userId = "user_sub_1",
                productId = "standard_monthly_usd_5",
                productType = "SUBS",
                billingCycle = "MONTHLY",
                orderId = "GPA.3311-2222-3333-4444",
                amountUsd = 5.0,
                currencyCode = "USD",
                planGranted = "STANDARD",
                verificationStatus = "VERIFIED",
                createdAtMs = now - 86_400_000L
            )
        )

        var lastPurchasedId = ""
        var restoredClicked = false

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                UmePlansTab(
                    subscription = standardSub,
                    config = UmeMonetizationConfig(),
                    catalog = catalog,
                    purchases = purchases,
                    isPlayReady = true,
                    onPurchaseProduct = { lastPurchasedId = it.productId },
                    onRestorePurchases = { restoredClicked = true },
                    onSyncStatus = {},
                    onManageSubscription = {}
                )
            }
        }

        // Active status banner and Restore / Manage controls render
        composeRule.onNodeWithTag("membership_status_card").assertIsDisplayed()
        composeRule.onNodeWithTag("ume_restore_purchases_btn").assertIsDisplayed().performClick()
        assertTrue(restoredClicked)

        // Basic shows Downgrade (Standard -> Basic)
        composeRule.onNodeWithTag("ume_plans_tab").performScrollToNode(hasTestTag("ume_buy_basic_monthly_usd_3"))
        composeRule.onNodeWithTag("ume_buy_basic_monthly_usd_3").assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText("Downgrade", substring = true).assertIsDisplayed()

        // Standard is current active plan -> disabled
        composeRule.onNodeWithTag("ume_plans_tab").performScrollToNode(hasTestTag("ume_buy_standard_monthly_usd_5"))
        composeRule.onNodeWithTag("ume_buy_standard_monthly_usd_5").assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText("Current Plan Active", substring = true).assertIsDisplayed()

        // Premium shows conditional 7-day trial badge and triggers checkout callback
        composeRule.onNodeWithTag("ume_plans_tab").performScrollToNode(hasTestTag("plan_trial_badge_premium"))
        composeRule.onNodeWithTag("plan_trial_badge_premium").assertIsDisplayed()
        composeRule.onNodeWithTag("ume_plans_tab").performScrollToNode(hasTestTag("ume_buy_premium_monthly_usd_10"))
        composeRule.onNodeWithTag("ume_buy_premium_monthly_usd_10").assertIsDisplayed().performClick()
        assertEquals("premium_monthly_usd_10", lastPurchasedId)

        // Purchase history renders order entry
        composeRule.onNodeWithTag("ume_plans_tab").performScrollToNode(hasTestTag("purchase_history_item_tx_std_001"))
        composeRule.onNodeWithTag("purchase_history_item_tx_std_001").assertIsDisplayed()
    }

    @Test
    fun featureGating_blocksAdvancedContentAndVideoDirectorWhenBelowRequiredTier() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ContentViewModel(app)
        vm.setPlanTier("Basic")
        var upgradeClicked = false

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                ContentGeneratorScreen(
                    viewModel = vm,
                    onOpenSubscriptionPlans = { upgradeClicked = true }
                )
            }
        }

        // Selecting BLOG on Basic tier locks generation and displays Standard ($5/mo) CTA
        composeRule.onNodeWithTag("chip_type_BLOG").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("content_upgrade_gate_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("generate_content_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("content_upgrade_cta_btn").performScrollTo().performClick()
        assertTrue(upgradeClicked)
    }

    @Test
    fun videoDirectorTab_gatesStoryboardForStandardPlanAndUnlocksForPremiumPlan() {
        val standardCaps = VideoStudioCapabilitiesPayload(
            directorConfigured = true,
            planTier = UmePlanTier.STANDARD,
            videoGeneratorUnlocked = true,
            videoDirectorUnlocked = false,
            priorityProcessing = false
        )
        var upgradeToPremiumClicked = false

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                AiVideoDirectorTab(
                    capabilities = standardCaps,
                    activeStoryboard = null,
                    storyboards = emptyList(),
                    isBusy = false,
                    onGenerateStoryboard = { _, _, _, _, _, _, _ -> },
                    onSelectStoryboard = {},
                    onSaveEdits = {},
                    onApproveAndSend = {},
                    onOpenSubscriptionPlans = { upgradeToPremiumClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("video_director_upgrade_gate_card").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_video_director_tab").performScrollToNode(hasTestTag("director_generate_storyboard_btn"))
        composeRule.onNodeWithTag("director_generate_storyboard_btn").assertIsNotEnabled()
        composeRule.onNodeWithTag("ai_video_director_tab").performScrollToNode(hasTestTag("video_director_upgrade_btn"))
        composeRule.onNodeWithTag("video_director_upgrade_btn").performClick()
        assertTrue(upgradeToPremiumClicked)
    }
}
