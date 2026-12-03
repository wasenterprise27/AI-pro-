package com.example.ui.screens.videostudio

import androidx.compose.foundation.layout.*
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
import com.example.monetization.UmeMonetizationConfig
import com.example.ui.theme.*
import com.example.videostudio.*

@Composable
fun VideoStudioAdminSection(
    dashboard: VideoAdminDashboardData?,
    currentConfig: UmeMonetizationConfig,
    onRefresh: () -> Unit,
    onSaveCostsConfig: (UmeMonetizationConfig) -> Unit,
    onSaveProvider: (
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
    ) -> Unit,
    onResolveJob: (jobId: String, action: String, reason: String) -> Unit,
    onResolveReport: (reportId: String, status: String, reviewNotes: String) -> Unit
) {
    val costs = currentConfig.videoStudioCosts
    var textCost by remember(costs) { mutableStateOf(costs.textToVideoCredits.toString()) }
    var imageCost by remember(costs) { mutableStateOf(costs.imageToVideoCredits.toString()) }
    var adCost by remember(costs) { mutableStateOf(costs.advertisementToVideoCredits.toString()) }
    var directorCost by remember(costs) { mutableStateOf(costs.storyboardDirectorCredits.toString()) }
    var ttsCost by remember(costs) { mutableStateOf(costs.voiceoverSynthesisCredits.toString()) }
    var freeVideoLimit by remember(costs) { mutableStateOf(costs.freeDailyVideoLimit.toString()) }
    var proVideoLimit by remember(costs) { mutableStateOf(costs.proDailyVideoLimit.toString()) }
    var bizVideoLimit by remember(costs) { mutableStateOf(costs.businessDailyVideoLimit.toString()) }

    var editingProvider by remember { mutableStateOf<VideoProviderAdminStatus?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("video_studio_admin_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        VideoStudioCard(borderColor = VibrantPurple.copy(alpha = 0.4f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("AI Video Studio Controls", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = VibrantPurple)
                TextButton(onClick = onRefresh) { Text("Refresh Stats") }
            }

            // Provider API Key & Model Config List
            Text("Video & TTS Providers (Keys stored strictly server-side)", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RoyalBlueDeep)
            val providers = dashboard?.providerStatuses.orEmpty()
            if (providers.isEmpty()) {
                Text("Tap 'Refresh Stats' to load provider configurations.", fontSize = 11.sp, color = TextSecondaryLight)
            } else {
                providers.forEach { p ->
                    Surface(
                        color = LightCanvasBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${p.displayName} (${p.modelId})", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = RoyalBlueDeep)
                                Text(
                                    text = "${if (p.enabled) "Enabled" else "Disabled"} • Key: ${p.maskedKeyHint}",
                                    fontSize = 11.sp,
                                    color = if (p.configured) EmeraldSuccess else AmberWarning
                                )
                            }
                            OutlinedButton(
                                onClick = { editingProvider = p },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Configure", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Video Credit Costs & Tier Daily Limits
        VideoStudioCard {
            Text("Video Credit Costs & Daily Limits", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoyalBlueDeep)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = textCost, onValueChange = { textCost = it }, label = { Text("Text-Video Cr") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = imageCost, onValueChange = { imageCost = it }, label = { Text("Img/Script Cr") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = adCost, onValueChange = { adCost = it }, label = { Text("Ad-Video Cr") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = directorCost, onValueChange = { directorCost = it }, label = { Text("Director Cr") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = ttsCost, onValueChange = { ttsCost = it }, label = { Text("Cloud TTS Cr") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = freeVideoLimit, onValueChange = { freeVideoLimit = it }, label = { Text("Free/day") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = proVideoLimit, onValueChange = { proVideoLimit = it }, label = { Text("Pro/day") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = bizVideoLimit, onValueChange = { bizVideoLimit = it }, label = { Text("Biz/day") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Button(
                onClick = {
                    val img = imageCost.toIntOrNull()?.coerceIn(1, 500) ?: costs.imageToVideoCredits
                    onSaveCostsConfig(
                        currentConfig.copy(
                            videoStudioCosts = costs.copy(
                                textToVideoCredits = textCost.toIntOrNull()?.coerceIn(1, 500) ?: costs.textToVideoCredits,
                                imageToVideoCredits = img,
                                scriptToVideoCredits = img,
                                productToVideoCredits = img,
                                storyToVideoCredits = img,
                                advertisementToVideoCredits = adCost.toIntOrNull()?.coerceIn(1, 500) ?: costs.advertisementToVideoCredits,
                                storyboardDirectorCredits = directorCost.toIntOrNull()?.coerceIn(0, 200) ?: costs.storyboardDirectorCredits,
                                voiceoverSynthesisCredits = ttsCost.toIntOrNull()?.coerceIn(0, 200) ?: costs.voiceoverSynthesisCredits,
                                freeDailyVideoLimit = freeVideoLimit.toIntOrNull()?.coerceIn(1, 100) ?: costs.freeDailyVideoLimit,
                                proDailyVideoLimit = proVideoLimit.toIntOrNull()?.coerceIn(1, 5000) ?: costs.proDailyVideoLimit,
                                businessDailyVideoLimit = bizVideoLimit.toIntOrNull()?.coerceIn(1, 20000) ?: costs.businessDailyVideoLimit
                            )
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save Video Credit Pricing", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Provider Usage Metrics & Job Monitoring
        val stats = dashboard?.usageStats.orEmpty()
        if (stats.isNotEmpty()) {
            VideoStudioCard {
                Text("API Usage & Credit Settlement", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoyalBlueDeep)
                stats.take(6).forEach { s ->
                    Text(
                        text = "${s.providerId} (${s.dateKey}): ${s.jobsCreated} jobs • ${s.jobsSucceeded} ok / ${s.jobsFailed} failed • ${s.creditsSettled} Cr settled / ${s.creditsRefunded} Cr refunded",
                        fontSize = 11.sp,
                        color = TextSecondaryLight
                    )
                }
            }
        }

        val recentJobs = dashboard?.recentJobs.orEmpty()
        if (recentJobs.isNotEmpty()) {
            VideoStudioCard {
                Text("Recent Video Jobs & Refund Controls", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoyalBlueDeep)
                recentJobs.take(6).forEach { job ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${job.jobId.take(14)} • ${job.providerId} • ${job.status} (${job.creditCost} Cr ${job.creditStatus})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RoyalBlueDeep
                        )
                        if (job.creditStatus != "REFUNDED") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onResolveJob(job.jobId, "RETRY", "Admin retry") },
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) { Text("Retry", fontSize = 10.sp) }
                                OutlinedButton(
                                    onClick = { onResolveJob(job.jobId, "MARK_FAILED_AND_REFUND", "Admin refund") },
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) { Text("Force Refund", fontSize = 10.sp, color = RoseError) }
                            }
                        }
                    }
                }
            }
        }

        // Content Moderation Reports
        val openReports = dashboard?.reports.orEmpty().filter { it.status == "OPEN" }
        if (openReports.isNotEmpty()) {
            VideoStudioCard(borderColor = RoseError.copy(alpha = 0.45f)) {
                Text("Moderation Reports (${openReports.size} Open)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = RoseError)
                openReports.forEach { rep ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${rep.reason} • ${rep.details}", fontSize = 11.sp, color = TextPrimaryLight)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onResolveReport(rep.reportId, "RESOLVED", "Action taken by admin") },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) { Text("Resolve", fontSize = 10.sp) }
                            OutlinedButton(
                                onClick = { onResolveReport(rep.reportId, "DISMISSED", "No policy violation found") },
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) { Text("Dismiss", fontSize = 10.sp) }
                        }
                    }
                }
            }
        }
    }

    editingProvider?.let { prov ->
        var enabled by remember(prov) { mutableStateOf(prov.enabled) }
        var modelId by remember(prov) { mutableStateOf(prov.modelId) }
        var endpointOverride by remember(prov) { mutableStateOf(prov.endpointOverride) }
        var apiKeyInput by remember(prov) { mutableStateOf("") }
        var projectIdInput by remember(prov) { mutableStateOf("") }
        var locationInput by remember(prov) { mutableStateOf("us-central1") }

        AlertDialog(
            onDismissRequest = { editingProvider = null },
            containerColor = Color.White,
            title = { Text("Configure ${prov.displayName}", fontWeight = FontWeight.Bold, color = RoyalBlueDeep) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enabled", fontSize = 13.sp)
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }
                    OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = endpointOverride, onValueChange = { endpointOverride = it }, label = { Text("Endpoint Override (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("New Server API Key (Leave blank to keep)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (prov.providerId == "vertex_veo") {
                        OutlinedTextField(value = projectIdInput, onValueChange = { projectIdInput = it }, label = { Text("GCP Project ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = locationInput, onValueChange = { locationInput = it }, label = { Text("Region (e.g. us-central1)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveProvider(
                            prov.providerId,
                            prov.type,
                            prov.displayName,
                            enabled,
                            modelId.trim(),
                            endpointOverride.trim(),
                            prov.priority,
                            apiKeyInput.takeIf { it.isNotBlank() },
                            projectIdInput.takeIf { it.isNotBlank() },
                            locationInput.takeIf { prov.providerId == "vertex_veo" && it.isNotBlank() }
                        )
                        editingProvider = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple)
                ) {
                    Text("Save Server Config")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingProvider = null }) { Text("Cancel") }
            }
        )
    }
}
