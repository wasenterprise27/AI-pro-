package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.admob.AdMobNativeAdCard
import com.example.data.admob.NativeAdStyle
import com.example.data.auth.AuthManager
import com.example.ui.components.AccountUpgradeDialog
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel

private data class QuickToolSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val gradient: List<Color>,
    val tag: String,
    val onClick: () -> Unit
)

private data class StudioDirectoryEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: ContentViewModel,
    onNavigateToSection: (Int) -> Unit,
    onOpenPremium: () -> Unit = { onNavigateToSection(10) },
    onOpenSettings: () -> Unit = { onNavigateToSection(9) },
    onOpenGoogleTools: () -> Unit = { onNavigateToSection(6) },
    onOpenViralAuditor: () -> Unit = { onNavigateToSection(8) },
    onOpenTeleprompter: () -> Unit = { onNavigateToSection(2) }
) {
    val context = LocalContext.current
    val currentUser by AuthManager.currentUser.collectAsState()
    var showAllToolsSheet by remember { mutableStateOf(false) }
    var showExploreFeaturesSheet by remember { mutableStateOf(false) }
    var showUpgradeDialog by remember { mutableStateOf(false) }
    var isVerificationBusy by remember { mutableStateOf(false) }

    val quickTools = remember(
        onNavigateToSection,
        onOpenGoogleTools,
        onOpenViralAuditor
    ) {
        listOf(
            QuickToolSpec(
                title = "AI Video Studio",
                subtitle = "Generator, Director & Editor",
                icon = Icons.Default.Videocam,
                gradient = listOf(VibrantPurple, ElectricBlue),
                tag = "quick_tool_video",
                onClick = { onNavigateToSection(2) }
            ),
            QuickToolSpec(
                title = "Social Copy & Hooks",
                subtitle = "Viral Captions & CTAs",
                icon = Icons.Default.EditNote,
                gradient = listOf(RoyalBluePrimary, VibrantPurpleDeep),
                tag = "quick_tool_copy",
                onClick = { onNavigateToSection(1) }
            ),
            QuickToolSpec(
                title = "Amazon Affiliate Suite",
                subtitle = "Links & Sales Copy",
                icon = Icons.Default.ShoppingBag,
                gradient = listOf(ElectricBlue, Color(0xFF0284C7)),
                tag = "quick_tool_affiliate",
                onClick = { onNavigateToSection(7) }
            ),
            QuickToolSpec(
                title = "Google Tools",
                subtitle = "Drive & Tasks Sync",
                icon = Icons.Default.CloudQueue,
                gradient = listOf(Color(0xFF6D28D9), RoyalBluePrimary),
                tag = "quick_tool_google",
                onClick = onOpenGoogleTools
            ),
            QuickToolSpec(
                title = "Viral Content Auditor",
                subtitle = "Score Engagement, Hooks & Hashtags",
                icon = Icons.Default.AutoGraph,
                gradient = listOf(RoyalBlueDeep, VibrantPurple, ElectricBlue),
                tag = "quick_tool_auditor",
                onClick = onOpenViralAuditor
            ),
            QuickToolSpec(
                title = "Music Hub & Artist Studio",
                subtitle = "Upload, Stream & Earn Dual Royalties",
                icon = Icons.Default.MusicNote,
                gradient = listOf(VibrantPurple, GoldAccentDeep),
                tag = "quick_tool_music",
                onClick = { onNavigateToSection(12) }
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. BRANDING AND HEADER
            item {
                HomeBrandingHeader(
                    onPremiumClick = onOpenPremium,
                    onSettingsClick = onOpenSettings
                )
            }

            // 1B. GUEST MODE OR EMAIL VERIFICATION STATUS BANNER
            currentUser?.let { user ->
                if (user.isGuest) {
                    item {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.2.dp, GoldAccent),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("dashboard_guest_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(VibrantPurple.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Explore,
                                        contentDescription = null,
                                        tint = VibrantPurple,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Guest Preview • ${user.aiCredits} Credits Left",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = RoyalBlueDeep
                                    )
                                    Text(
                                        text = "Cloud sync & pro limits locked. Upgrade now to save your creations permanently.",
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = TextSecondaryLight
                                    )
                                }
                                Button(
                                    onClick = { showUpgradeDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoldAccent,
                                        contentColor = RoyalBlueDeep
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("dashboard_upgrade_guest_btn")
                                ) {
                                    Text("Upgrade", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                } else if (user.authProvider == "Email" && !user.isEmailVerified) {
                    item {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.2.dp, AmberWarning),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("dashboard_email_verification_banner")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MarkEmailUnread,
                                        contentDescription = null,
                                        tint = AmberWarning,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Email Verification Pending",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RoyalBlueDeep
                                        )
                                        Text(
                                            text = "Verify ${user.email} to secure your account.",
                                            fontSize = 11.sp,
                                            color = TextSecondaryLight
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            isVerificationBusy = true
                                            AuthManager.resendEmailVerification(
                                                onSuccess = { msg ->
                                                    isVerificationBusy = false
                                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                },
                                                onError = { err ->
                                                    isVerificationBusy = false
                                                    Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                                }
                                            )
                                        },
                                        enabled = !isVerificationBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_resend_verification_btn")
                                    ) {
                                        Text("Resend Email", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = {
                                            isVerificationBusy = true
                                            AuthManager.refreshEmailVerificationStatus { _, msg ->
                                                isVerificationBusy = false
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                        },
                                        enabled = !isVerificationBusy,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("dashboard_refresh_verification_btn")
                                    ) {
                                        Text("I've Verified", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. HERO BANNER
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HeroBannerCard(
                        onStartCreating = { onNavigateToSection(1) }
                    )
                }
            }

            // 3. QUICK TOOLS (5 Interactive Gradient Cards + See All)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quick Tools",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RoyalBlueDeep
                        )
                        TextButton(
                            onClick = { showAllToolsSheet = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("quick_tools_see_all_btn")
                        ) {
                            Text(
                                text = "See All",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = VibrantPurple
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = VibrantPurple,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // 2x2 Grid for first 4 Quick Tools + 1 Full-Width Featured Quick Tool Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickToolGradientCard(
                            spec = quickTools[0],
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        QuickToolGradientCard(
                            spec = quickTools[1],
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickToolGradientCard(
                            spec = quickTools[2],
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        QuickToolGradientCard(
                            spec = quickTools[3],
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }

                    QuickToolWideGradientCard(spec = quickTools[4])
                    QuickToolWideGradientCard(spec = quickTools[5])
                }
            }

            // 4. TRENDING FEATURES CARD
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TrendingFeaturesCard(
                        onExploreFeatures = { showExploreFeaturesSheet = true },
                        onOpenVideo = { onNavigateToSection(2) },
                        onOpenAffiliate = { onNavigateToSection(7) },
                        onOpenTeleprompter = onOpenTeleprompter,
                        onOpenSocialCopy = { onNavigateToSection(1) }
                    )
                }
            }

            // Preserved AdMob Native Placement (non-intrusive white card below primary content)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .shadow(4.dp, RoundedCornerShape(18.dp), spotColor = RoyalBluePrimary.copy(alpha = 0.1f)),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFE0E7FF))
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        AdMobNativeAdCard(style = NativeAdStyle.COMPACT)
                    }
                }
            }
        }
    }

    if (showUpgradeDialog) {
        AccountUpgradeDialog(
            onDismiss = { showUpgradeDialog = false },
            onUpgraded = { showUpgradeDialog = false }
        )
    }

    if (showAllToolsSheet) {
        val allStudios = remember(onNavigateToSection, onOpenGoogleTools, onOpenViralAuditor, onOpenTeleprompter, onOpenPremium, onOpenSettings) {
            listOf(
                StudioDirectoryEntry("AI Video Studio", "AI Video Generator, Director, Voiceover & Media3 Editor", Icons.Default.Videocam, VibrantPurple) {
                    showAllToolsSheet = false
                    onNavigateToSection(2)
                },
                StudioDirectoryEntry("Social Copy & Hooks", "Generate hooks, captions, CTAs & hashtags", Icons.Default.EditNote, ElectricBlue) {
                    showAllToolsSheet = false
                    onNavigateToSection(1)
                },
                StudioDirectoryEntry("Amazon Affiliate Suite", "Product analyzer, sales copy & AdMob tools", Icons.Default.ShoppingBag, RoyalBluePrimary) {
                    showAllToolsSheet = false
                    onNavigateToSection(7)
                },
                StudioDirectoryEntry("Google Tools", "Google Drive, Tasks & Team Workspaces", Icons.Default.CloudQueue, Color(0xFF6D28D9)) {
                    showAllToolsSheet = false
                    onOpenGoogleTools()
                },
                StudioDirectoryEntry("Viral Content Auditor", "Score engagement & optimize viral hooks", Icons.Default.AutoGraph, VibrantPurpleDeep) {
                    showAllToolsSheet = false
                    onOpenViralAuditor()
                },
                StudioDirectoryEntry("Teleprompter + Text-to-Speech", "Full-screen script studio & AI voice narration", Icons.Default.RecordVoiceOver, ElectricBlueBright) {
                    showAllToolsSheet = false
                    onOpenTeleprompter()
                },
                StudioDirectoryEntry("AI Image Prompts", "Studio product ads, thumbnails & social art", Icons.Default.Palette, VibrantPurple) {
                    showAllToolsSheet = false
                    onNavigateToSection(3)
                },
                StudioDirectoryEntry("Content Calendar", "Schedule & organize multi-platform posts", Icons.Default.CalendarMonth, RoyalBluePrimary) {
                    showAllToolsSheet = false
                    onNavigateToSection(4)
                },
                StudioDirectoryEntry("Music Hub & Artist Studio", "Discover tracks, upload music & dual monetization", Icons.Default.MusicNote, VibrantPurple) {
                    showAllToolsSheet = false
                    onNavigateToSection(12)
                },
                StudioDirectoryEntry("Premium & Monetization", "Plans, wallet, credits & affiliate earnings", Icons.Default.WorkspacePremium, GoldAccentDeep) {
                    showAllToolsSheet = false
                    onOpenPremium()
                },
                StudioDirectoryEntry("Settings & Account", "Profile, Gemini backend & app preferences", Icons.Default.Settings, RoyalBlueDeep) {
                    showAllToolsSheet = false
                    onOpenSettings()
                }
            )
        }

        ModalBottomSheet(
            onDismissRequest = { showAllToolsSheet = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "All AI Pro oo1 Tools",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalBlueDeep
                )
                Text(
                    text = "Launch any creative studio or productivity tool.",
                    fontSize = 13.sp,
                    color = TextSecondaryLight
                )
                Spacer(modifier = Modifier.height(4.dp))
                allStudios.forEach { entry ->
                    Surface(
                        onClick = entry.onClick,
                        color = LightCanvasBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFFE0E7FF)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(entry.accent.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(entry.icon, contentDescription = null, tint = entry.accent, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RoyalBlueDeep)
                                Text(entry.subtitle, fontSize = 12.sp, color = TextSecondaryLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showExploreFeaturesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showExploreFeaturesSheet = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(
                                Brush.linearGradient(listOf(VibrantPurple, ElectricBlue)),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text(
                            text = "Trending Features",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RoyalBlueDeep
                        )
                        Text(
                            text = "Jump straight into our highest-performing tools.",
                            fontSize = 12.sp,
                            color = TextSecondaryLight
                        )
                    }
                }

                val trendingTargets = listOf(
                    Triple("15s, 30s and 60s Video Generation", "Create high-retention short-form and ad scripts", Icons.Default.Movie) to {
                        showExploreFeaturesSheet = false
                        onNavigateToSection(2)
                    },
                    Triple("Amazon Affiliate Product Analyzer", "Turn any product link into viral sales copy", Icons.Default.ShoppingBag) to {
                        showExploreFeaturesSheet = false
                        onNavigateToSection(7)
                    },
                    Triple("Full-Screen Teleprompter + Text-to-Speech", "Record with live scrolling script & AI narration", Icons.Default.RecordVoiceOver) to {
                        showExploreFeaturesSheet = false
                        onOpenTeleprompter()
                    },
                    Triple("AI-Powered Social Media Content Generation", "Hooks, captions, CTAs & hashtags in seconds", Icons.Default.Bolt) to {
                        showExploreFeaturesSheet = false
                        onNavigateToSection(1)
                    }
                )

                trendingTargets.forEach { (meta, action) ->
                    Surface(
                        onClick = action,
                        color = LightCanvasBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFFE0E7FF)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(VibrantPurple.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(meta.third, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(20.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(meta.first, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RoyalBlueDeep)
                                Text(meta.second, fontSize = 12.sp, color = TextSecondaryLight)
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeBrandingHeader(
    onPremiumClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Surface(
        color = Color.White,
        shadowElevation = 4.dp,
        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Existing Published App Logo + Exact App Name "AI Pro oo1"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(6.dp, RoundedCornerShape(13.dp), spotColor = VibrantPurple)
                        .clip(RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_background),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_foreground),
                        contentDescription = "AI Pro oo1 Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(1.45f)
                    )
                }

                Column {
                    Text(
                        text = "AI Pro oo1",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RoyalBlueDeep,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_app_title")
                    )
                    Text(
                        text = "Creator Studio",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VibrantPurple,
                        maxLines = 1
                    )
                }
            }

            // Right Actions: Premium Gold Crown Button + Settings Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onPremiumClick,
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent,
                    border = BorderStroke(1.2.dp, GoldAccent),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .shadow(4.dp, RoundedCornerShape(50), spotColor = GoldAccent.copy(alpha = 0.45f))
                        .testTag("home_premium_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFFFFFBEB), Color(0xFFFEF3C7))
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = "Premium Crown",
                            tint = GoldAccentDeep,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = "Premium",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RoyalBlueDeep
                        )
                    }
                }

                Surface(
                    onClick = onSettingsClick,
                    shape = CircleShape,
                    color = LightCanvasBg,
                    border = BorderStroke(1.dp, Color(0xFFD6DCFF)),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("home_settings_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = RoyalBlueDeep,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBannerCard(
    onStartCreating: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(24.dp), spotColor = VibrantPurple.copy(alpha = 0.55f))
            .testTag("dashboard_hero_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            RoyalBlueDeep,
                            VibrantPurpleDeep,
                            VibrantPurple,
                            ElectricBlue
                        )
                    )
                )
        ) {
            // Subtle decorative glow orbs
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 30.dp, y = (-30).dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(ElectricBlueBright.copy(alpha = 0.35f), Color.Transparent)
                        ),
                        CircleShape
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1.25f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Purple gradient badge: "Powered by Gemini AI"
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(VibrantPurple, Color(0xFF9333EA))
                                    )
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Powered by Gemini AI",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Text(
                        text = "Turn Your Ideas into Amazing Content!",
                        fontSize = 21.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )

                    Text(
                        text = "Videos, Scripts, Captions, and More...",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = Color.White.copy(alpha = 0.88f)
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // Bright Gold/Yellow "Start Creating" CTA Button
                    Button(
                        onClick = onStartCreating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = GoldButtonText
                        ),
                        shape = RoundedCornerShape(14.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("hero_start_creating_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Start Creating",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                // Right Column: AI Robot Illustration + Video & Social Badges
                Column(
                    modifier = Modifier.weight(0.85f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .shadow(10.dp, RoundedCornerShape(22.dp), spotColor = ElectricBlueBright)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_ai_robot),
                            contentDescription = "AI Pro oo1 Robot Assistant with Video and Social Tools",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(12.dp))
                                Text("Video", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, tint = CyanAccentLight, modifier = Modifier.size(12.dp))
                                Text("Social", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToolGradientCard(
    spec: QuickToolSpec,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .heightIn(min = 114.dp)
            .shadow(8.dp, RoundedCornerShape(20.dp), spotColor = spec.gradient.first().copy(alpha = 0.4f))
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = spec.onClick)
            .testTag(spec.tag),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(spec.gradient))
                .padding(14.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = spec.title,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = spec.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = spec.subtitle,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickToolWideGradientCard(spec: QuickToolSpec) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .shadow(8.dp, RoundedCornerShape(20.dp), spotColor = VibrantPurple.copy(alpha = 0.4f))
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = spec.onClick)
            .testTag(spec.tag),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(spec.gradient))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = spec.title,
                    tint = GoldAccent,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    text = spec.subtitle,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }

            Surface(
                color = GoldAccent,
                shape = CircleShape,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = GoldButtonText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrendingFeaturesCard(
    onExploreFeatures: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenAffiliate: () -> Unit,
    onOpenTeleprompter: () -> Unit,
    onOpenSocialCopy: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(24.dp), spotColor = RoyalBluePrimary.copy(alpha = 0.45f))
            .testTag("trending_features_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            VibrantPurpleDeep,
                            VibrantPurple,
                            RoyalBluePrimary,
                            ElectricBlue
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = GoldAccent.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "CREATOR SUITE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = GoldAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "Trending Features",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }

                    // Clapperboard & Film Reel Video Production Illustration
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .shadow(8.dp, RoundedCornerShape(18.dp), spotColor = RoyalBlueDeep)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_trending_video_prod),
                            contentDescription = "Video production clapperboard and film reel",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Feature highlights
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrendingFeatureRow(
                        text = "15s, 30s and 60s video generation.",
                        icon = Icons.Default.Movie,
                        onClick = onOpenVideo
                    )
                    TrendingFeatureRow(
                        text = "Amazon Affiliate Product Analyzer.",
                        icon = Icons.Default.ShoppingBag,
                        onClick = onOpenAffiliate
                    )
                    TrendingFeatureRow(
                        text = "Full-Screen Teleprompter + Text-to-Speech.",
                        icon = Icons.Default.RecordVoiceOver,
                        onClick = onOpenTeleprompter
                    )
                    TrendingFeatureRow(
                        text = "AI-powered social media content generation.",
                        icon = Icons.Default.AutoAwesome,
                        onClick = onOpenSocialCopy
                    )
                }

                Button(
                    onClick = onExploreFeatures,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldAccent,
                        contentColor = GoldButtonText
                    ),
                    shape = RoundedCornerShape(14.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("explore_features_btn")
                ) {
                    Text(
                        text = "Explore Features",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrendingFeatureRow(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = Color.White.copy(alpha = 0.13f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(GoldAccent.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = GoldAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
