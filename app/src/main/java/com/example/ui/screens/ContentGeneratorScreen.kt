package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import com.example.data.admob.AdMobBanner
import com.example.data.admob.AdMobInterstitialHelper
import com.google.android.gms.ads.AdSize
import com.example.monetization.UmePlanTier
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentGeneratorScreen(
    viewModel: ContentViewModel,
    onNavigateToResults: () -> Unit = {},
    onOpenSubscriptionPlans: () -> Unit = {}
) {
    val context = LocalContext.current
    val isGenerating by viewModel.isGenerating.collectAsState()
    val generatedPkg by viewModel.generatedPackage.collectAsState()
    val generationError by viewModel.generationError.collectAsState()
    val canRetry by viewModel.canRetryGeneration.collectAsState()
    val activeBrandKit by viewModel.activeBrandKit.collectAsState()
    val userPlanTier by viewModel.userPlanTier.collectAsState()

    var topicOrUrl by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("CAPTION") } // CAPTION, PRODUCT_DESC, BLOG, EMAIL, AD_COPY, STORY
    var selectedPlatform by remember { mutableStateOf("TikTok") }
    var selectedTone by remember { mutableStateOf("Viral & Punchy") }
    var lastSavedText by remember { mutableStateOf("") }
    var applyBrandKit by remember { mutableStateOf(true) }

    // Auto-save draft mechanism
    val prefs = remember { context.getSharedPreferences("content_gen_drafts", Context.MODE_PRIVATE) }

    LaunchedEffect(Unit) {
        val savedTopic = prefs.getString("saved_draft_topic", "") ?: ""
        if (savedTopic.isNotBlank() && topicOrUrl.isBlank()) {
            topicOrUrl = savedTopic
        }
    }

    // Automatically navigate to the Content Results screen whenever real Gemini generation succeeds
    LaunchedEffect(viewModel) {
        viewModel.navigateToResultsEvent.collect {
            AdMobInterstitialHelper.showAdIfFreeTier(context, userPlanTier)
            onNavigateToResults()
        }
    }

    LaunchedEffect(topicOrUrl) {
        if (topicOrUrl.isNotBlank()) {
            prefs.edit().putString("saved_draft_topic", topicOrUrl).apply()
            lastSavedText = "Draft auto-saved"
        }
    }

    val planTierEnum = remember(userPlanTier) { UmePlanTier.fromString(userPlanTier) }
    val advancedFormatKeys = remember { setOf("BLOG", "EMAIL", "AD_COPY") }
    val isSelectedFormatLocked = selectedType in advancedFormatKeys && !planTierEnum.supportsAdvancedContent

    val contentTypes = listOf(
        "CAPTION" to "Social Caption",
        "PRODUCT_DESC" to "Product Description",
        "BLOG" to "Blog Post",
        "EMAIL" to "Email Newsletter",
        "AD_COPY" to "Ad Copy",
        "STORY" to "Story Writer"
    )

    val platforms = listOf("TikTok", "Instagram", "YouTube", "Facebook", "X", "LinkedIn", "Pinterest", "Threads")
    val tones = listOf("Viral & Punchy", "Professional", "Funny & Witty", "High Urgency", "Educational", "Storytelling")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "🤖 AI Content Generator",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Generate high-converting captions, hooks, blog posts, and ad copy optimized for algorithms.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Content Format Selector
        item {
            Text("Content Type", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(contentTypes) { (typeKey, typeLabel) ->
                    val needsStandard = typeKey in advancedFormatKeys && !planTierEnum.supportsAdvancedContent
                    FilterChip(
                        selected = selectedType == typeKey,
                        onClick = {
                            selectedType = typeKey
                            viewModel.clearGenerationError()
                        },
                        label = {
                            Text(if (needsStandard) "$typeLabel • \$5/mo" else typeLabel)
                        },
                        leadingIcon = if (needsStandard) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Requires Standard or Premium plan",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IndigoPrimary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("chip_type_$typeKey")
                    )
                }
            }
        }

        // Topic / Link Input Field
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Topic or Product URL",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        if (lastSavedText.isNotBlank()) {
                            Text(
                                text = lastSavedText,
                                fontSize = 11.sp,
                                color = EmeraldSuccess
                            )
                        }
                    }

                    OutlinedTextField(
                        value = topicOrUrl,
                        onValueChange = {
                            topicOrUrl = it
                            if (!generationError.isNullOrBlank()) viewModel.clearGenerationError()
                        },
                        placeholder = { Text("e.g. Wireless noise-canceling headphones review or Amazon product link...") },
                        isError = !generationError.isNullOrBlank() && topicOrUrl.trim().length < 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .testTag("input_topic_or_url"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Target Platform Selector
                    Text("Target Platform", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(platforms) { platform ->
                            FilterChip(
                                selected = selectedPlatform == platform,
                                onClick = {
                                    selectedPlatform = platform
                                    viewModel.clearGenerationError()
                                },
                                label = { Text(platform, fontSize = 12.sp) },
                                modifier = Modifier.testTag("chip_platform_$platform")
                            )
                        }
                    }

                    // Tone Selector
                    Text("Brand Tone", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(tones) { tone ->
                            FilterChip(
                                selected = selectedTone == tone,
                                onClick = {
                                    selectedTone = tone
                                    viewModel.clearGenerationError()
                                },
                                label = { Text(tone, fontSize = 12.sp) },
                                modifier = Modifier.testTag("chip_tone_$tone")
                            )
                        }
                    }

                    // Brand Kit Integration Card
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Palette,
                                        contentDescription = null,
                                        tint = IndigoPrimaryLight,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Brand Kit: ${activeBrandKit?.brandName ?: "Infinity AI"}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = "Palette, fonts & CTA voice injection",
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Switch(
                                    checked = applyBrandKit,
                                    onCheckedChange = { applyBrandKit = it },
                                    modifier = Modifier.height(24.dp).testTag("toggle_apply_brand_kit_switch")
                                )
                            }

                            if (applyBrandKit) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Surface(
                                            color = IndigoPrimary.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = "🔤 ${activeBrandKit?.primaryFont?.split("/")?.firstOrNull()?.trim() ?: "Inter"}",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = IndigoPrimaryLight,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                        Surface(
                                            color = CyanAccent.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = "📢 ${activeBrandKit?.voiceTone ?: "Viral"}",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = CyanAccentLight,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = "CTA injected ✓",
                                        fontSize = 9.sp,
                                        color = EmeraldSuccess,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (isSelectedFormatLocked) {
                        Surface(
                            color = IndigoPrimary.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, IndigoPrimary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("content_upgrade_gate_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Advanced Format Locked — Standard (\$5/month) Required",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = IndigoPrimary
                                )
                                Text(
                                    text = "Long-form Blog Posts, Email Newsletters, and Ad Copy unlock on Standard (\$5/mo USD) or Premium (\$10/mo USD). Switch to Social Caption/Product Description/Story or upgrade via Google Play.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onOpenSubscriptionPlans,
                                    colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("content_upgrade_cta_btn")
                                ) {
                                    Icon(Icons.Default.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Upgrade to Standard (\$5/mo USD)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            viewModel.generateContent(
                                topicOrUrl = topicOrUrl,
                                platform = selectedPlatform,
                                tone = selectedTone,
                                contentType = selectedType,
                                useBrandKit = applyBrandKit
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("generate_content_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                        enabled = !isGenerating && !isSelectedFormatLocked
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generating AI Package...")
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generate Content Package", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!generationError.isNullOrBlank()) {
                        Surface(
                            color = RoseError.copy(alpha = 0.09f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("generation_error_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = RoseError,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = generationError.orEmpty(),
                                        color = RoyalBlueDeep,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (canRetry && !isGenerating) {
                                    Button(
                                        onClick = { viewModel.retryLastGeneration() },
                                        colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .testTag("retry_generation_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Retry Generation", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick shortcut back to persisted results when returning from Content Results screen
        generatedPkg?.let { pkg ->
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("last_generated_summary_card"),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, IndigoPrimary.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Last Generated (${pkg.platform})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = IndigoPrimary
                            )
                            Text(
                                text = pkg.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = RoyalBlueDeep,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onNavigateToResults,
                            colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(44.dp)
                                .testTag("open_last_results_button")
                        ) {
                            Text("View Results", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Google AdMob Banner for Free Tier Users
        if (AdMobInterstitialHelper.isFreeTierUser(userPlanTier)) {
            item {
                AdMobBanner(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    adSize = AdSize.BANNER
                )
            }
        }
    }
}
