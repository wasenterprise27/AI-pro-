package com.example.ui.screens.ume

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.example.monetization.*
import com.example.ui.theme.*

@Composable
fun UmePlansTab(
    subscription: UmeSubscription,
    config: UmeMonetizationConfig,
    catalog: List<UmePlayProductItem>,
    isPlayReady: Boolean,
    onPurchaseProduct: (UmePlayProductItem) -> Unit,
    onRestorePurchases: () -> Unit,
    onManageSubscription: (String) -> Unit
) {
    var selectedCycle by remember { mutableStateOf(UmeBillingCycle.MONTHLY) }

    val subProducts = remember(catalog, selectedCycle) {
        catalog.filter { it.productType == "SUBS" && it.billingCycle == selectedCycle }
    }
    val iapProducts = remember(catalog) {
        catalog.filter { it.productType == "INAPP" }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Active Subscription Banner
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, IndigoPrimary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Membership Status", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Surface(
                            color = if (isPlayReady) EmeraldSuccess.copy(alpha = 0.15f) else AmberWarning.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (isPlayReady) "Google Play Ready" else "Play Store Standby",
                                color = if (isPlayReady) EmeraldSuccess else AmberWarning,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = "${subscription.planTier.displayName} Plan (${subscription.billingCycle.label}) • ${subscription.status}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = IndigoPrimaryLight
                    )

                    if (subscription.currentPeriodEndMs > 0L && subscription.billingCycle != UmeBillingCycle.LIFETIME) {
                        Text(
                            text = "Renewal / Expiry: ${formatTimestamp(subscription.currentPeriodEndMs)} • Auto-renew: ${if (subscription.autoRenewing) "On" else "Off"}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRestorePurchases,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ume_restore_purchases_btn")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { onManageSubscription(subscription.productId) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ume_manage_subscription_btn")
                        ) {
                            Icon(Icons.Default.ManageAccounts, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Manage / Cancel", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Three Membership Tiers Comparison
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Membership Levels", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                PlanComparisonCard(
                    title = "Free Plan",
                    badge = if (subscription.planTier == UmePlanTier.FREE) "CURRENT" else null,
                    features = "${config.freeDailyAiLimit} AI generations/day • Standard tools • Ads enabled",
                    accent = TextSecondaryDark
                )
                PlanComparisonCard(
                    title = "Pro Plan",
                    badge = if (subscription.planTier == UmePlanTier.PRO) "CURRENT" else null,
                    features = "${config.proDailyAiLimit} AI generations/day • Premium scripts & tools • ${if (config.adsReducedForPro) "Ads reduced/removed" else "Standard ads"}",
                    accent = IndigoPrimaryLight
                )
                PlanComparisonCard(
                    title = "Business Plan",
                    badge = if (subscription.planTier == UmePlanTier.BUSINESS) "CURRENT" else null,
                    features = "${config.businessDailyAiLimit} AI generations/day • Advanced agency features • Priority support • ${if (config.adsRemovedForBusiness) "Ad-free" else "Reduced ads"}",
                    accent = EmeraldSuccess
                )
            }
        }

        // Billing Cycle Toggle (Monthly / Annual)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(UmeBillingCycle.MONTHLY, UmeBillingCycle.ANNUAL).forEach { cycle ->
                    FilterChip(
                        selected = selectedCycle == cycle,
                        onClick = { selectedCycle = cycle },
                        label = { Text("${cycle.label} Billing", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f).testTag("ume_cycle_${cycle.name.lowercase()}")
                    )
                }
            }
        }

        item {
            Text(
                text = "Google Play Subscriptions (${selectedCycle.label})",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        if (subProducts.all { !it.isConfigured }) {
            item {
                Surface(
                    color = AmberWarning.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Already subscribed on Google Play? Tap Restore above to sync your active subscription, or ask Admin to link Play Console Subscription SKUs in Admin Settings.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        items(subProducts) { product ->
            PlayProductRowCard(
                product = product,
                onBuy = { onPurchaseProduct(product) }
            )
        }

        item {
            Text(
                text = "In-App Credit Packs & Passes",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        items(iapProducts) { product ->
            PlayProductRowCard(
                product = product,
                onBuy = { onPurchaseProduct(product) }
            )
        }
    }
}

@Composable
private fun PlanComparisonCard(
    title: String,
    badge: String?,
    features: String,
    accent: Color
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        border = if (badge != null) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = accent)
                Text(features, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badge != null) {
                Surface(color = accent.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayProductRowCard(
    product: UmePlayProductItem,
    onBuy: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(product.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(product.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = product.formattedPrice,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = CyanAccentLight
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onBuy,
                enabled = product.isConfigured,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                modifier = Modifier.heightIn(min = 48.dp).testTag("ume_buy_${product.productId.ifBlank { product.title }}")
            ) {
                Text(if (product.isConfigured) "Purchase" else "Set SKU", fontSize = 12.sp)
            }
        }
    }
}
