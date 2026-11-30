package com.example.ui.screens.ume

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.admob.AdMobBanner
import com.example.monetization.*
import com.example.ui.theme.*

@Composable
fun UmeDashboardTab(
    dashboard: UmeRevenueDashboardData,
    selectedPeriod: UmeReportPeriod,
    subscription: UmeSubscription,
    config: UmeMonetizationConfig,
    onSelectPeriod: (UmeReportPeriod) -> Unit
) {
    val activeReport = when (selectedPeriod) {
        UmeReportPeriod.DAILY -> dashboard.dailyReport
        UmeReportPeriod.WEEKLY -> dashboard.weeklyReport
        UmeReportPeriod.MONTHLY -> dashboard.monthlyReport
    }

    val verifiedTotal =
        activeReport.verifiedSubscriptionRevenueUsd +
            activeReport.verifiedIapRevenueUsd +
            activeReport.verifiedAffiliateCommissionUsd

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (dashboard.isConnectedToCloud) EmeraldSuccess.copy(alpha = 0.4f)
                    else AmberWarning.copy(alpha = 0.4f)
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (dashboard.isConnectedToCloud) "Live Connected Data" else "Local Session Mode",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (dashboard.isConnectedToCloud) EmeraldSuccess else AmberWarning
                        )
                        Text(
                            text = "Estimated AdMob revenue is reported separately from verified Play Billing and affiliate payments.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Period selector: Daily / Weekly / Monthly
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                UmeReportPeriod.entries.forEach { period ->
                    val isSelected = selectedPeriod == period
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectPeriod(period) },
                        label = { Text(period.label, fontSize = 12.sp) },
                        modifier = Modifier.weight(1f).testTag("ume_period_${period.apiKey.lowercase()}")
                    )
                }
            }
        }

        // Period Totals Breakdown (Daily / Weekly / Monthly)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${selectedPeriod.label} Revenue Overview",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UmeMetricTile(
                            title = "Est. Ad Revenue",
                            value = formatUsd(activeReport.estimatedAdMobRevenueUsd),
                            subtitle = "AdMob Estimates Only",
                            accent = AmberWarning,
                            icon = Icons.Default.AdsClick,
                            modifier = Modifier.weight(1f)
                        )
                        UmeMetricTile(
                            title = "Verified Payments",
                            value = formatUsd(verifiedTotal),
                            subtitle = "Subs + IAP + Affiliate",
                            accent = EmeraldSuccess,
                            icon = Icons.Default.Verified,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        UmeCompactStat("Daily Total", formatUsd(dashboard.dailyReport.estimatedAdMobRevenueUsd + dashboard.dailyReport.verifiedSubscriptionRevenueUsd + dashboard.dailyReport.verifiedIapRevenueUsd + dashboard.dailyReport.verifiedAffiliateCommissionUsd))
                        UmeCompactStat("Weekly Total", formatUsd(dashboard.weeklyReport.estimatedAdMobRevenueUsd + dashboard.weeklyReport.verifiedSubscriptionRevenueUsd + dashboard.weeklyReport.verifiedIapRevenueUsd + dashboard.weeklyReport.verifiedAffiliateCommissionUsd))
                        UmeCompactStat("Monthly Total", formatUsd(dashboard.monthlyReport.estimatedAdMobRevenueUsd + dashboard.monthlyReport.verifiedSubscriptionRevenueUsd + dashboard.monthlyReport.verifiedIapRevenueUsd + dashboard.monthlyReport.verifiedAffiliateCommissionUsd))
                    }
                }
            }
        }

        // Detailed Stream Breakdown
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    UmeMetricTile(
                        title = "Subscription Revenue",
                        value = formatUsd(activeReport.verifiedSubscriptionRevenueUsd),
                        subtitle = "${activeReport.subscriptionPurchases} verified subs",
                        accent = IndigoPrimaryLight,
                        icon = Icons.Default.WorkspacePremium,
                        modifier = Modifier.weight(1f)
                    )
                    UmeMetricTile(
                        title = "In-App Purchases",
                        value = formatUsd(activeReport.verifiedIapRevenueUsd),
                        subtitle = "${activeReport.inAppPurchases} verified IAPs",
                        accent = CyanAccentLight,
                        icon = Icons.Default.ShoppingCart,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    UmeMetricTile(
                        title = "Affiliate Commissions",
                        value = formatUsd(activeReport.verifiedAffiliateCommissionUsd),
                        subtitle = "${dashboard.userAffiliateClicks} tracked clicks",
                        accent = PurpleAccentLight,
                        icon = Icons.Default.Link,
                        modifier = Modifier.weight(1f)
                    )
                    UmeMetricTile(
                        title = "Rewarded Completions",
                        value = "${activeReport.rewardedCompletions}",
                        subtitle = "${activeReport.adImpressions} ad impressions",
                        accent = EmeraldSuccess,
                        icon = Icons.Default.PlayCircle,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    UmeMetricTile(
                        title = "Active Users",
                        value = "${dashboard.activeUsers}",
                        subtitle = "Connected wallets",
                        accent = IndigoPrimary,
                        icon = Icons.Default.Group,
                        modifier = Modifier.weight(1f)
                    )
                    UmeMetricTile(
                        title = "Premium Subscribers",
                        value = "${dashboard.premiumSubscribers}",
                        subtitle = "${activeReport.aiCreditsConsumed} AI credits used",
                        accent = CyanAccent,
                        icon = Icons.Default.Star,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Policy-compliant AdMob Banner placement (hidden for Business / reduced for Pro)
        if (UmeAdMobController.shouldShowAdsForTier(subscription.planTier, config)) {
            item {
                AdMobBanner(adUnitId = UmeAdMobController.resolveBannerUnitId(config))
            }
        }
    }
}

@Composable
internal fun UmeMetricTile(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(16.dp))
                Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = accent)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun UmeCompactStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}
