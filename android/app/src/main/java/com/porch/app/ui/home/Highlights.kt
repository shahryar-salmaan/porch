package com.porch.app.ui.home

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Highlight
import com.porch.app.data.MiniProfile
import com.porch.app.data.Repo
import com.porch.app.data.Story
import com.porch.app.data.StoryGroup
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private fun color(hex: String?): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex ?: "#d9692b")) }.getOrDefault(Color(0xFFD9692B))

/**
 * Story highlights on a profile (database update 061): old stories kept in named groups.
 * Each story keeps its own audience, so people only see the ones they were allowed to.
 */
@Composable
fun HighlightsRow(profile: MiniProfile, isMe: Boolean, onOpenProfile: (String) -> Unit, given: List<Highlight>? = null) {
    val version by AppState.version.collectAsState()
    var list by com.porch.app.ui.components.rememberLast<List<Highlight>?>("highlights/${profile.id}", null)
    var reload by remember { mutableStateOf(0) }
    var viewing by remember { mutableStateOf<List<Story>?>(null) }
    var editing by remember { mutableStateOf<Highlight?>(null) }
    var making by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(profile.id, version, reload) {
        if (given != null) return@LaunchedEffect   // "View as": the database already said which
        if (com.porch.app.ui.profile.ProfileMemory.takeAsked("${AppState.me?.id}/highlights/${profile.id}")) return@LaunchedEffect
        // (nothing before update 061) A failed try keeps what is there.
        attempt { Repo.profileHighlights(profile.id) }.onSuccess { list = it }
    }
    val items = given ?: list ?: if (isMe) emptyList() else return   // yours always has "New", so keep its place
    if (items.isEmpty() && !isMe) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = Space.sm),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (isMe) HighlightCircle("New", onClick = { making = true }) {
            Icon(PorchIcons.Plus, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items.forEach { h ->
            HighlightCircle(h.title, bg = color(h.coverBg), onEdit = if (isMe) ({ editing = h }) else null, onClick = {
                scope.launch {
                    attempt { Repo.highlightStories(h.id) }
                        .onSuccess { if (it.isNotEmpty()) viewing = it.map { s -> s.copy(author = profile) } else if (isMe) editing = h }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            }) {
                if (h.coverImage != null) AsyncImage(h.coverImage, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Text(h.coverText.orEmpty(), color = Color.White, fontSize = 9.sp, lineHeight = 10.sp, textAlign = TextAlign.Center,
                    maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(6.dp))
            }
        }
    }
    viewing?.let { stories ->
        StoryViewer(listOf(StoryGroup(profile, stories, stories.map { it.id }.toSet())), 0, onOpenProfile,
            onClose = { viewing = null; reload++ })
    }
    if (making || editing != null) HighlightEditor(editing, onDone = { making = false; editing = null; reload++ })
}

@Composable
private fun HighlightCircle(title: String, bg: Color? = null, onEdit: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(CircleShape)
                .border(BorderStroke(2.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                .background(bg ?: MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClickLabel = title, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { content() }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (onEdit != null) Icon(PorchIcons.Edit, "Edit $title", Modifier.size(18.dp).clip(CircleShape).clickable(onClick = onEdit).padding(2.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Make or change a highlight: a name and the stories to keep in it (from all your old stories). */
@Composable
private fun HighlightEditor(highlight: Highlight?, onDone: () -> Unit) {
    val me = AppState.me ?: return
    var title by remember { mutableStateOf(highlight?.title.orEmpty()) }
    var stories by remember { mutableStateOf<List<Story>?>(null) }
    var chosen by remember { mutableStateOf(emptySet<Long>()) }
    var was by remember { mutableStateOf(emptySet<Long>()) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(highlight?.id) {
        stories = attempt { Repo.myStories(me.id) }.onFailure { AppState.toast(Errors.message(it)) }.getOrDefault(emptyList())
        if (highlight != null) attempt { Repo.highlightStoryIds(highlight.id) }.onSuccess { chosen = it; was = it }
    }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
            Text(if (highlight == null) "New highlight" else "Edit highlight",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(Space.sm))
            OutlinedTextField(title, { title = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Name, like Trip or Eid") }, shape = RoundedCornerShape(14.dp))
            Text("Pick the stories to keep on your profile. The others are deleted after 24 hours. Each one is still seen only by the people it was shared with.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = Space.sm))
            val list = stories
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 420.dp)) {
                when {
                    list == null -> com.porch.app.ui.components.Loading(Modifier.fillMaxWidth().heightIn(min = 120.dp))
                    list.isEmpty() -> Text("You have no stories yet. Share one first.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyVerticalGrid(GridCells.Adaptive(84.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.id }) { s ->
                            val on = s.id in chosen
                            Box(
                                Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(10.dp)).background(color(s.bg))
                                    .border(2.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp))
                                    .clickable(onClickLabel = if (on) "Take out" else "Add") { chosen = if (on) chosen - s.id else chosen + s.id },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (s.imageUrl != null) AsyncImage(s.imageUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                else Text(s.textBody.take(40), color = Color.White, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(6.dp))
                                Text(s.createdAt.take(10), color = Color.White, fontSize = 10.sp,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp))
                                if (on) Icon(Icons.Filled.CheckCircle, "Chosen", tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color.White, CircleShape))
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = Space.md), verticalAlignment = Alignment.CenterVertically) {
                if (highlight != null) TextButton(onClick = { confirmDelete = true }) { Text("Delete highlight", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                Button(enabled = !busy && title.isNotBlank() && chosen.isNotEmpty(), onClick = {
                    busy = true
                    scope.launch {
                        attempt { Repo.saveHighlight(me.id, highlight?.id, title.trim(), chosen - was, was - chosen) }
                            .onSuccess { onDone() }
                            .onFailure { AppState.toast(Errors.message(it)) }
                        busy = false
                    }
                }) { Text(if (busy) "Saving…" else "Save") }
            }
        }
    }
    if (confirmDelete && highlight != null) PorchDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this highlight?") },
        text = { Text("Its stories that are older than 24 hours are deleted too.") },
        confirmButton = {
            DialogConfirm(danger = true, onClick = {
                confirmDelete = false
                scope.launch { attempt { Repo.deleteHighlight(highlight.id) }.onSuccess { onDone() }.onFailure { AppState.toast(Errors.message(it)) } }
            }) { Text("Delete") }
        },
        dismissButton = { DialogCancel(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}
