package com.porch.app.ui.chats

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatPoll
import com.porch.app.data.MiniProfile
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PersonRow
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.home.PollMaker
import com.porch.app.ui.home.pollNeeds
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private fun votes(n: Int) = if (n == 1) "1 vote" else "$n votes"

/** A poll in a group: tap a choice to vote, tap it again to take it back. Little pictures show who picked it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatPollCard(
    question: String, poll: ChatPoll, meId: String, person: (String) -> MiniProfile?,
    onVote: (Int) -> Unit, onVotes: () -> Unit, onHold: () -> Unit, modifier: Modifier = Modifier,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val people = poll.votes.size
    Column(Modifier.width(290.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).then(modifier).padding(top = 14.dp)) {
        Text(question, Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(if (poll.ended) "Final results" else if (poll.multi) "Pick one or more" else "Pick one", Modifier.padding(horizontal = 14.dp).padding(top = 2.dp, bottom = 4.dp),
            style = MaterialTheme.typography.bodySmall, color = quiet)
        poll.options.forEachIndexed { i, option ->
            val who = poll.votersOf(i)
            val mine = meId in who
            val part by animateFloatAsState(if (people == 0) 0f else who.size / people.toFloat(), label = "poll")
            Row(
                Modifier.fillMaxWidth().combinedClickable(onLongClick = onHold, onLongClickLabel = "More options", role = if (poll.multi) Role.Checkbox else Role.RadioButton) { if (poll.ended) onVotes() else onVote(i) }
                    .semantics { selected = mine }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shape = if (poll.multi) RoundedCornerShape(7.dp) else CircleShape
                if (!poll.ended || mine) Box(Modifier.size(22.dp).then(if (mine) Modifier.background(accent, shape) else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, shape)), contentAlignment = Alignment.Center) {
                    if (mine) Icon(PorchIcons.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                } else Spacer(Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(option, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal)
                        if (who.isNotEmpty()) {
                            Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
                                who.take(3).forEach { id -> val p = person(id); Avatar(p?.avatarUrl, p?.displayName ?: "?", 18.dp) }
                            }
                            Text("${who.size}", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))) {
                        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().combinedClickable(onLongClick = onHold, role = Role.Button, onClick = onVotes).heightIn(min = 44.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(if (people == 0) "No votes yet" else "See votes · $people ${if (people == 1) "person" else "people"}", style = MaterialTheme.typography.labelLarge, color = if (people == 0) quiet else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Who picked what, and the button that ends the poll. */
@Composable
internal fun PollVotesSheet(question: String, poll: ChatPoll, person: (String) -> MiniProfile?, name: (String) -> String?, canEnd: Boolean, onEnd: () -> Unit, onOpen: (String) -> Unit, onDismiss: () -> Unit) {
    var ending by remember { mutableStateOf(false) }
    PorchSheet(question, if (poll.ended) "This poll has ended" else null, onDismiss = onDismiss) { close ->
        PollVotesBody(poll, person, name, canEnd, onEnd = { ending = true }) { u -> close { onOpen(u) } }
    }
    if (ending) ConfirmDialog("End this poll now?", "No one can vote after this. The results stay.", "End poll", onConfirm = { ending = false; onEnd() }, onDismiss = { ending = false })
}

@Composable
internal fun PollVotesBody(poll: ChatPoll, person: (String) -> MiniProfile?, name: (String) -> String?, canEnd: Boolean, onEnd: () -> Unit, onOpen: (String) -> Unit) = Column {
    poll.options.forEachIndexed { i, option ->
        val who = poll.votersOf(i)
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(top = Space.md, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(option, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(if (who.isEmpty()) "No votes" else votes(who.size), Modifier.padding(start = Space.md), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        who.forEach { id ->
            val p = person(id)
            if (p == null) SheetNote("Someone who left the group")
            else PersonRow(p.avatarUrl, name(id) ?: p.displayName, p.username, p.verified) { onOpen(p.username) }
        }
    }
    if (canEnd) TextButton(onClick = onEnd, Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(top = Space.md)) { Text("End poll", color = MaterialTheme.colorScheme.error) }
}

/** Make a poll for a group. [onSend] says whether it went; if not, everything you wrote stays. */
@Composable
internal fun ChatPollSheet(group: Boolean, onDismiss: () -> Unit, onSend: suspend (String, List<String>, Boolean, String) -> Boolean) {
    val scope = rememberCoroutineScope()
    val key = remember { java.util.UUID.randomUUID().toString() }
    var busy by remember { mutableStateOf(false) }
    PorchSheet("New poll", if (group) "Everyone in the group sees who voted for what." else "You both see who voted for what.", onDismiss = onDismiss) { close ->
        ChatPollMaker(busy) { q, options, multi ->
            busy = true
            scope.launch { if (onSend(q, options, multi, key)) close {}; busy = false }
        }
    }
}

@Composable
internal fun ChatPollMaker(busy: Boolean, onSend: (String, List<String>, Boolean) -> Unit) {
    var question by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf(listOf("", "")) }
    var multi by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl).imePadding(), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        OutlinedTextField(question, { question = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Your question") }, maxLines = 4, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        PollMaker(question, choices, { choices = it }, 1, {}, multi, { multi = it }, {}, plain = true, most = ChatPoll.MOST_CHOICES)
        DialogConfirm({ onSend(question, choices.filter { it.isNotBlank() }, multi) }, Modifier.fillMaxWidth(), enabled = !busy && pollNeeds(question, choices) == null) { Text(if (busy) "Sending…" else "Send poll") }
    }
}
