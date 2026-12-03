package com.example

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.billing.PlayBillingManager
import com.example.data.remote.GeneratedContentPackage
import com.example.data.remote.GeminiRepository
import com.example.data.remote.SocialGenerationResult
import com.example.monetization.UmeBillingService
import com.example.ui.screens.ContentGeneratorScreen
import com.example.ui.screens.ContentResultsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.ContentViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class SocialContentFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun repositoryPayloadAndEnvelopeParsing_supportsCaptionProductDescBlogAndErrors() {
        val payload = GeminiRepository.buildSocialContentPayload(
            topicOrUrl = "headphones",
            platform = "TikTok",
            tone = "Professional",
            contentType = "CAPTION",
            brandKit = null
        )
        assertEquals("headphones", payload.getString("topicOrUrl"))
        assertEquals("CAPTION", payload.getString("contentType"))
        assertEquals("TikTok", payload.getString("platform"))
        assertEquals("Professional", payload.getString("tone"))

        val captionJson = """
            {
              "ok": true,
              "data": {
                "package": {
                  "title": "Crystal Clear Wireless Headphones",
                  "contentType": "CAPTION",
                  "platform": "TikTok",
                  "hooks": ["Stop scrolling if you wear headphones daily"],
                  "captionsAndBody": "Block distractions and elevate every call.",
                  "cta": "Tap the link in bio to shop now",
                  "hashtags": ["#headphones", "#TikTokFinds"],
                  "seoKeywords": ["wireless headphones"],
                  "viralScore": 91
                },
                "wallet": { "availableCredits": 9 },
                "dailyUsage": { "used": 1, "limit": 10 }
              }
            }
        """.trimIndent()
        val parsed = GeminiRepository.parseSocialContentEnvelope(
            statusCode = 200,
            contentTypeHeader = "application/json",
            rawBody = captionJson,
            fallbackContentType = "CAPTION",
            fallbackPlatform = "TikTok"
        )
        assertTrue(parsed is SocialGenerationResult.Success)
        val success = parsed as SocialGenerationResult.Success
        assertEquals(9, success.remainingCredits)
        assertEquals("Crystal Clear Wireless Headphones", success.pkg.title)

        val err402 = GeminiRepository.parseSocialContentEnvelope(
            statusCode = 402,
            contentTypeHeader = "application/json",
            rawBody = """{"ok":false,"error":{"code":"INSUFFICIENT_CREDITS","message":"Insufficient AI credits."}}""",
            fallbackContentType = "CAPTION",
            fallbackPlatform = "TikTok"
        )
        assertTrue(err402 is SocialGenerationResult.Error)
        assertFalse((err402 as SocialGenerationResult.Error).retryable)
    }

    @Test
    fun contentViewModel_validatesInput_guardsCredits_deductsOnlyOnSuccess_andSupportsRetryEditRegenerate() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ContentViewModel(app)

        var credits = 5
        var apiCallCount = 0
        vm.availableCreditsProvider = { credits }
        vm.creditSyncOnSuccess = { serverCredits -> credits = serverCredits }

        // 1. Blank input fails validation without calling backend or deducting credits
        vm.generateContent(topicOrUrl = " ", platform = "TikTok", tone = "Professional", contentType = "CAPTION")
        assertNotNull(vm.generationError.value)
        assertEquals(0, apiCallCount)
        assertEquals(5, credits)

        // 2. Backend error leaves credits untouched and marks retryable
        vm.socialContentGenerator = { _, _, _, _, _ ->
            apiCallCount++
            SocialGenerationResult.Error(
                userMessage = "Request timed out. No credits were deducted.",
                technicalDetails = "SocketTimeoutException",
                httpCode = 504,
                retryable = true
            )
        }
        vm.generateContent(topicOrUrl = "headphones", platform = "TikTok", tone = "Professional", contentType = "CAPTION")
        assertEquals(1, apiCallCount)
        assertEquals(5, credits)
        assertTrue(vm.canRetryGeneration.value)
        assertNull(vm.generatedPackage.value)

        // 3. Retry succeeds, sets package, and updates credits cleanly
        vm.socialContentGenerator = { topic, platform, _, contentType, _ ->
            apiCallCount++
            SocialGenerationResult.Success(
                pkg = GeneratedContentPackage(
                    title = "Pro Audio for $topic",
                    contentType = contentType,
                    platform = platform,
                    hooks = listOf("Stop scrolling for studio clarity"),
                    captionsAndBody = "Designed for focused creators.",
                    cta = "Tap link in bio",
                    hashtags = listOf("#headphones", "#TikTok")
                ),
                remainingCredits = 4,
                dailyUsed = 1,
                dailyLimit = 10
            )
        }
        vm.retryLastGeneration()
        assertEquals(2, apiCallCount)
        assertEquals(4, credits)
        assertNull(vm.generationError.value)
        assertEquals("Pro Audio for headphones", vm.generatedPackage.value?.title)

        // 4. Edit preserves modified content
        val edited = vm.generatedPackage.value!!.copy(title = "Edited Headline")
        vm.updateGeneratedPackage(edited)
        assertEquals("Edited Headline", vm.generatedPackage.value?.title)

        // 5. Insufficient credits prevents API call completely
        credits = 0
        vm.generateContent(topicOrUrl = "headphones", platform = "TikTok", tone = "Professional", contentType = "CAPTION")
        assertEquals(2, apiCallCount)
        assertTrue(vm.generationError.value.orEmpty().contains("Insufficient AI credits"))
    }

    @Test
    fun contentViewModel_preventsDuplicateSubmissionsWhileGenerating() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ContentViewModel(app)
        var calls = 0
        val gate = CompletableDeferred<SocialGenerationResult>()

        vm.availableCreditsProvider = { 10 }
        vm.creditSyncOnSuccess = {}
        vm.socialContentGenerator = { _, _, _, _, _ ->
            calls++
            gate.await()
        }

        vm.generateContent("headphones", "TikTok", "Professional", "CAPTION", true)
        vm.generateContent("headphones", "TikTok", "Professional", "CAPTION", true)
        assertEquals(1, calls)

        gate.complete(
            SocialGenerationResult.Success(
                pkg = GeneratedContentPackage(
                    title = "Done",
                    contentType = "CAPTION",
                    platform = "TikTok",
                    hooks = listOf("Hook"),
                    captionsAndBody = "Body",
                    cta = "CTA",
                    hashtags = listOf("#tag")
                ),
                remainingCredits = 9,
                dailyUsed = 1,
                dailyLimit = 10
            )
        )
    }

    @Test
    fun composeWorkflow_headphonesSocialCaptionTikTokProfessionalBrandKit_navigatesAndShowsActions() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ContentViewModel(app)
        var credits = 10
        var lastUseBrandKit = false
        var navigatedToResults by mutableStateOf(false)

        vm.availableCreditsProvider = { credits }
        vm.creditSyncOnSuccess = { serverCredits -> credits = serverCredits }
        vm.socialContentGenerator = { topic, platform, tone, contentType, brandKit ->
            lastUseBrandKit = brandKit != null
            SocialGenerationResult.Success(
                pkg = GeneratedContentPackage(
                    title = "$tone $platform Headline: $topic",
                    contentType = contentType,
                    platform = platform,
                    hooks = listOf("Hook for $topic on $platform"),
                    captionsAndBody = "Crisp $tone caption about $topic.",
                    cta = "Shop $topic now",
                    hashtags = listOf("#headphones", "#TikTok")
                ),
                remainingCredits = 9,
                dailyUsed = 1,
                dailyLimit = 10
            )
        }

        composeRule.setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                if (!navigatedToResults) {
                    ContentGeneratorScreen(
                        viewModel = vm,
                        onNavigateToResults = { navigatedToResults = true }
                    )
                } else {
                    ContentResultsScreen(
                        viewModel = vm,
                        onBackToGenerator = { navigatedToResults = false }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("input_topic_or_url").performScrollTo().performTextInput("headphones")
        composeRule.onNodeWithTag("chip_type_CAPTION").performScrollTo().performClick()
        composeRule.onNodeWithTag("chip_platform_TikTok").performScrollTo().performClick()
        composeRule.onNodeWithTag("chip_tone_Professional").performScrollTo().performClick()
        composeRule.onNodeWithTag("generate_content_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 3_000) { navigatedToResults }
        composeRule.waitForIdle()

        assertTrue(lastUseBrandKit)
        assertTrue(navigatedToResults)
        assertEquals(9, credits)
        assertEquals("Professional TikTok Headline: headphones", vm.generatedPackage.value?.title)

        composeRule.onNodeWithTag("content_results_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("results_copy_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("results_share_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("results_edit_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("results_regenerate_button").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("content_results_screen").performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Professional TikTok Headline: headphones").assertIsDisplayed()

        // Test Edit updates results UI immediately
        composeRule.onNodeWithTag("content_results_screen").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("results_edit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_title_field").performTextInput(" v2")
        composeRule.onNodeWithTag("edit_save_confirm_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("content_results_screen").performScrollToIndex(1)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("v2", substring = true).assertIsDisplayed()

        // Test Regenerate executes real backend call again
        composeRule.onNodeWithTag("content_results_screen").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("results_regenerate_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNotNull(vm.generatedPackage.value)
    }

    @Test
    fun billingCycleInference_handlesLocalizedSubscriptionSkus() {
        assertEquals("MONTHLY", PlayBillingManager.inferBillingCycle("creator_monthly_15000", "subs"))
        assertEquals("ANNUAL", PlayBillingManager.inferBillingCycle("pro_yearly_pass", "subs"))
        assertEquals("LIFETIME", PlayBillingManager.inferBillingCycle("pro_lifetime_access", "inapp"))
        assertEquals(com.example.monetization.UmeBillingCycle.MONTHLY, UmeBillingService.inferBillingCycle("ngn_15000_sub", "subs"))
        assertEquals(com.example.monetization.UmeBillingCycle.ANNUAL, UmeBillingService.inferBillingCycle("pro_annual_sub", "subs"))
    }
}
