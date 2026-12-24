package com.porch.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.PollView
import com.porch.app.data.PostMemory
import com.porch.app.data.Repo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** A poll inside a post. Tap a choice to vote, tap it again to take the vote back. Votes are private. */
@Composable
fun PollCard(postId: Long, start: PollView) {
    var poll by remember(postId) { mutableStateOf(start) }
    LaunchedEffect(start) { poll = start }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val over = poll.isOver()
    val results = over || poll.chosen.isNotEmpty()
    var confirmEnd by remember { mutableStateOf(false) }
    val pct = poll.percents()
    val top = poll.counts.maxOrNull() ?: 0
    val accent = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant

    fun vote(i: Int) {
        if (busy || over) return
        val choice = if (poll.multi) i else if (poll.mine == i) null else i
        val before = poll
        poll = poll.tappedLocally(i)
        busy = true
        val me = AppState.me?.id.orEmpty()
        PostMemory.voted(me, postId, poll)
        AppState.finish {
            runCatching { Repo.votePoll(postId, choice) }
                .onSuccess { it?.let { fresh -> poll = fresh; PostMemory.voted(me, postId, fresh) } }
                .onFailure { poll = before; PostMemory.voted(me, postId, before); AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = Space.sm), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        poll.options.forEachIndexed { i, option ->
            val mine = i in poll.chosen
            val width by animateFloatAsState(if (results) (pct.getOrElse(i) { 0 } / 100f) else 0f, label = "poll")
            Box(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                    .border(1.5.dp, if (mine) accent else line, RoundedCornerShape(12.dp))
                    .clickable(enabled = !over, role = if (poll.multi) Role.Checkbox else Role.RadioButton) { vote(i) }
                    .semantics { selected = mine },
            ) {
                if (results) Box(Modifier.matchParentSize()) {
                    Box(Modifier.fillMaxWidth(width.coerceIn(0f, 1f)).fillMaxHeight()
                        .background(if (poll.counts.getOrElse(i) { 0 } == top && top > 0) accent.copy(alpha = 0.2f) else line.copy(alpha = 0.6f)))
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (mine) { Icon(Icons.Filled.CheckCircle, "Your vote", Modifier.size(18.dp), tint = accent); Spacer(Modifier.width(6.dp)) }
                    Text(option, Modifier.weight(1f), fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal)
                    if (results) Text("${pct.getOrElse(i) { 0 }}%", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (poll.multi) "${poll.total} ${if (poll.total == 1) "person" else "people"} · Pick several · " else "${poll.total} vote${if (poll.total == 1) "" else "s"} · ") +
                    if (over) "Final results" else timeLeft(poll.endsAtMillis),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (poll.isAuthor && !over) androidx.compose.material3.TextButton(onClick = { confirmEnd = true }) { Text("End poll") }
        }
    }
    if (confirmEnd) ConfirmDialog("End this poll now?", "No one can vote after this. The results stay.", "End poll",
        onConfirm = {
            scope.launch {
                runCatching { Repo.endPoll(postId) }
                    .onSuccess { it?.let { fresh -> poll = fresh } }
                    .onFailure { AppState.toast(Errors.message(it)) }
            }
        }, onDismiss = { confirmEnd = false })
}

private fun timeLeft(endsAt: Long): String {
    val s = ((endsAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    return when {
        s < 3600 -> "${maxOf(1, (s + 59) / 60)} min left"
        s < 86400 -> "${(s + 3599) / 3600} h left"
        else -> "${(s + 86399) / 86400} days left"
    }
}
