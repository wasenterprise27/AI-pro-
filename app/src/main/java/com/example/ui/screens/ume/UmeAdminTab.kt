package com.example.ui.screens.ume

import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.monetization.*
import com.example.ui.screens.videostudio.VideoStudioAdminSection
import com.example.ui.theme.*
import com.example.videostudio.VideoAdminDashboardData

@Composable
fun UmeAdminTab(
    overview: UmeAdminOverview?,
    currentConfig: UmeMonetizationConfig,
    purchases: List<UmePurchaseTransaction>,
    onSaveConfig: (UmeMonetizationConfig) -> Unit,
    onAdjustUser: (uid: String, creditDelta: Int, tier: UmePlanTier?, reason: String) -> Unit,
    onRecordCommission: (campaignId: String, amountUsd: Double, providerRef: String) -> Unit,
    videoAdminDashboard: VideoAdminDashboardData? = null,
    onRefreshVideoAdmin: () -> Unit = {},
    onSaveVideoProvider: (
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
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onResolveVideoJob: (jobId: String, action: String, reason: String) -> Unit = { _, _, _ -> },
    onResolveVideoReport: (reportId: String, status: String, reviewNotes: String) -> Unit = { _, _, _ -> },
    musicAdminSectionContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current

    var monetizationEnabled by remember(currentConfig) { mutableStateOf(currentConfig.monetizationEnabled) }
    var adTestMode by remember(currentConfig) { mutableStateOf(currentConfig.adTestModeEnabled) }
    var adsReducedPro by remember(currentConfig) { mutableStateOf(currentConfig.adsReducedForPro) }
    var adsRemovedBusiness by remember(currentConfig) { mutableStateOf(currentConfig.adsRemovedForBusiness) }

    var admobAppId by remember(currentConfig) { mutableStateOf(currentConfig.admobAppId) }
    var bannerUnitId by remember(currentConfig) { mutableStateOf(currentConfig.bannerAdUnitId) }
    var interstitialUnitId by remember(currentConfig) { mutableStateOf(currentConfig.interstitialAdUnitId) }
    var rewardedUnitId by remember(currentConfig) { mutableStateOf(currentConfig.rewardedAdUnitId) }
    var nativeUnitId by remember(currentConfig) { mutableStateOf(currentConfig.nativeAdUnitId) }

    var basicMonthlySku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.basicMonthlyProductId) }
    var standardMonthlySku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.standardMonthlyProductId) }
    var premiumMonthlySku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.premiumMonthlyProductId) }
    var proMonthlySku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.proMonthlyProductId) }
    var proAnnualSku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.proAnnualProductId) }
    var bizMonthlySku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.businessMonthlyProductId) }
    var bizAnnualSku by remember(currentConfig) { mutableStateOf(currentConfig.subscriptionProducts.businessAnnualProductId) }

    var credits100Sku by remember(currentConfig) { mutableStateOf(currentConfig.iapProducts.credits100ProductId) }
    var proLifetimeSku by remember(currentConfig) { mutableStateOf(currentConfig.iapProducts.proLifetimeProductId) }
    var bizPassSku by remember(currentConfig) { mutableStateOf(currentConfig.iapProducts.businessPassProductId) }

    var rewardAmountText by remember(currentConfig) { mutableStateOf(currentConfig.rewardedAdCreditAmount.toString()) }
    var freeLimitText by remember(currentConfig) { mutableStateOf(currentConfig.freeDailyAiLimit.toString()) }
    var basicLimitText by remember(currentConfig) { mutableStateOf(currentConfig.basicDailyAiLimit.toString()) }
    var standardLimitText by remember(currentConfig) { mutableStateOf(currentConfig.standardDailyAiLimit.toString()) }
    var proLimitText by remember(currentConfig) { mutableStateOf(currentConfig.proDailyAiLimit.toString()) }
    var premiumLimitText by remember(currentConfig) { mutableStateOf(currentConfig.premiumDailyAiLimit.toString()) }
    var bizLimitText by remember(currentConfig) { mutableStateOf(currentConfig.businessDailyAiLimit.toString()) }
    var adCooldownText by remember(currentConfig) { mutableStateOf(currentConfig.interstitialCooldownSeconds.toString()) }
    var affiliateTagText by remember(currentConfig) { mutableStateOf(currentConfig.amazonAffiliateTag) }

    var targetUidInput by remember { mutableStateOf("") }
    var adjustCreditsInput by remember { mutableStateOf("0") }
    var adjustReasonInput by remember { mutableStateOf("") }
    var adjustTier by remember { mutableStateOf<UmePlanTier?>(null) }

    var affCampaignIdInput by remember { mutableStateOf("") }
    var affUsdInput by remember { mutableStateOf("") }
    var affRefInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Overview Summary
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Administrator Monetization Console", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = EmeraldSuccess)
                    val monthly = overview?.monthlyReport
                    Text(
                        text = "Monthly Est. AdMob: ${formatUsd(monthly?.estimatedAdMobRevenueUsd ?: 0.0)} • Verified Subs: ${formatUsd(monthly?.verifiedSubscriptionRevenueUsd ?: 0.0)} • Verified IAP: ${formatUsd(monthly?.verifiedIapRevenueUsd ?: 0.0)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Active Users: ${overview?.activeUsers ?: 0} • Premium Subscribers: ${overview?.premiumSubscribers ?: 0} • Purchases Logged: ${(overview?.recentPurchases ?: purchases).size}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Monetization Settings Editor (Requirement #11)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Monetization Settings", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                    AdminToggleRow("Monetization Active", monetizationEnabled) { monetizationEnabled = it }
                    AdminToggleRow("AdMob Test Mode", adTestMode) { adTestMode = it }
                    AdminToggleRow("Reduce Ads for Pro", adsReducedPro) { adsReducedPro = it }
                    AdminToggleRow("Remove Ads for Business", adsRemovedBusiness) { adsRemovedBusiness = it }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    Text("Google AdMob IDs", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = IndigoPrimaryLight)

                    OutlinedTextField(value = admobAppId, onValueChange = { admobAppId = it }, label = { Text("AdMob App ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bannerUnitId, onValueChange = { bannerUnitId = it }, label = { Text("Banner Ad Unit ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = interstitialUnitId, onValueChange = { interstitialUnitId = it }, label = { Text("Interstitial Ad Unit ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = rewardedUnitId, onValueChange = { rewardedUnitId = it }, label = { Text("Rewarded Ad Unit ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nativeUnitId, onValueChange = { nativeUnitId = it }, label = { Text("Native Ad Unit ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    Text("Google Play Product IDs", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = CyanAccentLight)

                    OutlinedTextField(value = basicMonthlySku, onValueChange = { basicMonthlySku = it }, label = { Text("Basic \$3/mo Subscription ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = standardMonthlySku, onValueChange = { standardMonthlySku = it }, label = { Text("Standard \$5/mo Subscription ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = premiumMonthlySku, onValueChange = { premiumMonthlySku = it }, label = { Text("Premium \$10/mo Subscription ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = proMonthlySku, onValueChange = { proMonthlySku = it }, label = { Text("Pro Monthly Subscription ID (Legacy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = proAnnualSku, onValueChange = { proAnnualSku = it }, label = { Text("Pro Annual Subscription ID (Legacy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bizMonthlySku, onValueChange = { bizMonthlySku = it }, label = { Text("Business Monthly Subscription ID (Legacy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bizAnnualSku, onValueChange = { bizAnnualSku = it }, label = { Text("Business Annual Subscription ID (Legacy)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = credits100Sku, onValueChange = { credits100Sku = it }, label = { Text("100 Credits IAP ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = proLifetimeSku, onValueChange = { proLifetimeSku = it }, label = { Text("Pro Lifetime IAP ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bizPassSku, onValueChange = { bizPassSku = it }, label = { Text("Business Pass IAP ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    Text("Quotas, Rewards & Affiliate Tag", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = AmberWarning)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = rewardAmountText, onValueChange = { rewardAmountText = it }, label = { Text("Reward Credits") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = adCooldownText, onValueChange = { adCooldownText = it }, label = { Text("Ad Cooldown (s)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = freeLimitText, onValueChange = { freeLimitText = it }, label = { Text("Free") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = basicLimitText, onValueChange = { basicLimitText = it }, label = { Text("Basic \$3") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = standardLimitText, onValueChange = { standardLimitText = it }, label = { Text("Std \$5") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = premiumLimitText, onValueChange = { premiumLimitText = it }, label = { Text("Prem \$10") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = proLimitText, onValueChange = { proLimitText = it }, label = { Text("Pro Limit") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = bizLimitText, onValueChange = { bizLimitText = it }, label = { Text("Biz Limit") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = affiliateTagText, onValueChange = { affiliateTagText = it }, label = { Text("Default Amazon Affiliate Tag") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Button(
                        onClick = {
                            onSaveConfig(
                                currentConfig.copy(
                                    monetizationEnabled = monetizationEnabled,
                                    adTestModeEnabled = adTestMode,
                                    admobAppId = admobAppId.trim(),
                                    bannerAdUnitId = bannerUnitId.trim(),
                                    interstitialAdUnitId = interstitialUnitId.trim(),
                                    rewardedAdUnitId = rewardedUnitId.trim(),
                                    nativeAdUnitId = nativeUnitId.trim(),
                                    interstitialCooldownSeconds = adCooldownText.toIntOrNull()?.coerceIn(15, 3600) ?: 120,
                                    adsReducedForPro = adsReducedPro,
                                    adsRemovedForBusiness = adsRemovedBusiness,
                                    rewardedAdCreditAmount = rewardAmountText.toIntOrNull()?.coerceIn(1, 100) ?: 5,
                                    freeDailyAiLimit = freeLimitText.toIntOrNull()?.coerceIn(1, 1000) ?: 10,
                                    basicDailyAiLimit = basicLimitText.toIntOrNull()?.coerceIn(5, 10000) ?: 50,
                                    standardDailyAiLimit = standardLimitText.toIntOrNull()?.coerceIn(10, 50000) ?: 250,
                                    proDailyAiLimit = proLimitText.toIntOrNull()?.coerceIn(10, 50000) ?: 250,
                                    premiumDailyAiLimit = premiumLimitText.toIntOrNull()?.coerceIn(50, 200000) ?: 2000,
                                    businessDailyAiLimit = bizLimitText.toIntOrNull()?.coerceIn(50, 200000) ?: 2000,
                                    subscriptionProducts = UmeSubscriptionProductsConfig(
                                        basicMonthlyProductId = basicMonthlySku.trim(),
                                        standardMonthlyProductId = standardMonthlySku.trim(),
                                        premiumMonthlyProductId = premiumMonthlySku.trim(),
                                        proMonthlyProductId = proMonthlySku.trim(),
                                        proAnnualProductId = proAnnualSku.trim(),
                                        businessMonthlyProductId = bizMonthlySku.trim(),
                                        businessAnnualProductId = bizAnnualSku.trim()
                                    ),
                                    iapProducts = UmeIapProductsConfig(
                                        credits100ProductId = credits100Sku.trim(),
                                        proLifetimeProductId = proLifetimeSku.trim(),
                                        businessPassProductId = bizPassSku.trim()
                                    ),
                                    amazonAffiliateTag = affiliateTagText.trim()
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ume_admin_save_config_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Monetization Configuration", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // User Wallet & Plan Adjustment
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("User Wallet & Plan Adjustment", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    OutlinedTextField(value = targetUidInput, onValueChange = { targetUidInput = it }, label = { Text("Target User UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = adjustCreditsInput, onValueChange = { adjustCreditsInput = it }, label = { Text("Credit Delta (e.g. 50 or -10)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = adjustReasonInput, onValueChange = { adjustReasonInput = it }, label = { Text("Audit Reason") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(UmePlanTier.entries) { tier ->
                            FilterChip(
                                selected = adjustTier == tier,
                                onClick = { adjustTier = if (adjustTier == tier) null else tier },
                                label = { Text(tier.displayName, fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val delta = adjustCreditsInput.toIntOrNull() ?: 0
                            if (targetUidInput.isBlank() || adjustReasonInput.length < 3) {
                                Toast.makeText(context, "Provide target UID and audit reason.", Toast.LENGTH_SHORT).show()
                            } else {
                                onAdjustUser(targetUidInput.trim(), delta, adjustTier, adjustReasonInput.trim())
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Apply Server Adjustment", fontSize = 12.sp)
                    }
                }
            }
        }

        // Verified Affiliate Commission Recording
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Record Verified Affiliate Commission", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    OutlinedTextField(value = affCampaignIdInput, onValueChange = { affCampaignIdInput = it }, label = { Text("Campaign ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = affUsdInput, onValueChange = { affUsdInput = it }, label = { Text("Verified Commission USD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = affRefInput, onValueChange = { affRefInput = it }, label = { Text("Provider Reference / Order ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val usd = affUsdInput.toDoubleOrNull()
                            if (affCampaignIdInput.isBlank() || usd == null || usd <= 0.0 || affRefInput.length < 3) {
                                Toast.makeText(context, "Enter campaign ID, positive USD amount, and provider ref.", Toast.LENGTH_SHORT).show()
                            } else {
                                onRecordCommission(affCampaignIdInput.trim(), usd, affRefInput.trim())
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Confirm Verified Commission", fontSize = 12.sp)
                    }
                }
            }
        }

        // AI Video Studio Admin Section (Providers, Credit Pricing, Jobs & Moderation Reports)
        item {
            VideoStudioAdminSection(
                dashboard = videoAdminDashboard,
                currentConfig = currentConfig,
                onRefresh = onRefreshVideoAdmin,
                onSaveCostsConfig = onSaveConfig,
                onSaveProvider = onSaveVideoProvider,
                onResolveJob = onResolveVideoJob,
                onResolveReport = onResolveVideoReport
            )
        }

        if (musicAdminSectionContent != null) {
            item {
                musicAdminSectionContent()
            }
        }
    }
}

@Composable
private fun AdminToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
