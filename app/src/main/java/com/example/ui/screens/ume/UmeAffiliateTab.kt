package com.example.ui.screens.ume

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.monetization.UmeAffiliateCampaign
import com.example.ui.theme.*

@Composable
fun UmeAffiliateTab(
    campaigns: List<UmeAffiliateCampaign>,
    defaultTag: String,
    onCreateCampaign: (title: String, url: String, tag: String) -> Unit,
    onTrackClick: (campaignId: String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var titleInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var tagInput by remember(defaultTag) { mutableStateOf(defaultTag) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Affiliate Campaign Tracker", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        text = "Extends your Amazon Affiliate Suite with tracked campaign links, real click metrics, and verified-only provider commission reporting.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Campaign Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ume_aff_title_input")
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Amazon / Partner Product URL (https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ume_aff_url_input")
                    )
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = { Text("Affiliate Tag (e.g. yourstore-20)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ume_aff_tag_input")
                    )

                    Button(
                        onClick = {
                            if (titleInput.isBlank() || !urlInput.trim().startsWith("https://")) {
                                Toast.makeText(context, "Enter a title and valid https:// product URL.", Toast.LENGTH_SHORT).show()
                            } else {
                                onCreateCampaign(titleInput.trim(), urlInput.trim(), tagInput.trim())
                                titleInput = ""
                                urlInput = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = IndigoPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ume_aff_create_btn")
                    ) {
                        Icon(Icons.Default.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Tracked Campaign", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (campaigns.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "No tracked affiliate campaigns created yet. Commissions remain $0.00 until verified by your affiliate provider.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(campaigns, key = { it.campaignId }) { camp ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(camp.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(
                                text = formatUsd(camp.verifiedCommissionUsd),
                                fontWeight = FontWeight.ExtraBold,
                                color = EmeraldSuccess,
                                fontSize = 13.sp
                            )
                        }
                        Text(
                            text = camp.trackedUrl,
                            fontSize = 11.sp,
                            color = CyanAccentLight,
                            maxLines = 2
                        )
                        Text(
                            text = "Clicks: ${camp.clicks} • Verified Conversions: ${camp.verifiedConversions}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(camp.trackedUrl))
                                    Toast.makeText(context, "Tracked URL copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Link", fontSize = 11.sp)
                            }
                            Button(
                                onClick = {
                                    onTrackClick(camp.campaignId)
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(camp.trackedUrl))
                                    context.startActivity(intent)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Open & Track", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
