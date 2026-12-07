package com.example.ui.screens.ume

import android.app.Activity
import android.widget.Toast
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
import com.example.monetization.*
import com.example.music.MusicViewModel
import com.example.ui.screens.music.MusicAdminSection
import com.example.ui.theme.*
import com.example.videostudio.VideoStudioViewModel
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class UmeSectionTab(
    val title: String,
    val icon: ImageVector,
    val tag: String
)

@Composable
fun UmeHubScreen(
    umeViewModel: UmeViewModel,
    initialTabIndex: Int = 0
) {
    val context = LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) return@remember ctx
            ctx = ctx.baseContext
        }
        null
    }

    val wallet by umeViewModel.wallet.collectAsState()
    val subscription by umeViewModel.subscription.collectAsState()
    val transactions by umeViewModel.transactions.collectAsState()
    val rewards by umeViewModel.rewards.collectAsState()
    val purchases by umeViewModel.purchases.collectAsState()
    val config by umeViewModel.config.collectAsState()
    val dashboard by umeViewModel.dashboard.collectAsState()
    val selectedPeriod by umeViewModel.selectedPeriod.collectAsState()
    val campaigns by umeViewModel.affiliateCampaigns.collectAsState()
    val adminOverview by umeViewModel.adminOverview.collectAsState()
    val isAdmin by umeViewModel.isAdmin.collectAsState()
    val dailyUsed by umeViewModel.dailyUsed.collectAsState()
    val dailyLimit by umeViewModel.dailyLimit.collectAsState()
    val isLoading by umeViewModel.isLoading.collectAsState()
    val statusMessage by umeViewModel.statusMessage.collectAsState()

    val billingCatalog by UmeBillingService.catalog.collectAsState()
    val isPlayReady by UmeBillingService.isPlayReady.collectAsState()

    LaunchedEffect(Unit) {
        UmeBillingService.events.collect { event ->
            when (event) {
                is UmeBillingEvent.VerifiedSuccess -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                    umeViewModel.refreshAll(context)
                }
                is UmeBillingEvent.Pending -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
                is UmeBillingEvent.Info -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
                is UmeBillingEvent.Error -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
                is UmeBillingEvent.MusicPurchaseReady -> Unit
            }
        }
    }

    val tabs = remember(isAdmin) {
        buildList {
            add(UmeSectionTab("Dashboard", Icons.Default.Analytics, "ume_tab_dashboard"))
            add(UmeSectionTab("Wallet", Icons.Default.AccountBalanceWallet, "ume_tab_wallet"))
            add(UmeSectionTab("Plans & IAP", Icons.Default.WorkspacePremium, "ume_tab_plans"))
            add(UmeSectionTab("Affiliate", Icons.Default.Link, "ume_tab_affiliate"))
            if (isAdmin) {
                add(UmeSectionTab("Admin", Icons.Default.AdminPanelSettings, "ume_tab_admin"))
            }
        }
    }
    var selectedTabIdx by remember(initialTabIndex) { mutableIntStateOf(initialTabIndex) }
    val safeIndex = selectedTabIdx.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Universal Monetization Engine",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Plan: ${subscription.effectivePlanTier().displayName} • Usage: $dailyUsed/$dailyLimit today",
                    fontSize = 12.sp,
                    color = IndigoPrimaryLight
                )
            }
            IconButton(
                onClick = { umeViewModel.refreshAll(context) },
                enabled = !isLoading,
                modifier = Modifier.testTag("ume_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Monetization Data",
                    tint = CyanAccentLight
                )
            }
        }

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = IndigoPrimary
            )
        }

        statusMessage?.let { msg ->
            Surface(
                color = IndigoPrimary.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { umeViewModel.clearStatusMessage() }) {
                        Text("Dismiss", fontSize = 11.sp)
                    }
                }
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(tabs) { idx, tab ->
                val selected = safeIndex == idx
                Surface(
                    color = if (selected) IndigoPrimary else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { selectedTabIdx = idx }
                        .testTag(tab.tag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tab.title,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (safeIndex) {
                0 -> UmeDashboardTab(
                    dashboard = dashboard,
                    selectedPeriod = selectedPeriod,
                    subscription = subscription,
                    config = config,
                    onSelectPeriod = { umeViewModel.selectPeriod(it) }
                )
                1 -> UmeWalletTab(
                    wallet = wallet,
                    transactions = transactions,
                    rewards = rewards,
                    config = config,
                    onWatchRewardedAd = {
                        if (activity != null) {
                            umeViewModel.watchVerifiedRewardedAd(activity)
                        } else {
                            Toast.makeText(context, "Activity unavailable for ad playback.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onGoToPlans = { selectedTabIdx = 2 },
                    onFilterSelected = { filter -> umeViewModel.refreshWalletAndHistory(filter) }
                )
                2 -> UmePlansTab(
                    subscription = subscription,
                    config = config,
                    catalog = billingCatalog,
                    purchases = purchases,
                    isPlayReady = isPlayReady,
                    onPurchaseProduct = { item ->
                        if (activity != null) {
                            UmeBillingService.launchPurchase(activity, item, subscription)
                        } else {
                            Toast.makeText(context, "Activity unavailable for Play checkout.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRestorePurchases = { UmeBillingService.restoreAndSyncPurchases(silent = false) },
                    onSyncStatus = { umeViewModel.syncSubscriptionNow(context) },
                    onManageSubscription = { sku ->
                        UmeBillingService.openPlaySubscriptionManagement(context, sku)
                    }
                )
                3 -> UmeAffiliateTab(
                    campaigns = campaigns,
                    defaultTag = config.amazonAffiliateTag,
                    onCreateCampaign = { title, url, tag ->
                        umeViewModel.createAffiliateCampaign(title, url, tag)
                    },
                    onTrackClick = { campaignId ->
                        umeViewModel.trackAffiliateClick(campaignId)
                    }
                )
                4 -> if (isAdmin) {
                    val vsViewModel: VideoStudioViewModel = viewModel()
                    val vsAdminDashboard by vsViewModel.adminDashboard.collectAsState()
                    val musicViewModel: MusicViewModel = viewModel()
                    val musicAdminState by musicViewModel.adminState.collectAsState()
                    val musicBusy by musicViewModel.isBusy.collectAsState()
                    LaunchedEffect(isAdmin) {
                        musicViewModel.refreshAdminOverview(silent = true)
                    }
                    UmeAdminTab(
                        overview = adminOverview,
                        currentConfig = config,
                        purchases = purchases,
                        onSaveConfig = { umeViewModel.saveAdminConfig(it) },
                        onAdjustUser = { uid, delta, tier, reason ->
                            umeViewModel.adminAdjustUser(uid, delta, tier, reason)
                        },
                        onRecordCommission = { cid, usd, ref ->
                            umeViewModel.adminRecordVerifiedAffiliateCommission(cid, usd, ref)
                        },
                        videoAdminDashboard = vsAdminDashboard,
                        onRefreshVideoAdmin = { vsViewModel.loadAdminDashboard() },
                        onSaveVideoProvider = { pId, type, name, en, model, ep, prio, key, proj, loc ->
                            vsViewModel.adminSaveProvider(pId, type, name, en, model, ep, prio, key, proj, loc)
                        },
                        onResolveVideoJob = { jobId, action, reason ->
                            vsViewModel.adminResolveJob(jobId, action, reason)
                        },
                        onResolveVideoReport = { repId, status, notes ->
                            vsViewModel.adminResolveReport(repId, status, notes)
                        },
                        musicAdminSectionContent = {
                            MusicAdminSection(
                                adminState = musicAdminState,
                                isBusy = musicBusy,
                                onRefresh = { musicViewModel.refreshAdminOverview() },
                                onReviewArtist = { appId, artId, act, notes ->
                                    musicViewModel.adminReviewArtist(appId, artId, act, notes)
                                },
                                onModerateTrack = { tId, status, notes ->
                                    musicViewModel.adminModerateTrack(tId, status, notes)
                                },
                                onSaveGenre = { name, active -> musicViewModel.adminSaveGenre(name, active) },
                                onUpdateRoyaltySettings = { settings -> musicViewModel.adminUpdateRoyaltySettings(settings) },
                                onDistributeAdPool = { period, usd -> musicViewModel.adminDistributeAdPool(period, usd) },
                                onReversePurchase = { txId, status, reason ->
                                    musicViewModel.adminReversePurchase(txId, status, reason)
                                },
                                onProcessWithdrawal = { wId, act, ref, conf, notes ->
                                    musicViewModel.adminProcessWithdrawal(wId, act, ref, conf, notes)
                                },
                                onResolveReport = { rId, status, notes ->
                                    musicViewModel.adminResolveReport(rId, status, notes)
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

internal fun formatUsd(amount: Double): String {
    return NumberFormat.getCurrencyInstance(Locale.US).format(amount)
}

internal fun formatTimestamp(ms: Long): String {
    if (ms <= 0L) return "Pending"
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ms))
}
