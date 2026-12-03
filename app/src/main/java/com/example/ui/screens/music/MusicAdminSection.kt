package com.example.ui.screens.music

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.music.*
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MusicAdminSection(
    adminState: MusicAdminState,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onReviewArtist: (applicationId: String, artistId: String, action: String, notes: String) -> Unit,
    onModerateTrack: (trackId: String, status: String, notes: String) -> Unit,
    onSaveGenre: (name: String, active: Boolean) -> Unit,
    onUpdateRoyaltySettings: (RoyaltySettings) -> Unit,
    onDistributeAdPool: (periodKey: String, verifiedAdMobUsd: Double) -> Unit,
    onReversePurchase: (purchaseTxId: String, status: String, reason: String) -> Unit,
    onProcessWithdrawal: (withdrawalId: String, action: String, ref: String, confirmed: Boolean, notes: String) -> Unit,
    onResolveReport: (reportId: String, status: String, notes: String) -> Unit
) {
    var periodKey by remember { mutableStateOf(SimpleDateFormat("yyyy-MM", Locale.US).format(Date())) }
    var adPoolUsdText by remember { mutableStateOf("") }
    var newGenreText by remember { mutableStateOf("") }

    var adArtistPct by remember(adminState.royaltySettings) { mutableStateOf(adminState.royaltySettings.adRevenueArtistPoolPct.toString()) }
    var paidArtistPct by remember(adminState.royaltySettings) { mutableStateOf(adminState.royaltySettings.paidDownloadArtistPct.toString()) }
    var minWithdraw by remember(adminState.royaltySettings) { mutableStateOf(adminState.royaltySettings.minimumWithdrawalUsd.toString()) }
    var storeFeePct by remember(adminState.royaltySettings) { mutableStateOf(adminState.royaltySettings.estimatedStoreFeePct.toString()) }
    var requireVerified by remember(adminState.royaltySettings) { mutableStateOf(adminState.royaltySettings.requireVerifiedPayoutAccount) }

    var confirmPaidWithdrawal by remember { mutableStateOf<WithdrawalRequest?>(null) }
    var payoutRefInput by remember { mutableStateOf("") }
    var payoutConfirmCheck by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Music Governance & Royalty Admin", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = onRefresh, enabled = !isBusy) { Text("Refresh") }
        }

        // 1. Artist Applications
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val pendingApps = adminState.applications.filter { it.status == ArtistStatus.PENDING }
                Text("Artist Applications (${pendingApps.size} Pending / ${adminState.applications.size} Total)", fontWeight = FontWeight.Bold)
                if (pendingApps.isEmpty()) {
                    Text("No pending artist applications.", style = MaterialTheme.typography.bodySmall)
                } else {
                    pendingApps.forEach { app ->
                        Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("${app.stageName} (${app.legalName}) · ${app.countryCode}/${app.preferredCurrency}", fontWeight = FontWeight.SemiBold)
                                Text("${app.primaryGenre} · Rights Confirmed: ${app.distributionRightsConfirmed}", style = MaterialTheme.typography.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onReviewArtist(app.applicationId, "", "APPROVE", "Approved by admin") },
                                        enabled = !isBusy,
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("admin_approve_artist_${app.applicationId}")
                                    ) { Text("Approve") }
                                    OutlinedButton(
                                        onClick = { onReviewArtist(app.applicationId, "", "REJECT", "Insufficient verification") },
                                        enabled = !isBusy,
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) { Text("Reject", color = RoseError) }
                                }
                            }
                        }
                    }
                }
                if (adminState.artists.isNotEmpty()) {
                    Text("Artists (${adminState.artists.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    adminState.artists.forEach { a ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${a.stageName} · ${a.status}", style = MaterialTheme.typography.bodySmall)
                            TextButton(
                                onClick = {
                                    val act = if (a.status == ArtistStatus.SUSPENDED) "REINSTATE" else "SUSPEND"
                                    onReviewArtist("", a.artistId, act, "Admin governance action")
                                }
                            ) {
                                Text(if (a.status == ArtistStatus.SUSPENDED) "Reinstate" else "Suspend")
                            }
                        }
                    }
                }
            }
        }

        // 2. Track Moderation
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Uploaded Track Moderation (${adminState.tracks.size})", fontWeight = FontWeight.Bold)
                adminState.tracks.take(15).forEach { t ->
                    Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${t.title} — ${t.artistName} (${t.processingStatus} / ${t.moderationStatus})", fontWeight = FontWeight.SemiBold)
                            Text("Rights: ${t.distributionRightsConfirmed} · Plays: ${t.validStreamsCount} · Fraud: ${t.flaggedFraudStreamsCount}", style = MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (t.moderationStatus != TrackModerationStatus.APPROVED) {
                                    Button(onClick = { onModerateTrack(t.trackId, "APPROVED", "Cleared for catalog") }, enabled = !isBusy) { Text("Approve") }
                                }
                                OutlinedButton(onClick = { onModerateTrack(t.trackId, "REJECTED", "Metadata or quality issue") }, enabled = !isBusy) { Text("Reject") }
                                OutlinedButton(onClick = { onModerateTrack(t.trackId, "REMOVED", "Policy / Rights removal") }, enabled = !isBusy) { Text("Remove", color = RoseError) }
                            }
                        }
                    }
                }
            }
        }

        // 3. Verified AdMob Revenue Pool Distribution (70/30 default)
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Distribute Verified AdMob Revenue Pool", fontWeight = FontWeight.Bold)
                Text(
                    "Unallocated Rewarded-Ad Downloads: ${adminState.unallocatedAdDownloadsCount}. Enter actual settled AdMob USD revenue to split pro-rata (${adminState.royaltySettings.adRevenueArtistPoolPct.toInt()}% Artist Pool).",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = periodKey, onValueChange = { periodKey = it }, label = { Text("Period (YYYY-MM)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = adPoolUsdText, onValueChange = { adPoolUsdText = it }, label = { Text("Verified AdMob USD") }, modifier = Modifier.weight(1f))
                }
                val parsedPool = adPoolUsdText.toDoubleOrNull() ?: 0.0
                Button(
                    onClick = { onDistributeAdPool(periodKey.trim(), parsedPool) },
                    enabled = !isBusy && parsedPool > 0 && adminState.unallocatedAdDownloadsCount > 0,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) { Text("Allocate Ad Revenue Pool") }
            }
        }

        // 4. Royalty Split & Threshold Settings
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Revenue Share & Anti-Fraud Settings", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = adArtistPct, onValueChange = { adArtistPct = it }, label = { Text("Ad Pool Artist %") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = paidArtistPct, onValueChange = { paidArtistPct = it }, label = { Text("Paid Artist %") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = storeFeePct, onValueChange = { storeFeePct = it }, label = { Text("Store Fee %") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = minWithdraw, onValueChange = { minWithdraw = it }, label = { Text("Min Withdrawal $") }, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Require Verified Payout Provider", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = requireVerified, onCheckedChange = { requireVerified = it })
                }
                Button(
                    onClick = {
                        val aPct = (adArtistPct.toDoubleOrNull() ?: 70.0).coerceIn(0.0, 100.0)
                        val pPct = (paidArtistPct.toDoubleOrNull() ?: 80.0).coerceIn(0.0, 100.0)
                        onUpdateRoyaltySettings(
                            adminState.royaltySettings.copy(
                                adRevenueArtistPoolPct = aPct,
                                adRevenuePlatformPct = 100.0 - aPct,
                                paidDownloadArtistPct = pPct,
                                paidDownloadPlatformPct = 100.0 - pPct,
                                estimatedStoreFeePct = (storeFeePct.toDoubleOrNull() ?: 15.0).coerceIn(0.0, 50.0),
                                minimumWithdrawalUsd = (minWithdraw.toDoubleOrNull() ?: 20.0).coerceAtLeast(1.0),
                                requireVerifiedPayoutAccount = requireVerified
                            )
                        )
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) { Text("Save Royalty Rules") }
            }
        }

        // 5. Withdrawals Queue
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Artist Withdrawal Requests (${adminState.withdrawals.size})", fontWeight = FontWeight.Bold)
                adminState.withdrawals.forEach { w ->
                    Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${w.providerId} · $${"%.2f".format(w.amountUsd)} (${w.countryCode}/${w.currencyCode}) · ${w.status}", fontWeight = FontWeight.SemiBold)
                            if (w.status == WithdrawalStatus.PENDING || w.status == WithdrawalStatus.PROCESSING) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (w.status == WithdrawalStatus.PENDING) {
                                        OutlinedButton(onClick = { onProcessWithdrawal(w.withdrawalId, "SET_PROCESSING", "", false, "Queued in payout batch") }, enabled = !isBusy) {
                                            Text("Processing")
                                        }
                                    }
                                    Button(onClick = {
                                        confirmPaidWithdrawal = w
                                        payoutRefInput = ""
                                        payoutConfirmCheck = false
                                    }, enabled = !isBusy) { Text("Confirm Paid") }
                                    OutlinedButton(onClick = { onProcessWithdrawal(w.withdrawalId, "REJECT", "", false, "Returned to artist balance") }, enabled = !isBusy) {
                                        Text("Reject", color = RoseError)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Genres, Refunds & Copyright Reports
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Genres, Copyright Reports (${adminState.reports.size}) & Purchases (${adminState.purchases.size})", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newGenreText, onValueChange = { newGenreText = it }, label = { Text("Add Genre") }, modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            onSaveGenre(newGenreText.trim(), true)
                            newGenreText = ""
                        },
                        enabled = !isBusy && newGenreText.trim().length >= 2,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) { Text("Add") }
                }
                adminState.reports.filter { it.status == "OPEN" || it.status == "UNDER_REVIEW" }.forEach { rep ->
                    Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("Report: ${rep.reason} (Track ${rep.trackId.take(10)}...)", fontWeight = FontWeight.SemiBold)
                            Text(rep.details, style = MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(onClick = { onResolveReport(rep.reportId, "CONTENT_REMOVED", "Infringing content removed") }, enabled = !isBusy) {
                                    Text("Remove Track")
                                }
                                OutlinedButton(onClick = { onResolveReport(rep.reportId, "DISMISSED", "No violation found") }, enabled = !isBusy) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
                adminState.purchases.filter { it.verificationStatus == "VERIFIED_PLAY_API" }.take(5).forEach { p ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${p.productId} · $${"%.2f".format(p.grossAmountUsd)} (${p.artistNetUsd} artist)", style = MaterialTheme.typography.labelSmall)
                        TextButton(onClick = { onReversePurchase(p.purchaseTxId, "REFUNDED", "Admin Play refund reversal") }) {
                            Text("Reverse", color = RoseError)
                        }
                    }
                }
            }
        }
    }

    // Strict Payout Settlement Confirmation Dialog before PAID status
    confirmPaidWithdrawal?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmPaidWithdrawal = null },
            confirmButton = {
                Button(
                    onClick = {
                        onProcessWithdrawal(target.withdrawalId, "CONFIRM_PAID", payoutRefInput.trim(), true, "Provider settlement confirmed")
                        confirmPaidWithdrawal = null
                    },
                    enabled = payoutConfirmCheck && payoutRefInput.trim().length >= 4
                ) { Text("Mark Confirmed Paid") }
            },
            dismissButton = { TextButton(onClick = { confirmPaidWithdrawal = null }) { Text("Cancel") } },
            title = { Text("Confirm Settled Payout ($${"%.2f".format(target.amountUsd)})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = payoutRefInput,
                        onValueChange = { payoutRefInput = it },
                        label = { Text("Provider Transfer / Reference ID") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = payoutConfirmCheck, onCheckedChange = { payoutConfirmCheck = it })
                        Text("I confirm real settlement succeeded on ${target.providerId}.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        )
    }
}
