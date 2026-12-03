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
import java.io.File
import kotlin.math.roundToInt

@Composable
fun AiVoiceoverStudioTab(
    capabilities: VideoStudioCapabilitiesPayload,
    deviceTtsState: DeviceTtsDiscoveryState,
    lastVoiceoverFile: File?,
    isPlayingAudio: Boolean,
    isBusy: Boolean,
    onSynthesizeCloud: (text: String, voiceId: String, speed: Float, pitchSemitones: Float) -> Unit,
    onSynthesizeDevice: (text: String, option: DeviceVoiceOption, speed: Float, pitch: Float) -> Unit,
    onPlayPauseAudio: () -> Unit,
    onStopAudio: () -> Unit,
    onAttachToEditor: (label: String) -> Unit
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Cloud Studio TTS, 1 = On-Device Offline TTS
    var scriptText by remember { mutableStateOf("") }
    var speakingRate by remember { mutableFloatStateOf(1.0f) }
    var cloudPitchSemitones by remember { mutableFloatStateOf(0.0f) }
    var devicePitch by remember { mutableFloatStateOf(1.0f) }

    val cloudTts = capabilities.ttsProvider
    val cloudVoices = cloudTts?.voices.orEmpty()
    var selectedCloudVoice by remember(cloudVoices) {
        mutableStateOf(cloudVoices.firstOrNull())
    }

    val deviceVoices = deviceTtsState.availableVoices
    var selectedDeviceVoice by remember(deviceVoices) {
        mutableStateOf(deviceVoices.firstOrNull())
    }

    val ttsCost = capabilities.costs.voiceoverSynthesisCredits

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_voiceover_studio_tab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            VideoStudioCard {
                Text("AI Voiceover Studio", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = RoyalBlueDeep)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = modeTab == 0,
                        onClick = { modeTab = 0 },
                        label = { Text("Cloud Studio Voices ($ttsCost Cr)", fontSize = 11.sp) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = modeTab == 1,
                        onClick = { modeTab = 1 },
                        label = { Text("Device Offline Voices (Free)", fontSize = 11.sp) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    )
                }

                OutlinedTextField(
                    value = scriptText,
                    onValueChange = { scriptText = it },
                    label = { Text("Narration Script") },
                    placeholder = { Text("Enter voiceover script for your video...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voiceover_script_input")
                )

                Text(
                    text = "Speaking Speed: ${(speakingRate * 100).roundToInt() / 100.0}x",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = RoyalBlueDeep
                )
                Slider(
                    value = speakingRate,
                    onValueChange = { speakingRate = it },
                    valueRange = 0.6f..1.6f
                )

                if (modeTab == 0) {
                    Text(
                        text = "Pitch: ${cloudPitchSemitones.roundToInt()} semitones",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RoyalBlueDeep
                    )
                    Slider(
                        value = cloudPitchSemitones,
                        onValueChange = { cloudPitchSemitones = it },
                        valueRange = -6f..6f
                    )

                    if (cloudTts != null && (!cloudTts.configured || !cloudTts.enabled)) {
                        ProviderUnconfiguredNotice(
                            providerTitle = cloudTts.displayName,
                            missingRequirements = cloudTts.missingRequirements
                        )
                    }

                    Text("Accents (US / UK / Nigeria):", fontSize = 11.sp, color = TextSecondaryLight)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(cloudVoices, key = { it.voiceId }) { voice ->
                            FilterChip(
                                selected = selectedCloudVoice?.voiceId == voice.voiceId,
                                onClick = { selectedCloudVoice = voice },
                                label = { Text("${voice.regionLabel} • ${voice.displayName}", fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val v = selectedCloudVoice ?: return@Button
                            onSynthesizeCloud(scriptText.trim(), v.voiceId, speakingRate, cloudPitchSemitones)
                        },
                        enabled = !isBusy &&
                            (cloudTts?.enabled == true && cloudTts.configured) &&
                            selectedCloudVoice != null &&
                            scriptText.trim().length >= 2,
                        colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("synthesize_cloud_voiceover_btn")
                    ) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generate Cloud Studio Audio ($ttsCost Credits)", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        text = "Device Pitch: ${(devicePitch * 100).roundToInt() / 100.0}x",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = RoyalBlueDeep
                    )
                    Slider(
                        value = devicePitch,
                        onValueChange = { devicePitch = it },
                        valueRange = 0.6f..1.5f
                    )

                    if (deviceTtsState.missingAccents.isNotEmpty()) {
                        Text(
                            text = "Accents missing from this device TTS install: ${deviceTtsState.missingAccents.joinToString(", ")}",
                            fontSize = 11.sp,
                            color = GoldAccentDeep
                        )
                    }
                    if (deviceTtsState.error != null) {
                        Text(deviceTtsState.error, fontSize = 11.sp, color = RoseError)
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(deviceVoices, key = { it.voiceName }) { v ->
                            FilterChip(
                                selected = selectedDeviceVoice?.voiceName == v.voiceName,
                                onClick = { selectedDeviceVoice = v },
                                label = { Text(v.displayLabel, fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val v = selectedDeviceVoice ?: return@Button
                            onSynthesizeDevice(scriptText.trim(), v, speakingRate, devicePitch)
                        },
                        enabled = !isBusy && deviceTtsState.ready && selectedDeviceVoice != null && scriptText.trim().length >= 2,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("synthesize_device_voiceover_btn")
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Synthesize Offline Device Audio", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Synthesized Audio Playback + Editor Attach
        if (lastVoiceoverFile != null && lastVoiceoverFile.exists()) {
            item {
                VideoStudioCard(borderColor = EmeraldSuccess.copy(alpha = 0.55f)) {
                    Text(
                        text = "Ready Voiceover Track: ${lastVoiceoverFile.name}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = EmeraldSuccess
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { if (isPlayingAudio) onStopAudio() else onPlayPauseAudio() },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("voiceover_play_toggle_btn")
                        ) {
                            Icon(
                                if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = if (isPlayingAudio) "Stop playback" else "Play voiceover"
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isPlayingAudio) "Stop" else "Listen")
                        }

                        Button(
                            onClick = {
                                val label = if (modeTab == 0) {
                                    selectedCloudVoice?.displayName ?: "Cloud Voiceover"
                                } else {
                                    selectedDeviceVoice?.accentLabel ?: "Offline Voiceover"
                                }
                                onAttachToEditor(label)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("voiceover_attach_editor_btn")
                        ) {
                            Icon(Icons.Default.AddToQueue, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Attach to Video Editor", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
