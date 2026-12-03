package com.example

import com.example.data.billing.PlayBillingManager
import com.example.data.local.BrandKitEntity
import com.example.data.remote.GeneratedContentPackage
import com.example.data.remote.GeminiRepository
import com.example.data.remote.SocialGenerationResult
import com.example.monetization.UmeBillingService
import com.example.ui.screens.formatContentPackageForShare
import com.example.ui.viewmodel.ContentViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialContentUnitTest {

    @Test
    fun inputValidation_rejectsMissingOrInvalidFields_andAcceptsHeadphonesWorkflow() {
        assertNotNull(ContentViewModel.validateSocialContentInput("", "CAPTION", "TikTok", "Professional"))
        assertNotNull(ContentViewModel.validateSocialContentInput("a", "CAPTION", "TikTok", "Professional"))
        assertNotNull(ContentViewModel.validateSocialContentInput("headphones", "INVALID_TYPE", "TikTok", "Professional"))
        assertNotNull(ContentViewModel.validateSocialContentInput("headphones", "CAPTION", "", "Professional"))
        assertNotNull(ContentViewModel.validateSocialContentInput("headphones", "CAPTION", "TikTok", ""))

        assertNull(ContentViewModel.validateSocialContentInput("headphones", "CAPTION", "TikTok", "Professional"))
        assertNull(ContentViewModel.validateSocialContentInput("headphones", "PRODUCT_DESC", "Instagram", "Professional"))
        assertNull(ContentViewModel.validateSocialContentInput("headphones", "BLOG", "LinkedIn", "Educational"))
    }

    @Test
    fun repositoryPayloadAndEnvelopeParsing_handlesBrandKitContentTypesAndErrors() {
        val brandKit = BrandKitEntity(
            brandName = "Infinity Audio",
            tagline = "Studio Sound Anywhere",
            primaryColorHex = "#7C3AED",
            secondaryColorHex = "#2563EB",
            accentColorHex = "#FBBF24",
            backgroundColorHex = "#F3F5FF",
            primaryFont = "Inter",
            secondaryFont = "JetBrains Mono",
            logoType = "MONOGRAM",
            logoPlaceholderText = "IA",
            logoIconName = "Bolt",
            voiceTone = "Professional",
            targetAudience = "Creators",
            defaultHashtags = "#InfinityAudio",
            brandKeywords = "anc, studio",
            ctaTemplate = "Shop now via link in bio"
        )

        val payload = GeminiRepository.buildSocialContentPayload(
            topicOrUrl = "headphones",
            platform = "TikTok",
            tone = "Professional",
            contentType = "CAPTION",
            brandKit = brandKit
        )
        assertEquals("headphones", payload.getString("topicOrUrl"))
        assertEquals("CAPTION", payload.getString("contentType"))
        assertEquals("TikTok", payload.getString("platform"))
        assertEquals("Professional", payload.getString("tone"))
        assertTrue(payload.getBoolean("useBrandKit"))
        assertEquals("Infinity Audio", payload.getJSONObject("brandKit").getString("brandName"))

        val blogJson = """
            {
              "ok": true,
              "data": {
                "package": {
                  "title": "How to Pick Studio Headphones",
                  "contentType": "BLOG",
                  "platform": "LinkedIn",
                  "introduction": "Great headphones help you lock in focus.",
                  "captionsAndBody": "Compare driver response, ANC isolation, and comfort.",
                  "conclusion": "Pick the pair tailored to your daily workflow.",
                  "hooks": ["Headphone buying guide"],
                  "cta": "Read our full comparison",
                  "hashtags": ["#headphones", "#AudioGuide"],
                  "seoKeywords": ["studio headphones", "anc buying guide"],
                  "viralScore": 90
                },
                "wallet": { "availableCredits": 8 },
                "dailyUsage": { "used": 2, "limit": 10 }
              }
            }
        """.trimIndent()

        val blogResult = GeminiRepository.parseSocialContentEnvelope(
            statusCode = 200,
            contentTypeHeader = "application/json",
            rawBody = blogJson,
            fallbackContentType = "BLOG",
            fallbackPlatform = "LinkedIn"
        )
        assertTrue(blogResult is SocialGenerationResult.Success)
        val success = blogResult as SocialGenerationResult.Success
        assertEquals(8, success.remainingCredits)
        assertEquals("Great headphones help you lock in focus.", success.pkg.introduction)
        assertEquals("Pick the pair tailored to your daily workflow.", success.pkg.conclusion)
        assertEquals(listOf("studio headphones", "anc buying guide"), success.pkg.seoKeywords)

        val html404 = GeminiRepository.parseSocialContentEnvelope(
            statusCode = 404,
            contentTypeHeader = "text/html",
            rawBody = "<html><body>404 Not Found</body></html>",
            fallbackContentType = "CAPTION",
            fallbackPlatform = "TikTok"
        )
        assertTrue(html404 is SocialGenerationResult.Error)
        assertFalse((html404 as SocialGenerationResult.Error).retryable)
    }

    @Test
    fun formatContentPackageForShare_includesAllRequiredFieldsPerContentType() {
        val productPkg = GeneratedContentPackage(
            title = "Aero ANC Headphones",
            contentType = "PRODUCT_DESC",
            platform = "Instagram",
            hooks = emptyList(),
            captionsAndBody = "Engineered for crystal clear audio.",
            cta = "Buy today with 20% launch offer",
            hashtags = listOf("#headphones", "#ANC"),
            benefits = listOf("45dB noise cancellation", "40-hour battery")
        )
        val formattedProduct = formatContentPackageForShare(productPkg)
        assertTrue(formattedProduct.contains("Aero ANC Headphones"))
        assertTrue(formattedProduct.contains("45dB noise cancellation"))
        assertTrue(formattedProduct.contains("Buy today with 20% launch offer"))
    }

    @Test
    fun billingCycleInference_recognizesMonthlyAnnualAndLifetimeSkus() {
        assertEquals("MONTHLY", PlayBillingManager.inferBillingCycle("creator_monthly_15000", "subs"))
        assertEquals("ANNUAL", PlayBillingManager.inferBillingCycle("pro_annual_sub", "subs"))
        assertEquals("LIFETIME", PlayBillingManager.inferBillingCycle("pro_lifetime_access", "inapp"))
        assertEquals(com.example.monetization.UmeBillingCycle.MONTHLY, UmeBillingService.inferBillingCycle("ngn_15000_sub", "subs"))
        assertEquals(com.example.monetization.UmeBillingCycle.ANNUAL, UmeBillingService.inferBillingCycle("business_yearly_sub", "subs"))
    }

    @Test
    fun serverAiEnvelopes_parseScriptPromptPlanAndChatResponses_andRejectHtml404() {
        val scriptJson = """
            {
              "ok": true,
              "data": {
                "package": {
                  "title": "Wireless ANC Unboxing",
                  "contentType": "VIDEO_SCRIPT",
                  "platform": "TikTok",
                  "hooks": ["Zero subway noise"],
                  "captionsAndBody": "Unboxing the latest wireless ANC headphones.",
                  "cta": "Shop via link in bio",
                  "hashtags": ["#headphones"],
                  "viralScore": 91,
                  "videoScenes": [
                    {
                      "sceneNumber": 1,
                      "durationSeconds": 5,
                      "visualCue": "Macro unboxing shot",
                      "voiceover": "Open the box",
                      "onScreenText": "ZERO NOISE"
                    }
                  ]
                },
                "wallet": { "availableCredits": 9 }
              }
            }
        """.trimIndent()
        val scriptRes = GeminiRepository.parseVideoScriptEnvelope(200, "application/json", scriptJson, "TikTok")
        assertEquals("Wireless ANC Unboxing", scriptRes.title)
        assertEquals(1, scriptRes.videoScenes.size)

        val planJson = """
            {
              "ok": true,
              "data": {
                "video": {
                  "title": "Neon Audio Drop",
                  "durationSeconds": 30,
                  "aspectRatio": "9:16",
                  "resolution": "1080p",
                  "engine": "Veo 2",
                  "style": "Cinematic 4K",
                  "cameraMotion": "35mm dolly push",
                  "musicTrack": "Deep house pulse",
                  "voiceoverVoice": "Kore",
                  "viralScore": 92,
                  "scenes": [
                    {
                      "sceneNumber": 1,
                      "startSec": 0,
                      "endSec": 5,
                      "visualDescription": "Wide tracking shot through studio mist",
                      "captionOverlay": "TURN OFF THE WORLD",
                      "cameraMove": "35mm dolly push"
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val planRes = GeminiRepository.parseVideoPromptPlanEnvelope(
            statusCode = 200,
            contentTypeHeader = "application/json",
            rawBody = planJson,
            userPrompt = "headphones in neon studio",
            targetDurationSeconds = 30,
            aspectRatio = "9:16",
            style = "Cinematic 4K",
            cameraMotion = "35mm dolly push",
            engine = "Veo 2",
            musicTrack = "Deep house pulse",
            voiceoverVoice = "Kore",
            brandKit = null
        )
        assertEquals("Neon Audio Drop", planRes.title)
        assertEquals(1, planRes.scenes.size)
        assertEquals("35mm dolly push", planRes.cameraMotion)

        val chatJson = """{"ok": true, "data": { "reply": "Start with a visual contrast hook." }}"""
        val chatReply = GeminiRepository.parseAssistantChatEnvelope(200, "application/json", chatJson)
        assertEquals("Start with a visual contrast hook.", chatReply)

        var threwOn404 = false
        try {
            GeminiRepository.parseVideoScriptEnvelope(404, "text/html", "<html>404 Not Found</html>", "TikTok")
        } catch (e: IllegalStateException) {
            threwOn404 = e.message?.contains("not deployed", ignoreCase = true) == true
        }
        assertTrue(threwOn404)
    }
}
