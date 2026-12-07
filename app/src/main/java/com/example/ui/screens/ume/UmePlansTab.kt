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
import java.util.Locale

private data class UsdPlanMetadata(
    val tier: UmePlanTier,
    val badgeLabel: String,
    val headlinePrice: String,
    val subtitle: String,
    val accent: Color,
    val dailyLimitProvider: (UmeMonetizationConfig) -> Int,
    val features: List<String>
)

@Composable
fun UmePlansTab(
    subscription: UmeSubscription,
    config: UmeMonetizationConfig,
    catalog: List<UmePlayProductItem>,
    purchases: List<UmePurchaseTransaction> = emptyList(),
    isPlayReady: Boolean,
    onPurchaseProduct: (UmePlayProductItem) -> Unit,
    onRestorePurchases: () -> Unit,
    onSyncStatus: () -> Unit = {},
    onManageSubscription: (String) -> Unit
) {
    val effectiveTier = remember(subscription) { subscription.effectivePlanTier() }
    val isEntitled = remember(subscription) { subscription.isEntitled() }

    val primaryUsdProducts = remember(catalog, config) {
        val coreIds = setOf(
            config.subscriptionProducts.basicMonthlyProductId.ifBlank { "basic_monthly_usd_3" },
            config.subscriptionProducts.standardMonthlyProductId.ifBlank { "standard_monthly_usd_5" },
            config.subscriptionProducts.premiumMonthlyProductId.ifBlank { "premium_monthly_usd_10" }
        )
        val matched = catalog.filter { it.productType == "SUBS" && it.productId in coreIds }
        if (matched.isNotEmpty()) {
            matched
        } else {
            listOf(
                UmePlayProductItem(
                    productId = config.subscriptionProducts.basicMonthlyProductId.ifBlank { "basic_monthly_usd_3" },
                    title = "Basic Plan — \$3/month",
                    description = "Monthly auto-renewing Google Play subscription",
                    formattedPrice = "\$3.00 / month",
                    productType = "SUBS",
                    billingCycle = UmeBillingCycle.MONTHLY,
                    isConfigured = true,
                    amountUsdEstimate = 3.0,
                    currencyCode = "USD",
                    planTier = UmePlanTier.BASIC,
                    fallbackUsdPrice = "\$3.00 / month"
                ),
                UmePlayProductItem(
                    productId = config.subscriptionProducts.standardMonthlyProductId.ifBlank { "standard_monthly_usd_5" },
                    title = "Standard Plan — \$5/month",
                    description = "Monthly auto-renewing Google Play subscription",
                    formattedPrice = "\$5.00 / month",
                    productType = "SUBS",
                    billingCycle = UmeBillingCycle.MONTHLY,
                    isConfigured = true,
                    amountUsdEstimate = 5.0,
                    currencyCode = "USD",
                    planTier = UmePlanTier.STANDARD,
                    fallbackUsdPrice = "\$5.00 / month"
                ),
                UmePlayProductItem(
                    productId = config.subscriptionProducts.premiumMonthlyProductId.ifBlank { "premium_monthly_usd_10" },
                    title = "Premium Plan — \$10/month",
                    description = "Monthly auto-renewing Google Play subscription",
                    formattedPrice = "\$10.00 / month",
                    productType = "SUBS",
                    billingCycle = UmeBillingCycle.MONTHLY,
                    isConfigured = true,
                    amountUsdEstimate = 10.0,
                    currencyCode = "USD",
                    planTier = UmePlanTier.PREMIUM,
                    fallbackUsdPrice = "\$10.00 / month"
                )
            )
        }
    }

    val legacySubProducts = remember(catalog, primaryUsdProducts) {
        val primaryIds = primaryUsdProducts.map { it.productId }.toSet()
        catalog.filter { it.productType == "SUBS" && it.productId !in primaryIds && it.isConfigured }
    }
    val iapProducts = remember(catalog) {
        catalog.filter { it.productType == "INAPP" && it.isConfigured }
    }

    val planMetadataByTier = remember(config) {
        mapOf(
            UmePlanTier.BASIC to UsdPlanMetadata(
                tier = UmePlanTier.BASIC,
                badgeLabel = "STARTER",
                headlinePrice = "\$3.00 / month",
                subtitle = "Essential daily creator tools & captions",
                accent = CyanAccentLight,
                dailyLimitProvider = { it.basicDailyAiLimit },
                features = listOf(
                    "Up to ${config.basicDailyAiLimit} AI requests per day",
                    "Social captions, product descriptions & AI Copilot",
                    "Standard templates & social calendar tools",
                    "Monthly auto-renewal • Cancel anytime on Google Play"
                )
            ),
            UmePlanTier.STANDARD to UsdPlanMetadata(
                tier = UmePlanTier.STANDARD,
                badgeLabel = "MOST POPULAR",
                headlinePrice = "\$5.00 / month",
                subtitle = "Unlock AI Video Generator & advanced copywriting",
                accent = IndigoPrimaryLight,
                dailyLimitProvider = { it.standardDailyAiLimit },
                features = listOf(
                    "Up to ${config.standardDailyAiLimit} AI requests per day",
                    "Unlocks AI Video Generator & video script pipelines",
                    "Blog posts, Email newsletters & Ad Copy formats",
                    "Reduced ads • Monthly auto-renewal via Google Play"
                )
            ),
            UmePlanTier.PREMIUM to UsdPlanMetadata(
                tier = UmePlanTier.PREMIUM,
                badgeLabel = "FULL SUITE",
                headlinePrice = "\$10.00 / month",
                subtitle = "AI Video Director, priority processing & all tools",
                accent = EmeraldSuccess,
                dailyLimitProvider = { it.premiumDailyAiLimit },
                features = listOf(
                    "Up to ${config.premiumDailyAiLimit} AI requests per day",
                    "Full AI Video Generator + AI Video Director suite",
                    "Priority video & content processing queue",
                    "Ad-free workspace • Monthly auto-renewal in USD"
                )
            )
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ume_plans_tab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // Payment Issue / Grace Period / On Hold Alert Banner
        if (subscription.paymentIssue || subscription.status.uppercase() in setOf("ON_HOLD", "GRACE_PERIOD", "EXPIRED", "REVOKED")) {
            item {
                val isCriticalHold = subscription.status.uppercase() in setOf("ON_HOLD", "EXPIRED", "REVOKED")
                val bannerColor = if (isCriticalHold) RoseError else AmberWarning
                Card(
                    colors = CardDefaults.cardColors(containerColor = bannerColor.copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("subscription_alert_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = "Subscription Status Alert",
                                tint = bannerColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = when (subscription.status.uppercase()) {
                                    "GRACE_PERIOD" -> "Payment Issue — Grace Period Active"
                                    "ON_HOLD" -> "Subscription Paused (Account On Hold)"
                                    "REVOKED" -> "Subscription Refunded / Revoked"
                                    "EXPIRED" -> "Subscription Expired"
                                    else -> "Payment Attention Required"
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = subscription.lastStatusReason.ifBlank {
                                if (isCriticalHold) {
                                    "Paid features have been automatically restricted until billing is updated on Google Play."
                                } else {
                                    "Google Play could not process your renewal payment. Update your payment method to avoid losing access."
                                }
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onManageSubscription(subscription.productId) },
                            colors = ButtonDefaults.buttonColors(containerColor = bannerColor),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("fix_payment_manage_btn")
                        ) {
                            Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Update Payment on Google Play", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Active Membership Status Banner
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, IndigoPrimary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().testTag("membership_status_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Subscription & Entitlement",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isEntitled && subscription.priceUsdMonthly > 0.0) {
                                    "${effectiveTier.displayName} Plan (\$${subscription.priceUsdMonthly.toInt()}/month USD)"
                                } else {
                                    "${effectiveTier.displayName} Plan (Free Tier)"
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = IndigoPrimaryLight
                            )
                        }
                        Surface(
                            color = if (isPlayReady) EmeraldSuccess.copy(alpha = 0.15f) else AmberWarning.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (isPlayReady) "Google Play Ready" else "Play Standby",
                                color = if (isPlayReady) EmeraldSuccess else AmberWarning,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val statusColor = when (subscription.status.uppercase()) {
                            "ACTIVE", "TRIALING" -> EmeraldSuccess
                            "CANCELED", "GRACE_PERIOD" -> AmberWarning
                            else -> RoseError
                        }
                        Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "STATUS: ${subscription.status}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (subscription.priorityProcessing && isEntitled) {
                            Surface(color = IndigoPrimary.copy(alpha = 0.18f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = "PRIORITY PROCESSING",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IndigoPrimaryLight,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (subscription.trialActive && isEntitled) {
                            Surface(color = CyanAccent.copy(alpha = 0.18f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = "TRIAL ACTIVE",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = CyanAccentLight,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (subscription.currentPeriodEndMs > 0L && subscription.billingCycle != UmeBillingCycle.LIFETIME) {
                        Text(
                            text = if (subscription.autoRenewing) {
                                "Next billing renewal: ${formatTimestamp(subscription.currentPeriodEndMs)} • Auto-renew: On"
                            } else {
                                "Access ends on: ${formatTimestamp(subscription.currentPeriodEndMs)} • Auto-renew: Off (Canceled)"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!isEntitled) {
                        Text(
                            text = "Free tier active (${config.freeDailyAiLimit} daily AI requests). Upgrade below for higher limits & Video Studio.",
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
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ume_restore_purchases_btn")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onSyncStatus,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("ume_sync_subscription_btn")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sync", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { onManageSubscription(subscription.productId) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                                .testTag("ume_manage_subscription_btn")
                        ) {
                            Icon(Icons.Default.ManageAccounts, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Manage / Cancel", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Section Header: Monthly USD Plans
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "AI Pro oo1 Monthly Plans (USD)",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Billed monthly in USD via Google Play Billing with automatic renewal and cross-device backend verification.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Three USD Subscription Plan Cards ($3/mo Basic, $5/mo Standard, $10/mo Premium)
        items(primaryUsdProducts, key = { it.productId }) { product ->
            val meta = planMetadataByTier[product.planTier]
            val targetRank = product.planTier.effectiveRank
            val currentRank = if (isEntitled) effectiveTier.effectiveRank else 0
            val isSameActivePlan = isEntitled &&
                (effectiveTier == product.planTier || subscription.productId == product.productId) &&
                subscription.autoRenewing
            val isSameCanceledPlan = isEntitled &&
                (effectiveTier == product.planTier || subscription.productId == product.productId) &&
                !subscription.autoRenewing

            val ctaLabel = when {
                isSameActivePlan -> "Current Plan"
                isSameCanceledPlan -> "Renew"
                currentRank == 0 -> "Subscribe"
                targetRank > currentRank -> "Upgrade"
                else -> "Downgrade"
            }

            UsdSubscriptionPlanCard(
                product = product,
                metadata = meta,
                isCurrentPlan = isSameActivePlan || isSameCanceledPlan,
                ctaLabel = ctaLabel,
                ctaEnabled = !isSameActivePlan && product.isConfigured,
                onAction = { onPurchaseProduct(product) }
            )
        }

        // Optional Legacy Subscription SKUs if configured by Admin
        if (legacySubProducts.isNotEmpty()) {
            item {
                Text(
                    text = "Additional Subscriptions",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(legacySubProducts, key = { it.productId }) { product ->
                PlayProductRowCard(
                    product = product,
                    onBuy = { onPurchaseProduct(product) }
                )
            }
        }

        // In-App Credit Packs & One-Time Passes
        if (iapProducts.isNotEmpty()) {
            item {
                Text(
                    text = "In-App Credit Packs & One-Time Passes",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(iapProducts, key = { it.productId }) { product ->
                PlayProductRowCard(
                    product = product,
                    onBuy = { onPurchaseProduct(product) }
                )
            }
        }

        // Subscription & Purchase History
        item {
            Text(
                text = "Subscription & Purchase History",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (purchases.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("purchase_history_empty")
                ) {
                    Text(
                        text = "No verified Google Play subscription or in-app purchase transactions recorded yet.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(purchases, key = { it.txId }) { tx ->
                PurchaseHistoryCard(tx = tx)
            }
        }
    }
}

@Composable
private fun UsdSubscriptionPlanCard(
    product: UmePlayProductItem,
    metadata: UsdPlanMetadata?,
    isCurrentPlan: Boolean,
    ctaLabel: String,
    ctaEnabled: Boolean,
    onAction: () -> Unit
) {
    val accent = metadata?.accent ?: IndigoPrimaryLight
    val displayPrice = product.formattedPrice.ifBlank { metadata?.headlinePrice ?: product.fallbackUsdPrice }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrentPlan) accent.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isCurrentPlan) 2.dp else 1.dp,
            color = if (isCurrentPlan) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("usd_plan_card_${product.planTier.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${product.planTier.displayName} Plan",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            color = accent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (isCurrentPlan) "ACTIVE" else (metadata?.badgeLabel ?: "MONTHLY"),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (metadata != null) {
                        Text(
                            text = metadata.subtitle,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = displayPrice,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent
                    )
                    Text(
                        text = "USD • Monthly",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Free trial pill is shown ONLY when Play Console offer actually configures a 0-price trial phase
            if (product.hasFreeTrial && product.freeTrialLabel.isNotBlank()) {
                Surface(
                    color = EmeraldSuccess.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("plan_trial_badge_${product.planTier.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = product.freeTrialLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSuccess
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                (metadata?.features ?: listOf(product.description)).forEach { feat ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = feat,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Button(
                onClick = onAction,
                enabled = ctaEnabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (ctaLabel == "Downgrade") MaterialTheme.colorScheme.secondary else accent,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ume_buy_${product.productId}")
            ) {
                Text(
                    text = if (ctaLabel == "Current Plan") "Current Plan Active" else "$ctaLabel • $displayPrice",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (ctaEnabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PurchaseHistoryCard(tx: UmePurchaseTransaction) {
    val formattedAmt = String.format(Locale.US, "\$%.2f %s", tx.amountUsd, tx.currencyCode)
    val statusColor = when (tx.verificationStatus.uppercase()) {
        "VERIFIED", "VERIFIED_PLAY_API", "GRANTED" -> EmeraldSuccess
        "PENDING", "PENDING_PLAY_API_CREDENTIALS" -> AmberWarning
        else -> RoseError
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("purchase_history_item_${tx.txId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${tx.productId} (${tx.planGranted.ifBlank { tx.productType }})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${formatTimestamp(tx.createdAtMs)} • Order: ${tx.orderId.ifBlank { tx.txId.take(14) }}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = formattedAmt,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp,
                    color = CyanAccentLight
                )
                Surface(color = statusColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = tx.verificationStatus,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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
