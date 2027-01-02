package com.porch.app.ui.chats

import com.porch.app.ui.components.PorchIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.SearchField
import com.porch.app.ui.components.ProfileButton

/** Who runs the group first (the creator on top), then your friends, everyone else, and the bots; you before others, the rest by name. */
internal fun memberSections(members: List<ChatMember>, meId: String, relations: Map<String, String>?): List<Pair<String, List<ChatMember>>> {
    val sorted = members.sortedWith(compareByDescending<ChatMember> { it.creator }.thenByDescending { it.profileId == meId }.thenBy { (it.profile?.displayName ?: "").lowercase() })
    val (bots, people) = sorted.partition { it.profile?.isBot == true }
    val (admins, rest) = people.partition { it.role == "admin" }
    val (friends, others) = rest.partition { relations?.get(it.profileId) == "friends" }
    return listOf((if (admins.size == 1) "Creator" else "Creator and admins").let { if (admins.any { m -> m.creator }) it else "Admins" } to admins,
        "Friends" to friends, (if (friends.isEmpty()) "Members" else "Other members") to others, "Bots" to bots).filter { it.second.isNotEmpty() }
}

/** Found by name, nickname or @username. */
internal fun membersFound(members: List<ChatMember>, typed: String): List<ChatMember> {
    val q = typed.trim().removePrefix("@").lowercase()
    return if (q.isEmpty()) members else members.filter { m -> listOf(m.nickname, m.profile?.displayName, m.profile?.username).any { it != null && q in it.lowercase() } }
}

/**
 * Everyone in a group, on a page of its own: who runs it first, then friends, others and bots. Tapping someone opens their
 * card ([PersonCard]) with everything you can do, so the list itself stays calm (the owner's wish, 1 Jan 2027: no ⋮ on every row).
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
    invites: GroupInvites = GroupInvites(),
) {
    BackHandler(onBack = onClose)
    var typed by rememberSaveable { mutableStateOf("") }
    val active by AppState.activeNow.collectAsState()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(PorchIcons.Back, "Back") }
                Text("Members", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${members.size}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (members.size > 8) SearchField(typed, { typed = it.take(40) }, "Find someone", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            val sections = memberSections(membersFound(members, typed), meId, relations)
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                if (typed.isBlank() && (amAdmin || invites.onAnswer != null)) item(key = "add") {
                    Row(Modifier.fillMaxWidth().clickable(onClick = onAdd).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(PorchIcons.Plus, null, Modifier.size(24.dp))
                        }
                        Text("Add people", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (typed.isBlank()) inviteRows(invites, amAdmin)
                sections.forEach { (title, people) ->
                    item(key = title) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 4.dp))
                    }
                    items(people, key = { it.profileId }) { m ->
                        MemberRow(m, m.profileId == meId, active[m.profileId], relations?.let { it[m.profileId] ?: "none" }, m.profileId in busy, { onOpen(m) }, { onFriend(m) })
                    }
                }
                if (sections.isEmpty()) item { Text("Nobody here by that name.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { Spacer(Modifier.height(24.dp).navigationBarsPadding()) }
            }
        }
    }
}

@Composable
private fun MemberRow(m: ChatMember, mine: Boolean, state: String?, relation: String?, busy: Boolean, onOpen: () -> Unit, onFriend: () -> Unit) {
    val p = m.profile
    Row(Modifier.fillMaxWidth().clickable(enabled = p != null, onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Avatar(p?.avatarUrl, p?.displayName ?: "?", 48.dp)
            if (!mine) ActiveDot(state, 15.dp, Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            NameLine(p?.displayName ?: "Someone", p?.verified, p?.isBot == true, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), of = p?.id)
            Text(
                listOfNotNull("You".takeIf { mine }, m.nickname?.takeIf { it.isNotBlank() }, p?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val role = groupRole(m)
        if (role != null) RolePill(role)
        else if (!mine && p != null && !p.isBot) when (relation) {
            "none" -> ProfileButton("Add friend", onFriend, primary = true, enabled = !busy)
            "incoming" -> ProfileButton("Accept", onFriend, primary = true, enabled = !busy)
            "outgoing" -> ProfileButton("Requested", {}, enabled = false)
            else -> Unit
        }
    }
}

/** "Creator" with a star, or "Admin". */
@Composable
internal fun RolePill(role: String) {
    val creator = role == "Creator"
    Row(Modifier.background(if (creator) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val ink = if (creator) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
        if (creator) Icon(PorchIcons.Star, null, Modifier.padding(end = 5.dp).size(13.dp), tint = ink)
        Text(role, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink)
    }
}
