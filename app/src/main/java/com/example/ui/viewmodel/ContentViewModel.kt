package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthManager
import com.example.data.firebase.FirebaseManager
import com.example.data.firebase.FirebaseSyncStatus
import com.example.data.local.*
import com.example.data.models.*
import com.example.data.remote.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ContentViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getDatabase(application)
    private val dao = db.contentDao()

    val allSavedContent: StateFlow<List<SavedContentEntity>> = dao.getAllSavedContent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allScheduledPosts: StateFlow<List<ScheduledPostEntity>> = dao.getAllScheduledPosts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeBrandKit: StateFlow<BrandKitEntity?> = dao.getActiveBrandKit()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _generatedPackage = MutableStateFlow<GeneratedContentPackage?>(null)
    val generatedPackage: StateFlow<GeneratedContentPackage?> = _generatedPackage.asStateFlow()

    private val _generationError = MutableStateFlow<String?>(null)
    val generationError: StateFlow<String?> = _generationError.asStateFlow()

    private val _canRetryGeneration = MutableStateFlow(false)
    val canRetryGeneration: StateFlow<Boolean> = _canRetryGeneration.asStateFlow()

    private val _navigateToResultsEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val navigateToResultsEvent: SharedFlow<Unit> = _navigateToResultsEvent.asSharedFlow()

    private val _userPlanTier = MutableStateFlow(AuthManager.currentUser.value?.planTier ?: "Free") // Free, Pro, Business
    val userPlanTier: StateFlow<String> = _userPlanTier.asStateFlow()

    internal data class SocialContentRequest(
        val topicOrUrl: String,
        val platform: String,
        val tone: String,
        val contentType: String,
        val useBrandKit: Boolean
    )

    private var lastSocialRequest: SocialContentRequest? = null

    internal var socialContentGenerator: suspend (
        topicOrUrl: String,
        platform: String,
        tone: String,
        contentType: String,
        brandKit: BrandKitEntity?
    ) -> SocialGenerationResult = { topicOrUrl, platform, tone, contentType, brandKit ->
        GeminiRepository.generateSocialContentPackage(
            topicOrUrl = topicOrUrl,
            platform = platform,
            tone = tone,
            contentType = contentType,
            brandKit = brandKit
        )
    }

    internal var availableCreditsProvider: () -> Int? = {
        AuthManager.currentUser.value?.aiCredits
    }

    internal var creditSyncOnSuccess: (Int) -> Unit = { serverCredits ->
        AuthManager.recordVerifiedGeneration(serverAvailableCredits = serverCredits)
    }

    // AI Video Prompt-to-Video State (30s+ Duration Engine)
    private val _isGeneratingVideo = MutableStateFlow(false)
    val isGeneratingVideo: StateFlow<Boolean> = _isGeneratingVideo.asStateFlow()

    private val _videoGenProgress = MutableStateFlow(0f)
    val videoGenProgress: StateFlow<Float> = _videoGenProgress.asStateFlow()

    private val _videoGenStage = MutableStateFlow("")
    val videoGenStage: StateFlow<String> = _videoGenStage.asStateFlow()

    private val _currentGeneratedVideo = MutableStateFlow<AiGeneratedVideo?>(null)
    val currentGeneratedVideo: StateFlow<AiGeneratedVideo?> = _currentGeneratedVideo.asStateFlow()

    private val _savedVideosList = MutableStateFlow<List<AiGeneratedVideo>>(emptyList())
    val savedVideosList: StateFlow<List<AiGeneratedVideo>> = _savedVideosList.asStateFlow()

    // Adobe Creative Cloud Service Layer State
    private val _adobeCcLibraries = MutableStateFlow<List<AdobeCcLibrary>>(emptyList())
    val adobeCcLibraries: StateFlow<List<AdobeCcLibrary>> = _adobeCcLibraries.asStateFlow()

    private val _adobeCcAssets = MutableStateFlow<List<AdobeCcAsset>>(emptyList())
    val adobeCcAssets: StateFlow<List<AdobeCcAsset>> = _adobeCcAssets.asStateFlow()

    private val _selectedCcAsset = MutableStateFlow<AdobeCcAsset?>(null)
    val selectedCcAsset: StateFlow<AdobeCcAsset?> = _selectedCcAsset.asStateFlow()

    private val _isCcLoading = MutableStateFlow(false)
    val isCcLoading: StateFlow<Boolean> = _isCcLoading.asStateFlow()

    private val _lastCcSyncStatus = MutableStateFlow<String?>(null)
    val lastCcSyncStatus: StateFlow<String?> = _lastCcSyncStatus.asStateFlow()

    // Cloud Run Gemini Async Webhook Integration State
    private val _asyncTasks = MutableStateFlow<List<GeminiAsyncTask>>(emptyList())
    val asyncTasks: StateFlow<List<GeminiAsyncTask>> = _asyncTasks.asStateFlow()

    private val _backendHealthStatus = MutableStateFlow<BackendHealthStatus?>(null)
    val backendHealthStatus: StateFlow<BackendHealthStatus?> = _backendHealthStatus.asStateFlow()

    private val _asyncTaskStatusMessage = MutableStateFlow<String?>(null)
    val asyncTaskStatusMessage: StateFlow<String?> = _asyncTaskStatusMessage.asStateFlow()

    private val _isSubmittingAsyncTask = MutableStateFlow(false)
    val isSubmittingAsyncTask: StateFlow<Boolean> = _isSubmittingAsyncTask.asStateFlow()

    // Cloudflare Edge & CDN State
    private val _cloudflareTrace = MutableStateFlow<CloudflareEdgeTrace?>(null)
    val cloudflareTrace: StateFlow<CloudflareEdgeTrace?> = _cloudflareTrace.asStateFlow()

    private val _cloudflareStatusMessage = MutableStateFlow<String?>(null)
    val cloudflareStatusMessage: StateFlow<String?> = _cloudflareStatusMessage.asStateFlow()

    private val _isCheckingCloudflare = MutableStateFlow(false)
    val isCheckingCloudflare: StateFlow<Boolean> = _isCheckingCloudflare.asStateFlow()

    private val _assistantChat = MutableStateFlow<List<Pair<String, String>>>(
        listOf(
            "model" to "👋 Hello! I am your ContentGen AI Copilot. Ask me for viral content ideas, SEO keywords, TikTok trends, or campaign strategies!"
        )
    )
    val assistantChat: StateFlow<List<Pair<String, String>>> = _assistantChat.asStateFlow()

    init {
        // Initial load for Adobe Creative Cloud Assets & Libraries
        fetchAdobeCcLibrariesAndAssets()

        // Keep active plan tier synchronized with authenticated user profile
        viewModelScope.launch {
            AuthManager.currentUser.collect { user ->
                if (user != null) {
                    if (user.planTier.isNotBlank()) {
                        _userPlanTier.value = user.planTier
                    }
                    if (!user.isGuest && CloudRunPostgresRepository.isEnabled()) {
                        val bundle = CloudRunPostgresRepository.fetchAllSavedProjects()
                        if (bundle != null && bundle.videoProjects.isNotEmpty() && _savedVideosList.value.isEmpty()) {
                            _savedVideosList.value = bundle.videoProjects
                        }
                    }
                }
            }
        }

        // Ensure default brand kit exists if none present
        viewModelScope.launch {
            val currentKit = dao.getActiveBrandKit().firstOrNull()
            if (currentKit == null) {
                dao.insertBrandKit(createDefaultBrandKit())
            }
        }
    }

    private fun createDefaultBrandKit(): BrandKitEntity = BrandKitEntity(
        brandName = "Infinity AI",
        tagline = "Create Viral Content in Seconds",
        primaryColorHex = "#6366F1",
        secondaryColorHex = "#06B6D4",
        accentColorHex = "#EC4899",
        backgroundColorHex = "#0F172A",
        primaryFont = "Inter / Modern Sans",
        secondaryFont = "JetBrains Mono / Code Display",
        logoType = "MONOGRAM",
        logoPlaceholderText = "⚡ INF",
        logoIconName = "Bolt",
        voiceTone = "Viral & High-Energy",
        targetAudience = "Creators, Marketers & E-Commerce Brands",
        defaultHashtags = "#InfinityAI #ViralContent #CreatorEconomy #MarketingPro",
        brandKeywords = "Innovation, Speed, High Retention, Scalable Growth",
        ctaTemplate = "Tap the link in bio to supercharge your reach today! 🚀"
    )

    fun fetchAdobeCcLibrariesAndAssets(
        libraryId: String? = null,
        typeFilter: AdobeAssetType? = null,
        searchQuery: String = ""
    ) {
        viewModelScope.launch {
            _isCcLoading.value = true
            if (_adobeCcLibraries.value.isEmpty()) {
                _adobeCcLibraries.value = AdobeCreativeCloudRepository.getLibraries()
            }
            _adobeCcAssets.value = AdobeCreativeCloudRepository.fetchUserAssets(libraryId, typeFilter, searchQuery)
            _isCcLoading.value = false
        }
    }

    fun selectCcAsset(asset: AdobeCcAsset?) {
        _selectedCcAsset.value = asset
    }

    fun importCcAssetToStudio(
        asset: AdobeCcAsset,
        onSuccess: (AdobeCcImportResult) -> Unit
    ) {
        viewModelScope.launch {
            _isCcLoading.value = true
            val result = AdobeCreativeCloudRepository.importAssetToStudio(asset)
            _selectedCcAsset.value = asset
            _isCcLoading.value = false
            onSuccess(result)
        }
    }

    fun syncAdobeCcLibrary() {
        viewModelScope.launch {
            _isCcLoading.value = true
            val status = AdobeCreativeCloudRepository.syncCreativeCloud()
            _lastCcSyncStatus.value = status
            _adobeCcLibraries.value = AdobeCreativeCloudRepository.getLibraries()
            _adobeCcAssets.value = AdobeCreativeCloudRepository.fetchUserAssets()
            _isCcLoading.value = false
        }
    }

    fun validateSocialContentInput(
        topicOrUrl: String,
        contentType: String,
        platform: String,
        tone: String
    ): String? = Companion.validateSocialContentInput(
        topicOrUrl = topicOrUrl,
        contentType = contentType,
        platform = platform,
        tone = tone
    )

    fun clearGenerationError() {
        _generationError.value = null
        _canRetryGeneration.value = false
    }

    fun updateGeneratedPackage(updated: GeneratedContentPackage) {
        _generatedPackage.value = updated
    }

    fun retryLastGeneration() {
        val req = lastSocialRequest
        if (req == null) {
            _generationError.value = "Please enter a topic and tap Generate Content Package first."
            _canRetryGeneration.value = false
            return
        }
        generateContent(
            topicOrUrl = req.topicOrUrl,
            platform = req.platform,
            tone = req.tone,
            contentType = req.contentType,
            useBrandKit = req.useBrandKit,
            navigateOnSuccess = true
        )
    }

    fun regenerateContent() {
        val req = lastSocialRequest
        val currentPkg = _generatedPackage.value
        val fallbackReq = if (req == null && currentPkg != null) {
            SocialContentRequest(
                topicOrUrl = currentPkg.title,
                platform = currentPkg.platform,
                tone = activeBrandKit.value?.voiceTone ?: "Professional",
                contentType = currentPkg.contentType,
                useBrandKit = true
            )
        } else {
            req
        }
        if (fallbackReq == null) {
            _generationError.value = "No previous request to regenerate."
            _canRetryGeneration.value = false
            return
        }
        generateContent(
            topicOrUrl = fallbackReq.topicOrUrl,
            platform = fallbackReq.platform,
            tone = fallbackReq.tone,
            contentType = fallbackReq.contentType,
            useBrandKit = fallbackReq.useBrandKit,
            navigateOnSuccess = false
        )
    }

    fun generateContent(
        topicOrUrl: String,
        platform: String,
        tone: String,
        contentType: String,
        useBrandKit: Boolean = true,
        navigateOnSuccess: Boolean = true
    ) {
        if (_isGenerating.value) {
            return
        }

        val validationError = validateSocialContentInput(
            topicOrUrl = topicOrUrl,
            contentType = contentType,
            platform = platform,
            tone = tone
        )
        if (validationError != null) {
            _generationError.value = validationError
            _canRetryGeneration.value = false
            return
        }

        val availableCredits = availableCreditsProvider()
        if (availableCredits != null && availableCredits < 1) {
            _generationError.value =
                "Insufficient AI credits ($availableCredits available). Watch a rewarded ad or upgrade your plan to continue."
            _canRetryGeneration.value = false
            return
        }

        val cleanRequest = SocialContentRequest(
            topicOrUrl = topicOrUrl.trim(),
            platform = platform.trim(),
            tone = tone.trim(),
            contentType = contentType.trim(),
            useBrandKit = useBrandKit
        )
        lastSocialRequest = cleanRequest

        _isGenerating.value = true
        _generationError.value = null
        _canRetryGeneration.value = false

        viewModelScope.launch {
            try {
                val brandKit = if (cleanRequest.useBrandKit) {
                    activeBrandKit.value ?: createDefaultBrandKit()
                } else {
                    null
                }
                when (
                    val result = socialContentGenerator(
                        cleanRequest.topicOrUrl,
                        cleanRequest.platform,
                        cleanRequest.tone,
                        cleanRequest.contentType,
                        brandKit
                    )
                ) {
                    is SocialGenerationResult.Success -> {
                        _generatedPackage.value = result.pkg
                        creditSyncOnSuccess(result.remainingCredits)
                        _generationError.value = null
                        _canRetryGeneration.value = false
                        if (navigateOnSuccess) {
                            _navigateToResultsEvent.tryEmit(Unit)
                        }
                    }
                    is SocialGenerationResult.Error -> {
                        Log.e(TAG_VM, "Content generation failed: ${result.technicalDetails}")
                        _generationError.value = result.userMessage
                        _canRetryGeneration.value = result.retryable
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG_VM, "Unexpected error during content generation", e)
                _generationError.value = e.message ?: "Unable to generate content right now. Please retry."
                _canRetryGeneration.value = true
            } finally {
                _isGenerating.value = false
            }
        }
    }

    companion object {
        private const val TAG_VM = "ContentViewModel"
        private val VALID_CONTENT_TYPES = setOf("CAPTION", "PRODUCT_DESC", "BLOG", "EMAIL", "AD_COPY", "STORY")

        fun validateSocialContentInput(
            topicOrUrl: String,
            contentType: String,
            platform: String,
            tone: String
        ): String? {
            val cleanTopic = topicOrUrl.trim()
            if (cleanTopic.isEmpty()) {
                return "Please enter a topic or product URL first."
            }
            if (cleanTopic.length < 2) {
                return "Topic or product URL must be at least 2 characters."
            }
            if (contentType.trim() !in VALID_CONTENT_TYPES) {
                return "Please select a valid content type."
            }
            if (platform.trim().isEmpty()) {
                return "Please select a target platform."
            }
            if (tone.trim().isEmpty()) {
                return "Please select a brand tone."
            }
            return null
        }
    }

    fun generateVideoScript(
        topic: String,
        platform: String,
        durationSeconds: Int,
        useBrandKit: Boolean = true
    ) {
        if (_isGenerating.value) return
        _isGenerating.value = true
        _generationError.value = null
        _canRetryGeneration.value = false
        viewModelScope.launch {
            try {
                val brandKit = if (useBrandKit) activeBrandKit.value else null
                val pkg = GeminiRepository.generateVideoScript(
                    topic = topic,
                    platform = platform,
                    durationSeconds = durationSeconds,
                    brandKit = brandKit
                )
                _generatedPackage.value = pkg
                AuthManager.recordVerifiedGeneration()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG_VM, "Video script generation failed", e)
                _generationError.value = e.message ?: "Unable to generate video script."
                _canRetryGeneration.value = true
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun sendAssistantMessage(userMsg: String) {
        if (userMsg.isBlank()) return
        val currentList = _assistantChat.value.toMutableList()
        currentList.add("user" to userMsg)
        _assistantChat.value = currentList

        viewModelScope.launch {
            val reply = try {
                GeminiRepository.chatWithAiAssistant(userMsg, currentList)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG_VM, "AI Assistant request failed", e)
                "⚠️ AI Assistant unavailable: ${e.message ?: "Please verify connection and retry."}"
            }
            val updatedList = _assistantChat.value.toMutableList()
            updatedList.add("model" to reply)
            _assistantChat.value = updatedList
        }
    }

    fun savePackageToHistory(pkg: GeneratedContentPackage) {
        viewModelScope.launch {
            val entity = SavedContentEntity(
                title = pkg.title,
                contentType = pkg.contentType,
                targetPlatform = pkg.platform,
                topicOrUrl = pkg.title,
                hookText = pkg.hooks.joinToString("\n• "),
                mainBodyText = pkg.captionsAndBody,
                ctaText = pkg.cta,
                hashtags = pkg.hashtags.joinToString(" "),
                scriptJson = pkg.videoScenes.joinToString("\n") { "Scene ${it.sceneNumber} (${it.durationSeconds}s): ${it.voiceoverText}" }
            )
            dao.insertSavedContent(entity)
        }
    }

    fun scheduleNewPost(title: String, platform: String, body: String, scheduledTimeMs: Long, campaign: String = "General") {
        viewModelScope.launch {
            dao.insertScheduledPost(
                ScheduledPostEntity(
                    title = title,
                    platform = platform,
                    postBody = body,
                    scheduledTimeMs = scheduledTimeMs,
                    campaignName = campaign
                )
            )
        }
    }

    fun updatePostStatus(id: Long, status: String) {
        viewModelScope.launch {
            dao.updatePostStatus(id, status)
        }
    }

    fun deleteScheduledPost(id: Long) {
        viewModelScope.launch {
            dao.deleteScheduledPost(id)
        }
    }

    fun deleteSavedContent(id: Long) {
        viewModelScope.launch {
            dao.deleteSavedContent(id)
        }
    }

    fun toggleFavorite(id: Long, currentFav: Boolean) {
        viewModelScope.launch {
            dao.updateFavorite(id, !currentFav)
        }
    }

    fun saveBrandKit(brandKit: BrandKitEntity) {
        viewModelScope.launch {
            dao.insertBrandKit(brandKit)
        }
    }

    fun updateBrandKit(
        name: String,
        tagline: String,
        primaryColor: String,
        secondaryColor: String,
        tone: String,
        audience: String,
        hashtags: String
    ) {
        viewModelScope.launch {
            val existing = dao.getActiveBrandKit().firstOrNull()
            dao.insertBrandKit(
                existing?.copy(
                    brandName = name,
                    tagline = tagline,
                    primaryColorHex = primaryColor,
                    secondaryColorHex = secondaryColor,
                    voiceTone = tone,
                    targetAudience = audience,
                    defaultHashtags = hashtags,
                    updatedAtMs = System.currentTimeMillis()
                ) ?: BrandKitEntity(
                    brandName = name,
                    tagline = tagline,
                    primaryColorHex = primaryColor,
                    secondaryColorHex = secondaryColor,
                    voiceTone = tone,
                    targetAudience = audience,
                    defaultHashtags = hashtags
                )
            )
        }
    }

    fun generateAiVideo(
        prompt: String,
        targetDurationSeconds: Int = 30, // Minimum 30s
        aspectRatio: String = "9:16 Vertical (Reels / TikTok / Shorts)",
        style: String = "Cinematic 4K Ultra-Realism",
        cameraMotion: String = "Dynamic Pan & Dolly Tracking",
        engine: String = "Veo 2 (Google DeepMind)",
        musicTrack: String = "Upbeat Electronic Lo-Fi",
        voiceoverVoice: String = "Kore (High-Energy Pro)",
        useBrandKit: Boolean = true
    ) {
        val finalDuration = targetDurationSeconds.coerceAtLeast(30)
        _isGeneratingVideo.value = true
        _videoGenProgress.value = 0.1f
        _videoGenStage.value = "1/4: Storyboarding continuous ${finalDuration}s multi-shot timeline with Gemini..."

        viewModelScope.launch {
            try {
                val brandKit = if (useBrandKit) dao.getActiveBrandKit().firstOrNull() else null
                
                delay(800)
                _videoGenProgress.value = 0.35f
                _videoGenStage.value = "2/4: Generative video diffusion & 60fps inbetweening ($engine)..."

                val video = GeminiRepository.generatePromptToAiVideo(
                    userPrompt = prompt,
                    targetDurationSeconds = finalDuration,
                    aspectRatio = aspectRatio,
                    style = style,
                    cameraMotion = cameraMotion,
                    engine = engine,
                    musicTrack = musicTrack,
                    voiceoverVoice = voiceoverVoice,
                    brandKit = brandKit
                )

                delay(900)
                _videoGenProgress.value = 0.7f
                _videoGenStage.value = "3/4: Multiplexing voiceover audio & dynamic subtitles..."

                delay(700)
                _videoGenProgress.value = 0.95f
                _videoGenStage.value = "4/4: Color grading & 1080p final render compilation..."

                delay(500)
                _videoGenProgress.value = 1.0f
                _videoGenStage.value = "✅ Video Generation Complete (${finalDuration}s)!"

                _currentGeneratedVideo.value = video

                // Add to saved videos list in memory
                val currentSaved = _savedVideosList.value.toMutableList()
                currentSaved.add(0, video)
                _savedVideosList.value = currentSaved

                // Also persist to Room DB
                val sceneSummary = video.scenes.joinToString("\n") { "Shot ${it.sceneNumber} (${it.durationSeconds}s) [${it.cameraAngle}]: ${it.onScreenSubtitle} - ${it.voiceoverScript}" }
                dao.insertSavedContent(
                    SavedContentEntity(
                        title = video.title,
                        contentType = "AI_VIDEO_30S",
                        targetPlatform = if (aspectRatio.contains("9:16")) "TikTok / Reels" else "YouTube",
                        topicOrUrl = prompt,
                        hookText = video.scenes.firstOrNull()?.onScreenSubtitle ?: "AI Video",
                        mainBodyText = "Style: $style • Engine: $engine • Duration: ${video.durationSeconds}s\n\n$prompt",
                        ctaText = video.scenes.lastOrNull()?.voiceoverScript ?: "Link in bio",
                        hashtags = video.tags.joinToString(" "),
                        scriptJson = sceneSummary
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _videoGenStage.value = "Error generating video: ${e.message}"
            } finally {
                _isGeneratingVideo.value = false
            }
        }
    }

    fun selectGeneratedVideo(video: AiGeneratedVideo) {
        _currentGeneratedVideo.value = video
    }

    fun deleteAiVideo(id: String) {
        val updated = _savedVideosList.value.filter { it.id != id }
        _savedVideosList.value = updated
        if (_currentGeneratedVideo.value?.id == id) {
            _currentGeneratedVideo.value = updated.firstOrNull()
        }
    }

    fun setPlanTier(tier: String) {
        _userPlanTier.value = tier
    }

    // Collaborative Workspace & Team Features
    val workspaces: StateFlow<List<Workspace>> = WorkspaceRepository.workspaces
    val currentWorkspaceId: StateFlow<String> = WorkspaceRepository.currentWorkspaceId
    val workspaceMembers: StateFlow<List<WorkspaceMember>> = WorkspaceRepository.members
    val workspaceProjects: StateFlow<List<SharedProject>> = WorkspaceRepository.projects

    private val _activeCoEditProjectId = MutableStateFlow<String?>(null)
    val activeCoEditProjectId: StateFlow<String?> = _activeCoEditProjectId.asStateFlow()

    fun switchWorkspace(workspaceId: String) {
        WorkspaceRepository.switchWorkspace(workspaceId)
    }

    fun createWorkspace(name: String, description: String, planTier: String = "Enterprise Team"): Workspace {
        return WorkspaceRepository.createWorkspace(name, description, planTier)
    }

    fun inviteTeamMember(name: String, email: String, role: WorkspaceRole, message: String = "") {
        WorkspaceRepository.inviteTeamMember(name, email, role, message)
    }

    fun updateMemberRole(memberId: String, newRole: WorkspaceRole) {
        WorkspaceRepository.updateMemberRole(memberId, newRole)
    }

    fun removeWorkspaceMember(memberId: String) {
        WorkspaceRepository.removeMember(memberId)
    }

    fun resendWorkspaceInvite(memberId: String) {
        WorkspaceRepository.resendInvite(memberId)
    }

    fun createWorkspaceProject(title: String, description: String, platform: String): SharedProject {
        return WorkspaceRepository.createProject(title, description, platform)
    }

    fun updateProjectAccess(projectId: String, accessLevel: ProjectAccessLevel, memberIds: List<String>) {
        WorkspaceRepository.updateProjectAccess(projectId, accessLevel, memberIds)
    }

    fun updateProjectStatus(projectId: String, newStatus: ProjectStatus) {
        WorkspaceRepository.updateProjectStatus(projectId, newStatus)
    }

    fun openCoEditProject(projectId: String) {
        _activeCoEditProjectId.value = projectId
    }

    fun closeCoEditProject() {
        _activeCoEditProjectId.value = null
    }

    fun updateProjectDraft(projectId: String, updatedDraft: SharedContentDraft, summary: String = "Updated copy") {
        WorkspaceRepository.updateProjectDraft(projectId, updatedDraft, changeSummary = summary)
    }

    fun addProjectComment(projectId: String, targetSection: String, message: String) {
        WorkspaceRepository.addComment(
            projectId = projectId,
            authorName = "Stephen (You)",
            authorRole = WorkspaceRole.OWNER,
            targetSection = targetSection,
            message = message
        )
    }

    fun toggleCommentResolved(projectId: String, commentId: String) {
        WorkspaceRepository.toggleCommentResolved(projectId, commentId)
    }

    fun restoreProjectRevision(projectId: String, revisionId: String) {
        WorkspaceRepository.restoreRevision(projectId, revisionId)
    }

    fun deleteWorkspaceProject(projectId: String) {
        if (_activeCoEditProjectId.value == projectId) {
            _activeCoEditProjectId.value = null
        }
        WorkspaceRepository.deleteProject(projectId)
    }

    fun clearAllData() {
        viewModelScope.launch {
            dao.clearAllSavedContent()
            dao.clearAllScheduledPosts()
            dao.clearUserProfiles()
        }
    }

    fun checkBackendWebhookHealth() {
        viewModelScope.launch {
            _isSubmittingAsyncTask.value = true
            when (val result = GeminiWebhookClient.checkHealth()) {
                is WebhookClientResult.Success -> {
                    _backendHealthStatus.value = result.data
                    _asyncTaskStatusMessage.value =
                        "Cloud Run healthy (${result.data.persistenceMode} • mode: ${result.data.webhookVerificationMode})"
                }
                is WebhookClientResult.Unconfigured -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.AuthRequired -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.Error -> {
                    _asyncTaskStatusMessage.value = result.message
                }
            }
            _isSubmittingAsyncTask.value = false
        }
    }

    fun refreshAsyncWebhookTasks() {
        viewModelScope.launch {
            _isSubmittingAsyncTask.value = true
            when (val result = GeminiWebhookClient.listTasks()) {
                is WebhookClientResult.Success -> {
                    _asyncTasks.value = result.data
                    _asyncTaskStatusMessage.value = "Loaded ${result.data.size} async Gemini webhook task(s)."
                }
                is WebhookClientResult.Unconfigured -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.AuthRequired -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.Error -> {
                    _asyncTaskStatusMessage.value = result.message
                }
            }
            _isSubmittingAsyncTask.value = false
        }
    }

    fun submitAsyncBatchTask(prompt: String, model: String = "gemini-2.5-flash") {
        if (prompt.isBlank()) {
            _asyncTaskStatusMessage.value = "Enter a prompt before queuing an async Gemini Batch job."
            return
        }
        viewModelScope.launch {
            _isSubmittingAsyncTask.value = true
            when (val result = GeminiWebhookClient.submitBatchTask(prompt = prompt, model = model)) {
                is WebhookClientResult.Success -> {
                    val updated = listOf(result.data) + _asyncTasks.value.filterNot { it.taskId == result.data.taskId }
                    _asyncTasks.value = updated
                    _asyncTaskStatusMessage.value =
                        "Queued async Batch job ${result.data.taskId} (${result.data.status}). Webhook updates arrive automatically."
                }
                is WebhookClientResult.Unconfigured -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.AuthRequired -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.Error -> {
                    _asyncTaskStatusMessage.value = result.message
                }
            }
            _isSubmittingAsyncTask.value = false
        }
    }

    fun submitAsyncVideoTask(prompt: String, aspectRatio: String = "9:16") {
        if (prompt.isBlank()) {
            _asyncTaskStatusMessage.value = "Enter a video prompt before queuing an async Veo job."
            return
        }
        viewModelScope.launch {
            _isSubmittingAsyncTask.value = true
            when (val result = GeminiWebhookClient.submitVideoTask(prompt = prompt, aspectRatio = aspectRatio)) {
                is WebhookClientResult.Success -> {
                    val updated = listOf(result.data) + _asyncTasks.value.filterNot { it.taskId == result.data.taskId }
                    _asyncTasks.value = updated
                    _asyncTaskStatusMessage.value =
                        "Queued async Veo job ${result.data.taskId} (${result.data.status})."
                }
                is WebhookClientResult.Unconfigured -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.AuthRequired -> {
                    _asyncTaskStatusMessage.value = result.message
                }
                is WebhookClientResult.Error -> {
                    _asyncTaskStatusMessage.value = result.message
                }
            }
            _isSubmittingAsyncTask.value = false
        }
    }

    fun runCloudflareEdgeDiagnostic() {
        viewModelScope.launch {
            _isCheckingCloudflare.value = true
            when (val result = CloudflareEdgeClient.runEdgeDiagnostic(getApplication())) {
                is CloudflareClientResult.Success -> {
                    _cloudflareTrace.value = result.data
                    _cloudflareStatusMessage.value = result.message
                }
                is CloudflareClientResult.Unconfigured -> {
                    _cloudflareStatusMessage.value = result.message
                }
                is CloudflareClientResult.Error -> {
                    _cloudflareStatusMessage.value = result.message
                }
            }
            _isCheckingCloudflare.value = false
        }
    }

    fun saveCloudflareWorkerUrl(rawUrl: String): Boolean {
        val saved = CloudflareEdgeClient.saveWorkerUrl(getApplication(), rawUrl)
        if (saved) {
            _cloudflareStatusMessage.value = if (rawUrl.isBlank()) {
                "Cleared custom Cloudflare Worker URL."
            } else {
                "Cloudflare Worker gateway saved. Running edge trace..."
            }
            runCloudflareEdgeDiagnostic()
        } else {
            _cloudflareStatusMessage.value = "Enter a valid https:// Cloudflare Worker URL."
        }
        return saved
    }

    fun purgeCloudflareEdgeCache() {
        viewModelScope.launch {
            _isCheckingCloudflare.value = true
            when (val result = CloudflareEdgeClient.purgeEdgeCache()) {
                is CloudflareClientResult.Success -> _cloudflareStatusMessage.value = result.message
                is CloudflareClientResult.Unconfigured -> _cloudflareStatusMessage.value = result.message
                is CloudflareClientResult.Error -> _cloudflareStatusMessage.value = result.message
            }
            _isCheckingCloudflare.value = false
        }
    }
}
