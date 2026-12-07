package com.example.videostudio

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthManager
import com.example.monetization.UmeApiResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class VideoStudioViewModel(application: Application) : AndroidViewModel(application) {
    val deviceTts = DeviceVoiceoverEngine(application)
    val editorEngine = VideoProjectEditorEngine(application, viewModelScope)

    private val _capabilities = MutableStateFlow(VideoStudioCapabilitiesPayload())
    val capabilities: StateFlow<VideoStudioCapabilitiesPayload> = _capabilities.asStateFlow()

    private val _storyboards = MutableStateFlow<List<VideoStoryboard>>(emptyList())
    val storyboards: StateFlow<List<VideoStoryboard>> = _storyboards.asStateFlow()

    private val _activeStoryboard = MutableStateFlow<VideoStoryboard?>(null)
    val activeStoryboard: StateFlow<VideoStoryboard?> = _activeStoryboard.asStateFlow()

    private val _approvedStoryboardForGen = MutableStateFlow<VideoStoryboard?>(null)
    val approvedStoryboardForGen: StateFlow<VideoStoryboard?> = _approvedStoryboardForGen.asStateFlow()

    private val _jobs = MutableStateFlow<List<VideoJob>>(emptyList())
    val jobs: StateFlow<List<VideoJob>> = _jobs.asStateFlow()

    private val _projects = MutableStateFlow<List<VideoProject>>(emptyList())
    val projects: StateFlow<List<VideoProject>> = _projects.asStateFlow()

    private val _folders = MutableStateFlow<List<VideoFolder>>(emptyList())
    val folders: StateFlow<List<VideoFolder>> = _folders.asStateFlow()

    private val _editorTimeline = MutableStateFlow(EditorTimelineState())
    val editorTimeline: StateFlow<EditorTimelineState> = _editorTimeline.asStateFlow()

    private val _lastVoiceoverFile = MutableStateFlow<File?>(null)
    val lastVoiceoverFile: StateFlow<File?> = _lastVoiceoverFile.asStateFlow()

    private val _cachedVideoFiles = MutableStateFlow<Map<String, File>>(emptyMap())
    val cachedVideoFiles: StateFlow<Map<String, File>> = _cachedVideoFiles.asStateFlow()

    private val _lastExportedFile = MutableStateFlow<File?>(null)
    val lastExportedFile: StateFlow<File?> = _lastExportedFile.asStateFlow()

    private val _adminDashboard = MutableStateFlow<VideoAdminDashboardData?>(null)
    val adminDashboard: StateFlow<VideoAdminDashboardData?> = _adminDashboard.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _requestedTabIndex = MutableStateFlow<Int?>(null)
    val requestedTabIndex: StateFlow<Int?> = _requestedTabIndex.asStateFlow()

    private var pollingJob: Job? = null

    init {
        deviceTts.initialize()
        refreshAll()
    }

    fun clearBannerMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    fun consumeTabRequest() {
        _requestedTabIndex.value = null
    }

    fun refreshAll() {
        viewModelScope.launch {
            _isBusy.value = true
            when (val capRes = VideoStudioRepository.getCapabilities()) {
                is UmeApiResult.Success -> {
                    val data = capRes.data
                    _capabilities.value = data
                    AuthManager.applyServerMonetizationSnapshot(
                        availableCredits = data.wallet.availableCredits,
                        planTier = data.planTier.displayName
                    )
                    if (data.isAdmin) {
                        loadAdminDashboard()
                    }
                }
                is UmeApiResult.Error -> _errorMessage.value = capRes.message
            }
            when (val sbRes = VideoStudioRepository.listStoryboards()) {
                is UmeApiResult.Success -> _storyboards.value = sbRes.data
                is UmeApiResult.Error -> Unit
            }
            when (val jobsRes = VideoStudioRepository.listVideoJobs()) {
                is UmeApiResult.Success -> {
                    _jobs.value = jobsRes.data
                    startPollingActiveJobsIfNeeded()
                }
                is UmeApiResult.Error -> Unit
            }
            when (val libRes = VideoStudioRepository.listLibrary()) {
                is UmeApiResult.Success -> {
                    _projects.value = libRes.data.first
                    _folders.value = libRes.data.second
                }
                is UmeApiResult.Error -> Unit
            }
            _isBusy.value = false
        }
    }

    fun loadAdminDashboard() {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.fetchAdminDashboard()) {
                is UmeApiResult.Success -> _adminDashboard.value = res.data
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    // --- Tab 2: AI Video Director (Storyboard) ---

    fun generateStoryboard(
        workflow: VideoWorkflow,
        ideaOrScript: String,
        productDetails: String,
        targetAudience: String,
        tone: String,
        sceneCount: Int,
        aspectRatio: String
    ) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true
            val res = VideoStudioRepository.generateStoryboard(
                workflow = workflow,
                ideaOrScript = ideaOrScript,
                productDetails = productDetails,
                targetAudience = targetAudience,
                tone = tone,
                sceneCount = sceneCount,
                aspectRatio = aspectRatio,
                idempotencyKey = "dir_${UUID.randomUUID()}"
            )
            _isBusy.value = false
            when (res) {
                is UmeApiResult.Success -> {
                    val (sb, wallet) = res.data
                    _activeStoryboard.value = sb
                    _storyboards.value = listOf(sb) + _storyboards.value.filterNot { it.storyboardId == sb.storyboardId }
                    _capabilities.value = _capabilities.value.copy(wallet = wallet)
                    AuthManager.applyServerMonetizationSnapshot(wallet.availableCredits)
                    _statusMessage.value = "Storyboard created. Review, edit, and approve before generating video."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun selectStoryboardForEditing(sb: VideoStoryboard) {
        _activeStoryboard.value = sb
    }

    fun saveStoryboardEdits(updated: VideoStoryboard) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true
            when (val res = VideoStudioRepository.updateStoryboard(updated)) {
                is UmeApiResult.Success -> {
                    val saved = res.data
                    _activeStoryboard.value = saved
                    _storyboards.value = _storyboards.value.map {
                        if (it.storyboardId == saved.storyboardId) saved else it
                    }
                    if (_approvedStoryboardForGen.value?.storyboardId == saved.storyboardId) {
                        _approvedStoryboardForGen.value = null
                    }
                    _statusMessage.value = "Storyboard edits saved. Approve when ready to shoot."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun approveAndSendToGenerator(storyboardId: String) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true
            when (val res = VideoStudioRepository.approveStoryboard(storyboardId)) {
                is UmeApiResult.Success -> {
                    val approved = res.data
                    _activeStoryboard.value = approved
                    _approvedStoryboardForGen.value = approved
                    _storyboards.value = _storyboards.value.map {
                        if (it.storyboardId == approved.storyboardId) approved else it
                    }
                    _statusMessage.value = "Storyboard approved and loaded into AI Video Generator."
                    _requestedTabIndex.value = 0
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun clearAttachedStoryboard() {
        _approvedStoryboardForGen.value = null
    }

    // --- Tab 1: AI Video Generator ---

    fun startVideoGeneration(
        context: Context,
        providerId: String,
        workflow: VideoWorkflow,
        prompt: String,
        style: String,
        cameraMotion: String,
        aspectRatio: String,
        resolution: String,
        durationSeconds: Int,
        productDetails: String,
        referenceImageUri: Uri?
    ) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true

            var imgBase64 = ""
            var imgMime = ""
            if (referenceImageUri != null) {
                val readResult = withContext(Dispatchers.IO) {
                    runCatching {
                        val mime = context.contentResolver.getType(referenceImageUri) ?: "image/jpeg"
                        val bytes = context.contentResolver.openInputStream(referenceImageUri)?.use { it.readBytes() }
                            ?: ByteArray(0)
                        if (bytes.size > 4 * 1024 * 1024) {
                            throw IllegalArgumentException("Reference image exceeds 4 MB limit.")
                        }
                        Base64.encodeToString(bytes, Base64.NO_WRAP) to mime
                    }
                }
                readResult.onSuccess { (b64, mime) ->
                    imgBase64 = b64
                    imgMime = mime
                }.onFailure { err ->
                    _isBusy.value = false
                    _errorMessage.value = err.message ?: "Unable to read selected reference photo."
                    return@launch
                }
            }

            val res = VideoStudioRepository.createVideoJob(
                idempotencyKey = "vjob_${UUID.randomUUID()}",
                providerId = providerId,
                workflow = workflow,
                prompt = prompt,
                approvedStoryboardId = _approvedStoryboardForGen.value?.storyboardId.orEmpty(),
                style = style,
                cameraMotion = cameraMotion,
                aspectRatio = aspectRatio,
                resolution = resolution,
                durationSeconds = durationSeconds,
                productDetails = productDetails,
                referenceImageBase64 = imgBase64,
                referenceImageMimeType = imgMime
            )
            _isBusy.value = false
            when (res) {
                is UmeApiResult.Success -> {
                    val (job, wallet) = res.data
                    _jobs.value = listOf(job) + _jobs.value.filterNot { it.jobId == job.jobId }
                    _capabilities.value = _capabilities.value.copy(
                        wallet = wallet,
                        dailyVideosUsed = _capabilities.value.dailyVideosUsed + 1
                    )
                    AuthManager.applyServerMonetizationSnapshot(wallet.availableCredits)
                    _statusMessage.value = "Video job submitted (${job.creditCost} credits reserved). Polling server status..."
                    startPollingActiveJobsIfNeeded()
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    private fun startPollingActiveJobsIfNeeded() {
        val activeIds = _jobs.value.filter { it.isActive }.map { it.jobId }
        if (activeIds.isEmpty()) return
        if (pollingJob?.isActive == true) return

        pollingJob = viewModelScope.launch {
            while (isActive) {
                val pending = _jobs.value.filter { it.isActive }
                if (pending.isEmpty()) break

                for (job in pending) {
                    when (val pollRes = VideoStudioRepository.pollVideoJob(job.jobId)) {
                        is UmeApiResult.Success -> {
                            val (updatedJob, wallet, project) = pollRes.data
                            _jobs.value = _jobs.value.map { if (it.jobId == updatedJob.jobId) updatedJob else it }
                            _capabilities.value = _capabilities.value.copy(wallet = wallet)
                            AuthManager.applyServerMonetizationSnapshot(wallet.availableCredits)

                            if (project != null) {
                                _projects.value = listOf(project) + _projects.value.filterNot { it.projectId == project.projectId }
                            }
                            if (updatedJob.isCompleted) {
                                _statusMessage.value = "Video clip ready: ${updatedJob.prompt.take(40)}"
                                downloadJobAssetToCache(updatedJob.jobId)
                            } else if (updatedJob.status == "FAILED") {
                                _errorMessage.value = updatedJob.errorMessage.ifBlank {
                                    "Video generation failed. Reserved credits refunded."
                                }
                            }
                        }
                        is UmeApiResult.Error -> {
                            // Keep polling next interval unless cancelled by user
                        }
                    }
                }
                delay(4_500L)
            }
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.cancelVideoJob(jobId)) {
                is UmeApiResult.Success -> {
                    val (updated, wallet) = res.data
                    _jobs.value = _jobs.value.map { if (it.jobId == updated.jobId) updated else it }
                    _capabilities.value = _capabilities.value.copy(wallet = wallet)
                    AuthManager.applyServerMonetizationSnapshot(wallet.availableCredits)
                    _statusMessage.value = "Job cancelled and credits refunded."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun downloadJobAssetToCache(jobId: String, onReady: ((File) -> Unit)? = null) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.downloadJobVideoToCache(getApplication(), jobId)) {
                is UmeApiResult.Success -> {
                    _cachedVideoFiles.value = _cachedVideoFiles.value + (jobId to res.data)
                    onReady?.invoke(res.data)
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    // --- Tab 3: AI Voiceover Studio ---

    fun synthesizeCloudVoiceover(
        text: String,
        voiceId: String,
        speakingRate: Float,
        pitchSemitones: Float
    ) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true
            val res = VideoStudioRepository.synthesizeVoiceoverCloud(
                text = text,
                voiceId = voiceId,
                speakingRate = speakingRate,
                pitchSemitones = pitchSemitones,
                idempotencyKey = "tts_${UUID.randomUUID()}"
            )
            _isBusy.value = false
            when (res) {
                is UmeApiResult.Success -> {
                    val file = deviceTts.saveCloudAudioBytesToFile(
                        audioBytes = res.data.audioBytes,
                        mimeType = res.data.mimeType,
                        label = voiceId
                    )
                    _lastVoiceoverFile.value = file
                    _capabilities.value = _capabilities.value.copy(wallet = res.data.wallet)
                    AuthManager.applyServerMonetizationSnapshot(res.data.wallet.availableCredits)
                    _statusMessage.value = "Cloud Studio Voiceover synthesized (${res.data.voiceId})."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun synthesizeDeviceVoiceover(
        text: String,
        option: DeviceVoiceOption,
        speakingRate: Float,
        pitch: Float
    ) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true
            val res = deviceTts.synthesizeToWavFile(text, option, speakingRate, pitch)
            _isBusy.value = false
            res.onSuccess { file ->
                _lastVoiceoverFile.value = file
                _statusMessage.value = "Offline voiceover synthesized (${option.accentLabel})."
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Device voice synthesis failed."
            }
        }
    }

    fun playLastVoiceover() {
        val file = _lastVoiceoverFile.value ?: return
        deviceTts.playAudioFile(file) { msg -> _errorMessage.value = msg }
    }

    fun attachLastVoiceoverToEditor(label: String) {
        val file = _lastVoiceoverFile.value ?: return
        _editorTimeline.value = _editorTimeline.value.copy(
            voiceoverUri = Uri.fromFile(file).toString(),
            voiceoverLabel = label.ifBlank { file.name }
        )
        _statusMessage.value = "Voiceover attached to Video Editor timeline."
        _requestedTabIndex.value = 3
    }

    // --- Tab 4: Video Editor (Jetpack Media3) ---

    fun openJobInEditor(job: VideoJob, titleOverride: String? = null) {
        clearBannerMessages()
        downloadJobAssetToCache(job.jobId) { file ->
            val uriStr = Uri.fromFile(file).toString()
            val clip = EditorClip(
                clipId = "clip_${UUID.randomUUID()}",
                uriString = uriStr,
                title = titleOverride?.take(48) ?: job.prompt.take(40).ifBlank { "AI Clip" },
                sourceJobId = job.jobId,
                sourceDurationMs = (job.durationSeconds.coerceAtLeast(3)) * 1_000L,
                trimStartMs = 0L,
                trimEndMs = (job.durationSeconds.coerceAtLeast(3)) * 1_000L
            )
            _editorTimeline.value = VideoTimelinePlanner.addClip(_editorTimeline.value, clip)
            _statusMessage.value = "Added clip to Video Editor timeline."
            _requestedTabIndex.value = 3
        }
    }

    fun openProjectInEditor(project: VideoProject) {
        if (project.jobId.isNotBlank()) {
            viewModelScope.launch {
                val res = VideoStudioRepository.downloadJobVideoToCache(getApplication(), project.jobId)
                when (res) {
                    is UmeApiResult.Success -> {
                        val file = res.data
                        _cachedVideoFiles.value = _cachedVideoFiles.value + (project.jobId to file)
                        val durMs = (project.durationSeconds.coerceAtLeast(3)) * 1_000L
                        val clip = EditorClip(
                            clipId = "clip_${UUID.randomUUID()}",
                            uriString = Uri.fromFile(file).toString(),
                            title = project.title.take(40),
                            sourceJobId = project.jobId,
                            sourceDurationMs = durMs,
                            trimStartMs = 0L,
                            trimEndMs = durMs
                        )
                        _editorTimeline.value = EditorTimelineState(
                            projectId = project.projectId,
                            title = project.title,
                            aspectRatio = project.aspectRatio,
                            clips = listOf(clip)
                        )
                        _requestedTabIndex.value = 3
                    }
                    is UmeApiResult.Error -> _errorMessage.value = res.message
                }
            }
        } else {
            _errorMessage.value = "This project does not have a downloadable generated video asset yet."
        }
    }

    fun addLocalMediaToEditor(uri: Uri, labelPrefix: String = "Clip") {
        viewModelScope.launch {
            val probe = editorEngine.probeMediaUri(uri.toString())
            val clip = EditorClip(
                clipId = "clip_${UUID.randomUUID()}",
                uriString = uri.toString(),
                title = "$labelPrefix #${_editorTimeline.value.clips.size + 1}",
                sourceDurationMs = probe.durationMs,
                trimStartMs = 0L,
                trimEndMs = probe.durationMs
            )
            _editorTimeline.value = VideoTimelinePlanner.addClip(_editorTimeline.value, clip)
            _statusMessage.value = "Added ${if (probe.isImage) "photo" else "video"} clip to timeline."
        }
    }

    fun setBackgroundAudio(uri: Uri?, label: String = "Background Audio") {
        _editorTimeline.value = _editorTimeline.value.copy(
            backgroundAudioUri = uri?.toString(),
            backgroundAudioLabel = if (uri != null) label else ""
        )
    }

    fun updateTimelineMeta(title: String, globalOverlay: String, showSubtitles: Boolean, voiceVol: Float, bgmVol: Float) {
        _editorTimeline.value = _editorTimeline.value.copy(
            title = title.take(80),
            globalTextOverlay = globalOverlay.take(80),
            showSubtitles = showSubtitles,
            voiceoverVolume = voiceVol.coerceIn(0f, 1.5f),
            backgroundAudioVolume = bgmVol.coerceIn(0f, 1.5f)
        )
    }

    fun removeClip(clipId: String) {
        _editorTimeline.value = VideoTimelinePlanner.removeClip(_editorTimeline.value, clipId)
    }

    fun moveClip(fromIndex: Int, toIndex: Int) {
        _editorTimeline.value = VideoTimelinePlanner.moveClip(_editorTimeline.value, fromIndex, toIndex)
    }

    fun updateClipEdits(clipId: String, trimStartMs: Long, trimEndMs: Long, overlayText: String, subtitleText: String, volume: Float) {
        val trimmed = VideoTimelinePlanner.updateClipTrim(_editorTimeline.value, clipId, trimStartMs, trimEndMs)
        _editorTimeline.value = VideoTimelinePlanner.updateClipTextAndVolume(trimmed, clipId, overlayText, subtitleText, volume)
    }

    fun prepareEditorPreview() {
        editorEngine.preparePreview(_editorTimeline.value)
    }

    fun saveEditorProject(folderId: String = "") {
        val state = _editorTimeline.value
        if (state.title.trim().length < 2) {
            _errorMessage.value = "Enter a project title (min 2 chars)."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val firstJobId = state.clips.firstOrNull { it.sourceJobId.isNotBlank() }?.sourceJobId.orEmpty()
            val res = VideoStudioRepository.saveProject(
                projectId = state.projectId.ifBlank { null },
                folderId = folderId,
                title = state.title.trim(),
                workflow = VideoWorkflow.TEXT_TO_VIDEO,
                providerId = "",
                jobId = firstJobId,
                storyboardId = _approvedStoryboardForGen.value?.storyboardId.orEmpty(),
                aspectRatio = state.aspectRatio,
                durationSeconds = (state.totalDurationMs / 1000L).toInt(),
                clipCount = state.clips.size,
                status = "EDITED"
            )
            _isBusy.value = false
            when (res) {
                is UmeApiResult.Success -> {
                    val saved = res.data
                    _editorTimeline.value = _editorTimeline.value.copy(projectId = saved.projectId)
                    _projects.value = listOf(saved) + _projects.value.filterNot { it.projectId == saved.projectId }
                    _statusMessage.value = "Project '${saved.title}' saved to My Video Projects."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun exportTimelineToGallery() {
        val timeline = _editorTimeline.value
        clearBannerMessages()
        editorEngine.exportTimelineToMp4(timeline) { fileRes ->
            fileRes.onSuccess { renderedFile ->
                _lastExportedFile.value = renderedFile
                viewModelScope.launch {
                    val saveRes = VideoStudioRepository.saveMp4ToDeviceGallery(
                        context = getApplication(),
                        sourceFile = renderedFile,
                        displayName = timeline.title
                    )
                    when (saveRes) {
                        is UmeApiResult.Success -> {
                            if (timeline.projectId.isNotBlank()) {
                                val rec = VideoStudioRepository.recordExport(
                                    projectId = timeline.projectId,
                                    idempotencyKey = "exp_${UUID.randomUUID()}"
                                )
                                if (rec is UmeApiResult.Success) {
                                    val (updatedProj, wallet) = rec.data
                                    _projects.value = _projects.value.map {
                                        if (it.projectId == updatedProj.projectId) updatedProj else it
                                    }
                                    _capabilities.value = _capabilities.value.copy(wallet = wallet)
                                    AuthManager.applyServerMonetizationSnapshot(wallet.availableCredits)
                                }
                            }
                            _statusMessage.value = "MP4 exported to device Movies/AIPro001 gallery!"
                        }
                        is UmeApiResult.Error -> _errorMessage.value = saveRes.message
                    }
                }
            }.onFailure { err ->
                _errorMessage.value = "Export failed: ${err.message ?: "codec error"}"
            }
        }
    }

    fun openProjectInPlayer(context: Context, project: VideoProject) {
        val controller = com.example.videoplayer.VideoPlaybackController.getInstance(context)
        val cached = project.jobId.takeIf { it.isNotBlank() }?.let { _cachedVideoFiles.value[it] }
        if (cached != null && cached.exists()) {
            controller.playVideo(
                com.example.videoplayer.VideoPlaybackRequest(
                    id = project.projectId,
                    title = project.title.ifBlank { "Video Project" },
                    subtitle = "${project.workflow.displayName} • ${project.aspectRatio}",
                    uriString = Uri.fromFile(cached).toString(),
                    mimeType = "video/mp4",
                    aspectRatioHint = project.aspectRatio,
                    sourceType = com.example.videoplayer.VideoSourceType.PROJECT_VIDEO
                )
            )
            return
        }
        val streamUrl = when {
            project.videoUrl.startsWith("http", ignoreCase = true) ||
                project.videoUrl.startsWith("file:", ignoreCase = true) ||
                project.videoUrl.startsWith("content:", ignoreCase = true) -> project.videoUrl
            project.jobId.isNotBlank() ->
                "${com.example.monetization.UmeBackendRepository.resolveFunctionsBaseUrl()}/vsDownloadVideoAsset?jobId=${Uri.encode(project.jobId)}"
            else -> ""
        }
        if (streamUrl.isBlank()) {
            _errorMessage.value = "This project does not have a playable video asset yet."
            return
        }
        controller.playVideo(
            com.example.videoplayer.VideoPlaybackRequest(
                id = project.projectId,
                title = project.title.ifBlank { "Video Project" },
                subtitle = "${project.workflow.displayName} • ${project.aspectRatio}",
                uriString = streamUrl,
                mimeType = "video/mp4",
                aspectRatioHint = project.aspectRatio,
                sourceType = com.example.videoplayer.VideoSourceType.PROJECT_VIDEO
            )
        )
    }

    // --- Tab 5: Library, Folders & Reporting ---

    fun downloadJobToGallery(job: VideoJob) {
        viewModelScope.launch {
            clearBannerMessages()
            _isBusy.value = true
            val cacheRes = VideoStudioRepository.downloadJobVideoToCache(getApplication(), job.jobId)
            if (cacheRes is UmeApiResult.Success) {
                val saveRes = VideoStudioRepository.saveMp4ToDeviceGallery(
                    context = getApplication(),
                    sourceFile = cacheRes.data,
                    displayName = job.prompt.take(36).ifBlank { job.jobId }
                )
                when (saveRes) {
                    is UmeApiResult.Success -> _statusMessage.value = "Downloaded MP4 saved to Movies/AIPro001!"
                    is UmeApiResult.Error -> _errorMessage.value = saveRes.message
                }
            } else if (cacheRes is UmeApiResult.Error) {
                _errorMessage.value = cacheRes.message
            }
            _isBusy.value = false
        }
    }

    fun renameOrMoveProject(project: VideoProject, newTitle: String, folderId: String) {
        viewModelScope.launch {
            val res = VideoStudioRepository.saveProject(
                projectId = project.projectId,
                folderId = folderId,
                title = newTitle.trim(),
                workflow = project.workflow,
                providerId = project.providerId,
                jobId = project.jobId,
                storyboardId = project.storyboardId,
                aspectRatio = project.aspectRatio,
                durationSeconds = project.durationSeconds,
                clipCount = project.clipCount,
                status = project.status
            )
            when (res) {
                is UmeApiResult.Success -> {
                    _projects.value = _projects.value.map {
                        if (it.projectId == project.projectId) res.data else it
                    }
                    _statusMessage.value = "Project updated."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.deleteProject(projectId)) {
                is UmeApiResult.Success -> {
                    _projects.value = _projects.value.filterNot { it.projectId == projectId }
                    _statusMessage.value = "Project deleted."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.createFolder(name.trim())) {
                is UmeApiResult.Success -> {
                    _folders.value = listOf(res.data) + _folders.value
                    _statusMessage.value = "Folder '${res.data.name}' created."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.deleteFolder(folderId)) {
                is UmeApiResult.Success -> {
                    _folders.value = _folders.value.filterNot { it.folderId == folderId }
                    _statusMessage.value = "Folder deleted."
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun submitContentReport(jobId: String, projectId: String, reason: String, details: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.reportContent(jobId, projectId, reason, details)) {
                is UmeApiResult.Success -> _statusMessage.value = "Content report submitted for moderator review."
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    // --- Admin Controls ---

    fun adminSaveProvider(
        providerId: String,
        type: String,
        displayName: String,
        enabled: Boolean,
        modelId: String,
        endpointOverride: String,
        priority: Int,
        apiKey: String?,
        projectId: String?,
        location: String?
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            when (
                val res = VideoStudioRepository.adminSaveProviderConfig(
                    providerId = providerId,
                    type = type,
                    displayName = displayName,
                    enabled = enabled,
                    modelId = modelId,
                    endpointOverride = endpointOverride,
                    priority = priority,
                    apiKey = apiKey?.takeIf { it.isNotBlank() },
                    projectId = projectId?.takeIf { it.isNotBlank() },
                    location = location?.takeIf { it.isNotBlank() }
                )
            ) {
                is UmeApiResult.Success -> {
                    _statusMessage.value = res.data
                    refreshAll()
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
            _isBusy.value = false
        }
    }

    fun adminResolveJob(jobId: String, action: String, reason: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.adminResolveJob(jobId, action, reason)) {
                is UmeApiResult.Success -> {
                    _statusMessage.value = "Updated job ${res.data.jobId} -> ${res.data.status}"
                    loadAdminDashboard()
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    fun adminResolveReport(reportId: String, status: String, reviewNotes: String) {
        viewModelScope.launch {
            when (val res = VideoStudioRepository.adminResolveReport(reportId, status, reviewNotes)) {
                is UmeApiResult.Success -> {
                    _statusMessage.value = "Report marked $status."
                    loadAdminDashboard()
                }
                is UmeApiResult.Error -> _errorMessage.value = res.message
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        deviceTts.release()
        editorEngine.releaseAll()
    }
}
