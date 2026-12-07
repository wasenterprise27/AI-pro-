package com.example

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.compose.animation.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.auth.FirebaseAuth
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.admob.AdMobManager
import com.example.data.auth.AuthManager
import com.example.data.firebase.FirebaseManager
import com.example.monetization.UmeViewModel
import com.example.music.MusicViewModel
import com.example.ui.components.PersistentVideoPlayerOverlay
import com.example.ui.components.PipFullBleedVideoSurface
import com.example.ui.components.VideoMiniPlayerBar
import com.example.ui.screens.*
import com.example.ui.screens.music.MusicHubScreen
import com.example.ui.screens.ume.UmeHubScreen
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel
import com.example.videoplayer.PipHelper
import com.example.videoplayer.VideoPlaybackController
import java.io.File

data class BottomNavTab(
    val title: String,
    val destination: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val tag: String
)

class MainActivity : ComponentActivity() {
    private val videoController by lazy { VideoPlaybackController.getInstance(this) }
    private var pipSourceRectHint: Rect? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        videoController.handleNotificationReturnIntent(intent)

        // Pre-create WebView HTTP Cache directories to avoid Chromium opendir ENOENT error on first run
        try {
            val baseCache = File(cacheDir, "WebView/Default/HTTP Cache/Code Cache")
            File(baseCache, "js").mkdirs()
            File(baseCache, "wasm").mkdirs()

            val webViewDirs = listOf(
                File(dataDir, "app_webview"),
                File(dataDir, "app_webview/Default"),
                File(cacheDir, "WebView"),
                File(cacheDir, "WebView/Default")
            )
            val seedNames = listOf(
                "Variations Seed",
                "variations_seed",
                "Variations Stamp",
                "variations_stamp",
                "variations_seed_new",
                "Variations Seed.tmp"
            )
            for (dir in webViewDirs) {
                if (dir.exists()) {
                    for (name in seedNames) {
                        val file = File(dir, name)
                        if (file.exists()) {
                            file.delete()
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            android.util.Log.e("MainActivity", "Uncaught exception on thread ${thread.name}: ${throwable.message}", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }

        // Initialize Firebase, Authentication, Cloudflare Edge, and Google Play Billing SDKs
        FirebaseManager.initialize(this)
        AuthManager.init(this)
        com.example.data.remote.CloudflareEdgeClient.init(this)
        com.example.data.billing.PlayBillingManager.initialize(this)
        com.example.monetization.UmeBillingService.initialize(this)

        // Defer AdMob SDK initialization to after the initial frame renders
        window.decorView.post {
            AdMobManager.initialize(this@MainActivity) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    com.example.data.admob.AdMobInterstitialHelper.preload(this@MainActivity)
                    AdMobManager.loadRewardedAd(this@MainActivity)
                    AdMobManager.loadAppOpenAd(this@MainActivity)
                }, 1500)
            }
        }

        setContent {
            MyApplicationTheme(darkTheme = false, dynamicColor = false) {
                val currentUser by AuthManager.currentUser.collectAsState()
                var firebaseUid by remember {
                    mutableStateOf(runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull())
                }
                DisposableEffect(Unit) {
                    val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
                    if (auth == null) {
                        onDispose { }
                    } else {
                        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                            firebaseUid = firebaseAuth.currentUser?.uid
                        }
                        auth.addAuthStateListener(listener)
                        onDispose { auth.removeAuthStateListener(listener) }
                    }
                }
                val authenticatedUser = currentUser?.takeIf {
                    firebaseUid != null && it.uid == firebaseUid
                }

                LaunchedEffect(Unit) {
                    AuthManager.attemptSilentGoogleSignIn(this@MainActivity)
                }

                        AnimatedContent(
                    targetState = authenticatedUser,
                    label = "auth_transition"
                ) { user ->
                    if (user != null) {
                        key(user.uid) {
                            val contentViewModel: ContentViewModel = viewModel(key = user.uid)
                            val umeViewModel: UmeViewModel = viewModel(key = user.uid)
                            val musicViewModel: MusicViewModel = viewModel(key = user.uid)
                            ContentGenApp(
                                viewModel = contentViewModel,
                                umeViewModel = umeViewModel,
                                musicViewModel = musicViewModel,
                                onUpdatePipSourceRect = { rect -> pipSourceRectHint = rect }
                            )
                        }
                    } else {
                        AuthScreen(onAuthenticated = {})
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        videoController.handleNotificationReturnIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        ) {
            val state = videoController.uiState.value
            if (state.canAutoEnterPip) {
                PipHelper.enterPipMode(this, pipSourceRectHint, state)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        videoController.onPipModeChanged(isInPictureInPictureMode)
    }

    override fun onStop() {
        super.onStop()
        videoController.onAppStopped(
            isInPipMode = isInPictureInPictureMode,
            isChangingConfigurations = isChangingConfigurations
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentGenApp(
    viewModel: ContentViewModel,
    umeViewModel: UmeViewModel,
    musicViewModel: MusicViewModel,
    onUpdatePipSourceRect: (Rect) -> Unit = {}
) {
    val context = LocalContext.current
    val currentUser by AuthManager.currentUser.collectAsState()
    val videoController = remember(context) { VideoPlaybackController.getInstance(context) }
    val videoUiState by videoController.uiState.collectAsState()
    val videoPlayer by videoController.playerFlow.collectAsState()
    var latestVideoBounds by remember { mutableStateOf<Rect?>(null) }

    // Keep Android PiP parameters & floating RemoteActions synced dynamically
    LaunchedEffect(
        videoUiState.activeVideo,
        videoUiState.isPlaying,
        videoUiState.videoWidth,
        videoUiState.videoHeight,
        videoUiState.isPlayerModalOpen,
        videoUiState.isFullscreen
    ) {
        val act = context as? ComponentActivity
        PipHelper.updatePipParamsIfSupported(act, latestVideoBounds, videoUiState)
    }

    // Receive Play/Pause/Rewind/Stop actions from PiP RemoteAction buttons
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != PipHelper.ACTION_PIP_MEDIA_CONTROL) return
                when (intent.getIntExtra(PipHelper.EXTRA_PIP_CONTROL_TYPE, 0)) {
                    PipHelper.CONTROL_TYPE_PLAY_PAUSE -> videoController.togglePlayPause()
                    PipHelper.CONTROL_TYPE_STOP -> videoController.stopPlayback()
                    PipHelper.CONTROL_TYPE_SEEK_BACK -> videoController.seekBy(-10_000L)
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PipHelper.ACTION_PIP_MEDIA_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    if (videoUiState.isInPipMode) {
        PipFullBleedVideoSurface(player = videoPlayer)
        return
    }

    // Route codes preserve all existing screens:
    // 0 = Home, 1 = Social Copy, 2 = Video Studio, 3 = Image Studio, 4 = Social Manager,
    // 5 = Analytics, 6 = Business/Google Tools, 7 = Affiliate/Monetization,
    // 8 = Viral Auditor / AI Copilot, 9 = Profile / Settings, 10 = Premium (UME), 11 = History,
    // 12 = Music Hub & Artist Studio, 13 = Content Results
    var selectedRoute by remember { mutableIntStateOf(0) }
    var videoStudioInitialTab by remember { mutableIntStateOf(0) }
    var businessInitialTab by remember { mutableIntStateOf(0) }
    var umeInitialTab by remember { mutableIntStateOf(0) }
    var showCreditsDialog by remember { mutableStateOf(false) }

    // System back returns cleanly to Social Copy from Content Results (13), or Home from any other screen
    BackHandler(enabled = selectedRoute != 0) {
        selectedRoute = if (selectedRoute == 13) 1 else 0
    }

    val bottomTabs = remember {
        listOf(
            BottomNavTab("Home", 0, Icons.Outlined.Home, Icons.Filled.Home, "nav_home"),
            BottomNavTab("History", 11, Icons.Outlined.History, Icons.Filled.History, "nav_history"),
            BottomNavTab("Premium", 10, Icons.Outlined.WorkspacePremium, Icons.Filled.WorkspacePremium, "nav_premium"),
            BottomNavTab("Profile", 9, Icons.Outlined.Person, Icons.Filled.Person, "nav_profile")
        )
    }

    val routeTitle = when (selectedRoute) {
        1 -> "Social Copy & Hooks"
        2 -> if (videoStudioInitialTab == 1) "Teleprompter & Scripts" else "AI Video Generator"
        3 -> "AI Image Prompts"
        4 -> "Content Calendar"
        6 -> if (businessInitialTab == 2) "Google Tools & Cloud" else "Team Workspaces"
        7 -> "Amazon Affiliate Suite"
        8 -> "Viral Content Auditor"
        9 -> "Profile & Settings"
        10 -> "Premium & Monetization"
        11 -> "Content History"
        12 -> "Music Hub & Studio"
        13 -> "Content Results"
        else -> "AI Pro oo1"
    }

    val isSecondaryToolRoute = selectedRoute in 1..4 || selectedRoute in 6..8 || selectedRoute == 12 || selectedRoute == 13

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (selectedRoute != 0) {
                TopAppBar(
                    title = {
                        Text(
                            text = routeTitle,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RoyalBlueDeep
                        )
                    },
                    navigationIcon = {
                        if (isSecondaryToolRoute) {
                            IconButton(
                                onClick = { selectedRoute = if (selectedRoute == 13) 1 else 0 },
                                modifier = Modifier.testTag("top_bar_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = if (selectedRoute == 13) "Back to Social Copy" else "Back to Home",
                                    tint = RoyalBlueDeep
                                )
                            }
                        }
                    },
                    actions = {
                        currentUser?.let { user ->
                            Surface(
                                color = GoldAccent.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(50),
                                onClick = { showCreditsDialog = true },
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .testTag("top_app_bar_credits_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Bolt, contentDescription = null, tint = GoldAccentDeep, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = "${user.aiCredits}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = RoyalBlueDeep
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.White
                    )
                )
            }
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (videoUiState.activeVideo != null && !videoUiState.isPlayerModalOpen) {
                    VideoMiniPlayerBar(
                        uiState = videoUiState,
                        onRestore = { videoController.openPlayerModal() },
                        onTogglePlayPause = { videoController.togglePlayPause() },
                        onEnterPip = {
                            PipHelper.enterPipMode(
                                activity = context as? ComponentActivity,
                                sourceRectHint = latestVideoBounds,
                                state = videoUiState
                            )
                        },
                        onStop = { videoController.stopPlayback() }
                    )
                }
                NavigationBar(
                    containerColor = Color.White,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(12.dp, spotColor = RoyalBlueDeep.copy(alpha = 0.14f))
                        .windowInsetsPadding(WindowInsets.navigationBars)
                ) {
                bottomTabs.forEach { tab ->
                    val isSelected = when (tab.destination) {
                        0 -> selectedRoute == 0 || isSecondaryToolRoute
                        else -> selectedRoute == tab.destination
                    }
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (tab.destination == 10) {
                                umeInitialTab = 0
                            }
                            selectedRoute = tab.destination
                        },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.icon,
                                contentDescription = tab.title
                            )
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VibrantPurple,
                            selectedTextColor = VibrantPurple,
                            indicatorColor = VibrantPurple.copy(alpha = 0.14f),
                            unselectedIconColor = TextSecondaryLight,
                            unselectedTextColor = TextSecondaryLight
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedRoute) {
                0 -> DashboardScreen(
                    viewModel = viewModel,
                    onNavigateToSection = { target ->
                        if (target == 2) videoStudioInitialTab = 0
                        if (target == 6) businessInitialTab = 0
                        selectedRoute = target
                    },
                    onOpenPremium = {
                        umeInitialTab = 2 // Plans & IAP
                        selectedRoute = 10
                    },
                    onOpenSettings = {
                        selectedRoute = 9
                    },
                    onOpenGoogleTools = {
                        businessInitialTab = 2 // Cloud & Google Tools
                        selectedRoute = 6
                    },
                    onOpenViralAuditor = {
                        selectedRoute = 8
                    },
                    onOpenTeleprompter = {
                        videoStudioInitialTab = 1 // Script Studio + Teleprompter + TTS
                        selectedRoute = 2
                    }
                )
                1 -> ContentGeneratorScreen(
                    viewModel = viewModel,
                    onNavigateToResults = {
                        umeViewModel.refreshAll(context, preserveStatusMessage = true)
                        selectedRoute = 13
                    },
                    onOpenSubscriptionPlans = {
                        umeInitialTab = 2
                        selectedRoute = 10
                    }
                )
                2 -> VideoStudioScreen(
                    viewModel = viewModel,
                    initialStudioTab = videoStudioInitialTab,
                    onOpenSubscriptionPlans = {
                        umeInitialTab = 2
                        selectedRoute = 10
                    }
                )
                3 -> ImageStudioScreen(viewModel = viewModel)
                4 -> SocialManagerScreen(viewModel = viewModel)
                6 -> BusinessToolsScreen(viewModel = viewModel, initialTab = businessInitialTab)
                7 -> MonetizationScreen(viewModel = viewModel, umeViewModel = umeViewModel)
                8 -> AiAssistantScreen(viewModel = viewModel)
                9 -> AdminSettingsScreen(
                    viewModel = viewModel,
                    onOpenSubscriptionPlans = {
                        umeInitialTab = 2
                        selectedRoute = 10
                    }
                )
                10 -> UmeHubScreen(umeViewModel = umeViewModel, initialTabIndex = umeInitialTab)
                11 -> HistoryScreen(
                    viewModel = viewModel,
                    onStartCreating = { selectedRoute = 1 }
                )
                12 -> MusicHubScreen(
                    musicViewModel = musicViewModel,
                    umeViewModel = umeViewModel
                )
                13 -> ContentResultsScreen(
                    viewModel = viewModel,
                    onBackToGenerator = { selectedRoute = 1 }
                )
            }
        }
    }

    if (videoUiState.isPlayerModalOpen && videoUiState.activeVideo != null) {
        PersistentVideoPlayerOverlay(
            uiState = videoUiState,
            player = videoPlayer,
            controller = videoController,
            onSourceBoundsChanged = { rect ->
                latestVideoBounds = rect
                onUpdatePipSourceRect(rect)
            }
        )
    }

    if (showCreditsDialog && currentUser != null) {
        val user = currentUser!!
        val activity = context as? Activity
        AlertDialog(
            onDismissRequest = { showCreditsDialog = false },
            containerColor = Color.White,
            icon = {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = GoldAccentDeep, modifier = Modifier.size(32.dp))
            },
            title = {
                Text("AI Generation Credits", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = RoyalBlueDeep)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Current Balance: ${user.aiCredits} Credits",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = GoldAccentDeep
                    )
                    Text(
                        text = "Credits are used for generating viral captions, video scripts, marketing copy, and AI image prompts.",
                        fontSize = 13.sp,
                        color = TextSecondaryLight
                    )
                    Surface(
                        color = VibrantPurple.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.AdsClick, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Watch a rewarded ad anytime to earn +5 free credits!",
                                fontSize = 12.sp,
                                color = RoyalBlueDeep
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreditsDialog = false
                        if (activity != null) {
                            umeViewModel.watchVerifiedRewardedAd(activity) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(
                                context,
                                "Rewarded ad playback requires an active screen.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                    modifier = Modifier.testTag("watch_rewarded_ad_dialog_btn")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Watch Ad (+5 Credits)")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreditsDialog = false
                        umeInitialTab = 2
                        selectedRoute = 10
                    }
                ) {
                    Text("Upgrade Plan", color = VibrantPurple, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}
