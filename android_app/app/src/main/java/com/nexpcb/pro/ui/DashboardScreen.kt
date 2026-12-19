package com.nexpcb.pro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexpcb.pro.data.ProjectRepository
import com.nexpcb.pro.model.ComponentLibrary
import com.nexpcb.pro.model.ProjectItem
import com.nexpcb.pro.ui.theme.*
import com.nexpcb.pro.util.PedLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    onOpenProject: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lang = PedLocalization.currentLanguage
    val demoTemplates = ComponentLibrary.projectList
    val demoNames = remember(demoTemplates.size) { demoTemplates.map { it.name }.toSet() }

    var savedUserProjects by remember { mutableStateOf<List<ProjectRepository.SavedProjectMeta>>(emptyList()) }
    var refreshTrigger by remember { mutableStateOf(0) }
    var renameTarget by remember { mutableStateOf<ProjectRepository.SavedProjectMeta?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ProjectRepository.SavedProjectMeta?>(null) }

    LaunchedEffect(refreshTrigger) {
        val loaded = withContext(Dispatchers.IO) {
            val v3Dir = File(context.filesDir, "ped_projects_v3")
            val legacyDir = File(context.filesDir, "ped_projects")
            ProjectRepository.listProjects(v3Dir, legacyDir)
                .filter { it.projectName !in demoNames }
        }
        savedUserProjects = loaded
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        // TOP APP BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PrimaryDim),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "⚡", fontSize = 20.sp)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = PedLocalization.tr("app_title", lang),
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = PedLocalization.tr("app_subtitle", lang),
                        color = PrimaryCyan,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Working Language Toggle (VI / ENG / CN)
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BgCard)
                    .border(1.dp, PrimaryCyan.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .semantics { contentDescription = "Language Switch" }
                    .clickable { PedLocalization.cycleLanguage(context) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🌐 ${lang.code}",
                    color = PrimaryCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // PRIMARY CREATE NEW PROJECT CTA (48dp touch height, creates a clean blank schematic persisted on disk)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(PrimaryDim.copy(alpha = 0.22f))
                .border(1.4.dp, PrimaryCyan, RoundedCornerShape(10.dp))
                .semantics { contentDescription = "Create New Project" }
                .clickable {
                    scope.launch {
                        val base = PedLocalization.tr("new_project", lang)
                        val uniqueName = withContext(Dispatchers.IO) {
                            val v3Dir = File(context.filesDir, "ped_projects_v3")
                            val legacyDir = File(context.filesDir, "ped_projects")
                            ProjectRepository.generateUniqueProjectName(v3Dir, base, legacyDir)
                        }
                        onOpenProject(uniqueName)
                    }
                }
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(PrimaryCyan.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "+", color = PrimaryCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = PedLocalization.tr("new_project", lang),
                    color = PrimaryCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // ADAPTIVE 2-COL (PORTRAIT) / 4-COL (LANDSCAPE) PROJECT & TEMPLATE GRID
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // SECTION 1: USER SAVED PROJECTS FROM DISK
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = PedLocalization.tr("my_projects", lang),
                        color = AccentGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        text = "${savedUserProjects.size}",
                        color = AccentGreen,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (savedUserProjects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgCard.copy(alpha = 0.65f))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = PedLocalization.tr("no_user_projects", lang),
                            color = TextDim,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                items(savedUserProjects, key = { "user_${it.projectName}" }) { meta ->
                    SavedUserProjectCard(
                        meta = meta,
                        onOpen = { onOpenProject(meta.projectName) },
                        onRename = {
                            renameTarget = meta
                            renameText = meta.projectName
                        },
                        onDelete = { deleteTarget = meta }
                    )
                }
            }

            // SECTION 2: VERIFIED BUILT-IN SAMPLE TEMPLATES
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = PedLocalization.tr("sample_library", lang),
                        color = PrimaryCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    )
                    Text(
                        text = "${demoTemplates.size} Templates",
                        color = TextDim,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            items(demoTemplates, key = { "tpl_${it.id}" }) { proj ->
                ProjectCardItem(
                    project = proj,
                    onClick = { onOpenProject(proj.name) }
                )
            }
        }
    }

    // Rename Dialog
    renameTarget?.let { meta ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(PedLocalization.tr("rename", lang), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val newName = renameText.trim()
                    if (newName.isNotBlank() && newName != meta.projectName) {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                val v3Dir = File(context.filesDir, "ped_projects_v3")
                                val legacyDir = File(context.filesDir, "ped_projects")
                                ProjectRepository.renameProject(v3Dir, meta.projectName, newName, legacyDir)
                            }
                            refreshTrigger++
                        }
                    }
                    renameTarget = null
                }) {
                    Text(PedLocalization.tr("confirm", lang), color = PrimaryCyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(PedLocalization.tr("cancel", lang), color = TextDim)
                }
            },
            containerColor = BgCard
        )
    }

    // Delete Confirmation Dialog
    deleteTarget?.let { meta ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("${PedLocalization.tr("delete", lang)}?", color = AccentRed, fontWeight = FontWeight.Bold) },
            text = { Text(meta.projectName, color = TextMain, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val v3Dir = File(context.filesDir, "ped_projects_v3")
                            val legacyDir = File(context.filesDir, "ped_projects")
                            ProjectRepository.deleteProject(v3Dir, meta.projectName, legacyDir)
                        }
                        refreshTrigger++
                    }
                    deleteTarget = null
                }) {
                    Text(PedLocalization.tr("delete", lang), color = AccentRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(PedLocalization.tr("cancel", lang), color = TextDim)
                }
            },
            containerColor = BgCard
        )
    }
}

@Composable
private fun SavedUserProjectCard(
    meta: ProjectRepository.SavedProjectMeta,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(meta.updatedAtEpochMs) {
        SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(meta.updatedAtEpochMs))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BgCard)
            .border(1.2.dp, AccentGreen.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "💾 ${meta.componentCount} LK · ${meta.wireCount} Net",
                color = AccentGreen,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1E293B))
                        .semantics { contentDescription = "Rename ${meta.projectName}" }
                        .clickable(onClick = onRename),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✎", color = PrimaryCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AccentRed.copy(alpha = 0.2f))
                        .semantics { contentDescription = "Delete ${meta.projectName}" }
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = AccentRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(
            text = meta.projectName,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${meta.summary} · $dateStr",
            color = TextDim,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ProjectCardItem(
    project: ProjectItem,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BgCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF070C17))
                .border(0.8.dp, Color(0xFF141F33), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = project.icon, fontSize = 18.sp)
            Text(
                text = "${project.componentCount} LK · ${project.category}",
                color = PrimaryCyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = project.name,
            color = TextMain,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = project.subtitle,
            color = TextDim,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
