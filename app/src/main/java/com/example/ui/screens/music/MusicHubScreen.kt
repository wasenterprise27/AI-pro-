package com.example.ui.screens.music

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.admob.AdMobBanner
import com.example.monetization.UmeAdMobController
import com.example.monetization.UmeViewModel
import com.example.music.*
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicHubScreen(
    musicViewModel: MusicViewModel,
    umeViewModel: UmeViewModel
) {
    val context = LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return@remember ctx
            ctx = ctx.baseContext
        }
        null
    }

    val home by musicViewModel.homeState.collectAsState()
    val artistDashboard by musicViewModel.artistDashboard.collectAsState()
    val adminState by musicViewModel.adminState.collectAsState()
    val selectedArtistPage by musicViewModel.selectedArtistPage.collectAsState()
    val localDownloads by musicViewModel.localDownloads.collectAsState()
    val searchQuery by musicViewModel.searchQuery.collectAsState()
    val selectedGenre by musicViewModel.selectedGenre.collectAsState()
    val isBusy by musicViewModel.isBusy.collectAsState()
    val uploadProgress by musicViewModel.uploadProgress.collectAsState()
    val statusBanner by musicViewModel.statusBanner.collectAsState()
    val errorBanner by musicViewModel.errorBanner.collectAsState()
    val playerState by musicViewModel.playerState.collectAsState()

    val config by umeViewModel.config.collectAsState()
    val subscription by umeViewModel.subscription.collectAsState()

    var authToken by remember { mutableStateOf<String?>(null) }
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var playlistTargetTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var reportTargetTrack by remember { mutableStateOf<MusicTrack?>(null) }

    val downloadedIds = remember(localDownloads) { localDownloads.map { it.trackId }.toSet() }

    LaunchedEffect(Unit) {
        authToken = MusicRepository.fetchFreshTokenBlockingSafe()
        musicViewModel.refreshHome()
    }

    val tabTitles = remember(home.isAdmin) {
        buildList {
            add("Discover")
            add("Library")
            add("Artist Studio")
            if (home.isAdmin) add("Admin")
        }
    }
    val safeTabIdx = selectedTabIndex.coerceIn(0, (tabTitles.size - 1).coerceAtLeast(0))

    LaunchedEffect(safeTabIdx) {
        when (safeTabIdx) {
            2 -> musicViewModel.refreshArtistDashboard(silent = true)
            3 -> if (home.isAdmin) musicViewModel.refreshAdminOverview(silent = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("music_hub_root")
    ) {
        // Header strip with role badge + Refresh
        Surface(
            color = Color.White,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.music_hub_title),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = RoyalBlueDeep
                    )
                    Text(
                        text = "Role: ${home.role.name} · Artist: ${home.artistStatus.name} · ${subscription.planTier.displayName}",
                        fontSize = 11.sp,
                        color = VibrantPurple
                    )
                }
                IconButton(
                    onClick = {
                        musicViewModel.refreshHome()
                        if (safeTabIdx == 2) musicViewModel.refreshArtistDashboard(silent = true)
                        if (safeTabIdx == 3 && home.isAdmin) musicViewModel.refreshAdminOverview(silent = true)
                    },
                    enabled = !isBusy,
                    modifier = Modifier.size(48.dp).testTag("music_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh music catalog",
                        tint = RoyalBlueDeep
                    )
                }
            }
        }

        if (isBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = VibrantPurple
            )
        }

        statusBanner?.let { msg ->
            Surface(
                color = EmeraldSuccess.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, fontSize = 12.sp, color = RoyalBlueDeep, modifier = Modifier.weight(1f))
                    TextButton(onClick = { musicViewModel.clearBanners() }) {
                        Text("OK", fontSize = 11.sp)
                    }
                }
            }
        }

        errorBanner?.let { err ->
            Surface(
                color = RoseError.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(err, fontSize = 12.sp, color = RoseError, modifier = Modifier.weight(1f))
                    TextButton(onClick = { musicViewModel.clearBanners() }) {
                        Text("Dismiss", fontSize = 11.sp)
                    }
                }
            }
        }

        PrimaryScrollableTabRow(
            selectedTabIndex = safeTabIdx,
            edgePadding = 12.dp,
            containerColor = Color.White,
            contentColor = VibrantPurple
        ) {
            Tab(
                selected = safeTabIdx == 0,
                onClick = { selectedTabIndex = 0 },
                text = { Text(stringResource(R.string.music_tab_discover), fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("music_tab_discover")
            )
            Tab(
                selected = safeTabIdx == 1,
                onClick = { selectedTabIndex = 1 },
                text = { Text(stringResource(R.string.music_tab_library), fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("music_tab_library")
            )
            Tab(
                selected = safeTabIdx == 2,
                onClick = { selectedTabIndex = 2 },
                text = { Text(stringResource(R.string.music_tab_artist), fontWeight = FontWeight.Bold) },
                modifier = Modifier.testTag("music_tab_artist")
            )
            if (home.isAdmin) {
                Tab(
                    selected = safeTabIdx == 3,
                    onClick = { selectedTabIndex = 3 },
                    text = { Text(stringResource(R.string.music_tab_admin), fontWeight = FontWeight.Bold) },
                    modifier = Modifier.testTag("music_tab_admin")
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (safeTabIdx) {
                0 -> MusicDiscoverTab(
                    home = home,
                    searchQuery = searchQuery,
                    selectedGenre = selectedGenre,
                    currentPlayingTrackId = playerState.currentTrack?.trackId,
                    isPlaying = playerState.isPlaying,
                    downloadedIds = downloadedIds,
                    authToken = authToken,
                    onSearchChange = { q, g -> musicViewModel.updateSearch(q, g) },
                    onPlayTracks = { list, idx -> musicViewModel.playFromList(list, idx, expandSheet = false) },
                    onOpenArtist = { artistId -> musicViewModel.openArtistPage(artistId) },
                    onToggleFollow = { artistId -> musicViewModel.toggleFollow(artistId) },
                    onToggleLike = { track -> musicViewModel.toggleLike(track.trackId) },
                    onDownloadTrack = { track -> musicViewModel.downloadTrack(activity, track, config) },
                    onAddToPlaylist = { track -> playlistTargetTrack = track },
                    onReportTrack = { track -> reportTargetTrack = track },
                    onJoinLivestream = { stream, onJoined -> musicViewModel.joinLivestream(stream, onJoined) }
                )

                1 -> MusicLibraryTab(
                    home = home,
                    localDownloads = localDownloads,
                    currentPlayingTrackId = playerState.currentTrack?.trackId,
                    isPlaying = playerState.isPlaying,
                    authToken = authToken,
                    onCreatePlaylist = { name -> musicViewModel.managePlaylist(action = "CREATE", name = name) },
                    onDeletePlaylist = { plId -> musicViewModel.managePlaylist(action = "DELETE", playlistId = plId) },
                    onRemoveFromPlaylist = { plId, tid ->
                        musicViewModel.managePlaylist(action = "REMOVE_TRACK", playlistId = plId, trackId = tid)
                    },
                    onPlayTracks = { list, idx -> musicViewModel.playFromList(list, idx, expandSheet = false) },
                    onPlayLocalDownload = { dl -> musicViewModel.playerController.playLocalOffline(dl) },
                    onOpenArtist = { artistId -> musicViewModel.openArtistPage(artistId) },
                    onToggleLike = { track -> musicViewModel.toggleLike(track.trackId) },
                    onDownloadTrack = { track -> musicViewModel.downloadTrack(activity, track, config) },
                    onAddToPlaylist = { track -> playlistTargetTrack = track },
                    onReportTrack = { track -> reportTargetTrack = track }
                )

                2 -> ArtistDashboardTab(
                    dashboard = artistDashboard,
                    genres = home.genres,
                    uploadProgress = uploadProgress,
                    isBusy = isBusy,
                    onSubmitApplication = { stage, legal, bio, country, curr, genre, port, rights ->
                        musicViewModel.submitArtistApplication(stage, legal, bio, country, curr, genre, port, rights)
                    },
                    onUploadTrack = { title, albumId, albumTitle, genre, desc, rel, dur, rule, price, sku, rights, aUri, artUri ->
                        musicViewModel.uploadNewTrack(
                            title = title,
                            albumId = albumId,
                            albumTitle = albumTitle,
                            genre = genre,
                            description = desc,
                            releaseDate = rel,
                            durationSeconds = dur,
                            accessRule = rule,
                            priceUsd = price,
                            playProductId = sku,
                            distributionRightsConfirmed = rights,
                            audioUri = aUri,
                            artworkUri = artUri
                        )
                    },
                    onRetryUpload = { trackId -> musicViewModel.retryTrackUpload(trackId) },
                    onDeleteTrack = { trackId -> musicViewModel.deleteArtistTrack(trackId) },
                    onCreateAlbum = { t, d, g, rel, r, p, sku -> musicViewModel.saveAlbum(t, d, g, rel, r, p, sku) },
                    onSavePayoutAccount = { country, curr, pid, holder, dest ->
                        musicViewModel.savePayoutAccount(country, curr, pid, holder, dest)
                    },
                    onRequestWithdrawal = { accId, amt -> musicViewModel.requestWithdrawal(accId, amt) },
                    onUpdateProfile = { stage, bio, country, curr, genre, social, nEarn, nMod ->
                        musicViewModel.updateArtistProfile(stage, bio, country, curr, genre, social, nEarn, nMod)
                    },
                    onStartLivestream = { title, genre, url -> musicViewModel.startLivestream(title, genre, url) },
                    onEndLivestream = { streamId -> musicViewModel.endLivestream(streamId) }
                )

                3 -> if (home.isAdmin) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp)
                    ) {
                        item {
                            MusicAdminSection(
                                adminState = adminState,
                                isBusy = isBusy,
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
                    }
                }
            }
        }

        // Persistent Mini-Player Bar
        if (playerState.currentTrack != null) {
            MusicMiniPlayerBar(
                playerState = playerState,
                authToken = authToken,
                onTogglePlayPause = { musicViewModel.playerController.togglePlayPause() },
                onNext = { musicViewModel.playerController.next() },
                onPrevious = { musicViewModel.playerController.previous() },
                onExpand = { musicViewModel.playerController.setSheetExpanded(true) }
            )
        }

        // Non-intrusive AdMob Banner (respecting Business tier removal & server config)
        if (UmeAdMobController.shouldShowAdsForTier(subscription.planTier, config)) {
            AdMobBanner(
                adUnitId = UmeAdMobController.resolveBannerUnitId(config),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    // Expanded Now Playing Modal
    if (playerState.isSheetExpanded && playerState.currentTrack != null) {
        MusicFullPlayerDialog(
            playerState = playerState,
            likedTrackIds = home.likedTrackIds,
            entitledTrackIds = home.entitledTrackIds + downloadedIds,
            authToken = authToken,
            onDismiss = { musicViewModel.playerController.setSheetExpanded(false) },
            onTogglePlayPause = { musicViewModel.playerController.togglePlayPause() },
            onSeek = { ms -> musicViewModel.playerController.seekTo(ms) },
            onNext = { musicViewModel.playerController.next() },
            onPrevious = { musicViewModel.playerController.previous() },
            onVolumeChange = { v -> musicViewModel.playerController.setVolume(v) },
            onToggleRepeat = { musicViewModel.playerController.cycleRepeatMode() },
            onToggleShuffle = { musicViewModel.playerController.toggleShuffle() },
            onSelectQueueIndex = { idx ->
                musicViewModel.playFromList(playerState.queue, idx, expandSheet = true)
            },
            onLike = { t -> musicViewModel.toggleLike(t.trackId) },
            onDownload = { t -> musicViewModel.downloadTrack(activity, t, config) },
            onReport = { t -> reportTargetTrack = t }
        )
    }

    playlistTargetTrack?.let { target ->
        PlaylistPickerDialog(
            playlists = home.playlists,
            track = target,
            onDismiss = { playlistTargetTrack = null },
            onAddToExisting = { plId ->
                musicViewModel.managePlaylist(action = "ADD_TRACK", playlistId = plId, trackId = target.trackId)
                playlistTargetTrack = null
            },
            onCreateAndAdd = { name ->
                musicViewModel.managePlaylist(action = "CREATE", name = name, trackId = target.trackId)
                playlistTargetTrack = null
            }
        )
    }

    reportTargetTrack?.let { target ->
        ReportTrackDialog(
            track = target,
            onDismiss = { reportTargetTrack = null },
            onSubmit = { reason, details, contact ->
                musicViewModel.reportTrack(target.trackId, reason, details, contact)
                reportTargetTrack = null
            }
        )
    }

    selectedArtistPage?.let { page ->
        ArtistPageDialog(
            page = page,
            likedTrackIds = home.likedTrackIds,
            entitledTrackIds = home.entitledTrackIds + downloadedIds,
            currentPlayingTrackId = playerState.currentTrack?.trackId,
            isPlaying = playerState.isPlaying,
            authToken = authToken,
            onDismiss = { musicViewModel.closeArtistPage() },
            onToggleFollow = { musicViewModel.toggleFollow(page.artist.artistId) },
            onPlayTrack = { list, idx -> musicViewModel.playFromList(list, idx, expandSheet = false) },
            onLikeTrack = { t -> musicViewModel.toggleLike(t.trackId) },
            onDownloadTrack = { t -> musicViewModel.downloadTrack(activity, t, config) },
            onAddToPlaylist = { t -> playlistTargetTrack = t },
            onReportTrack = { t -> reportTargetTrack = t }
        )
    }
}
