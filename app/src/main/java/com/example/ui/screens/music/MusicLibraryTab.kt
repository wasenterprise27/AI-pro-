package com.example.ui.screens.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.music.LocalDownloadedTrack
import com.example.music.MusicHomeState
import com.example.music.MusicTrack
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseError
import com.example.ui.theme.VibrantPurple

@Composable
fun MusicLibraryTab(
    home: MusicHomeState,
    localDownloads: List<LocalDownloadedTrack>,
    currentPlayingTrackId: String?,
    isPlaying: Boolean,
    authToken: String?,
    onCreatePlaylist: (name: String) -> Unit,
    onDeletePlaylist: (playlistId: String) -> Unit,
    onRemoveFromPlaylist: (playlistId: String, trackId: String) -> Unit,
    onPlayTracks: (List<MusicTrack>, Int) -> Unit,
    onPlayLocalDownload: (LocalDownloadedTrack) -> Unit,
    onOpenArtist: (String) -> Unit,
    onToggleLike: (MusicTrack) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onReportTrack: (MusicTrack) -> Unit
) {
    var newPlaylistName by remember { mutableStateOf("") }
    var expandedPlaylistId by remember { mutableStateOf<String?>(null) }

    val allKnownTracks = remember(home) {
        (home.trendingTracks + home.recentTracks + home.recommendations + home.mostDownloadedTracks + home.mostStreamedTracks)
            .associateBy { it.trackId }
    }
    val likedTracks = remember(allKnownTracks, home.likedTrackIds) {
        allKnownTracks.values.filter { home.likedTrackIds.contains(it.trackId) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Playlists creator
        item {
            Text("My Playlists (${home.playlists.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Create new playlist") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (newPlaylistName.trim().length >= 2) {
                            onCreatePlaylist(newPlaylistName.trim())
                            newPlaylistName = ""
                        }
                    },
                    enabled = newPlaylistName.trim().length >= 2,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Create")
                }
            }
        }

        if (home.playlists.isNotEmpty()) {
            items(home.playlists, key = { it.playlistId }) { pl ->
                val expanded = expandedPlaylistId == pl.playlistId
                val resolvedTracks = pl.trackIds.mapNotNull { allKnownTracks[it] }
                ElevatedCard(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                expandedPlaylistId = if (expanded) null else pl.playlistId
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = VibrantPurple)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, fontWeight = FontWeight.Bold)
                                Text("${pl.trackIds.size} track(s)", style = MaterialTheme.typography.labelSmall)
                            }
                            if (resolvedTracks.isNotEmpty()) {
                                IconButton(onClick = { onPlayTracks(resolvedTracks, 0) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play playlist")
                                }
                            }
                            IconButton(onClick = { onDeletePlaylist(pl.playlistId) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete playlist", tint = RoseError)
                            }
                        }
                        if (expanded) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            if (resolvedTracks.isEmpty()) {
                                Text("Add songs from Discover to build this playlist.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                resolvedTracks.forEachIndexed { idx, track ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${idx + 1}. ${track.title} — ${track.artistName}",
                                            modifier = Modifier.weight(1f).clickable { onPlayTracks(resolvedTracks, idx) },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        IconButton(onClick = { onRemoveFromPlaylist(pl.playlistId, track.trackId) }, modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove from playlist", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Offline Saved Downloads
        item {
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            Text("Offline Downloaded Audio (${localDownloads.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (localDownloads.isEmpty()) {
            item {
                Text(
                    "Tracks you unlock via Free Download, Rewarded Ad, or Google Play purchase and save offline appear here for offline playback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(localDownloads, key = { it.trackId }) { dl ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth().clickable { onPlayLocalDownload(dl) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.OfflinePin, contentDescription = null, tint = EmeraldSuccess)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dl.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${dl.artistName} · ${dl.audioFormat}", style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { onPlayLocalDownload(dl) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.PlayCircle, contentDescription = "Play offline", tint = VibrantPurple)
                        }
                    }
                }
            }
        }

        // Liked Tracks
        item {
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            Text("Liked Tracks (${likedTracks.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        itemsIndexed(likedTracks, key = { _, t -> "liked_${t.trackId}" }) { idx, track ->
            MusicTrackRow(
                track = track,
                isPlaying = isPlaying && currentPlayingTrackId == track.trackId,
                isLiked = true,
                isEntitledOrDownloaded = home.entitledTrackIds.contains(track.trackId),
                authToken = authToken,
                onPlay = { onPlayTracks(likedTracks, idx) },
                onArtistClick = { onOpenArtist(track.artistId) },
                onLikeToggle = { onToggleLike(track) },
                onDownloadClick = { onDownloadTrack(track) },
                onAddToPlaylistClick = { onAddToPlaylist(track) },
                onReportClick = { onReportTrack(track) }
            )
        }

        // Listening History
        item {
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            Text("Listening History (${home.listeningHistory.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        items(home.listeningHistory, key = { it.historyId }) { entry ->
            ListItem(
                headlineContent = { Text(entry.trackTitle) },
                supportingContent = { Text("${entry.artistName} · Listened ${entry.playedSeconds}s") },
                leadingContent = { Icon(Icons.Default.History, contentDescription = null) },
                trailingContent = {
                    val found = allKnownTracks[entry.trackId]
                    if (found != null) {
                        IconButton(onClick = { onPlayTracks(listOf(found), 0) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Replay")
                        }
                    }
                }
            )
        }
    }
}
