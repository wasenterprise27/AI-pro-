package com.example.ui.screens.videostudio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.example.ui.theme.*
import com.example.videostudio.*

@Composable
fun VideoLibraryTab(
    projects: List<VideoProject>,
    folders: List<VideoFolder>,
    jobs: List<VideoJob>,
    onCreateFolder: (String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onRenameOrMoveProject: (project: VideoProject, newTitle: String, folderId: String) -> Unit,
    onOpenInEditor: (VideoProject) -> Unit,
    onDownloadJobGallery: (VideoJob) -> Unit,
    onDeleteProject: (String) -> Unit,
    onReportProject: (jobId: String, projectId: String, reason: String, details: String) -> Unit,
    onPlayProject: (VideoProject) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFolderId by remember { mutableStateOf("") }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    var editingProject by remember { mutableStateOf<VideoProject?>(null) }
    var editProjectTitle by remember { mutableStateOf("") }
    var editProjectFolderId by remember { mutableStateOf("") }

    var reportTarget by remember { mutableStateOf<VideoProject?>(null) }

    val filteredProjects = remember(projects, searchQuery, selectedFolderId) {
        projects.filter { p ->
            val matchesFolder = selectedFolderId.isEmpty() || p.folderId == selectedFolderId
            val matchesSearch = searchQuery.isBlank() ||
                p.title.contains(searchQuery, ignoreCase = true) ||
                p.workflow.displayName.contains(searchQuery, ignoreCase = true)
            matchesFolder && matchesSearch
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("video_library_tab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            VideoStudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("My Video Projects (${projects.size})", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = RoyalBlueDeep)
                    OutlinedButton(
                        onClick = { showCreateFolderDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("library_new_folder_btn")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Folder", fontSize = 11.sp)
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search projects") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_search_input")
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedFolderId.isEmpty(),
                            onClick = { selectedFolderId = "" },
                            label = { Text("All (${projects.size})", fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    items(folders, key = { it.folderId }) { folder ->
                        FilterChip(
                            selected = selectedFolderId == folder.folderId,
                            onClick = { selectedFolderId = folder.folderId },
                            label = { Text(folder.name, fontSize = 11.sp) },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        if (selectedFolderId == folder.folderId) selectedFolderId = ""
                                        onDeleteFolder(folder.folderId)
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Delete folder", modifier = Modifier.size(14.dp))
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        if (filteredProjects.isEmpty()) {
            item {
                VideoStudioCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = VibrantPurple, modifier = Modifier.size(38.dp))
                        Text("No Saved Video Projects Yet", fontWeight = FontWeight.Bold, color = RoyalBlueDeep)
                        Text(
                            text = "Generate AI clips or save timelines from the Video Editor to organize your projects here.",
                            fontSize = 12.sp,
                            color = TextSecondaryLight
                        )
                    }
                }
            }
        } else {
            items(filteredProjects, key = { it.projectId }) { project ->
                val linkedJob = jobs.firstOrNull { it.jobId == project.jobId && it.isCompleted }
                val folderName = folders.firstOrNull { it.folderId == project.folderId }?.name
                VideoStudioCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(project.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RoyalBlueDeep)
                            Text(
                                text = "${project.workflow.displayName} • ${project.aspectRatio} • ${project.durationSeconds}s • ${project.status}" +
                                    (if (folderName != null) " • 📁 $folderName" else ""),
                                fontSize = 11.sp,
                                color = TextSecondaryLight
                            )
                        }
                        IconButton(
                            onClick = {
                                editingProject = project
                                editProjectTitle = project.title
                                editProjectFolderId = project.folderId
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Rename or move project", tint = ElectricBlue)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (project.jobId.isNotBlank() || project.videoUrl.isNotBlank()) {
                            Button(
                                onClick = { onPlayProject(project) },
                                colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("library_play_project_btn_${project.projectId}")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play", fontSize = 11.sp)
                            }
                        }

                        Button(
                            onClick = { onOpenInEditor(project) },
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.VideoSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit", fontSize = 11.sp)
                        }

                        if (linkedJob != null) {
                            OutlinedButton(
                                onClick = { onDownloadJobGallery(linkedJob) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save MP4", fontSize = 11.sp)
                            }
                        }

                        IconButton(
                            onClick = { reportTarget = project },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Flag, contentDescription = "Report project", tint = TextSecondaryLight)
                        }
                        IconButton(
                            onClick = { onDeleteProject(project.projectId) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete project", tint = RoseError)
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = Color.White,
            title = { Text("Create Folder", fontWeight = FontWeight.Bold, color = RoyalBlueDeep) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderName.trim().isNotEmpty()) {
                            onCreateFolder(newFolderName.trim())
                            newFolderName = ""
                            showCreateFolderDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    editingProject?.let { target ->
        AlertDialog(
            onDismissRequest = { editingProject = null },
            containerColor = Color.White,
            title = { Text("Edit Project Details", fontWeight = FontWeight.Bold, color = RoyalBlueDeep) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editProjectTitle,
                        onValueChange = { editProjectTitle = it },
                        label = { Text("Project Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Assign Folder:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = editProjectFolderId.isEmpty(),
                                onClick = { editProjectFolderId = "" },
                                label = { Text("None", fontSize = 11.sp) }
                            )
                        }
                        items(folders, key = { it.folderId }) { f ->
                            FilterChip(
                                selected = editProjectFolderId == f.folderId,
                                onClick = { editProjectFolderId = f.folderId },
                                label = { Text(f.name, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editProjectTitle.trim().length >= 2) {
                            onRenameOrMoveProject(target, editProjectTitle.trim(), editProjectFolderId)
                            editingProject = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingProject = null }) { Text("Cancel") }
            }
        )
    }

    reportTarget?.let { target ->
        ReportContentDialog(
            jobId = target.jobId,
            projectId = target.projectId,
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReportProject(target.jobId, target.projectId, reason, details)
                reportTarget = null
            }
        )
    }
}
