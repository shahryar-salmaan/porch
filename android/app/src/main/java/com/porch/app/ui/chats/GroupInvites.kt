package com.porch.app.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.GroupInvite
import com.porch.app.data.Invited
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.settings.ListLoading
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ToggleRow
import kotlinx.coroutines.launch

// Invitations to groups (database update 193). Somebody who isn't a friend of who adds them is asked first, among their
// message requests. Until they say yes they are not in the group: they can't read anything and aren't counted. The group
// sees "Invited", the same whether they said no or haven't looked.

/** For the members page: who isn't in yet, whether an admin says yes first, and what to do with them. */
class GroupInvites(val people: List<Invited> = emptyList(), val approval: Boolean = false, val onApproval: (Boolean) -> Unit = {}, val onAnswer: ((Invited, Boolean) -> Unit)? = null, val link: GroupLink? = null)

internal fun peopleCount(n: Int) = if (n == 1) "1 person" else "$n people"

/** What to say after adding people, when some of them aren't in the group yet. */
internal fun addedWords(waiting: List<Invited>): String? {
    if (waiting.isEmpty()) return null
    val asked = waiting.any { it.asked }
    val who = if (waiting.size == 1) waiting[0].displayName else peopleCount(waiting.size)
    return if (asked) "An admin will decide about $who" else "$who ${if (waiting.size == 1) "was" else "were"} invited and can accept"
}

internal fun LazyListScope.inviteRows(g: GroupInvites, amAdmin: Boolean) {
    if (g.onAnswer == null) return
    g.link?.let { l -> item(key = "link") { GroupLinkRow(l, amAdmin) } }
    if (amAdmin) item(key = "approval") { ToggleRow("Approve new people", g.approval, if (g.approval) "An admin says yes before someone is added" else "Everyone in the group can add people", PorchIcons.Shield, onChange = g.onApproval) }
    val (asked, invited) = g.people.partition { it.asked }
    listOf((if (amAdmin) "Waiting for your yes" else "Waiting for an admin") to asked, "Invited" to invited).filter { it.second.isNotEmpty() }.forEach { (title, people) ->
        item(key = title) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 4.dp))
        }
        items(people, key = { "invited-" + it.id }) { p -> InvitedRow(p, if (amAdmin) ({ yes -> g.onAnswer.invoke(p, yes) }) else null) }
    }
}

@Composable
private fun InvitedRow(p: Invited, onAnswer: ((Boolean) -> Unit)?) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Avatar(p.avatarUrl, p.displayName.ifEmpty { "?" }, 48.dp)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        NameLine(p.displayName, p.verified, p.isBot, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), of = p.id)
        Text(if (p.byName == "") "Asked with the link" else (if (p.asked) "Asked by " else "Invited by ") + (p.byName ?: "someone"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onAnswer == null) return@Row
    if (p.asked) ProfileButton("Approve", { onAnswer(true) }, primary = true)
    IconButton({ onAnswer(false) }) { Icon(PorchIcons.Close, if (p.asked) "Don't add ${p.displayName}" else "Take back the invitation for ${p.displayName}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** An invitation, opened: who asks and who is in the group, before you answer. */
@Composable
internal fun InvitationSheet(chat: String, meId: String, onDismiss: () -> Unit, onBlocked: () -> Unit, onAnswer: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var invite by remember(chat) { mutableStateOf<GroupInvite?>(null) }
    var failed by remember(chat) { mutableStateOf<String?>(null) }
    var blocking by remember { mutableStateOf<GroupInvite.Person?>(null) }
    LaunchedEffect(chat) { attempt { Repo.groupInvite(chat) }.onSuccess { if (it == null) failed = "This invitation was taken back." else invite = it }.onFailure { failed = Errors.message(it) } }
    PorchSheet("Group invitation", onDismiss = onDismiss) { close ->
        val g = invite
        if (g != null) InvitationBody(g, { yes -> close { onAnswer(yes) } }, { blocking = it })
        else if (failed != null) Text(failed.orEmpty(), Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else ListLoading()
        blocking?.let { p ->
            ConfirmDialog("Block ${p.displayName}?", "They won't be able to message or invite you, see your posts or find your profile. They aren't told.", "Block", danger = true, onConfirm = {
                blocking = null
                scope.launch { attempt { Repo.setBlocked(meId, p.id, true) }.onSuccess { AppState.toast("Blocked"); close { onBlocked() } }.onFailure { AppState.toast(Errors.message(it)) } }
            }, onDismiss = { blocking = null })
        }
    }
}

@Composable
internal fun ColumnScope.InvitationBody(g: GroupInvite, onAnswer: (Boolean) -> Unit, onBlock: (GroupInvite.Person) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Avatar(g.avatarUrl, g.name?.ifEmpty { null } ?: "?", 76.dp)
    Text(g.name.orEmpty(), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text((g.by?.let { "${it.displayName} invited you" } ?: "You are invited") + " · " + peopleCount(g.count), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center)
    if (g.members.isNotEmpty()) {
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { g.members.take(6).forEach { Avatar(it.avatarUrl, it.displayName.ifEmpty { "?" }, 40.dp) } }
        Text(whoIsIn(g), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = quiet, textAlign = TextAlign.Center)
    }
    Text("You can read the group once you accept. Nobody is told if you decline.", Modifier.padding(top = 16.dp, bottom = 14.dp), style = MaterialTheme.typography.bodySmall, color = quiet, textAlign = TextAlign.Center)
    if (g.answer == "declined") ProfileButton("Accept after all", { onAnswer(true) }, Modifier.fillMaxWidth(), primary = true) else Answers(false, onAnswer, Modifier.fillMaxWidth())
    if (g.by != null) TextButton({ onBlock(g.by) }) { Text("Block ${g.by.displayName}", color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    else Spacer(Modifier.height(12.dp))
}

/** "Your friends Nadia and Rafi are in it", or a few names and how many more. */
internal fun whoIsIn(g: GroupInvite): String {
    val friends = g.members.filter { it.friend }
    val names = friends.ifEmpty { g.members }.take(2).map { it.displayName }
    val more = g.count - names.size
    val said = if (more > 0) names.joinToString(", ") + " and $more more" else names.joinToString(" and ")
    return if (friends.isEmpty()) said else "You know " + friends.take(2).joinToString(" and ") { it.displayName }
}
