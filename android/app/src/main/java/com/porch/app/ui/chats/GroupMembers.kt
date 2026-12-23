package com.porch.app.ui.chats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.ChatMember
import com.porch.app.ui.components.ActiveDot
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.ProfileButton

/** You, then your friends, then everyone else, each by name. */
internal fun memberSections(members: List<ChatMember>, meId: String, relations: Map<String, String>?): List<Pair<String, List<ChatMember>>> {
    val byName = members.sortedBy { (it.profile?.displayName ?: "").lowercase() }
    val (mine, rest) = byName.partition { it.profileId == meId }
    val (friends, others) = rest.partition { relations?.get(it.profileId) == "friends" }
    return listOf("You" to mine, "Friends" to friends, (if (friends.isEmpty()) "Members" else "Other members") to others).filter { it.second.isNotEmpty() }
}

/**
 * Everyone in a group, on a page of its own, like Messenger: All and Admins, friends first,
 * "Add friend" beside people you don't know yet, and the admin choices behind ⋮.
 * [relations]: profile id -> friends / outgoing / incoming; null until known (then no friend buttons).
 */
@Composable
fun GroupMembersScreen(
    members: List<ChatMember>,
    meId: String,
    amAdmin: Boolean,
    relations: Map<String, String>?,
    busy: Set<String>,
    onClose: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (ChatMember) -> Unit,
    onFriend: (ChatMember) -> Unit,
    onAdmin: (ChatMember) -> Unit,
    onRemove: (ChatMember) -> Unit,
) {
    BackHandler(onBack = onClose)
    var tab by rememberSaveable { mutableStateOf(0) }
    var removing by remember { mutableStateOf<ChatMember?>(null) }
    val active by AppState.activeNow.collectAsState()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Members", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (members.size == 1) "1 person" else "${members.size} people", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (amAdmin) TextButton(onClick = onAdd) { Text("Add", fontWeight = FontWeight.Bold) }
            }
            PillTabs(listOf("All", "Admins"), tab, { tab = it })
            val shown = if (tab == 1) members.filter { it.role == "admin" } else members
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                memberSections(shown, meId, relations).forEach { (title, people) ->
                    if (title != "You") item(key = title) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
                    }
                    items(people, key = { it.profileId }) { m ->
                        MemberRow(m, meId, active[m.profileId], relations?.let { it[m.profileId] ?: "none" }, amAdmin, m.profileId in busy,
                            { onOpen(m) }, { onFriend(m) }, { onAdmin(m) }, { removing = m })
                    }
                }
                item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
            }
        }
    }
    removing?.let { m ->
        ConfirmDialog("Remove ${m.profile?.displayName ?: "this person"}?", "They won't get new messages from this group.", "Remove", danger = true,
            onConfirm = { onRemove(m) }, onDismiss = { removing = null })
    }
}

@Composable
private fun MemberRow(
    m: ChatMember, meId: String, state: String?, relation: String?, amAdmin: Boolean, busy: Boolean,
    onOpen: () -> Unit, onFriend: () -> Unit, onAdmin: () -> Unit, onRemove: () -> Unit,
) {
    val p = m.profile
    val mine = m.profileId == meId
    Row(Modifier.fillMaxWidth().clickable(enabled = p != null, onClick = onOpen).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box {
            Avatar(p?.avatarUrl, p?.displayName ?: "?", 48.dp)
            if (!mine) ActiveDot(state, 15.dp, Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            NameLine(p?.displayName ?: "Someone", p?.verified, p?.isBot == true, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(
                listOfNotNull("Admin".takeIf { m.role == "admin" }, "You".takeIf { mine }, m.nickname?.takeIf { it.isNotBlank() },
                    p?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (!mine && p != null && !p.isBot) when (relation) {
            "none" -> ProfileButton("Add friend", onFriend, primary = true, enabled = !busy)
            "incoming" -> ProfileButton("Accept", onFriend, primary = true, enabled = !busy)
            "outgoing" -> ProfileButton("Requested", {}, enabled = false)
            else -> Unit
        }
        if (amAdmin && !mine) Box {
            var open by remember { mutableStateOf(false) }
            IconButton(onClick = { open = true }) {
                Icon(Icons.Outlined.MoreVert, "Options for ${p?.displayName ?: "this person"}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(open, { open = false }) {
                DropdownMenuItem({ Text(if (m.role == "admin") "Remove as admin" else "Make admin") }, { open = false; onAdmin() }, enabled = !busy)
                DropdownMenuItem({ Text("Remove from group", color = MaterialTheme.colorScheme.error) }, { open = false; onRemove() }, enabled = !busy)
            }
        } else Spacer(Modifier.width(12.dp))
    }
}
