package com.example

import com.example.monetization.UmePlanTier
import com.example.monetization.UmeVideoStudioCosts
import com.example.videostudio.EditorClip
import com.example.videostudio.EditorTimelineState
import com.example.videostudio.VideoProviderCapability
import com.example.videostudio.VideoStudioJsonParser
import com.example.videostudio.VideoStudioLogic
import com.example.videostudio.VideoTimelinePlanner
import com.example.videostudio.VideoWorkflow
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStudioUnitTest {

    @Test
    fun parseCapabilities_parsesConfiguredAndUnconfiguredProvidersAndWallet() {
        val payload = JSONObject().apply {
            put("providers", JSONArray().apply {
                put(JSONObject().apply {
                    put("providerId", "gemini_veo")
                    put("displayName", "Google Veo (Gemini API)")
                    put("modelId", "veo-2.0-generate-001")
                    put("enabled", true)
                    put("configured", false)
                    put("priority", 1)
                    put("missingRequirements", JSONArray(listOf("GEMINI_API_KEY secret missing on server.")))
                    put("supportedWorkflows", JSONArray(listOf("text_to_video", "image_to_video", "advertisement_to_video")))
                    put("supportedDurationsSeconds", JSONArray(listOf(5, 8)))
                    put("supportedAspectRatios", JSONArray(listOf("9:16", "16:9")))
                    put("supportedResolutions", JSONArray(listOf("hd")))
                    put("supportedCameraMotions", JSONArray(listOf("Static", "Slow Push In")))
                    put("supportedStyles", JSONArray(listOf("Cinematic", "Commercial Ad")))
                    put("durationConstraintNote", "Single Veo clip max 8s; combine clips in Video Editor.")
                })
                put(JSONObject().apply {
                    put("providerId", "runway_gen4")
                    put("displayName", "Runway Gen-4 Turbo")
                    put("modelId", "gen4_turbo")
                    put("enabled", true)
                    put("configured", true)
                    put("priority", 2)
                    put("missingRequirements", JSONArray())
                    put("supportedWorkflows", JSONArray(listOf("text_to_video", "image_to_video")))
                    put("supportedDurationsSeconds", JSONArray(listOf(5, 10)))
                    put("supportedAspectRatios", JSONArray(listOf("9:16", "16:9", "1:1")))
                    put("supportedResolutions", JSONArray(listOf("720p")))
                    put("supportedCameraMotions", JSONArray(listOf("Tracking Shot")))
                    put("supportedStyles", JSONArray(listOf("Product Studio")))
                    put("durationConstraintNote", "Runway supports 5s or 10s.")
                })
            })
            put("ttsProvider", JSONObject().apply {
                put("providerId", "google_cloud_tts")
                put("displayName", "Google Cloud Neural TTS")
                put("enabled", true)
                put("configured", true)
                put("missingRequirements", JSONArray())
                put("voices", JSONArray().apply {
                    put(JSONObject().apply {
                        put("voiceId", "en-NG-Standard-A")
                        put("displayName", "Nia (Nigerian English)")
                        put("languageCode", "en-NG")
                        put("regionLabel", "Nigeria (en-NG)")
                        put("gender", "FEMALE")
                    })
                })
                put("supportedControls", JSONObject().apply {
                    put("speed", true)
                    put("pitch", true)
                })
            })
            put("directorConfigured", true)
            put("directorMissingRequirements", JSONArray())
            put("costs", JSONObject().apply {
                put("textToVideoCredits", 10)
                put("imageToVideoCredits", 12)
                put("advertisementToVideoCredits", 15)
                put("storyboardDirectorCredits", 3)
                put("voiceoverSynthesisCredits", 2)
                put("freeDailyVideoLimit", 2)
                put("proDailyVideoLimit", 30)
                put("businessDailyVideoLimit", 200)
            })
            put("wallet", JSONObject().apply {
                put("userId", "user_123")
                put("availableCredits", 55)
                put("rewardCredits", 15)
                put("purchasedCredits", 40)
            })
            put("planTier", "PREMIUM")
            put("dailyVideosUsed", 3)
            put("dailyVideosLimit", 30)
            put("isAdmin", true)
            put("videoGeneratorUnlocked", true)
            put("videoDirectorUnlocked", true)
            put("priorityProcessing", true)
        }

        val parsed = VideoStudioJsonParser.parseCapabilities(payload)
        assertEquals(2, parsed.providers.size)
        assertFalse(parsed.providers[0].configured)
        assertEquals(listOf("GEMINI_API_KEY secret missing on server."), parsed.providers[0].missingRequirements)
        assertTrue(parsed.providers[1].configured)
        assertEquals(listOf(5, 10), parsed.providers[1].supportedDurationsSeconds)

        assertEquals("google_cloud_tts", parsed.ttsProvider?.providerId)
        assertEquals("en-NG", parsed.ttsProvider?.voices?.first()?.languageCode)
        assertEquals(55, parsed.wallet.availableCredits)
        assertEquals(UmePlanTier.PREMIUM, parsed.planTier)
        assertEquals(3, parsed.dailyVideosUsed)
        assertEquals(30, parsed.dailyVideosLimit)
        assertTrue(parsed.isAdmin)
        assertTrue(parsed.videoGeneratorUnlocked)
        assertTrue(parsed.videoDirectorUnlocked)
        assertTrue(parsed.priorityProcessing)
    }

    @Test
    fun parseStoryboardAndApprovalGate_blocksUnapprovedAndAllowsApproved() {
        val draftJson = JSONObject().apply {
            put("storyboardId", "sb_1")
            put("userId", "u_1")
            put("workflow", "advertisement_to_video")
            put("title", "Glow Serum Launch")
            put("sourcePrompt", "Skincare commercial")
            put("storyline", "Hero uses serum in morning light")
            put("screenplay", "Scene 1: Hook")
            put("characterBible", "Ada, glowing skin")
            put("visualConsistencyGuide", "Warm pastel tones")
            put("recommendedStyle", "Commercial Ad")
            put("recommendedTransitions", JSONArray(listOf("Hard Cut (Sequential)")))
            put("suggestedMusicAndSfx", "Upbeat lo-fi")
            put("status", "DRAFT")
            put("scenes", JSONArray().apply {
                put(JSONObject().apply {
                    put("sceneNumber", 1)
                    put("durationSeconds", 5)
                    put("cameraAngle", "Close-Up")
                    put("cameraMovement", "Slow Push In")
                    put("lighting", "Golden Hour")
                    put("environment", "Modern bathroom")
                    put("visualPrompt", "Model holding amber glass serum dropper")
                    put("narration", "Meet your morning glow.")
                    put("dialogue", "")
                    put("subtitles", "Meet your morning glow.")
                    put("sfxCue", "Soft glass chime")
                    put("musicCue", "Warm synth swell")
                    put("transition", "Hard Cut (Sequential)")
                })
            })
        }

        val draft = VideoStudioJsonParser.parseStoryboard(draftJson)
        assertFalse(draft.isApproved)
        assertEquals(VideoWorkflow.ADVERTISEMENT_TO_VIDEO, draft.workflow)
        assertEquals(1, draft.scenes.size)

        val configuredProvider = VideoProviderCapability(
            providerId = "gemini_veo",
            displayName = "Google Veo",
            modelId = "veo-2.0-generate-001",
            enabled = true,
            configured = true,
            priority = 1,
            missingRequirements = emptyList(),
            supportedWorkflows = VideoWorkflow.entries,
            supportedDurationsSeconds = listOf(5, 8),
            supportedAspectRatios = listOf("9:16"),
            supportedResolutions = listOf("hd"),
            supportedCameraMotions = listOf("Slow Push In"),
            supportedStyles = listOf("Commercial Ad"),
            durationConstraintNote = "Max 8s"
        )

        // Unapproved storyboard must block generation
        val (allowedDraft, draftReason) = VideoStudioLogic.canStartGeneration(
            capability = configuredProvider,
            workflow = VideoWorkflow.ADVERTISEMENT_TO_VIDEO,
            storyboard = draft,
            hasReferenceImage = false
        )
        assertFalse(allowedDraft)
        assertTrue(draftReason!!.contains("Approve", ignoreCase = true))

        // Image-to-video requires reference image
        val (allowedNoImg, imgReason) = VideoStudioLogic.canStartGeneration(
            capability = configuredProvider,
            workflow = VideoWorkflow.IMAGE_TO_VIDEO,
            storyboard = null,
            hasReferenceImage = false
        )
        assertFalse(allowedNoImg)
        assertTrue(imgReason!!.contains("reference image", ignoreCase = true))

        // Unconfigured provider blocks cleanly with exact reason
        val unconfiguredProvider = configuredProvider.copy(
            configured = false,
            missingRequirements = listOf("GEMINI_API_KEY not configured on server.")
        )
        val (allowedUnconf, unconfReason) = VideoStudioLogic.canStartGeneration(
            capability = unconfiguredProvider,
            workflow = VideoWorkflow.TEXT_TO_VIDEO,
            storyboard = null,
            hasReferenceImage = false
        )
        assertFalse(allowedUnconf)
        assertTrue(unconfReason!!.contains("GEMINI_API_KEY"))

        // Approved storyboard passes
        val approved = draft.copy(status = "APPROVED", approvedAtMs = 123456L)
        val (allowedApproved, approvedReason) = VideoStudioLogic.canStartGeneration(
            capability = configuredProvider,
            workflow = VideoWorkflow.ADVERTISEMENT_TO_VIDEO,
            storyboard = approved,
            hasReferenceImage = false
        )
        assertTrue(allowedApproved)
        assertNull(approvedReason)
    }

    @Test
    fun costForWorkflow_returnsConfiguredCreditCosts() {
        val costs = UmeVideoStudioCosts(
            textToVideoCredits = 11,
            imageToVideoCredits = 13,
            scriptToVideoCredits = 14,
            productToVideoCredits = 15,
            advertisementToVideoCredits = 18,
            storyToVideoCredits = 16
        )
        assertEquals(11, VideoStudioLogic.costForWorkflow(costs, VideoWorkflow.TEXT_TO_VIDEO))
        assertEquals(13, VideoStudioLogic.costForWorkflow(costs, VideoWorkflow.IMAGE_TO_VIDEO))
        assertEquals(14, VideoStudioLogic.costForWorkflow(costs, VideoWorkflow.SCRIPT_TO_VIDEO))
        assertEquals(15, VideoStudioLogic.costForWorkflow(costs, VideoWorkflow.PRODUCT_TO_VIDEO))
        assertEquals(18, VideoStudioLogic.costForWorkflow(costs, VideoWorkflow.ADVERTISEMENT_TO_VIDEO))
        assertEquals(16, VideoStudioLogic.costForWorkflow(costs, VideoWorkflow.STORY_TO_VIDEO))
    }

    @Test
    fun videoTimelinePlanner_reordersTrimsAndComputesDurationAccurately() {
        val c1 = EditorClip(clipId = "c1", uriString = "file:///1.mp4", title = "Clip 1", sourceDurationMs = 5_000L, trimEndMs = 5_000L)
        val c2 = EditorClip(clipId = "c2", uriString = "file:///2.mp4", title = "Clip 2", sourceDurationMs = 8_000L, trimEndMs = 8_000L)

        var state = EditorTimelineState()
        state = VideoTimelinePlanner.addClip(state, c1)
        state = VideoTimelinePlanner.addClip(state, c2)
        assertEquals(13_000L, state.totalDurationMs)

        // Move clip 2 before clip 1
        state = VideoTimelinePlanner.moveClip(state, 1, 0)
        assertEquals(listOf("c2", "c1"), state.clips.map { it.clipId })

        // Trim c2 to [1000..4500] and enforce min 500ms floor on inverted trim
        state = VideoTimelinePlanner.updateClipTrim(state, "c2", 1_000L, 4_500L)
        assertEquals(3_500L, state.clips.first().effectiveDurationMs)
        assertEquals(8_500L, state.totalDurationMs)

        state = VideoTimelinePlanner.updateClipTextAndVolume(state, "c1", "Buy Today", "Shop link below", 2.0f)
        val updatedC1 = state.clips.last()
        assertEquals("Buy Today", updatedC1.overlayText)
        assertEquals(1.5f, updatedC1.volume, 0.001f)

        state = VideoTimelinePlanner.removeClip(state, "c2")
        assertEquals(listOf("c1"), state.clips.map { it.clipId })
    }

    @Test
    fun parseJobProjectAndAdminDashboard_handlesFullPayloads() {
        val job = VideoStudioJsonParser.parseJob(JSONObject().apply {
            put("jobId", "job_99")
            put("userId", "u_1")
            put("workflow", "product_to_video")
            put("providerId", "gemini_veo")
            put("status", "COMPLETED")
            put("progressPercent", 100)
            put("creditCost", 12)
            put("creditStatus", "SETTLED")
            put("outputVideoUrl", "vsDownloadVideoAsset?jobId=job_99")
            put("projectId", "proj_99")
        })
        assertTrue(job.isCompleted)
        assertFalse(job.isActive)
        assertEquals("proj_99", job.projectId)

        val admin = VideoStudioJsonParser.parseAdminDashboard(JSONObject().apply {
            put("providerStatuses", JSONArray().apply {
                put(JSONObject().apply {
                    put("config", JSONObject().apply {
                        put("providerId", "gemini_veo")
                        put("type", "VIDEO")
                        put("displayName", "Google Veo")
                        put("enabled", true)
                        put("modelId", "veo-2.0-generate-001")
                    })
                    put("configured", true)
                    put("maskedKeyHint", "AIza...8899")
                })
            })
            put("costs", JSONObject().apply { put("textToVideoCredits", 9) })
            put("recentJobs", JSONArray().apply {
                put(JSONObject().apply {
                    put("jobId", "job_99")
                    put("status", "FAILED")
                    put("creditCost", 10)
                    put("creditStatus", "REFUNDED")
                })
            })
            put("usageStats", JSONArray().apply {
                put(JSONObject().apply {
                    put("statId", "gemini_veo_2026-12-02")
                    put("providerId", "gemini_veo")
                    put("dateKey", "2026-12-02")
                    put("jobsCreated", 4)
                    put("jobsSucceeded", 3)
                    put("jobsFailed", 1)
                    put("creditsSettled", 30)
                    put("creditsRefunded", 10)
                })
            })
            put("reports", JSONArray().apply {
                put(JSONObject().apply {
                    put("reportId", "rep_1")
                    put("jobId", "job_99")
                    put("reason", "Safety concern")
                    put("status", "OPEN")
                })
            })
        })
        assertEquals(1, admin.providerStatuses.size)
        assertEquals("AIza...8899", admin.providerStatuses.first().maskedKeyHint)
        assertEquals(9, admin.costs.textToVideoCredits)
        assertEquals(1, admin.usageStats.size)
        assertEquals(1, admin.reports.size)
        assertEquals("rep_1", admin.reports.first().reportId)
    }
}
