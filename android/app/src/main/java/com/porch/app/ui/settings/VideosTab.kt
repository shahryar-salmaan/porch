package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.OwnerVideos
import com.porch.app.data.Repo
import com.porch.app.data.Videos
import com.porch.app.data.VideosCleaned
import com.porch.app.data.attempt
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.lastDay
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** What is about to be deleted, counted first. */
private class Clean(val words: String, val what: VideosCleaned, val place: String, val days: Int = 0, val name: String? = null, val person: String? = null)

private val PLACES = listOf("all" to "All", "posts" to "Posts", "chats" to "Chats", "stories" to "Stories")
private val AGES = listOf(60 to "Older than 60 days", 30 to "Older than 30 days", 7 to "Older than 7 days", 0 to "All of them")

/** Staff tools → Videos (owner only): how much room videos take, and cleaning up. From chats only totals are shown. */
@Composable
internal fun VideosTab(onRules: () -> Unit) {
    val scope = rememberCoroutineScope()
    var d by remember { mutableStateOf<OwnerVideos?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf<Clean?>(null) }
    LaunchedEffect(reload) { attempt { Repo.ownerVideos() }.onSuccess { d = it; error = null }.onFailure { error = Errors.message(it) } }
    fun count(words: String, place: String, days: Int = 0, name: String? = null, person: String? = null) {
        scope.launch {
            attempt { Repo.ownerCleanVideos(place, days, name, person, really = false) }
                .onSuccess { if (it.count == 0) AppState.toast("There are none.") else ask = Clean(words, it, place, days, name, person) }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    val now = d
    if (now == null) { Text(error ?: "Loading…", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    VideosBody(now, onRules, onClean = { place, days, label -> count(label, place, days) },
        onPerson = { p -> count("All videos of @${p.username}", "all", person = p.id) }, onOne = { v -> count("The video of @${v.username}", "posts", name = v.name) })
    ask?.let { c ->
        ConfirmDialog("Delete ${c.what.count} ${if (c.what.count == 1) "video" else "videos"}?",
            "${c.words}. This frees ${Videos.size(c.what.bytes)}. The posts and messages stay, with their cover picture. It can't be undone.", "Delete", danger = true,
            onConfirm = {
                scope.launch {
                    attempt { Repo.ownerCleanVideos(c.place, c.days, c.name, c.person, really = true) }
                        .onSuccess { AppState.toast("${Videos.size(it.bytes)} freed"); reload++ }.onFailure { AppState.toast(Errors.message(it)) }
                }
            }, onDismiss = { ask = null })
    }
}

@Composable
internal fun VideosBody(d: OwnerVideos, onRules: () -> Unit, onClean: (place: String, days: Int, label: String) -> Unit, onPerson: (OwnerVideos.Person) -> Unit, onOne: (OwnerVideos.Big) -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val used = d.places.values.sumOf { it.bytes }
    var place by remember { mutableIntStateOf(0) }
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box1 {
            Text("${Videos.size(used)} of ${Videos.size(d.room)} for videos", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Meter(used.toFloat() / d.room.coerceAtLeast(1))
            PLACES.drop(1).forEach { (key, label) ->
                val p = d.places[key] ?: OwnerVideos.Place()
                Text("$label: ${p.count} videos, ${Videos.size(p.bytes)}" + if (p.ending > 0) ", ${p.ending} end this week" else "", style = MaterialTheme.typography.bodyMedium)
            }
            Text("All files of Porch together: ${Videos.size(d.allBytes)} of ${Videos.size(d.allRoom)}", style = MaterialTheme.typography.bodyMedium, color = soft)
            TextButton(onClick = onRules, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Change the limits") }
        }
        Text("Clean up", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        PillTabs(PLACES.map { it.second }, place, { place = it })
        AGES.forEach { (days, label) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                TextButton(onClick = { onClean(PLACES[place].first, days, if (days == 0) "Every video" + (if (place > 0) " in ${PLACES[place].second.lowercase()}" else "") else label + if (place > 0) ", in ${PLACES[place].second.lowercase()}" else "") }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (d.people.isNotEmpty()) {
            Text("Who uses the most", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            d.people.forEach { p -> Line(p.name, "@${p.username} · ${p.count} ${if (p.count == 1) "video" else "videos"}", Videos.size(p.bytes), "Delete the videos of ${p.name}") { onPerson(p) } }
        }
        if (d.biggest.isNotEmpty()) {
            Text("Biggest on posts", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            d.biggest.forEach { v -> Line(v.who, (v.seconds?.let { "${Videos.clock(it)} · " } ?: "") + "until ${lastDay(v.until).orEmpty()}", Videos.size(v.bytes), "Delete this video of ${v.who}") { onOne(v) } }
        }
    }
}

@Composable
private fun Box1(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

@Composable
private fun Meter(part: Float) {
    val color = if (part > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(color, CircleShape))
    }
}

@Composable
private fun Line(title: String, words: String, size: String, delete: String, onDelete: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(words, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.width(Space.sm))
    Text(size, style = MaterialTheme.typography.labelLarge)
    IconButton(onClick = onDelete) { Icon(PorchIcons.Trash, delete, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}
