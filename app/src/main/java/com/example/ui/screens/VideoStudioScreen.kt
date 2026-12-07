package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import com.example.data.admob.AdMobBanner
import com.example.monetization.UmePlanTier
import com.example.ui.screens.videostudio.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel
import com.example.videostudio.VideoStudioViewModel
import com.google.android.gms.ads.AdSize

private data class StudioSectionTab(
    val title: String,
    val icon: ImageVector,
    val tag: String
)

@androidx.annotation.OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
fun VideoStudioScreen(
    viewModel: ContentViewModel,
    initialStudioTab: Int = 0,
    onOpenSubscriptionPlans: () -> Unit = {}
) {
    val vsViewModel: VideoStudioViewModel = viewModel()
    val context = LocalContext.current

    val capabilities by vsViewModel.capabilities.collectAsState()
    val storyboards by vsViewModel.storyboards.collectAsState()
    val activeStoryboard by vsViewModel.activeStoryboard.collectAsState()
    val approvedStoryboard by vsViewModel.approvedStoryboardForGen.collectAsState()
    val jobs by vsViewModel.jobs.collectAsState()
    val projects by vsViewModel.projects.collectAsState()
    val folders by vsViewModel.folders.collectAsState()
    val timeline by vsViewModel.editorTimeline.collectAsState()
    val lastVoiceoverFile by vsViewModel.lastVoiceoverFile.collectAsState()
    val cachedFiles by vsViewModel.cachedVideoFiles.collectAsState()
    val lastExportedFile by vsViewModel.lastExportedFile.collectAsState()
    val isBusy by vsViewModel.isBusy.collectAsState()
    val statusMessage by vsViewModel.statusMessage.collectAsState()
    val errorMessage by vsViewModel.errorMessage.collectAsState()
    val requestedTab by vsViewModel.requestedTabIndex.collectAsState()

    val deviceTtsState by vsViewModel.deviceTts.discoveryState.collectAsState()
    val isPlayingAudio by vsViewModel.deviceTts.isPlayingAudio.collectAsState()

    val previewPlayer by vsViewModel.editorEngine.playerState.collectAsState()
    val isPlayingVideo by vsViewModel.editorEngine.isPlaying.collectAsState()
    val isExporting by vsViewModel.editorEngine.isExporting.collectAsState()
    val exportProgress by vsViewModel.editorEngine.exportProgress.collectAsState()
    val editorError by vsViewModel.editorEngine.editorError.collectAsState()

    val userPlanTier by viewModel.userPlanTier.collectAsState()

    val tabs = remember {
        listOf(
            StudioSectionTab("Generator", Icons.Default.MovieCreation, "tab_ai_video_generator"),
            StudioSectionTab("Director", Icons.Default.MovieFilter, "tab_ai_video_director"),
            StudioSectionTab("Voiceover", Icons.Default.RecordVoiceOver, "tab_ai_voiceover_studio"),
            StudioSectionTab("Editor", Icons.Default.VideoSettings, "tab_video_editor"),
            StudioSectionTab("Projects", Icons.Default.FolderSpecial, "tab_video_library")
        )
    }
    var selectedTab by remember(initialStudioTab) { mutableIntStateOf(initialStudioTab.coerceIn(0, 4)) }

    LaunchedEffect(requestedTab) {
        val req = requestedTab
        if (req != null) {
            selectedTab = req.coerceIn(0, 4)
            vsViewModel.consumeTabRequest()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightCanvasBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VideoStudioHeaderBar(
            credits = capabilities.wallet.availableCredits,
            planName = capabilities.planTier.displayName,
            dailyUsed = capabilities.dailyVideosUsed,
            dailyLimit = capabilities.dailyVideosLimit,
            onRefresh = { vsViewModel.refreshAll() }
        )

        VideoStudioStatusBanner(
            statusMessage = statusMessage,
            errorMessage = errorMessage,
            onDismiss = { vsViewModel.clearBannerMessages() }
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_studio_tab_row")
        ) {
            itemsIndexed(tabs) { idx, tab ->
                val isSelected = selectedTab == idx
                Surface(
                    color = if (isSelected) VibrantPurple else Color.White,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { selectedTab = idx }
                        .testTag(tab.tag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = if (isSelected) Color.White else RoyalBlueDeep,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tab.title,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (isSelected) Color.White else RoyalBlueDeep
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (selectedTab) {
                0 -> AiVideoGeneratorTab(
                    capabilities = capabilities,
                    approvedStoryboard = approvedStoryboard,
                    jobs = jobs,
                    cachedVideoFiles = cachedFiles,
                    isBusy = isBusy,
                    onClearStoryboard = { vsViewModel.clearAttachedStoryboard() },
                    onGenerateJob = { prov, wf, prompt, style, motion, ratio, res, dur, details, refUri ->
                        vsViewModel.startVideoGeneration(
                            context = context,
                            providerId = prov,
                            workflow = wf,
                            prompt = prompt,
                            style = style,
                            cameraMotion = motion,
                            aspectRatio = ratio,
                            resolution = res,
                            durationSeconds = dur,
                            productDetails = details,
                            referenceImageUri = refUri
                        )
                    },
                    onCancelJob = { vsViewModel.cancelJob(it) },
                    onDownloadJobAsset = { vsViewModel.downloadJobAssetToCache(it.jobId) },
                    onOpenJobInEditor = { vsViewModel.openJobInEditor(it) },
                    onSaveToGallery = { vsViewModel.downloadJobToGallery(it) },
                    onReportJob = { jobId, reason, details ->
                        vsViewModel.submitContentReport(jobId, "", reason, details)
                    },
                    onOpenSubscriptionPlans = onOpenSubscriptionPlans
                )
                1 -> AiVideoDirectorTab(
                    capabilities = capabilities,
                    activeStoryboard = activeStoryboard,
                    storyboards = storyboards,
                    isBusy = isBusy,
                    onGenerateStoryboard = { wf, idea, details, aud, tone, count, ratio ->
                        vsViewModel.generateStoryboard(wf, idea, details, aud, tone, count, ratio)
                    },
                    onSelectStoryboard = { vsViewModel.selectStoryboardForEditing(it) },
                    onSaveEdits = { vsViewModel.saveStoryboardEdits(it) },
                    onApproveAndSend = { vsViewModel.approveAndSendToGenerator(it) },
                    onOpenSubscriptionPlans = onOpenSubscriptionPlans
                )
                2 -> AiVoiceoverStudioTab(
                    capabilities = capabilities,
                    deviceTtsState = deviceTtsState,
                    lastVoiceoverFile = lastVoiceoverFile,
                    isPlayingAudio = isPlayingAudio,
                    isBusy = isBusy,
                    onSynthesizeCloud = { txt, voiceId, spd, pitch ->
                        vsViewModel.synthesizeCloudVoiceover(txt, voiceId, spd, pitch)
                    },
                    onSynthesizeDevice = { txt, opt, spd, pitch ->
                        vsViewModel.synthesizeDeviceVoiceover(txt, opt, spd, pitch)
                    },
                    onPlayPauseAudio = { vsViewModel.playLastVoiceover() },
                    onStopAudio = { vsViewModel.deviceTts.stopAudioPlayback() },
                    onAttachToEditor = { vsViewModel.attachLastVoiceoverToEditor(it) }
                )
                3 -> VideoEditorTab(
                    timeline = timeline,
                    completedJobs = jobs.filter { it.isCompleted },
                    folders = folders,
                    previewPlayer = previewPlayer,
                    isPlaying = isPlayingVideo,
                    isExporting = isExporting,
                    exportProgress = exportProgress,
                    editorError = editorError,
                    onAddJobClip = { vsViewModel.openJobInEditor(it) },
                    onAddLocalMedia = { vsViewModel.addLocalMediaToEditor(it) },
                    onSetBackgroundAudio = { uri, label -> vsViewModel.setBackgroundAudio(uri, label) },
                    onUpdateMeta = { title, ov, subs, vVol, bVol ->
                        vsViewModel.updateTimelineMeta(title, ov, subs, vVol, bVol)
                    },
                    onMoveClip = { from, to -> vsViewModel.moveClip(from, to) },
                    onRemoveClip = { vsViewModel.removeClip(it) },
                    onUpdateClip = { cid, st, en, ov, sub, vol ->
                        vsViewModel.updateClipEdits(cid, st, en, ov, sub, vol)
                    },
                    onPreparePreview = { vsViewModel.prepareEditorPreview() },
                    onTogglePlay = { vsViewModel.editorEngine.togglePlayPause() },
                    onSaveProject = { vsViewModel.saveEditorProject(it) },
                    onExportMp4 = { vsViewModel.exportTimelineToGallery() },
                    onCancelExport = { vsViewModel.editorEngine.cancelExport() },
                    lastExportedFile = lastExportedFile,
                    onPlayExportedVideo = { file ->
                        com.example.videoplayer.VideoPlaybackController.getInstance(context).playVideo(
                            com.example.videoplayer.VideoPlaybackRequest(
                                id = file.absolutePath,
                                title = timeline.title.ifBlank { "Exported Video" },
                                subtitle = "Exported MP4 • ExoPlayer",
                                uriString = android.net.Uri.fromFile(file).toString(),
                                mimeType = "video/mp4",
                                aspectRatioHint = timeline.aspectRatio,
                                sourceType = com.example.videoplayer.VideoSourceType.EDITOR_EXPORT
                            )
                        )
                    }
                )
                else -> VideoLibraryTab(
                    projects = projects,
                    folders = folders,
                    jobs = jobs,
                    onCreateFolder = { vsViewModel.createFolder(it) },
                    onDeleteFolder = { vsViewModel.deleteFolder(it) },
                    onRenameOrMoveProject = { p, title, fld ->
                        vsViewModel.renameOrMoveProject(p, title, fld)
                    },
                    onOpenInEditor = { vsViewModel.openProjectInEditor(it) },
                    onDownloadJobGallery = { vsViewModel.downloadJobToGallery(it) },
                    onDeleteProject = { vsViewModel.deleteProject(it) },
                    onReportProject = { jobId, projectId, reason, details ->
                        vsViewModel.submitContentReport(jobId, projectId, reason, details)
                    },
                    onPlayProject = { project -> vsViewModel.openProjectInPlayer(context, project) }
                )
            }
        }

        if (UmePlanTier.fromString(userPlanTier).effectiveRank < 3) {
            AdMobBanner(
                adSize = AdSize.BANNER,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
