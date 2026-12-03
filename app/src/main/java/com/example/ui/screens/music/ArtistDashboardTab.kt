package com.example.ui.screens.music

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.music.*
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ARTIST_SECTIONS = listOf(
    "Overview",
    "Upload Music",
    "My Music",
    "Albums",
    "Analytics",
    "Earnings",
    "Withdrawals",
    "Followers",
    "Artist Profile",
    "Settings",
    "Livestream"
)

@Composable
fun ArtistDashboardTab(
    dashboard: ArtistDashboardState,
    genres: List<MusicGenre>,
    uploadProgress: Float?,
    isBusy: Boolean,
    onSubmitApplication: (
        stageName: String,
        legalName: String,
        bio: String,
        countryCode: String,
        preferredCurrency: String,
        primaryGenre: String,
        portfolioUrl: String,
        rightsConfirmed: Boolean
    ) -> Unit,
    onUploadTrack: (
        title: String,
        albumId: String,
        albumTitle: String,
        genre: String,
        description: String,
        releaseDate: String,
        durationSeconds: Int,
        accessRule: TrackAccessRule,
        priceUsd: Double,
        playProductId: String,
        rightsConfirmed: Boolean,
        audioUri: Uri,
        artworkUri: Uri?
    ) -> Unit,
    onRetryUpload: (String) -> Unit,
    onDeleteTrack: (String) -> Unit,
    onCreateAlbum: (String, String, String, String, TrackAccessRule, Double, String) -> Unit,
    onSavePayoutAccount: (String, String, String, String, String) -> Unit,
    onRequestWithdrawal: (String, Double) -> Unit,
    onUpdateProfile: (String, String, String, String, String, String, Boolean, Boolean) -> Unit,
    onStartLivestream: (String, String, String) -> Unit = { _, _, _ -> },
    onEndLivestream: (String) -> Unit = {}
) {
    if (dashboard.artistStatus != ArtistStatus.APPROVED || dashboard.profile == null) {
        ArtistOnboardingGate(
            artistStatus = dashboard.artistStatus,
            latestApplication = dashboard.latestApplication,
            genres = genres,
            isBusy = isBusy,
            onSubmit = onSubmitApplication
        )
        return
    }

    var selectedSectionIdx by remember { mutableIntStateOf(0) }
    val profile = dashboard.profile
    val wallet = dashboard.wallet ?: ArtistWallet(artistId = profile.artistId)
    val settings = dashboard.royaltySettings

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(ARTIST_SECTIONS) { idx, title ->
                FilterChip(
                    selected = selectedSectionIdx == idx,
                    onClick = { selectedSectionIdx = idx },
                    label = { Text(title, fontSize = 12.sp) },
                    modifier = Modifier.testTag("artist_sec_$idx")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedSectionIdx) {
                // 0: Overview
                0 -> {
                    item {
                        ElevatedCard(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = RoyalBlueDeep),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Artist Studio · ${profile.stageName}", color = GoldAccent, fontWeight = FontWeight.Bold)
                                Text(
                                    "Status: ${profile.status} · ${profile.primaryGenre} · ${profile.countryCode}",
                                    color = TextSecondaryDark,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    StatCol("Streams", "${profile.totalValidStreams}")
                                    StatCol("Downloads", "${profile.totalEligibleDownloads}")
                                    StatCol("Followers", "${profile.followersCount}")
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    StatCol("Available", "$${"%.2f".format(wallet.availableBalanceUsd)}")
                                    StatCol("Pending", "$${"%.2f".format(wallet.pendingEarningsUsd)}")
                                    StatCol("Withdrawn", "$${"%.2f".format(wallet.paidEarningsUsd)}")
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = { selectedSectionIdx = 1 },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = GoldButtonText),
                                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Upload New Track", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    item {
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Dual Monetization Rules (Live Server Config)", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "• Rewarded Ad Free Downloads: Verified AdMob revenue split ${settings.adRevenueArtistPoolPct.toInt()}% Artist Pool / ${settings.adRevenuePlatformPct.toInt()}% Platform (pro-rata across verified downloads; no fixed per-view rates).\n" +
                                        "• Paid Downloads: ${settings.paidDownloadArtistPct.toInt()}% Artist / ${settings.paidDownloadPlatformPct.toInt()}% Platform on net distributable revenue after store fees.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                // 1: Upload Music
                1 -> {
                    item {
                        ArtistUploadForm(
                            albums = dashboard.albums,
                            genres = genres,
                            uploadProgress = uploadProgress,
                            isBusy = isBusy,
                            onUploadTrack = onUploadTrack
                        )
                    }
                }

                // 2: My Music
                2 -> {
                    item {
                        Text("My Uploaded Tracks (${dashboard.tracks.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (dashboard.tracks.isEmpty()) {
                        item {
                            Text("No tracks uploaded yet. Open 'Upload Music' to publish your first track.", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        items(dashboard.tracks, key = { it.trackId }) { t ->
                            ElevatedCard(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(t.title, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${t.genre} · ${t.audioFormat} · ${t.accessRule}" +
                                                    if (t.accessRule == TrackAccessRule.PAID) " ($${"%.2f".format(t.priceUsd)})" else "",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                            Text(
                                                "Processing: ${t.processingStatus} · Moderation: ${t.moderationStatus}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (t.moderationStatus == TrackModerationStatus.APPROVED && t.processingStatus == TrackProcessingStatus.READY) EmeraldSuccess else AmberWarning
                                            )
                                            if (t.processingError.isNotBlank()) {
                                                Text(t.processingError, color = RoseError, style = MaterialTheme.typography.labelSmall)
                                            }
                                            Text(
                                                "Valid Streams: ${t.validStreamsCount} · Filtered: ${t.flaggedFraudStreamsCount} · Downloads: ${t.eligibleDownloadsCount}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        if (t.processingStatus == TrackProcessingStatus.FAILED || t.processingStatus == TrackProcessingStatus.AWAITING_UPLOAD) {
                                            TextButton(onClick = { onRetryUpload(t.trackId) }) { Text("Retry") }
                                        }
                                        IconButton(onClick = { onDeleteTrack(t.trackId) }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete track", tint = RoseError)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3: Albums
                3 -> {
                    item {
                        ArtistAlbumsSection(
                            albums = dashboard.albums,
                            genres = genres,
                            isBusy = isBusy,
                            onCreateAlbum = onCreateAlbum
                        )
                    }
                }

                // 4: Analytics
                4 -> {
                    item {
                        Text("Stream & Download Analytics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Valid streams require >= ${settings.minValidStreamSeconds}s playback with deduplication (${settings.streamDedupeWindowSeconds}s cooldown, max ${settings.maxDailyStreamsPerUserPerTrack}/day per user).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(dashboard.monthlyPerformance, key = { it.monthKey }) { m ->
                        Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(m.monthKey, fontWeight = FontWeight.Bold)
                                Text("Streams: ${m.streams} · DL: ${m.downloads} · $${"%.2f".format(m.earningsUsd)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    item {
                        Text("Top Tracks by Valid Plays", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    items(dashboard.popularTracks, key = { it.trackId }) { t ->
                        ListItem(
                            headlineContent = { Text(t.title) },
                            supportingContent = { Text("${t.validStreamsCount} valid plays · ${t.eligibleDownloadsCount} downloads · ${t.flaggedFraudStreamsCount} fraud-filtered") }
                        )
                    }
                }

                // 5: Earnings
                5 -> {
                    item {
                        ArtistEarningsSection(
                            wallet = wallet,
                            settings = settings,
                            earnings = dashboard.earnings,
                            pools = dashboard.adRevenuePools
                        )
                    }
                }

                // 6: Withdrawals
                6 -> {
                    item {
                        ArtistWithdrawalsSection(
                            wallet = wallet,
                            settings = settings,
                            payoutProviders = dashboard.payoutProviders,
                            payoutAccounts = dashboard.payoutAccounts,
                            withdrawals = dashboard.withdrawals,
                            isBusy = isBusy,
                            onSavePayoutAccount = onSavePayoutAccount,
                            onRequestWithdrawal = onRequestWithdrawal
                        )
                    }
                }

                // 7: Followers
                7 -> {
                    item {
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Followers (${profile.followersCount})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                if (dashboard.followerUids.isEmpty()) {
                                    Text("No followers recorded yet.", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    dashboard.followerUids.forEach { fUid ->
                                        Text("• Listener ${fUid.take(10)}...", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }

                // 8: Artist Profile
                8 -> {
                    item {
                        ArtistProfileEditorSection(
                            profile = profile,
                            isBusy = isBusy,
                            onUpdateProfile = onUpdateProfile
                        )
                    }
                }

                // 9: Settings
                9 -> {
                    item {
                        ArtistSettingsSection(
                            profile = profile,
                            settings = settings,
                            isBusy = isBusy,
                            onUpdateProfile = onUpdateProfile
                        )
                    }
                }

                // 10: Livestream
                10 -> {
                    item {
                        ArtistLivestreamSection(
                            livestreams = dashboard.livestreams,
                            defaultGenre = profile.primaryGenre,
                            isBusy = isBusy,
                            onStartLivestream = onStartLivestream,
                            onEndLivestream = onEndLivestream
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCol(label: String, value: String) {
    Column {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(label, color = TextSecondaryDark, fontSize = 11.sp)
    }
}

@Composable
private fun ArtistOnboardingGate(
    artistStatus: ArtistStatus,
    latestApplication: ArtistApplication?,
    genres: List<MusicGenre>,
    isBusy: Boolean,
    onSubmit: (String, String, String, String, String, String, String, Boolean) -> Unit
) {
    var stageName by remember { mutableStateOf("") }
    var legalName by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }
    var countryCode by remember { mutableStateOf("US") }
    var currencyCode by remember { mutableStateOf("USD") }
    var primaryGenre by remember { mutableStateOf(genres.firstOrNull()?.name ?: "Afrobeats") }
    var portfolioUrl by remember { mutableStateOf("") }
    var rightsConfirmed by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Artist Role & Approval Status", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    val statusMsg = when (artistStatus) {
                        ArtistStatus.PENDING -> "Pending Admin Review: Your application for '${latestApplication?.stageName.orEmpty()}' is awaiting approval."
                        ArtistStatus.REJECTED -> "Application Rejected: ${latestApplication?.reviewNotes.orEmpty()}. Update details below to re-apply."
                        ArtistStatus.SUSPENDED -> "Account Suspended: Contact platform administration to restore uploads."
                        else -> "Apply below to unlock the 10-section Artist Studio, music uploads, analytics, and dual monetization."
                    }
                    Text(statusMsg, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (artistStatus == ArtistStatus.NONE || artistStatus == ArtistStatus.REJECTED) {
            item {
                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Apply as an Artist", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = stageName, onValueChange = { stageName = it }, label = { Text("Artist / Stage Name") }, modifier = Modifier.fillMaxWidth().testTag("artist_app_stage"))
                        OutlinedTextField(value = legalName, onValueChange = { legalName = it }, label = { Text("Legal Full Name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = bio, onValueChange = { bio = it }, label = { Text("Artist Bio (min 10 chars)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = countryCode, onValueChange = { countryCode = it.uppercase().take(3) }, label = { Text("Country (US, NG, GB)") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = currencyCode, onValueChange = { currencyCode = it.uppercase().take(4) }, label = { Text("Currency (USD)") }, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = primaryGenre, onValueChange = { primaryGenre = it }, label = { Text("Primary Genre") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = portfolioUrl, onValueChange = { portfolioUrl = it }, label = { Text("Portfolio / Social URL (Optional)") }, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = rightsConfirmed, onCheckedChange = { rightsConfirmed = it })
                            Text(
                                "I confirm I own or hold full legal distribution rights to all music I upload.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = {
                                onSubmit(stageName.trim(), legalName.trim(), bio.trim(), countryCode.trim(), currencyCode.trim(), primaryGenre.trim(), portfolioUrl.trim(), rightsConfirmed)
                            },
                            enabled = !isBusy && rightsConfirmed && stageName.trim().length >= 2 && legalName.trim().length >= 2 && bio.trim().length >= 10,
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("artist_app_submit")
                        ) {
                            Text("Submit Artist Application")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistUploadForm(
    albums: List<MusicAlbum>,
    genres: List<MusicGenre>,
    uploadProgress: Float?,
    isBusy: Boolean,
    onUploadTrack: (
        String, String, String, String, String, String, Int,
        TrackAccessRule, Double, String, Boolean, Uri, Uri?
    ) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedAlbumId by remember { mutableStateOf("") }
    var selectedGenre by remember { mutableStateOf(genres.firstOrNull()?.name ?: "Afrobeats") }
    var description by remember { mutableStateOf("") }
    var releaseDate by remember {
        mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
    }
    var durationSecText by remember { mutableStateOf("180") }
    var accessRule by remember { mutableStateOf(TrackAccessRule.FREE) }
    var priceUsdText by remember { mutableStateOf("1.99") }
    var playProductId by remember { mutableStateOf("") }
    var rightsConfirmed by remember { mutableStateOf(false) }
    var pickedAudioUri by remember { mutableStateOf<Uri?>(null) }
    var pickedArtworkUri by remember { mutableStateOf<Uri?>(null) }

    // Play Policy compliant zero-permission pickers
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pickedAudioUri = uri
    }
    val artworkPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedArtworkUri = uri
    }

    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Upload Music Track (MP3, WAV, FLAC, AAC)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Track Title") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = selectedGenre, onValueChange = { selectedGenre = it }, label = { Text("Genre") }, modifier = Modifier.fillMaxWidth())
            if (albums.isNotEmpty()) {
                Text("Album: ${albums.find { it.albumId == selectedAlbumId }?.title ?: "Single"}", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(selected = selectedAlbumId.isBlank(), onClick = { selectedAlbumId = "" }, label = { Text("Single") }) }
                    items(albums, key = { it.albumId }) { a ->
                        FilterChip(selected = selectedAlbumId == a.albumId, onClick = { selectedAlbumId = a.albumId }, label = { Text(a.title) })
                    }
                }
            }
            OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Track Description / Credits") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = releaseDate, onValueChange = { releaseDate = it }, label = { Text("Release Date") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = durationSecText, onValueChange = { durationSecText = it.filter(Char::isDigit) }, label = { Text("Duration (sec)") }, modifier = Modifier.weight(1f))
            }
            Text("Download & Monetization Rule", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TrackAccessRule.entries.forEach { rule ->
                    FilterChip(selected = accessRule == rule, onClick = { accessRule = rule }, label = { Text(rule.name.replace('_', ' ')) })
                }
            }
            if (accessRule == TrackAccessRule.PAID) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = priceUsdText, onValueChange = { priceUsdText = it }, label = { Text("Price (USD)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = playProductId, onValueChange = { playProductId = it }, label = { Text("Play Store INAPP SKU") }, modifier = Modifier.weight(1f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (pickedAudioUri != null) "Audio Ready" else "Pick Audio")
                }
                OutlinedButton(
                    onClick = { artworkPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (pickedArtworkUri != null) "Cover Ready" else "Pick Cover")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = rightsConfirmed, onCheckedChange = { rightsConfirmed = it })
                Text("I confirm full ownership & authorization to publish this recording.", style = MaterialTheme.typography.bodySmall)
            }
            if (uploadProgress != null) {
                LinearProgressIndicator(progress = { uploadProgress }, modifier = Modifier.fillMaxWidth())
                Text("Uploading & validating binary (${(uploadProgress * 100).toInt()}%)...", style = MaterialTheme.typography.labelSmall)
            }
            val albumTitle = albums.find { it.albumId == selectedAlbumId }?.title ?: "Single"
            val parsedPrice = priceUsdText.toDoubleOrNull() ?: 0.0
            val canSubmit = !isBusy && rightsConfirmed && title.trim().length >= 2 && pickedAudioUri != null &&
                (accessRule != TrackAccessRule.PAID || (parsedPrice > 0 && playProductId.isNotBlank()))

            Button(
                onClick = {
                    val aUri = pickedAudioUri ?: return@Button
                    onUploadTrack(
                        title.trim(), selectedAlbumId, albumTitle, selectedGenre.trim(), description.trim(),
                        releaseDate.trim(), (durationSecText.toIntOrNull() ?: 180).coerceAtLeast(1),
                        accessRule, parsedPrice, playProductId.trim(), rightsConfirmed, aUri, pickedArtworkUri
                    )
                },
                enabled = canSubmit,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("artist_upload_submit")
            ) {
                Text("Initiate Validation & Publish Track")
            }
        }
    }
}

@Composable
private fun ArtistAlbumsSection(
    albums: List<MusicAlbum>,
    genres: List<MusicGenre>,
    isBusy: Boolean,
    onCreateAlbum: (String, String, String, String, TrackAccessRule, Double, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf(genres.firstOrNull()?.name ?: "Afrobeats") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Create Album / EP", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Album Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        onCreateAlbum(title.trim(), description.trim(), genre.trim(), date, TrackAccessRule.FREE, 0.0, "")
                        title = ""
                        description = ""
                    },
                    enabled = !isBusy && title.trim().length >= 2,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) { Text("Create Album") }
            }
        }
        albums.forEach { a ->
            ListItem(headlineContent = { Text(a.title) }, supportingContent = { Text("${a.genre} · ${a.releaseDate}") })
        }
    }
}

@Composable
private fun ArtistEarningsSection(
    wallet: ArtistWallet,
    settings: RoyaltySettings,
    earnings: List<ArtistEarningEntry>,
    pools: List<AdRevenuePoolDistribution>
) {
    val exampleSplit = remember(settings) { MusicPricingLogic.computePaidPurchaseSplit(10.0, settings) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Verified Earnings Breakdown", fontWeight = FontWeight.Bold)
                Text("Available Balance: $${"%.2f".format(wallet.availableBalanceUsd)}", color = EmeraldSuccess, fontWeight = FontWeight.Bold)
                Text("Pending Settlement: $${"%.2f".format(wallet.pendingEarningsUsd)}", style = MaterialTheme.typography.bodySmall)
                Text("Total Paid Out: $${"%.2f".format(wallet.paidEarningsUsd)}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Text("By Verified Source:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                Text("• Ad Revenue Pool (${settings.adRevenueArtistPoolPct.toInt()}% Pool): $${"%.2f".format(wallet.totalAdRevenueUsd)}", style = MaterialTheme.typography.bodySmall)
                Text("• Paid Downloads (${settings.paidDownloadArtistPct.toInt()}% Share): $${"%.2f".format(wallet.totalPaidDownloadUsd)}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Transparent Paid Sample ($10.00 gross -> $${"%.2f".format(exampleSplit.platformFeeUsd)} store fee -> $${"%.2f".format(exampleSplit.artistNetUsd)} artist / $${"%.2f".format(exampleSplit.platformNetUsd)} platform).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (pools.isNotEmpty()) {
            Text("Ad Revenue Pool Distributions", fontWeight = FontWeight.Bold)
            pools.forEach { p ->
                Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${p.periodKey} · Pool $${"%.2f".format(p.artistPoolTotalUsd)} (${p.artistPoolSharePct.toInt()}%)", fontWeight = FontWeight.SemiBold)
                        Text(p.distributionFormula, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Text("Server Earnings Ledger (${earnings.size})", fontWeight = FontWeight.Bold)
        if (earnings.isEmpty()) {
            Text("No earnings entries recorded yet.", style = MaterialTheme.typography.bodySmall)
        } else {
            earnings.forEach { e ->
                Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            "${e.source} · Net ${if (e.netArtistAmountUsd >= 0) "+" else ""}${"%.2f".format(e.netArtistAmountUsd)} (${e.status})",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(e.statementNote, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistWithdrawalsSection(
    wallet: ArtistWallet,
    settings: RoyaltySettings,
    payoutProviders: List<PayoutProviderCapability>,
    payoutAccounts: List<PayoutAccount>,
    withdrawals: List<WithdrawalRequest>,
    isBusy: Boolean,
    onSavePayoutAccount: (String, String, String, String, String) -> Unit,
    onRequestWithdrawal: (String, Double) -> Unit
) {
    var countryCode by remember { mutableStateOf("US") }
    var currencyCode by remember { mutableStateOf("USD") }
    var providerId by remember { mutableStateOf("STRIPE_CONNECT") }
    var holderName by remember { mutableStateOf("") }
    var accountDest by remember { mutableStateOf("") }
    var selectedAccountId by remember(payoutAccounts) { mutableStateOf(payoutAccounts.firstOrNull()?.accountId.orEmpty()) }
    var amountText by remember { mutableStateOf("${settings.minimumWithdrawalUsd}") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Supported Regional Payout Providers", fontWeight = FontWeight.Bold)
                payoutProviders.forEach { p ->
                    Text(
                        "• ${p.displayName}: ${if (p.configured) "Configured" else "Provider API Credentials Needed"} — ${p.note}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (p.configured) EmeraldSuccess else AmberWarning
                    )
                }
            }
        }

        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add Payout Account", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = countryCode, onValueChange = { countryCode = it.uppercase().take(3) }, label = { Text("Country") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = currencyCode, onValueChange = { currencyCode = it.uppercase().take(4) }, label = { Text("Currency") }, modifier = Modifier.weight(1f))
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("STRIPE_CONNECT", "PAYSTACK", "WISE", "BANK_MANUAL_REVIEW")) { pid ->
                        FilterChip(selected = providerId == pid, onClick = { providerId = pid }, label = { Text(pid, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(value = holderName, onValueChange = { holderName = it }, label = { Text("Account Holder Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = accountDest, onValueChange = { accountDest = it }, label = { Text("Account / IBAN / Provider ID") }, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        onSavePayoutAccount(countryCode.trim(), currencyCode.trim(), providerId, holderName.trim(), accountDest.trim())
                        holderName = ""
                        accountDest = ""
                    },
                    enabled = !isBusy && holderName.trim().length >= 2 && accountDest.trim().length >= 4,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) { Text("Save Payout Account") }
            }
        }

        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Request Withdrawal (Min $${"%.2f".format(settings.minimumWithdrawalUsd)})", fontWeight = FontWeight.Bold)
                Text("Available Balance: $${"%.2f".format(wallet.availableBalanceUsd)}", style = MaterialTheme.typography.bodySmall)
                if (payoutAccounts.isEmpty()) {
                    Text("Save a payout account above before requesting a withdrawal.", style = MaterialTheme.typography.bodySmall, color = AmberWarning)
                } else {
                    payoutAccounts.forEach { acc ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedAccountId == acc.accountId, onClick = { selectedAccountId = acc.accountId })
                            Text("${acc.providerId} (${acc.countryCode}/${acc.currencyCode}) · ${acc.maskedDestination}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Amount USD") }, modifier = Modifier.fillMaxWidth())
                val parsedAmt = amountText.toDoubleOrNull() ?: 0.0
                Button(
                    onClick = { onRequestWithdrawal(selectedAccountId, parsedAmt) },
                    enabled = !isBusy && selectedAccountId.isNotBlank() && parsedAmt >= settings.minimumWithdrawalUsd && parsedAmt <= wallet.availableBalanceUsd,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) { Text("Submit Withdrawal Request") }
            }
        }

        Text("Withdrawal History (${withdrawals.size})", fontWeight = FontWeight.Bold)
        withdrawals.forEach { w ->
            Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("$${"%.2f".format(w.amountUsd)} (${w.countryCode}/${w.currencyCode}) · ${w.status}", fontWeight = FontWeight.Bold)
                    if (w.providerPayoutRef.isNotBlank()) Text("Settlement Ref: ${w.providerPayoutRef}", style = MaterialTheme.typography.labelSmall)
                    if (w.adminNotes.isNotBlank()) Text("Notes: ${w.adminNotes}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ArtistProfileEditorSection(
    profile: ArtistProfile,
    isBusy: Boolean,
    onUpdateProfile: (String, String, String, String, String, String, Boolean, Boolean) -> Unit
) {
    var stageName by remember(profile) { mutableStateOf(profile.stageName) }
    var bio by remember(profile) { mutableStateOf(profile.bio) }
    var genre by remember(profile) { mutableStateOf(profile.primaryGenre) }
    var socialLink by remember(profile) { mutableStateOf(profile.socialLink) }
    var country by remember(profile) { mutableStateOf(profile.countryCode) }
    var currency by remember(profile) { mutableStateOf(profile.preferredCurrency) }

    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Edit Artist Profile", fontWeight = FontWeight.Bold)
            OutlinedTextField(value = stageName, onValueChange = { stageName = it }, label = { Text("Stage Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = bio, onValueChange = { bio = it }, label = { Text("Biography") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Primary Genre") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = socialLink, onValueChange = { socialLink = it }, label = { Text("Official Website / Social Link") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = country, onValueChange = { country = it.uppercase().take(3) }, label = { Text("Country") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = currency, onValueChange = { currency = it.uppercase().take(4) }, label = { Text("Currency") }, modifier = Modifier.weight(1f))
            }
            Button(
                onClick = { onUpdateProfile(stageName.trim(), bio.trim(), country.trim(), currency.trim(), genre.trim(), socialLink.trim(), profile.notifyOnEarning, profile.notifyOnModeration) },
                enabled = !isBusy && stageName.trim().length >= 2,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            ) { Text("Save Profile Changes") }
        }
    }
}

@Composable
private fun ArtistSettingsSection(
    profile: ArtistProfile,
    settings: RoyaltySettings,
    isBusy: Boolean,
    onUpdateProfile: (String, String, String, String, String, String, Boolean, Boolean) -> Unit
) {
    var notifyEarn by remember(profile) { mutableStateOf(profile.notifyOnEarning) }
    var notifyMod by remember(profile) { mutableStateOf(profile.notifyOnModeration) }

    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Studio Notification & Account Settings", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Earnings & Ad Pool Notifications", style = MaterialTheme.typography.bodySmall)
                Switch(checked = notifyEarn, onCheckedChange = { notifyEarn = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Moderation & Track Review Alerts", style = MaterialTheme.typography.bodySmall)
                Switch(checked = notifyMod, onCheckedChange = { notifyMod = it })
            }
            Button(
                onClick = { onUpdateProfile(profile.stageName, profile.bio, profile.countryCode, profile.preferredCurrency, profile.primaryGenre, profile.socialLink, notifyEarn, notifyMod) },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            ) { Text("Save Studio Settings") }
            HorizontalDivider()
            Text(
                "Current Platform Terms: Min Withdrawal $${"%.2f".format(settings.minimumWithdrawalUsd)} · Verified Account Required: ${settings.requireVerifiedPayoutAccount}",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun ArtistLivestreamSection(
    livestreams: List<MusicLivestream>,
    defaultGenre: String,
    isBusy: Boolean,
    onStartLivestream: (String, String, String) -> Unit,
    onEndLivestream: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var genre by remember(defaultGenre) { mutableStateOf(defaultGenre) }
    var streamUrl by remember { mutableStateOf("") }
    val activeStream = livestreams.firstOrNull { it.status.equals("LIVE", ignoreCase = true) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (activeStream != null) {
            ElevatedCard(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.elevatedCardColors(containerColor = RoyalBlueDeep),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "LIVE ON AIR · ${activeStream.viewerCount} viewers (Peak: ${activeStream.peakViewers})",
                        color = GoldAccent,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        activeStream.title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Genre: ${activeStream.genre}" +
                            if (activeStream.streamUrl.isNotBlank()) " · ${activeStream.streamUrl}" else "",
                        color = TextSecondaryDark,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { onEndLivestream(activeStream.streamId) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("artist_end_live_btn")
                    ) {
                        Icon(Icons.Default.StopCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.music_livestream_end))
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.music_livestream_live_now), fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.music_livestream_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    label = { Text(stringResource(R.string.music_livestream_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onStartLivestream(title.trim(), genre.trim(), streamUrl.trim())
                        title = ""
                        streamUrl = ""
                    },
                    enabled = !isBusy && title.trim().length >= 3,
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = GoldButtonText),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("artist_go_live_btn")
                ) {
                    Icon(Icons.Default.LiveTv, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.music_livestream_go_live), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (livestreams.isNotEmpty()) {
            Text("Broadcast History (${livestreams.size})", fontWeight = FontWeight.Bold)
            livestreams.forEach { s ->
                Surface(shape = RoundedCornerShape(10.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${s.title} · ${s.status}", fontWeight = FontWeight.Bold)
                        Text(
                            "${s.genre} · Peak Viewers: ${s.peakViewers} · Live Viewers: ${s.viewerCount}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}
