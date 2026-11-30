package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.SavedContentEntity
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel

@Composable
fun HistoryScreen(
    viewModel: ContentViewModel,
    onStartCreating: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val savedContent by viewModel.allSavedContent.collectAsState()

    var selectedFilter by remember { mutableStateOf("All") }
    val filters = listOf("All", "Favorites", "TikTok", "YouTube", "Instagram", "Facebook")

    val filteredItems = remember(savedContent, selectedFilter) {
        when (selectedFilter) {
            "All" -> savedContent
            "Favorites" -> savedContent.filter { it.isFavorite }
            else -> savedContent.filter { it.targetPlatform.contains(selectedFilter, ignoreCase = true) }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Content History",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalBlueDeep
                )
                Text(
                    text = "Revisit, copy, favorite, and reuse your saved AI scripts, hooks, and captions.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(filters) { filter ->
                    val selected = selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = filter,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VibrantPurple,
                            selectedLabelColor = Color.White,
                            containerColor = Color.White,
                            labelColor = TextSecondaryLight
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = Color(0xFFE0E7FF),
                            selectedBorderColor = VibrantPurple
                        ),
                        modifier = Modifier.testTag("history_filter_${filter.lowercase()}")
                    )
                }
            }
        }

        if (filteredItems.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(6.dp, RoundedCornerShape(22.dp), spotColor = VibrantPurple.copy(alpha = 0.14f)),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFFE0E7FF))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(
                                    Brush.linearGradient(listOf(VibrantPurple.copy(alpha = 0.15f), ElectricBlue.copy(alpha = 0.15f))),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "No saved history",
                                tint = VibrantPurple,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Text(
                            text = if (savedContent.isEmpty()) "No Saved Creations Yet" else "No Matches for \"$selectedFilter\"",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = RoyalBlueDeep
                        )
                        Text(
                            text = if (savedContent.isEmpty())
                                "Generate viral scripts, hooks, or captions and tap Save Draft to keep them here."
                            else
                                "Try selecting a different platform filter or generate a new post.",
                            fontSize = 13.sp,
                            color = TextSecondaryLight
                        )

                        Button(
                            onClick = onStartCreating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = GoldButtonText
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("history_start_creating_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start Creating", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        } else {
            items(filteredItems, key = { it.id }) { item ->
                HistorySavedItemCard(
                    item = item,
                    onCopy = {
                        val copyText = buildString {
                            append(item.title)
                            if (item.hookText.isNotBlank()) append("\n\n${item.hookText}")
                            if (item.mainBodyText.isNotBlank()) append("\n\n${item.mainBodyText}")
                            if (item.hashtags.isNotBlank()) append("\n\n${item.hashtags}")
                        }
                        clipboardManager.setText(AnnotatedString(copyText))
                        Toast.makeText(context, "Copied to clipboard!", Toast.LENGTH_SHORT).show()
                    },
                    onFavoriteToggle = { viewModel.toggleFavorite(item.id, !item.isFavorite) },
                    onDelete = { viewModel.deleteSavedContent(item.id) }
                )
            }
        }
    }
}

@Composable
private fun HistorySavedItemCard(
    item: SavedContentEntity,
    onCopy: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(18.dp), spotColor = RoyalBluePrimary.copy(alpha = 0.12f)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE0E7FF))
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = VibrantPurple.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = item.targetPlatform,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = VibrantPurple
                        )
                    }
                    Text(
                        text = item.contentType,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondaryLight
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCopy) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Copy Draft",
                            tint = ElectricBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onFavoriteToggle) {
                        Icon(
                            if (item.isFavorite) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favorite Draft",
                            tint = if (item.isFavorite) RoseError else TextSecondaryLight,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = "Delete Draft",
                            tint = TextSecondaryLight,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Text(
                text = item.title,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = RoyalBlueDeep
            )

            if (item.hookText.isNotBlank()) {
                Text(
                    text = item.hookText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = ElectricBlue,
                    maxLines = 2
                )
            }

            if (item.mainBodyText.isNotBlank()) {
                Text(
                    text = item.mainBodyText,
                    fontSize = 12.sp,
                    color = TextSecondaryLight,
                    maxLines = 3
                )
            }
        }
    }
}
