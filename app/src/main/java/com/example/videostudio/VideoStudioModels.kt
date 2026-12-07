package com.example.videostudio

import com.example.monetization.UmePlanTier
import com.example.monetization.UmeVideoStudioCosts
import com.example.monetization.UmeWallet
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

enum class VideoWorkflow(
    val apiKey: String,
    val displayName: String,
    val description: String,
    val requiresReferenceImage: Boolean = false
) {
    TEXT_TO_VIDEO("text_to_video", "Text-to-Video", "Direct scene clip from prompt"),
    IMAGE_TO_VIDEO("image_to_video", "Image-to-Video", "Animate product or portrait photo", true),
    SCRIPT_TO_VIDEO("script_to_video", "Script-to-Video", "Shoot visuals from spoken script"),
    PRODUCT_TO_VIDEO("product_to_video", "Product-to-Video", "Product showcase promo clip"),
    ADVERTISEMENT_TO_VIDEO("advertisement_to_video", "Ad-to-Video", "High-converting social ad creative"),
    STORY_TO_VIDEO("story_to_video", "Story-to-Video", "Narrative short-film scene");

    companion object {
        fun fromApiKey(raw: String?): VideoWorkflow {
            return entries.firstOrNull { it.apiKey.equals(raw?.trim(), ignoreCase = true) } ?: TEXT_TO_VIDEO
        }
    }
}

data class VideoProviderCapability(
    val providerId: String,
    val displayName: String,
    val modelId: String,
    val enabled: Boolean,
    val configured: Boolean,
    val priority: Int,
    val missingRequirements: List<String>,
    val supportedWorkflows: List<VideoWorkflow>,
    val supportedDurationsSeconds: List<Int>,
    val supportedAspectRatios: List<String>,
    val supportedResolutions: List<String>,
    val supportedCameraMotions: List<String>,
    val supportedStyles: List<String>,
    val durationConstraintNote: String
)

data class VoicePresetInfo(
    val voiceId: String,
    val displayName: String,
    val languageCode: String,
    val regionLabel: String,
    val gender: String
)

data class TtsProviderCapability(
    val providerId: String,
    val displayName: String,
    val enabled: Boolean,
    val configured: Boolean,
    val missingRequirements: List<String>,
    val voices: List<VoicePresetInfo>,
    val supportsSpeed: Boolean = true,
    val supportsPitch: Boolean = true
)

data class VideoStudioCapabilitiesPayload(
    val providers: List<VideoProviderCapability> = emptyList(),
    val ttsProvider: TtsProviderCapability? = null,
    val directorConfigured: Boolean = false,
    val directorMissingRequirements: List<String> = emptyList(),
    val costs: UmeVideoStudioCosts = UmeVideoStudioCosts(),
    val wallet: UmeWallet = UmeWallet(),
    val planTier: UmePlanTier = UmePlanTier.FREE,
    val dailyVideosUsed: Int = 0,
    val dailyVideosLimit: Int = 2,
    val isAdmin: Boolean = false,
    val videoGeneratorUnlocked: Boolean = false,
    val videoDirectorUnlocked: Boolean = false,
    val priorityProcessing: Boolean = false
)

data class StoryboardScene(
    val sceneNumber: Int,
    val durationSeconds: Int,
    val cameraAngle: String,
    val cameraMovement: String,
    val lighting: String,
    val environment: String,
    val visualPrompt: String,
    val narration: String,
    val dialogue: String,
    val subtitles: String,
    val sfxCue: String,
    val musicCue: String,
    val transition: String
)

data class VideoStoryboard(
    val storyboardId: String,
    val userId: String,
    val workflow: VideoWorkflow,
    val title: String,
    val sourcePrompt: String,
    val storyline: String,
    val screenplay: String,
    val characterBible: String,
    val visualConsistencyGuide: String,
    val recommendedStyle: String,
    val recommendedTransitions: List<String>,
    val suggestedMusicAndSfx: String,
    val scenes: List<StoryboardScene>,
    val status: String, // DRAFT or APPROVED
    val approvedAtMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    val isApproved: Boolean get() = status == "APPROVED"
}

data class VideoJob(
    val jobId: String,
    val userId: String,
    val idempotencyKey: String,
    val workflow: VideoWorkflow,
    val providerId: String,
    val providerModel: String,
    val approvedStoryboardId: String,
    val prompt: String,
    val style: String,
    val cameraMotion: String,
    val aspectRatio: String,
    val resolution: String,
    val durationSeconds: Int,
    val status: String, // QUEUED, PROCESSING, COMPLETED, FAILED, CANCELLED, MODERATION_BLOCKED
    val progressPercent: Int,
    val retryCount: Int,
    val maxRetries: Int,
    val creditCost: Int,
    val creditStatus: String,
    val outputVideoUrl: String,
    val projectId: String,
    val errorCode: String,
    val errorMessage: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long,
    val priorityProcessing: Boolean = false
) {
    val isActive: Boolean get() = status == "QUEUED" || status == "PROCESSING"
    val isCompleted: Boolean get() = status == "COMPLETED"
}

data class VideoProject(
    val projectId: String,
    val userId: String,
    val folderId: String,
    val title: String,
    val workflow: VideoWorkflow,
    val providerId: String,
    val jobId: String,
    val storyboardId: String,
    val videoUrl: String,
    val voiceoverUrl: String,
    val thumbnailUrl: String,
    val aspectRatio: String,
    val durationSeconds: Int,
    val clipCount: Int,
    val exportedCount: Int,
    val status: String, // GENERATED, EDITED, EXPORTED
    val tags: List<String>,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

data class VideoFolder(
    val folderId: String,
    val userId: String,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long
)

data class EditorClip(
    val clipId: String,
    val uriString: String,
    val title: String,
    val sourceJobId: String = "",
    val sourceDurationMs: Long = 8_000L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 8_000L,
    val overlayText: String = "",
    val subtitleText: String = "",
    val volume: Float = 1.0f
) {
    val effectiveDurationMs: Long
        get() = max(500L, min(sourceDurationMs, trimEndMs) - max(0L, trimStartMs))
}

data class EditorTimelineState(
    val projectId: String = "",
    val title: String = "Untitled Video Edit",
    val aspectRatio: String = "9:16",
    val clips: List<EditorClip> = emptyList(),
    val voiceoverUri: String? = null,
    val voiceoverLabel: String = "",
    val voiceoverVolume: Float = 1.0f,
    val backgroundAudioUri: String? = null,
    val backgroundAudioLabel: String = "",
    val backgroundAudioVolume: Float = 0.35f,
    val globalTextOverlay: String = "",
    val showSubtitles: Boolean = true
) {
    val totalDurationMs: Long get() = clips.sumOf { it.effectiveDurationMs }
}

data class DeviceVoiceOption(
    val voiceName: String,
    val localeTag: String,
    val accentLabel: String,
    val displayLabel: String
)

data class VideoProviderAdminStatus(
    val providerId: String,
    val type: String,
    val displayName: String,
    val enabled: Boolean,
    val modelId: String,
    val endpointOverride: String,
    val priority: Int,
    val configured: Boolean,
    val maskedKeyHint: String
)

data class ProviderUsageStatItem(
    val statId: String,
    val providerId: String,
    val dateKey: String,
    val jobsCreated: Int,
    val jobsSucceeded: Int,
    val jobsFailed: Int,
    val creditsSettled: Int,
    val creditsRefunded: Int
)

data class ReportedContentItem(
    val reportId: String,
    val userId: String,
    val jobId: String,
    val projectId: String,
    val reason: String,
    val details: String,
    val status: String,
    val reviewNotes: String,
    val createdAtMs: Long
)

data class VideoAdminDashboardData(
    val providerStatuses: List<VideoProviderAdminStatus> = emptyList(),
    val costs: UmeVideoStudioCosts = UmeVideoStudioCosts(),
    val recentJobs: List<VideoJob> = emptyList(),
    val usageStats: List<ProviderUsageStatItem> = emptyList(),
    val reports: List<ReportedContentItem> = emptyList()
)

object VideoStudioLogic {
    fun costForWorkflow(costs: UmeVideoStudioCosts, workflow: VideoWorkflow): Int {
        return when (workflow) {
            VideoWorkflow.TEXT_TO_VIDEO -> costs.textToVideoCredits
            VideoWorkflow.IMAGE_TO_VIDEO -> costs.imageToVideoCredits
            VideoWorkflow.SCRIPT_TO_VIDEO -> costs.scriptToVideoCredits
            VideoWorkflow.PRODUCT_TO_VIDEO -> costs.productToVideoCredits
            VideoWorkflow.ADVERTISEMENT_TO_VIDEO -> costs.advertisementToVideoCredits
            VideoWorkflow.STORY_TO_VIDEO -> costs.storyToVideoCredits
        }
    }

    fun canStartGeneration(
        capability: VideoProviderCapability?,
        workflow: VideoWorkflow,
        storyboard: VideoStoryboard?,
        hasReferenceImage: Boolean
    ): Pair<Boolean, String?> {
        if (capability == null) return false to "No video provider selected."
        if (!capability.enabled) return false to "${capability.displayName} is disabled by administrator."
        if (!capability.configured) {
            val reqs = capability.missingRequirements.joinToString(" ").ifBlank {
                "Server credentials are not configured yet."
            }
            return false to "${capability.displayName} is not configured: $reqs"
        }
        if (workflow !in capability.supportedWorkflows) {
            return false to "${capability.displayName} does not support ${workflow.displayName}."
        }
        if (workflow.requiresReferenceImage && !hasReferenceImage) {
            return false to "Select a JPEG, PNG, or WebP reference image first."
        }
        if (storyboard != null && !storyboard.isApproved) {
            return false to "Approve the AI Director storyboard before sending scenes to generator."
        }
        return true to null
    }
}

object VideoTimelinePlanner {
    fun addClip(state: EditorTimelineState, clip: EditorClip): EditorTimelineState {
        return state.copy(clips = state.clips + clip)
    }

    fun removeClip(state: EditorTimelineState, clipId: String): EditorTimelineState {
        return state.copy(clips = state.clips.filterNot { it.clipId == clipId })
    }

    fun moveClip(state: EditorTimelineState, fromIndex: Int, toIndex: Int): EditorTimelineState {
        if (fromIndex !in state.clips.indices || toIndex !in state.clips.indices || fromIndex == toIndex) {
            return state
        }
        val mutable = state.clips.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return state.copy(clips = mutable)
    }

    fun updateClipTrim(
        state: EditorTimelineState,
        clipId: String,
        trimStartMs: Long,
        trimEndMs: Long
    ): EditorTimelineState {
        return state.copy(
            clips = state.clips.map { clip ->
                if (clip.clipId != clipId) clip
                else {
                    val safeStart = trimStartMs.coerceIn(0L, max(0L, clip.sourceDurationMs - 500L))
                    val safeEnd = trimEndMs.coerceIn(safeStart + 500L, max(500L, clip.sourceDurationMs))
                    clip.copy(trimStartMs = safeStart, trimEndMs = safeEnd)
                }
            }
        )
    }

    fun updateClipTextAndVolume(
        state: EditorTimelineState,
        clipId: String,
        overlayText: String,
        subtitleText: String,
        volume: Float
    ): EditorTimelineState {
        return state.copy(
            clips = state.clips.map { clip ->
                if (clip.clipId != clipId) clip
                else clip.copy(
                    overlayText = overlayText.take(80),
                    subtitleText = subtitleText.take(160),
                    volume = volume.coerceIn(0f, 1.5f)
                )
            }
        )
    }
}

object VideoStudioJsonParser {
    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }

    private fun JSONArray?.toIntList(): List<Int> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val n = optInt(i, -1)
                if (n > 0) add(n)
            }
        }
    }

    fun parseCosts(o: JSONObject?): UmeVideoStudioCosts {
        if (o == null) return UmeVideoStudioCosts()
        return UmeVideoStudioCosts(
            textToVideoCredits = o.optInt("textToVideoCredits", 10),
            imageToVideoCredits = o.optInt("imageToVideoCredits", 12),
            scriptToVideoCredits = o.optInt("scriptToVideoCredits", 12),
            productToVideoCredits = o.optInt("productToVideoCredits", 12),
            advertisementToVideoCredits = o.optInt("advertisementToVideoCredits", 15),
            storyToVideoCredits = o.optInt("storyToVideoCredits", 12),
            storyboardDirectorCredits = o.optInt("storyboardDirectorCredits", 3),
            voiceoverSynthesisCredits = o.optInt("voiceoverSynthesisCredits", 2),
            projectExportCredits = o.optInt("projectExportCredits", 0),
            freeDailyVideoLimit = o.optInt("freeDailyVideoLimit", 2),
            proDailyVideoLimit = o.optInt("proDailyVideoLimit", 30),
            businessDailyVideoLimit = o.optInt("businessDailyVideoLimit", 200)
        )
    }

    fun parseWallet(o: JSONObject?): UmeWallet {
        if (o == null) return UmeWallet()
        return UmeWallet(
            userId = o.optString("userId"),
            availableCredits = o.optInt("availableCredits", 0),
            rewardCredits = o.optInt("rewardCredits", 0),
            purchasedCredits = o.optInt("purchasedCredits", 0),
            lifetimeEarnedCredits = o.optInt("lifetimeEarnedCredits", 0),
            lifetimeSpentCredits = o.optInt("lifetimeSpentCredits", 0),
            updatedAtMs = o.optLong("updatedAtMs", 0L)
        )
    }

    fun parseCapabilities(d: JSONObject): VideoStudioCapabilitiesPayload {
        val providersArr = d.optJSONArray("providers") ?: JSONArray()
        val providers = buildList {
            for (i in 0 until providersArr.length()) {
                providersArr.optJSONObject(i)?.let { p ->
                    add(
                        VideoProviderCapability(
                            providerId = p.optString("providerId"),
                            displayName = p.optString("displayName"),
                            modelId = p.optString("modelId"),
                            enabled = p.optBoolean("enabled", false),
                            configured = p.optBoolean("configured", false),
                            priority = p.optInt("priority", 1),
                            missingRequirements = p.optJSONArray("missingRequirements").toStringList(),
                            supportedWorkflows = p.optJSONArray("supportedWorkflows").toStringList()
                                .map { VideoWorkflow.fromApiKey(it) }.distinct(),
                            supportedDurationsSeconds = p.optJSONArray("supportedDurationsSeconds").toIntList(),
                            supportedAspectRatios = p.optJSONArray("supportedAspectRatios").toStringList(),
                            supportedResolutions = p.optJSONArray("supportedResolutions").toStringList(),
                            supportedCameraMotions = p.optJSONArray("supportedCameraMotions").toStringList(),
                            supportedStyles = p.optJSONArray("supportedStyles").toStringList(),
                            durationConstraintNote = p.optString("durationConstraintNote")
                        )
                    )
                }
            }
        }
        val ttsObj = d.optJSONObject("ttsProvider")
        val tts = ttsObj?.let { t ->
            val voicesArr = t.optJSONArray("voices") ?: JSONArray()
            val voices = buildList {
                for (i in 0 until voicesArr.length()) {
                    voicesArr.optJSONObject(i)?.let { v ->
                        add(
                            VoicePresetInfo(
                                voiceId = v.optString("voiceId"),
                                displayName = v.optString("displayName"),
                                languageCode = v.optString("languageCode"),
                                regionLabel = v.optString("regionLabel"),
                                gender = v.optString("gender", "NEUTRAL")
                            )
                        )
                    }
                }
            }
            val ctrls = t.optJSONObject("supportedControls")
            TtsProviderCapability(
                providerId = t.optString("providerId", "google_cloud_tts"),
                displayName = t.optString("displayName", "Google Cloud Text-to-Speech"),
                enabled = t.optBoolean("enabled", false),
                configured = t.optBoolean("configured", false),
                missingRequirements = t.optJSONArray("missingRequirements").toStringList(),
                voices = voices,
                supportsSpeed = ctrls?.optBoolean("speed", true) ?: true,
                supportsPitch = ctrls?.optBoolean("pitch", true) ?: true
            )
        }
        return VideoStudioCapabilitiesPayload(
            providers = providers,
            ttsProvider = tts,
            directorConfigured = d.optBoolean("directorConfigured", false),
            directorMissingRequirements = d.optJSONArray("directorMissingRequirements").toStringList(),
            costs = parseCosts(d.optJSONObject("costs")),
            wallet = parseWallet(d.optJSONObject("wallet")),
            planTier = UmePlanTier.fromString(d.optString("planTier")),
            dailyVideosUsed = d.optInt("dailyVideosUsed", 0),
            dailyVideosLimit = d.optInt("dailyVideosLimit", 2),
            isAdmin = d.optBoolean("isAdmin", false),
            videoGeneratorUnlocked = d.optBoolean("videoGeneratorUnlocked", false),
            videoDirectorUnlocked = d.optBoolean("videoDirectorUnlocked", false),
            priorityProcessing = d.optBoolean("priorityProcessing", false)
        )
    }

    fun parseStoryboard(o: JSONObject): VideoStoryboard {
        val scenesArr = o.optJSONArray("scenes") ?: JSONArray()
        val scenes = buildList {
            for (i in 0 until scenesArr.length()) {
                scenesArr.optJSONObject(i)?.let { s ->
                    add(
                        StoryboardScene(
                            sceneNumber = s.optInt("sceneNumber", i + 1),
                            durationSeconds = s.optInt("durationSeconds", 5),
                            cameraAngle = s.optString("cameraAngle"),
                            cameraMovement = s.optString("cameraMovement"),
                            lighting = s.optString("lighting"),
                            environment = s.optString("environment"),
                            visualPrompt = s.optString("visualPrompt"),
                            narration = s.optString("narration"),
                            dialogue = s.optString("dialogue"),
                            subtitles = s.optString("subtitles"),
                            sfxCue = s.optString("sfxCue"),
                            musicCue = s.optString("musicCue"),
                            transition = s.optString("transition")
                        )
                    )
                }
            }
        }
        return VideoStoryboard(
            storyboardId = o.optString("storyboardId"),
            userId = o.optString("userId"),
            workflow = VideoWorkflow.fromApiKey(o.optString("workflow")),
            title = o.optString("title"),
            sourcePrompt = o.optString("sourcePrompt"),
            storyline = o.optString("storyline"),
            screenplay = o.optString("screenplay"),
            characterBible = o.optString("characterBible"),
            visualConsistencyGuide = o.optString("visualConsistencyGuide"),
            recommendedStyle = o.optString("recommendedStyle"),
            recommendedTransitions = o.optJSONArray("recommendedTransitions").toStringList(),
            suggestedMusicAndSfx = o.optString("suggestedMusicAndSfx"),
            scenes = scenes,
            status = o.optString("status", "DRAFT"),
            approvedAtMs = o.optLong("approvedAtMs", 0L),
            createdAtMs = o.optLong("createdAtMs", 0L),
            updatedAtMs = o.optLong("updatedAtMs", 0L)
        )
    }

    fun parseJob(o: JSONObject): VideoJob {
        return VideoJob(
            jobId = o.optString("jobId"),
            userId = o.optString("userId"),
            idempotencyKey = o.optString("idempotencyKey"),
            workflow = VideoWorkflow.fromApiKey(o.optString("workflow")),
            providerId = o.optString("providerId"),
            providerModel = o.optString("providerModel"),
            approvedStoryboardId = o.optString("approvedStoryboardId"),
            prompt = o.optString("prompt"),
            style = o.optString("style"),
            cameraMotion = o.optString("cameraMotion"),
            aspectRatio = o.optString("aspectRatio", "9:16"),
            resolution = o.optString("resolution", "hd"),
            durationSeconds = o.optInt("durationSeconds", 5),
            status = o.optString("status", "QUEUED"),
            progressPercent = o.optInt("progressPercent", 0),
            retryCount = o.optInt("retryCount", 0),
            maxRetries = o.optInt("maxRetries", 3),
            creditCost = o.optInt("creditCost", 0),
            creditStatus = o.optString("creditStatus", "RESERVED"),
            outputVideoUrl = o.optString("outputVideoUrl"),
            projectId = o.optString("projectId"),
            errorCode = o.optString("errorCode"),
            errorMessage = o.optString("errorMessage"),
            createdAtMs = o.optLong("createdAtMs", 0L),
            updatedAtMs = o.optLong("updatedAtMs", 0L),
            completedAtMs = o.optLong("completedAtMs", 0L),
            priorityProcessing = o.optBoolean("priorityProcessing", false)
        )
    }

    fun parseProject(o: JSONObject): VideoProject {
        return VideoProject(
            projectId = o.optString("projectId"),
            userId = o.optString("userId"),
            folderId = o.optString("folderId"),
            title = o.optString("title"),
            workflow = VideoWorkflow.fromApiKey(o.optString("workflow")),
            providerId = o.optString("providerId"),
            jobId = o.optString("jobId"),
            storyboardId = o.optString("storyboardId"),
            videoUrl = o.optString("videoUrl"),
            voiceoverUrl = o.optString("voiceoverUrl"),
            thumbnailUrl = o.optString("thumbnailUrl"),
            aspectRatio = o.optString("aspectRatio", "9:16"),
            durationSeconds = o.optInt("durationSeconds", 0),
            clipCount = o.optInt("clipCount", 1),
            exportedCount = o.optInt("exportedCount", 0),
            status = o.optString("status", "GENERATED"),
            tags = o.optJSONArray("tags").toStringList(),
            createdAtMs = o.optLong("createdAtMs", 0L),
            updatedAtMs = o.optLong("updatedAtMs", 0L)
        )
    }

    fun parseFolder(o: JSONObject): VideoFolder {
        return VideoFolder(
            folderId = o.optString("folderId"),
            userId = o.optString("userId"),
            name = o.optString("name"),
            createdAtMs = o.optLong("createdAtMs", 0L),
            updatedAtMs = o.optLong("updatedAtMs", 0L)
        )
    }

    fun parseAdminDashboard(d: JSONObject): VideoAdminDashboardData {
        val statusArr = d.optJSONArray("providerStatuses") ?: JSONArray()
        val providerStatuses = buildList {
            for (i in 0 until statusArr.length()) {
                statusArr.optJSONObject(i)?.let { item ->
                    val cfg = item.optJSONObject("config") ?: JSONObject()
                    add(
                        VideoProviderAdminStatus(
                            providerId = cfg.optString("providerId"),
                            type = cfg.optString("type", "VIDEO"),
                            displayName = cfg.optString("displayName"),
                            enabled = cfg.optBoolean("enabled", false),
                            modelId = cfg.optString("modelId"),
                            endpointOverride = cfg.optString("endpointOverride"),
                            priority = cfg.optInt("priority", 1),
                            configured = item.optBoolean("configured", false),
                            maskedKeyHint = item.optString("maskedKeyHint", "Not set")
                        )
                    )
                }
            }
        }
        val jobsArr = d.optJSONArray("recentJobs") ?: JSONArray()
        val recentJobs = buildList {
            for (i in 0 until jobsArr.length()) {
                jobsArr.optJSONObject(i)?.let { add(parseJob(it)) }
            }
        }
        val usageArr = d.optJSONArray("usageStats") ?: JSONArray()
        val usageStats = buildList {
            for (i in 0 until usageArr.length()) {
                usageArr.optJSONObject(i)?.let { u ->
                    add(
                        ProviderUsageStatItem(
                            statId = u.optString("statId"),
                            providerId = u.optString("providerId"),
                            dateKey = u.optString("dateKey"),
                            jobsCreated = u.optInt("jobsCreated", 0),
                            jobsSucceeded = u.optInt("jobsSucceeded", 0),
                            jobsFailed = u.optInt("jobsFailed", 0),
                            creditsSettled = u.optInt("creditsSettled", 0),
                            creditsRefunded = u.optInt("creditsRefunded", 0)
                        )
                    )
                }
            }
        }
        val reportsArr = d.optJSONArray("reports") ?: JSONArray()
        val reports = buildList {
            for (i in 0 until reportsArr.length()) {
                reportsArr.optJSONObject(i)?.let { r ->
                    add(
                        ReportedContentItem(
                            reportId = r.optString("reportId"),
                            userId = r.optString("userId"),
                            jobId = r.optString("jobId"),
                            projectId = r.optString("projectId"),
                            reason = r.optString("reason"),
                            details = r.optString("details"),
                            status = r.optString("status", "OPEN"),
                            reviewNotes = r.optString("reviewNotes"),
                            createdAtMs = r.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }
        return VideoAdminDashboardData(
            providerStatuses = providerStatuses,
            costs = parseCosts(d.optJSONObject("costs")),
            recentJobs = recentJobs,
            usageStats = usageStats,
            reports = reports
        )
    }
}
