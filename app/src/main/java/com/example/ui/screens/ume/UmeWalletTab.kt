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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.monetization.*
import com.example.ui.theme.*

@Composable
fun UmeWalletTab(
    wallet: UmeWallet,
    transactions: List<UmeWalletTransaction>,
    rewards: List<UmeRewardTransaction>,
    config: UmeMonetizationConfig,
    onWatchRewardedAd: () -> Unit,
    onGoToPlans: () -> Unit,
    onFilterSelected: ((String) -> Unit)? = null
) {
    var historyFilter by remember { mutableStateOf("ALL") } // ALL, REWARD, USAGE, PURCHASE

    val filteredTx = remember(transactions, historyFilter) {
        when (historyFilter) {
            "REWARD" -> transactions.filter { it.type == "REWARD_CREDIT" }
            "USAGE" -> transactions.filter { it.type == "USAGE_DEBIT" }
            "PURCHASE" -> transactions.filter { it.type == "PURCHASE_CREDIT" }
            else -> transactions
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Server-Verified Virtual Wallet Balance Card (No client balance manipulation, no cash withdrawal)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, IndigoPrimary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().testTag("ume_wallet_balance_card")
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
                        Text("Virtual Credit Wallet", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Surface(
                            color = EmeraldSuccess.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Server-Verified",
                                color = EmeraldSuccess,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = "${wallet.availableCredits} Credits",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AmberWarning
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UmeMetricTile(
                            title = "Reward Credits",
                            value = "${wallet.rewardCredits}",
                            subtitle = "Verified ads",
                            accent = EmeraldSuccess,
                            icon = Icons.Default.CardGiftcard,
                            modifier = Modifier.weight(1f)
                        )
                        UmeMetricTile(
                            title = "Purchased Credits",
                            value = "${wallet.purchasedCredits}",
                            subtitle = "Google Play IAP",
                            accent = CyanAccentLight,
                            icon = Icons.Default.ShoppingBag,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onWatchRewardedAd,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ume_watch_rewarded_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Watch Ad (+${config.rewardedAdCreditAmount})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onGoToPlans,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ume_buy_credits_shortcut_btn")
                        ) {
                            Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Buy Credits", fontSize = 12.sp)
                        }
                    }

                    Text(
                        text = "Credits are virtual in-app usage tokens processed by Cloud Functions. Credits cannot be withdrawn for real money.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Filter Chips for Ledger
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("ALL" to "All", "REWARD" to "Rewards", "PURCHASE" to "Purchases", "USAGE" to "Usage").forEach { (key, label) ->
                    FilterChip(
                        selected = historyFilter == key,
                        onClick = {
                            historyFilter = key
                            onFilterSelected?.invoke(key)
                        },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (filteredTx.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "No wallet transactions recorded for this filter yet.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filteredTx, key = { it.txId }) { tx ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tx.type.replace("_", " "), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("${tx.source} • ${formatTimestamp(tx.createdAtMs)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val sign = if (tx.amountDelta >= 0) "+" else ""
                            Text(
                                text = "$sign${tx.amountDelta}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                color = if (tx.amountDelta >= 0) EmeraldSuccess else RoseError
                            )
                            Text("Bal: ${tx.balanceAfter}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (rewards.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Rewarded Ad Verifications (${rewards.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(rewards.take(5), key = { it.rewardId }) { rew ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("+${rew.rewardAmount} Credits (${rew.status})", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(rew.verificationMethod.ifBlank { "PENDING" }, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(formatTimestamp(rew.createdAtMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
