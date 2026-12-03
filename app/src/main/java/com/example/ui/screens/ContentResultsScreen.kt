package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.remote.GeneratedContentPackage
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel

internal fun formatContentPackageForShare(pkg: GeneratedContentPackage): String {
    return buildString {
        appendLine(pkg.title)
        appendLine("[${pkg.platform} • ${pkg.contentType}]")
        appendLine()

        when (pkg.contentType.uppercase()) {
            "PRODUCT_DESC" -> {
                val benefitItems = pkg.benefits.ifEmpty { pkg.hooks }
                if (benefitItems.isNotEmpty()) {
                    appendLine("Key Benefits:")
                    benefitItems.forEach { appendLine("• $it") }
                    appendLine()
                }
                if (pkg.captionsAndBody.isNotBlank()) {
                    appendLine(pkg.captionsAndBody)
                    appendLine()
                }
            }
            "BLOG" -> {
                if (pkg.introduction.isNotBlank()) {
                    appendLine("Introduction:")
                    appendLine(pkg.introduction)
                    appendLine()
                }
                if (pkg.captionsAndBody.isNotBlank()) {
                    appendLine("Main Article:")
                    appendLine(pkg.captionsAndBody)
                    appendLine()
                }
                if (pkg.conclusion.isNotBlank()) {
                    appendLine("Conclusion:")
                    appendLine(pkg.conclusion)
                    appendLine()
                }
                if (pkg.seoKeywords.isNotEmpty()) {
                    appendLine("SEO Keywords: ${pkg.seoKeywords.joinToString(", ")}")
                    appendLine()
                }
            }
            else -> {
                if (pkg.hooks.isNotEmpty()) {
                    appendLine("Viral Hooks:")
                    pkg.hooks.forEachIndexed { idx, h -> appendLine("${idx + 1}. $h") }
                    appendLine()
                }
                if (pkg.captionsAndBody.isNotBlank()) {
                    appendLine(pkg.captionsAndBody)
                    appendLine()
                }
            }
        }

        if (pkg.cta.isNotBlank()) {
            appendLine("CTA: ${pkg.cta}")
            appendLine()
        }
        if (pkg.hashtags.isNotEmpty()) {
            appendLine(pkg.hashtags.joinToString(" "))
        }
    }.trim()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContentResultsScreen(
    viewModel: ContentViewModel,
    onBackToGenerator: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val generatedPkg by viewModel.generatedPackage.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val generationError by viewModel.generationError.collectAsState()
    val canRetry by viewModel.canRetryGeneration.collectAsState()

    var showEditDialog by remember { mutableStateOf(false) }

    val pkg = generatedPkg
    if (pkg == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = VibrantPurple,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "No Generated Content Yet",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = RoyalBlueDeep
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Enter a topic or product link in Social Copy & Hooks to generate a content package.",
                fontSize = 13.sp,
                color = TextSecondaryLight
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onBackToGenerator,
                colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Text("Go to Social Copy & Hooks", fontWeight = FontWeight.Bold)
            }
        }
        return
    }

    val formattedShareText = remember(pkg) { formatContentPackageForShare(pkg) }
    val contentTypeLabel = when (pkg.contentType.uppercase()) {
        "CAPTION" -> "Social Caption"
        "PRODUCT_DESC" -> "Product Description"
        "BLOG" -> "Blog Content"
        "EMAIL" -> "Email Newsletter"
        "AD_COPY" -> "Ad Copy"
        "STORY" -> "Story Writer"
        else -> pkg.contentType
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("content_results_screen"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Badges header card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, VibrantPurple.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = VibrantPurple.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = contentTypeLabel,
                                    color = VibrantPurple,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                color = ElectricBlue.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = pkg.platform,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "Score ${pkg.viralScore}/100",
                                color = EmeraldSuccess,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Primary Action Row: Copy, Share, Edit, Regenerate
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(formattedShareText))
                                Toast.makeText(context, "Content copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("results_copy_button"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp), tint = VibrantPurple)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy", fontSize = 12.sp, color = RoyalBlueDeep, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, pkg.title)
                                    putExtra(Intent.EXTRA_TEXT, formattedShareText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(sendIntent, "Share Content Package"))
                                }.onFailure {
                                    Toast.makeText(context, "Unable to open share sheet", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("results_share_button"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(16.dp), tint = ElectricBlue)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share", fontSize = 12.sp, color = RoyalBlueDeep, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("results_edit_button"),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(16.dp), tint = VibrantPurple)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit", fontSize = 12.sp, color = RoyalBlueDeep, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Button(
                        onClick = { viewModel.regenerateContent() },
                        enabled = !isGenerating,
                        colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("results_regenerate_button")
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Regenerating with Gemini...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Regenerate", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Regenerate Content", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!generationError.isNullOrBlank()) {
                        Surface(
                            color = RoseError.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("results_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RoseError, modifier = Modifier.size(18.dp))
                                Text(
                                    text = generationError.orEmpty(),
                                    color = RoyalBlueDeep,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canRetry) {
                                    TextButton(
                                        onClick = { viewModel.retryLastGeneration() },
                                        modifier = Modifier.testTag("results_retry_button")
                                    ) {
                                        Text("Retry", color = VibrantPurple, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Headline / Title Card
        item {
            val headlineLabel = when (pkg.contentType.uppercase()) {
                "PRODUCT_DESC" -> "Product Headline"
                "BLOG" -> "SEO Title"
                else -> "Attention-Grabbing Headline"
            }
            ResultSectionCard(
                title = headlineLabel,
                tag = "results_headline_section"
            ) {
                Text(
                    text = pkg.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = RoyalBlueDeep
                )
            }
        }

        // Product Benefits (PRODUCT_DESC) or Viral Hooks (CAPTION / default) or Introduction (BLOG)
        when (pkg.contentType.uppercase()) {
            "PRODUCT_DESC" -> {
                val benefitList = pkg.benefits.ifEmpty { pkg.hooks }
                if (benefitList.isNotEmpty()) {
                    item {
                        ResultSectionCard(
                            title = "Product Benefits",
                            tag = "results_benefits_section"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                benefitList.forEach { benefit ->
                                    Surface(
                                        color = LightCanvasBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "• $benefit",
                                            fontSize = 13.sp,
                                            color = TextPrimaryLight,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "BLOG" -> {
                if (pkg.introduction.isNotBlank()) {
                    item {
                        ResultSectionCard(
                            title = "Introduction",
                            tag = "results_introduction_section"
                        ) {
                            Text(
                                text = pkg.introduction,
                                fontSize = 14.sp,
                                color = TextPrimaryLight,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }
            }
            else -> {
                if (pkg.hooks.isNotEmpty()) {
                    item {
                        ResultSectionCard(
                            title = "Viral Hooks",
                            tag = "results_hooks_section"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                pkg.hooks.forEachIndexed { idx, hook ->
                                    Surface(
                                        color = LightCanvasBg,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "${idx + 1}. $hook",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = RoyalBlueDeep,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Main Caption / Description / Article Body
        if (pkg.captionsAndBody.isNotBlank()) {
            val bodyLabel = when (pkg.contentType.uppercase()) {
                "PRODUCT_DESC" -> "Persuasive Description"
                "BLOG" -> "Main Article"
                "CAPTION" -> "Engaging Social Media Caption"
                else -> "Formatted Body Copy"
            }
            item {
                ResultSectionCard(
                    title = bodyLabel,
                    tag = "results_body_section"
                ) {
                    Text(
                        text = pkg.captionsAndBody,
                        fontSize = 14.sp,
                        color = TextPrimaryLight,
                        lineHeight = 21.sp
                    )
                }
            }
        }

        // Blog Conclusion
        if (pkg.contentType.equals("BLOG", ignoreCase = true) && pkg.conclusion.isNotBlank()) {
            item {
                ResultSectionCard(
                    title = "Conclusion",
                    tag = "results_conclusion_section"
                ) {
                    Text(
                        text = pkg.conclusion,
                        fontSize = 14.sp,
                        color = TextPrimaryLight,
                        lineHeight = 20.sp
                    )
                }
            }
        }

        // Call To Action
        if (pkg.cta.isNotBlank()) {
            val ctaLabel = if (pkg.contentType.equals("PRODUCT_DESC", ignoreCase = true)) {
                "Sales Call to Action"
            } else {
                "Call to Action"
            }
            item {
                ResultSectionCard(
                    title = ctaLabel,
                    tag = "results_cta_section"
                ) {
                    Surface(
                        color = VibrantPurple.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = pkg.cta,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RoyalBlueDeep,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }

        // Hashtags
        if (pkg.hashtags.isNotEmpty()) {
            item {
                ResultSectionCard(
                    title = "Relevant Hashtags",
                    tag = "results_hashtags_section"
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pkg.hashtags.forEach { tag ->
                            Surface(
                                color = LightSurfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = tag,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VibrantPurple,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Relevant SEO Keywords
        if (pkg.seoKeywords.isNotEmpty()) {
            item {
                ResultSectionCard(
                    title = "Relevant Keywords",
                    tag = "results_keywords_section"
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pkg.seoKeywords.forEach { kw ->
                            Surface(
                                color = ElectricBlue.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = kw,
                                    fontSize = 12.sp,
                                    color = RoyalBlueDeep,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Save & Schedule Footer Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.savePackageToHistory(pkg)
                        Toast.makeText(context, "Saved to Content History", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("results_save_button")
                ) {
                    Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Draft", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        viewModel.scheduleNewPost(
                            title = pkg.title,
                            platform = pkg.platform,
                            body = formattedShareText,
                            scheduledTimeMs = System.currentTimeMillis() + 86_400_000L
                        )
                        Toast.makeText(context, "Scheduled for tomorrow on ${pkg.platform}", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("results_schedule_button")
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp), tint = VibrantPurple)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Schedule", fontWeight = FontWeight.Bold, color = RoyalBlueDeep)
                }
            }
        }
    }

    if (showEditDialog) {
        EditContentPackageDialog(
            pkg = pkg,
            onDismiss = { showEditDialog = false },
            onSave = { updated ->
                viewModel.updateGeneratedPackage(updated)
                showEditDialog = false
                Toast.makeText(context, "Updated generated content", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun ResultSectionCard(
    title: String,
    tag: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, LightSurfaceVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = VibrantPurple
            )
            content()
        }
    }
}

@Composable
private fun EditContentPackageDialog(
    pkg: GeneratedContentPackage,
    onDismiss: () -> Unit,
    onSave: (GeneratedContentPackage) -> Unit
) {
    var titleText by remember(pkg) { mutableStateOf(pkg.title) }
    var hooksText by remember(pkg) { mutableStateOf(pkg.hooks.joinToString("\n")) }
    var benefitsText by remember(pkg) { mutableStateOf(pkg.benefits.joinToString("\n")) }
    var introText by remember(pkg) { mutableStateOf(pkg.introduction) }
    var bodyText by remember(pkg) { mutableStateOf(pkg.captionsAndBody) }
    var conclusionText by remember(pkg) { mutableStateOf(pkg.conclusion) }
    var ctaText by remember(pkg) { mutableStateOf(pkg.cta) }
    var hashtagsText by remember(pkg) { mutableStateOf(pkg.hashtags.joinToString(" ")) }
    var keywordsText by remember(pkg) { mutableStateOf(pkg.seoKeywords.joinToString(", ")) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Edit Generated Content",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = RoyalBlueDeep
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text("Headline / Title") },
                        modifier = Modifier.fillMaxWidth().testTag("edit_title_field")
                    )

                    if (pkg.contentType.equals("PRODUCT_DESC", ignoreCase = true)) {
                        OutlinedTextField(
                            value = benefitsText,
                            onValueChange = { benefitsText = it },
                            label = { Text("Product Benefits (one per line)") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth().testTag("edit_benefits_field")
                        )
                    } else if (pkg.contentType.equals("BLOG", ignoreCase = true)) {
                        OutlinedTextField(
                            value = introText,
                            onValueChange = { introText = it },
                            label = { Text("Introduction") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth().testTag("edit_intro_field")
                        )
                    } else {
                        OutlinedTextField(
                            value = hooksText,
                            onValueChange = { hooksText = it },
                            label = { Text("Hooks (one per line)") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth().testTag("edit_hooks_field")
                        )
                    }

                    OutlinedTextField(
                        value = bodyText,
                        onValueChange = { bodyText = it },
                        label = { Text("Main Content / Caption") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("edit_body_field")
                    )

                    if (pkg.contentType.equals("BLOG", ignoreCase = true)) {
                        OutlinedTextField(
                            value = conclusionText,
                            onValueChange = { conclusionText = it },
                            label = { Text("Conclusion") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth().testTag("edit_conclusion_field")
                        )
                    }

                    OutlinedTextField(
                        value = ctaText,
                        onValueChange = { ctaText = it },
                        label = { Text("Call to Action") },
                        modifier = Modifier.fillMaxWidth().testTag("edit_cta_field")
                    )

                    OutlinedTextField(
                        value = hashtagsText,
                        onValueChange = { hashtagsText = it },
                        label = { Text("Hashtags (space separated)") },
                        modifier = Modifier.fillMaxWidth().testTag("edit_hashtags_field")
                    )

                    OutlinedTextField(
                        value = keywordsText,
                        onValueChange = { keywordsText = it },
                        label = { Text("Keywords (comma separated)") },
                        modifier = Modifier.fillMaxWidth().testTag("edit_keywords_field")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondaryLight)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val updatedHooks = hooksText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            val updatedBenefits = benefitsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            val updatedTags = hashtagsText.split(" ", ",", "\n")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .map { if (it.startsWith("#")) it else "#$it" }
                            val updatedKeywords = keywordsText.split(",", "\n")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }

                            onSave(
                                pkg.copy(
                                    title = titleText.trim().ifEmpty { pkg.title },
                                    hooks = if (pkg.contentType.equals("PRODUCT_DESC", true) || pkg.contentType.equals("BLOG", true)) pkg.hooks else updatedHooks,
                                    benefits = if (pkg.contentType.equals("PRODUCT_DESC", true)) updatedBenefits else pkg.benefits,
                                    introduction = if (pkg.contentType.equals("BLOG", true)) introText.trim() else pkg.introduction,
                                    captionsAndBody = bodyText.trim(),
                                    conclusion = if (pkg.contentType.equals("BLOG", true)) conclusionText.trim() else pkg.conclusion,
                                    cta = ctaText.trim(),
                                    hashtags = updatedTags,
                                    seoKeywords = updatedKeywords
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                        modifier = Modifier.testTag("edit_save_confirm_button")
                    ) {
                        Text("Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
