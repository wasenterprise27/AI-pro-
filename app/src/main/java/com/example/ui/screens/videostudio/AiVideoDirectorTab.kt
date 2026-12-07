package com.example.ui.screens.videostudio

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.videostudio.*

@Composable
fun AiVideoDirectorTab(
    capabilities: VideoStudioCapabilitiesPayload,
    activeStoryboard: VideoStoryboard?,
    storyboards: List<VideoStoryboard>,
    isBusy: Boolean,
    onGenerateStoryboard: (
        workflow: VideoWorkflow,
        ideaOrScript: String,
        productDetails: String,
        targetAudience: String,
        tone: String,
        sceneCount: Int,
        aspectRatio: String
    ) -> Unit,
    onSelectStoryboard: (VideoStoryboard) -> Unit,
    onSaveEdits: (VideoStoryboard) -> Unit,
    onApproveAndSend: (String) -> Unit,
    onOpenSubscriptionPlans: () -> Unit = {}
) {
    val isDirectorUnlocked = capabilities.videoDirectorUnlocked ||
        capabilities.planTier.supportsVideoDirector ||
        capabilities.isAdmin
    var selectedWorkflow by remember { mutableStateOf(VideoWorkflow.ADVERTISEMENT_TO_VIDEO) }
    var ideaOrScript by remember { mutableStateOf("") }
    var productDetails by remember { mutableStateOf("") }
    var targetAudience by remember { mutableStateOf("TikTok & Reels Buyers") }
    var tone by remember { mutableStateOf("Cinematic & High-Converting") }
    var sceneCount by remember { mutableIntStateOf(4) }
    var aspectRatio by remember { mutableStateOf("9:16") }

    // Editable state mirrors activeStoryboard
    var editTitle by remember(activeStoryboard?.storyboardId, activeStoryboard?.updatedAtMs) {
        mutableStateOf(activeStoryboard?.title.orEmpty())
    }
    var editStoryline by remember(activeStoryboard?.storyboardId, activeStoryboard?.updatedAtMs) {
        mutableStateOf(activeStoryboard?.storyline.orEmpty())
    }
    var editScreenplay by remember(activeStoryboard?.storyboardId, activeStoryboard?.updatedAtMs) {
        mutableStateOf(activeStoryboard?.screenplay.orEmpty())
    }
    var editCharacterBible by remember(activeStoryboard?.storyboardId, activeStoryboard?.updatedAtMs) {
        mutableStateOf(activeStoryboard?.characterBible.orEmpty())
    }
    var editConsistency by remember(activeStoryboard?.storyboardId, activeStoryboard?.updatedAtMs) {
        mutableStateOf(activeStoryboard?.visualConsistencyGuide.orEmpty())
    }
    var editableScenes by remember(activeStoryboard?.storyboardId, activeStoryboard?.updatedAtMs) {
        mutableStateOf(activeStoryboard?.scenes.orEmpty())
    }

    val directorCost = capabilities.costs.storyboardDirectorCredits

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_video_director_tab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (!isDirectorUnlocked) {
            item {
                VideoStudioCard(borderColor = EmeraldSuccess.copy(alpha = 0.6f)) {
                    Column(
                        modifier = Modifier.testTag("video_director_upgrade_gate_card"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                            Text(
                                text = "AI Video Director Locked — Premium (\$10/mo USD)",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = RoyalBlueDeep
                            )
                        }
                        Text(
                            text = "Full AI Video Director scene planning, screenplay continuity, and priority processing unlock exclusively on the Premium Plan (\$10/month USD).",
                            fontSize = 12.sp,
                            color = TextSecondaryLight
                        )
                        Button(
                            onClick = onOpenSubscriptionPlans,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("video_director_upgrade_btn")
                        ) {
                            Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Upgrade to Premium (\$10/mo USD)", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (capabilities.priorityProcessing) {
            item {
                Surface(
                    color = EmeraldSuccess.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Priority Director Queue Active",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSuccess
                        )
                    }
                }
            }
        }

        if (!capabilities.directorConfigured) {
            item {
                ProviderUnconfiguredNotice(
                    providerTitle = "Gemini AI Video Director",
                    missingRequirements = capabilities.directorMissingRequirements.ifEmpty {
                        listOf("Server GEMINI_API_KEY is not set in Cloud Functions or Admin Provider Secrets.")
                    }
                )
            }
        }

        // Storyboard Brief Card
        item {
            VideoStudioCard {
                Text(
                    text = "AI Video Director ($directorCost Credits)",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = RoyalBlueDeep
                )
                Text(
                    text = "Plans structured storyline, screenplay, camera angles, lighting, voiceover dialogue, subtitles & music cues before you spend video credits.",
                    fontSize = 12.sp,
                    color = TextSecondaryLight
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(VideoWorkflow.entries) { wf ->
                        FilterChip(
                            selected = selectedWorkflow == wf,
                            onClick = { selectedWorkflow = wf },
                            label = { Text(wf.displayName, fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = ideaOrScript,
                    onValueChange = { ideaOrScript = it },
                    label = { Text("Concept, Script, or Story Idea") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("director_idea_input")
                )
                OutlinedTextField(
                    value = productDetails,
                    onValueChange = { productDetails = it },
                    label = { Text("Optional Product / Offer Highlights") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetAudience,
                        onValueChange = { targetAudience = it },
                        label = { Text("Audience") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tone,
                        onValueChange = { tone = it },
                        label = { Text("Tone") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Scenes: $sceneCount", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RoyalBlueDeep)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(2, 4, 6).forEach { count ->
                            FilterChip(
                                selected = sceneCount == count,
                                onClick = { sceneCount = count },
                                label = { Text("$count", fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("9:16", "16:9").forEach { r ->
                            FilterChip(
                                selected = aspectRatio == r,
                                onClick = { aspectRatio = r },
                                label = { Text(r, fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = {
                        onGenerateStoryboard(
                            selectedWorkflow,
                            ideaOrScript.trim(),
                            productDetails.trim(),
                            targetAudience.trim(),
                            tone.trim(),
                            sceneCount,
                            aspectRatio
                        )
                    },
                    enabled = isDirectorUnlocked && !isBusy && capabilities.directorConfigured && ideaOrScript.trim().length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("director_generate_storyboard_btn")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Direct Storyboard & Scenes ($directorCost Credits)", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Saved Storyboards Switcher
        if (storyboards.isNotEmpty()) {
            item {
                Text("Saved Storyboards (${storyboards.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoyalBlueDeep)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(storyboards, key = { it.storyboardId }) { sb ->
                        FilterChip(
                            selected = activeStoryboard?.storyboardId == sb.storyboardId,
                            onClick = { onSelectStoryboard(sb) },
                            label = {
                                val badge = if (sb.isApproved) "✓" else "Draft"
                                Text("${sb.title.take(18)} ($badge)", fontSize = 11.sp)
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        // Active Editable Storyboard + Mandatory Approval Gate
        if (activeStoryboard != null) {
            item {
                VideoStudioCard(
                    borderColor = if (activeStoryboard.isApproved) EmeraldSuccess else VibrantPurple.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Storyboard Blueprint", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = RoyalBlueDeep)
                        Surface(
                            color = (if (activeStoryboard.isApproved) EmeraldSuccess else AmberWarning).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = activeStoryboard.status,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeStoryboard.isApproved) EmeraldSuccess else GoldAccentDeep,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Production Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editStoryline,
                        onValueChange = { editStoryline = it },
                        label = { Text("Storyline Overview") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editScreenplay,
                        onValueChange = { editScreenplay = it },
                        label = { Text("Screenplay") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editCharacterBible,
                        onValueChange = { editCharacterBible = it },
                        label = { Text("Character & Subject Continuity Bible") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editConsistency,
                        onValueChange = { editConsistency = it },
                        label = { Text("Visual Consistency & Lighting Guide") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Music & SFX Suggestion: ${activeStoryboard.suggestedMusicAndSfx}",
                        fontSize = 11.sp,
                        color = TextSecondaryLight
                    )
                }
            }

            items(editableScenes.size) { index ->
                val scene = editableScenes[index]
                VideoStudioCard {
                    Text(
                        text = "Scene ${scene.sceneNumber} • ${scene.durationSeconds}s • ${scene.cameraAngle} / ${scene.cameraMovement}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = VibrantPurple
                    )
                    Text("Lighting: ${scene.lighting} | Env: ${scene.environment}", fontSize = 11.sp, color = TextSecondaryLight)
                    OutlinedTextField(
                        value = scene.visualPrompt,
                        onValueChange = { newVal ->
                            editableScenes = editableScenes.toMutableList().also {
                                it[index] = scene.copy(visualPrompt = newVal)
                            }
                        },
                        label = { Text("Editable Visual Shot Prompt") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = scene.narration,
                        onValueChange = { newVal ->
                            editableScenes = editableScenes.toMutableList().also {
                                it[index] = scene.copy(narration = newVal)
                            }
                        },
                        label = { Text("Narration / Dialogue") },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Subtitles: ${scene.subtitles} • SFX: ${scene.sfxCue}", fontSize = 11.sp, color = TextSecondaryLight)
                }
            }

            item {
                VideoStudioCard {
                    Text(
                        text = "Save edits as Draft, then explicitly Approve before sending to AI Video Generator.",
                        fontSize = 11.sp,
                        color = TextSecondaryLight
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onSaveEdits(
                                    activeStoryboard.copy(
                                        title = editTitle.trim(),
                                        storyline = editStoryline.trim(),
                                        screenplay = editScreenplay.trim(),
                                        characterBible = editCharacterBible.trim(),
                                        visualConsistencyGuide = editConsistency.trim(),
                                        scenes = editableScenes
                                    )
                                )
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("director_save_draft_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Edits", fontSize = 12.sp)
                        }

                        Button(
                            onClick = { onApproveAndSend(activeStoryboard.storyboardId) },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("director_approve_send_btn")
                        ) {
                            Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Approve & Send", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
