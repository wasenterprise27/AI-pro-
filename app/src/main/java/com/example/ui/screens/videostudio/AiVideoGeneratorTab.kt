package com.example.ui.screens.videostudio

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.videostudio.*
import java.io.File

@Composable
fun AiVideoGeneratorTab(
    capabilities: VideoStudioCapabilitiesPayload,
    approvedStoryboard: VideoStoryboard?,
    jobs: List<VideoJob>,
    cachedVideoFiles: Map<String, File>,
    isBusy: Boolean,
    onClearStoryboard: () -> Unit,
    onGenerateJob: (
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
    ) -> Unit,
    onCancelJob: (String) -> Unit,
    onDownloadJobAsset: (VideoJob) -> Unit,
    onOpenJobInEditor: (VideoJob) -> Unit,
    onSaveToGallery: (VideoJob) -> Unit,
    onReportJob: (jobId: String, reason: String, details: String) -> Unit,
    onOpenSubscriptionPlans: () -> Unit = {}
) {
    val context = LocalContext.current
    val providers = capabilities.providers
    val isGeneratorUnlocked = capabilities.videoGeneratorUnlocked ||
        capabilities.planTier.supportsVideoGenerator ||
        capabilities.isAdmin

    var selectedProviderId by remember(providers) {
        mutableStateOf(
            providers.firstOrNull { it.enabled && it.configured }?.providerId
                ?: providers.firstOrNull()?.providerId
                ?: "google_veo_gemini"
        )
    }
    val selectedProvider = providers.firstOrNull { it.providerId == selectedProviderId } ?: providers.firstOrNull()

    var selectedWorkflow by remember(approvedStoryboard) {
        mutableStateOf(approvedStoryboard?.workflow ?: VideoWorkflow.TEXT_TO_VIDEO)
    }
    var promptText by remember(approvedStoryboard) {
        mutableStateOf(
            approvedStoryboard?.let { sb ->
                sb.scenes.firstOrNull()?.visualPrompt?.ifBlank { sb.storyline } ?: sb.storyline
            }.orEmpty()
        )
    }
    var productDetails by remember { mutableStateOf("") }
    var referenceImageUri by remember { mutableStateOf<Uri?>(null) }

    val availableDurations = selectedProvider?.supportedDurationsSeconds?.takeIf { it.isNotEmpty() } ?: listOf(5, 8)
    var durationSeconds by remember(selectedProvider?.providerId) {
        mutableIntStateOf(availableDurations.firstOrNull() ?: 5)
    }
    val availableRatios = selectedProvider?.supportedAspectRatios?.takeIf { it.isNotEmpty() } ?: listOf("9:16", "16:9")
    var aspectRatio by remember(selectedProvider?.providerId) {
        mutableStateOf(availableRatios.firstOrNull() ?: "9:16")
    }
    val availableResolutions = selectedProvider?.supportedResolutions?.takeIf { it.isNotEmpty() } ?: listOf("hd")
    var resolution by remember(selectedProvider?.providerId) {
        mutableStateOf(availableResolutions.firstOrNull() ?: "hd")
    }
    val availableStyles = selectedProvider?.supportedStyles?.takeIf { it.isNotEmpty() } ?: listOf("Cinematic Realism")
    var style by remember(selectedProvider?.providerId, approvedStoryboard) {
        mutableStateOf(approvedStoryboard?.recommendedStyle?.takeIf { it in availableStyles } ?: availableStyles.first())
    }
    val availableMotions = selectedProvider?.supportedCameraMotions?.takeIf { it.isNotEmpty() } ?: listOf("Smooth Tracking")
    var cameraMotion by remember(selectedProvider?.providerId) {
        mutableStateOf(availableMotions.first())
    }

    var reportJobId by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) referenceImageUri = uri
    }

    val deviceVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            com.example.videoplayer.VideoPlaybackController.getInstance(context).playVideo(
                com.example.videoplayer.VideoPlaybackRequest(
                    id = uri.toString(),
                    title = uri.lastPathSegment?.take(48) ?: "Device Video",
                    subtitle = "Local Video • ExoPlayer / PiP",
                    uriString = uri.toString(),
                    aspectRatioHint = "16:9",
                    sourceType = com.example.videoplayer.VideoSourceType.DEVICE_PICKED
                ),
                openModal = true,
                autoPlay = true
            )
        }
    }

    val estimatedCost = VideoStudioLogic.costForWorkflow(capabilities.costs, selectedWorkflow)
    val (canSubmit, validationHint) = VideoStudioLogic.canStartGeneration(
        capability = selectedProvider,
        workflow = selectedWorkflow,
        storyboard = approvedStoryboard,
        hasReferenceImage = referenceImageUri != null
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_video_generator_tab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (!isGeneratorUnlocked) {
            item {
                VideoStudioCard(borderColor = IndigoPrimary.copy(alpha = 0.55f)) {
                    Column(
                        modifier = Modifier.testTag("video_gen_upgrade_gate_card"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = IndigoPrimary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "AI Video Generator Locked — Standard (\$5/mo USD) Required",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = RoyalBlueDeep
                            )
                        }
                        Text(
                            text = "AI video generation is unlocked with the Standard Plan (\$5/month USD) or Premium Plan (\$10/month USD with priority processing).",
                            fontSize = 12.sp,
                            color = TextSecondaryLight
                        )
                        Button(
                            onClick = onOpenSubscriptionPlans,
                            colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("video_gen_upgrade_btn")
                        ) {
                            Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Upgrade to Standard (\$5/mo USD)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (capabilities.priorityProcessing) {
            item {
                Surface(
                    color = EmeraldSuccess.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_priority_queue_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Priority Processing Active (${capabilities.planTier.displayName} \$10/mo Plan)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSuccess
                        )
                    }
                }
            }
        }

        item {
            VideoStudioCard(borderColor = ElectricBlue.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Media3 Video Player (PiP & Background)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RoyalBlueDeep
                        )
                        Text(
                            text = "Play any MP4 from your device in Fullscreen, Floating PiP, or Background mode.",
                            fontSize = 11.sp,
                            color = TextSecondaryLight
                        )
                    }
                    Button(
                        onClick = {
                            deviceVideoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pick_device_video_player_btn")
                    ) {
                        Icon(Icons.Default.PlayCircleFilled, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play Video", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (approvedStoryboard != null) {
            item {
                VideoStudioCard(borderColor = EmeraldSuccess.copy(alpha = 0.6f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Director Storyboard Attached (Approved)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = EmeraldSuccess
                            )
                            Text(
                                text = "${approvedStoryboard.title} (${approvedStoryboard.scenes.size} scenes)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = RoyalBlueDeep
                            )
                        }
                        TextButton(onClick = onClearStoryboard, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Text("Detach")
                        }
                    }
                }
            }
        }

        // Provider Selector & Real Configuration Status
        item {
            VideoStudioCard {
                Text("1. Video Provider Engine", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = RoyalBlueDeep)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(providers) { p ->
                        val selected = p.providerId == selectedProvider?.providerId
                        FilterChip(
                            selected = selected,
                            onClick = { selectedProviderId = p.providerId },
                            label = {
                                val badge = if (p.configured && p.enabled) "Ready" else if (!p.enabled) "Disabled" else "Needs Key"
                                Text("${p.displayName} ($badge)", fontSize = 11.sp)
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                if (selectedProvider != null) {
                    if (!selectedProvider.configured || !selectedProvider.enabled) {
                        ProviderUnconfiguredNotice(
                            providerTitle = selectedProvider.displayName,
                            missingRequirements = selectedProvider.missingRequirements
                        )
                    } else if (selectedProvider.durationConstraintNote.isNotBlank()) {
                        Text(
                            text = selectedProvider.durationConstraintNote,
                            fontSize = 11.sp,
                            color = TextSecondaryLight
                        )
                    }
                }
            }
        }

        // Workflow Selector
        item {
            VideoStudioCard {
                Text("2. Video Creation Workflow ($estimatedCost Credits)", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = RoyalBlueDeep)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(VideoWorkflow.entries) { wf ->
                        val supported = selectedProvider == null || wf in selectedProvider.supportedWorkflows
                        FilterChip(
                            selected = selectedWorkflow == wf,
                            enabled = supported,
                            onClick = { selectedWorkflow = wf },
                            label = { Text(wf.displayName, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Text(
                    text = selectedWorkflow.description,
                    fontSize = 12.sp,
                    color = TextSecondaryLight
                )

                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    label = {
                        Text(
                            when (selectedWorkflow) {
                                VideoWorkflow.SCRIPT_TO_VIDEO -> "Paste Spoken Script or Visual Action"
                                VideoWorkflow.STORY_TO_VIDEO -> "Describe Story Scene & Characters"
                                else -> "Video Prompt (Subject, Action, Setting)"
                            }
                        )
                    },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_gen_prompt_input")
                )

                if (selectedWorkflow == VideoWorkflow.PRODUCT_TO_VIDEO || selectedWorkflow == VideoWorkflow.ADVERTISEMENT_TO_VIDEO) {
                    OutlinedTextField(
                        value = productDetails,
                        onValueChange = { productDetails = it },
                        label = { Text("Product Details, Key Benefit & CTA") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (selectedWorkflow.requiresReferenceImage || selectedWorkflow == VideoWorkflow.PRODUCT_TO_VIDEO) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pick_reference_image_btn")
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (referenceImageUri == null) "Pick Reference Photo" else "Change Photo")
                        }
                        if (referenceImageUri != null) {
                            Text("Photo attached", fontSize = 12.sp, color = EmeraldSuccess, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { referenceImageUri = null }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = RoseError)
                            }
                        }
                    }
                }
            }
        }

        // Real Supported Parameters Only
        item {
            VideoStudioCard {
                Text("3. Clip Parameters (Provider Verified)", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = RoyalBlueDeep)

                Text("Clip Duration (Combine multiple clips in Editor for longer videos):", fontSize = 11.sp, color = TextSecondaryLight)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableDurations) { sec ->
                        FilterChip(
                            selected = durationSeconds == sec,
                            onClick = { durationSeconds = sec },
                            label = { Text("${sec}s clip", fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Text("Aspect Ratio & Resolution:", fontSize = 11.sp, color = TextSecondaryLight)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableRatios) { r ->
                        FilterChip(
                            selected = aspectRatio == r,
                            onClick = { aspectRatio = r },
                            label = { Text(r, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    items(availableResolutions) { res ->
                        FilterChip(
                            selected = resolution == res,
                            onClick = { resolution = res },
                            label = { Text(res.uppercase(), fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Text("Visual Style:", fontSize = 11.sp, color = TextSecondaryLight)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableStyles) { st ->
                        FilterChip(
                            selected = style == st,
                            onClick = { style = st },
                            label = { Text(st, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Text("Camera Motion:", fontSize = 11.sp, color = TextSecondaryLight)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableMotions) { cm ->
                        FilterChip(
                            selected = cameraMotion == cm,
                            onClick = { cameraMotion = cm },
                            label = { Text(cm, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                if (validationHint != null) {
                    Text(validationHint, fontSize = 11.sp, color = RoseError, fontWeight = FontWeight.Medium)
                }

                Button(
                    onClick = {
                        val provId = selectedProvider?.providerId ?: return@Button
                        onGenerateJob(
                            provId,
                            selectedWorkflow,
                            promptText.trim(),
                            style,
                            cameraMotion,
                            aspectRatio,
                            resolution,
                            durationSeconds,
                            productDetails.trim(),
                            referenceImageUri
                        )
                    },
                    enabled = isGeneratorUnlocked && !isBusy && canSubmit && promptText.trim().length >= 4,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VibrantPurple,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("start_video_generation_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Submitting Job...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generate Video Clip • $estimatedCost Credits", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Server Async Job Queue & Outputs
        if (jobs.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Render Jobs (${jobs.size})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalBlueDeep,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(jobs, key = { it.jobId }) { job ->
                VideoJobResultCard(
                    job = job,
                    cachedFile = cachedVideoFiles[job.jobId],
                    onCancel = { onCancelJob(job.jobId) },
                    onLoadVideo = { onDownloadJobAsset(job) },
                    onOpenEditor = { onOpenJobInEditor(job) },
                    onSaveGallery = { onSaveToGallery(job) },
                    onReport = { reportJobId = job.jobId }
                )
            }
        }
    }

    reportJobId?.let { targetJobId ->
        ReportContentDialog(
            jobId = targetJobId,
            projectId = "",
            onDismiss = { reportJobId = null },
            onSubmit = { reason, details ->
                onReportJob(targetJobId, reason, details)
                reportJobId = null
            }
        )
    }
}

@Composable
private fun VideoJobResultCard(
    job: VideoJob,
    cachedFile: File?,
    onCancel: () -> Unit,
    onLoadVideo: () -> Unit,
    onOpenEditor: () -> Unit,
    onSaveGallery: () -> Unit,
    onReport: () -> Unit
) {
    val badgeColor = when (job.status) {
        "COMPLETED" -> EmeraldSuccess
        "FAILED", "MODERATION_BLOCKED", "CANCELLED" -> RoseError
        else -> ElectricBlue
    }
    VideoStudioCard(borderColor = badgeColor.copy(alpha = 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${job.workflow.displayName} • ${job.durationSeconds}s ${job.aspectRatio}",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = RoyalBlueDeep,
                modifier = Modifier.weight(1f)
            )
            Surface(color = badgeColor.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                Text(
                    text = "${job.status} (${job.creditStatus})",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Text(job.prompt, fontSize = 12.sp, color = TextSecondaryLight, maxLines = 2)

        if (job.isActive) {
            LinearProgressIndicator(
                progress = { (job.progressPercent.coerceIn(5, 95)) / 100f },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Server status: ${job.progressPercent}% (${job.creditCost} credits held)", fontSize = 11.sp, color = TextSecondaryLight)
                TextButton(onClick = onCancel, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Text("Cancel & Refund", color = RoseError, fontSize = 12.sp)
                }
            }
        } else if (job.errorMessage.isNotBlank()) {
            Text(job.errorMessage, fontSize = 11.sp, color = RoseError)
        }

        if (job.isCompleted) {
            if (cachedFile != null && cachedFile.exists()) {
                LocalMp4VideoPlayer(
                    videoFile = cachedFile,
                    title = job.prompt.take(48).ifBlank { "AI Video Clip" },
                    aspectRatioHint = job.aspectRatio
                )
            } else {
                OutlinedButton(
                    onClick = onLoadVideo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load Video Clip Preview")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenEditor,
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.VideoSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Open in Editor", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onSaveGallery,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save MP4", fontSize = 11.sp)
                }
                IconButton(
                    onClick = onReport,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Flag, contentDescription = "Report generated video", tint = TextSecondaryLight)
                }
            }
        }
    }
}
