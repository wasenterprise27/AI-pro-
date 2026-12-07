package com.example.ui.screens.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.music.ArtistProfile
import com.example.music.MusicHomeState
import com.example.music.MusicLivestream
import com.example.music.MusicTrack
import com.example.videoplayer.VideoPlaybackController
import com.example.videoplayer.VideoPlaybackRequest
import com.example.videoplayer.VideoSourceType
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.RoseError
import com.example.ui.theme.VibrantPurple

@Composable
fun MusicDiscoverTab(
    home: MusicHomeState,
    searchQuery: String,
    selectedGenre: String,
    currentPlayingTrackId: String?,
    isPlaying: Boolean,
    downloadedIds: Set<String>,
    authToken: String?,
    onSearchChange: (String, String) -> Unit,
    onPlayTracks: (List<MusicTrack>, Int) -> Unit,
    onOpenArtist: (String) -> Unit,
    onToggleFollow: (String) -> Unit,
    onToggleLike: (MusicTrack) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onReportTrack: (MusicTrack) -> Unit,
    onJoinLivestream: (MusicLivestream, (MusicLivestream) -> Unit) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var localQuery by remember(searchQuery) { mutableStateOf(searchQuery) }
    var activeStreamDialog by remember { mutableStateOf<MusicLivestream?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = localQuery,
                onValueChange = { localQuery = it },
                placeholder = { Text("Search tracks, artists, albums, or genres...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search music") },
                trailingIcon = {
                    Row {
                        if (localQuery.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    localQuery = ""
                                    onSearchChange("", selectedGenre)
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                        IconButton(
                            onClick = { onSearchChange(localQuery.trim(), selectedGenre) },
                            modifier = Modifier.size(48.dp).testTag("music_search_submit")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("music_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedGenre.isBlank(),
                        onClick = { onSearchChange(localQuery.trim(), "") },
                        label = { Text("All Genres") }
                    )
                }
                items(home.genres, key = { it.genreId }) { genre ->
                    FilterChip(
                        selected = selectedGenre.equals(genre.name, ignoreCase = true),
                        onClick = {
                            val next = if (selectedGenre.equals(genre.name, ignoreCase = true)) "" else genre.name
                            onSearchChange(localQuery.trim(), next)
                        },
                        label = { Text(genre.name) }
                    )
                }
            }
        }

        // Popular Artists row
        if (home.popularArtists.isNotEmpty()) {
            item {
                Text(
                    "Popular Artists",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(home.popularArtists, key = { it.artistId }) { artist ->
                        PopularArtistCard(
                            artist = artist,
                            isFollowing = home.followedArtistIds.contains(artist.artistId),
                            onOpen = { onOpenArtist(artist.artistId) },
                            onToggleFollow = { onToggleFollow(artist.artistId) }
                        )
                    }
                }
            }
        }

        // Live Artist Broadcasts row
        if (home.livestreams.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.music_livestream_live_now),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(home.livestreams, key = { it.streamId }) { stream ->
                        ElevatedCard(
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = RoseError.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            "LIVE · ${stream.viewerCount} watching",
                                            color = RoseError,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    stream.title,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "${stream.artistName} · ${stream.genre}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        onJoinLivestream(stream) { joined ->
                                            activeStreamDialog = joined
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("music_join_stream_${stream.streamId}")
                                ) {
                                    Icon(Icons.Default.LiveTv, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.music_livestream_tune_in))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Honest empty state if no public approved tracks yet
        if (home.trendingTracks.isEmpty() && home.recentTracks.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.LibraryMusic,
                            contentDescription = null,
                            tint = VibrantPurple,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No Approved Public Tracks Matching Filters",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Approved artists can upload MP3/WAV/FLAC/AAC tracks in Artist Studio. Once approved by an Administrator, tracks appear here for streaming and downloading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        fun renderTrackSection(title: String, tracks: List<MusicTrack>) {
            if (tracks.isEmpty()) return
            item {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            itemsIndexed(tracks, key = { _, t -> "${title}_${t.trackId}" }) { idx, track ->
                MusicTrackRow(
                    track = track,
                    isPlaying = isPlaying && currentPlayingTrackId == track.trackId,
                    isLiked = home.likedTrackIds.contains(track.trackId),
                    isEntitledOrDownloaded = home.entitledTrackIds.contains(track.trackId) || downloadedIds.contains(track.trackId),
                    authToken = authToken,
                    onPlay = { onPlayTracks(tracks, idx) },
                    onArtistClick = { onOpenArtist(track.artistId) },
                    onLikeToggle = { onToggleLike(track) },
                    onDownloadClick = { onDownloadTrack(track) },
                    onAddToPlaylistClick = { onAddToPlaylist(track) },
                    onReportClick = { onReportTrack(track) }
                )
            }
        }

        renderTrackSection("Trending Now", home.trendingTracks)
        renderTrackSection("Recommendations For You", home.recommendations)
        renderTrackSection("Recently Uploaded", home.recentTracks)
        renderTrackSection("Most Downloaded", home.mostDownloadedTracks)
        renderTrackSection("Most Streamed", home.mostStreamedTracks)
    }

    activeStreamDialog?.let { stream ->
        AlertDialog(
            onDismissRequest = { activeStreamDialog = null },
            title = { Text(stream.title, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Host: ${stream.artistName} (${stream.genre})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Status: ${stream.status} · Viewers: ${stream.viewerCount} (Peak: ${stream.peakViewers})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (stream.streamUrl.isNotBlank()) {
                        Text(
                            "Stream Feed: ${stream.streamUrl}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue
                        )
                    } else {
                        Text(
                            "Connected to live Artist Studio broadcast room.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (stream.streamUrl.isNotBlank()) {
                        Button(
                            onClick = {
                                val target = stream
                                activeStreamDialog = null
                                VideoPlaybackController.getInstance(context).playVideo(
                                    VideoPlaybackRequest(
                                        id = "stream_${target.streamId}",
                                        title = target.title,
                                        subtitle = "LIVE • ${target.artistName}",
                                        uriString = target.streamUrl,
                                        aspectRatioHint = "16:9",
                                        sourceType = VideoSourceType.LIVESTREAM
                                    ),
                                    openModal = true,
                                    autoPlay = true
                                )
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("music_play_stream_video_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Watch Stream")
                        }
                    }
                    TextButton(
                        onClick = { activeStreamDialog = null },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Close")
                    }
                }
            }
        )
    }
}

@Composable
private fun PopularArtistCard(
    artist: ArtistProfile,
    isFollowing: Boolean,
    onOpen: () -> Unit,
    onToggleFollow: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .width(168.dp)
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = VibrantPurple.copy(alpha = 0.16f)) {
                    Icon(
                        Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = GoldAccent,
                        modifier = Modifier.padding(8.dp).size(22.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        artist.stageName,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        artist.primaryGenre,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${artist.followersCount} followers · ${artist.totalValidStreams} plays",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onToggleFollow,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            ) {
                Text(if (isFollowing) "Following" else "Follow")
            }
        }
    }
}
