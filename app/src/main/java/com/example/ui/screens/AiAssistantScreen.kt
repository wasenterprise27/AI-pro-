package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.ui.viewmodel.ContentViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(viewModel: ContentViewModel) {
    val chatMessages by viewModel.assistantChat.collectAsState()
    var userPromptText by remember { mutableStateOf("") }

    var auditDraftInput by remember { mutableStateOf("") }

    val promptSuggestions = listOf(
        "Give me 5 viral video hooks for AI tech niche",
        "What are the top SEO keywords for fitness creators?",
        "Analyze competitor strategy for short-form video",
        "How do I write high-converting Instagram Reel captions?"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = VibrantPurple.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoGraph, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(24.dp))
                }
            }
            Column {
                Text(
                    text = "Viral Content Auditor & Copilot",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Score engagement potential, audit hooks, and optimize hashtags.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick Suggestions & Viral Content Auditor Feed
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, VibrantPurple.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth().testTag("viral_auditor_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Viral Content Auditor",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = RoyalBlueDeep
                            )
                        }
                        OutlinedTextField(
                            value = auditDraftInput,
                            onValueChange = { auditDraftInput = it },
                            placeholder = { Text("Paste a caption, script hook, or post idea to audit...", fontSize = 12.sp) },
                            modifier = Modifier.fillMaxWidth().testTag("viral_auditor_input"),
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp)
                        )
                        Button(
                            onClick = {
                                if (auditDraftInput.isNotBlank()) {
                                    viewModel.sendAssistantMessage(
                                        "Audit this content draft for viral engagement score (0-100), hook strength, shareability, improvements, and better hashtags:\n\n\"$auditDraftInput\""
                                    )
                                    auditDraftInput = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = GoldButtonText
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("run_viral_audit_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Audit Viral Score & Hooks", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                    }
                }
            }

            item {
                Text("Quick Prompts", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    promptSuggestions.forEach { suggestion ->
                        Surface(
                            onClick = { viewModel.sendAssistantMessage(suggestion) },
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E7FF)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = "💡 $suggestion",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("suggestion_${suggestion.take(10)}")
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Chat Messages Feed
            items(chatMessages) { (sender, msg) ->
                val isUser = sender == "user"
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isUser) IndigoPrimary else DarkSlateSurface
                        ),
                        modifier = Modifier.widthIn(max = 300.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (isUser) "You" else "ContentGen Copilot",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isUser) Color.White.copy(alpha = 0.8f) else AmberWarning
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = msg,
                                fontSize = 13.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Input Field Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = userPromptText,
                onValueChange = { userPromptText = it },
                placeholder = { Text("Ask Copilot for viral ideas or SEO advice...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("copilot_chat_input"),
                shape = RoundedCornerShape(20.dp)
            )

            IconButton(
                onClick = {
                    if (userPromptText.isNotBlank()) {
                        viewModel.sendAssistantMessage(userPromptText)
                        userPromptText = ""
                    }
                },
                modifier = Modifier
                    .background(IndigoPrimary, shape = RoundedCornerShape(20.dp))
                    .testTag("send_copilot_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
            }
        }
    }
}
