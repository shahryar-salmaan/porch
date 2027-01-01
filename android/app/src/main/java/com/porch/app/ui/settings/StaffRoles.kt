package com.porch.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.StaffMember
import com.porch.app.data.attempt
import com.porch.app.ui.chats.PeoplePicker
import com.porch.app.ui.chats.PickedPerson
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** The staff roles somebody can be given, as in STAFF.md. There is one owner, and nobody can be made owner. */
internal val STAFF_ROLES = listOf(
    Pick("", "None", "Not staff"),
    Pick("support", "Support", "Sees numbers, people and reports. Can't change anything"),
    Pick("moderator", "Moderator", "Handles reports, removes posts and comments, stops someone's messages, comments or posts, suspends people"),
    Pick("safety", "Safety lead", "A moderator who can also ban for good"),
    Pick("verifier", "Badge reviewer", "Checks requests for the verified badge"),
    Pick("community", "Community manager", "Messages to everyone, and how much a post shows"),
    Pick("bots", "Bot reviewer", "Decides which bots may post and read (on the website)"),
    Pick("admin", "Admin", "Almost everything: bans, verification, staff, the audit log"),
)
/** The powers the owner can give one person or take away, in plain words. The same list is in the database (146). */
internal val STAFF_POWERS = listOf(
    Pick("reports.view", "See reports", "Also reported messages, never other chats"),
    Pick("reports.resolve", "Close reports"),
    Pick("content.remove", "Remove posts and comments", "Also stories and reported messages"),
    Pick("users.restrict", "Limit messages, comments or posts", "Stop only one of them, for some days or until lifted"),
    Pick("notice.send", "Message as Porch", "Write to one person or page; they see Porch, not the name"),
    Pick("problems.handle", "Answer problem reports", "What people send in Settings → Report a problem"),
    Pick("users.suspend", "Suspend people", "For up to 30 days"),
    Pick("users.ban", "Ban for good"),
    Pick("verification.review", "Check badge requests", "Never the ID pictures: only you open those"),
    Pick("badges.manage", "Give and take badges", "The ones to collect, like Bug hunter. Only you, unless you turn this on"),
    Pick("content.boost", "Reach in For You", "Show a post or person more or less"),
    Pick("bots.review", "Look after bots"),
    Pick("announce.send", "Message everyone", "It goes to every phone"),
)
/** Only with the admin role; the owner can take them away from one admin. */
internal val ADMIN_POWERS = listOf(
    Pick("users.email", "See email addresses"),
    Pick("audit.view", "Read the audit log"),
    Pick("roles.manage", "Choose staff", "Everyone but admins"),
)

internal fun roleLabel(role: String?) = if (role == "owner") "Owner" else STAFF_ROLES.firstOrNull { it.key == role.orEmpty() }?.label ?: role.orEmpty()

/** The roles you may give someone who has [current] now; none when you can't change them. The database checks it again. */
internal fun rolesToGive(current: String?, can: (String) -> Boolean): List<Pick> = when {
    current == "owner" || !can("roles.manage") -> emptyList()
    can("roles.manage_admins") -> STAFF_ROLES
    current == "admin" -> emptyList()
    else -> STAFF_ROLES.filter { it.key != "admin" }
}

/** Asks first, then gives, changes or takes away the role ([role] empty takes it away). */
@Composable
internal fun ConfirmRole(id: String, name: String, role: String, onClose: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val a = if (role == "admin") "an admin" else if (role == "support") "support staff" else "a ${roleLabel(role).lowercase()}"
    PorchDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(if (role.isEmpty()) "Remove $name from staff?" else "Make $name $a?") },
        text = { Text(if (role.isEmpty()) "They lose every staff tool at once. Their account stays as it is." else STAFF_ROLES.first { it.key == role }.text + ". It covers all their profiles, and you can take it away any time.") },
        confirmButton = {
            DialogConfirm(danger = role.isEmpty(), enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    attempt { Repo.setStaffRole(id, role.ifEmpty { null }) }
                        .onSuccess { AppState.toast(if (role.isEmpty()) "$name is no longer staff" else "$name is now $a"); onDone(); onClose() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            }) { Text(if (role.isEmpty()) "Remove" else "Yes") }
        },
        dismissButton = { DialogCancel(enabled = !busy, onClick = onClose) { Text("Cancel") } },
    )
}

/** Admin → Staff: who is staff, with adding, changing and removing. */
@Composable
internal fun StaffTeam(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    var rows by remember { mutableStateOf<List<StaffMember>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var person by remember { mutableStateOf<StaffMember?>(null) }   // whose role is being picked
    var asking by remember { mutableStateOf<Pair<StaffMember, String>?>(null) }
    var powers by remember { mutableStateOf<StaffMember?>(null) }   // the owner chooses what they may do
    LaunchedEffect(reload) { attempt { Repo.staffList() }.onSuccess { rows = it; failed = null }.onFailure { failed = Errors.message(it) } }

    StaffTeamBody(rows, failed, me.id, me::can, onAdd = { adding = true }, onRetry = { failed = null; reload++ }, onOpen = onOpenProfile, onChange = { person = it })

    if (adding) PeoplePicker("Add staff", multi = false, exclude = rows.orEmpty().mapNotNull { it.id }.toSet() + me.id, noBots = true, onDismiss = { adding = false }) { picked ->
        adding = false
        picked.firstOrNull()?.let { person = StaffMember(it.id, it.username, it.name, it.avatar) }
    }
    person?.let { p ->
        PorchSheet(p.displayName.orEmpty(), "Pick what they can do in Porch.", onDismiss = { person = null }) { close ->
            if (p.role != null && me.staffRole == "owner") ItemRow("Choose what they may do", if (p.custom) "Changed by you" else "The usual for ${roleLabel(p.role).lowercase()}", PorchIcons.Settings) { close { person = null; powers = p } }
            PickList(rolesToGive(p.role, me::can).filter { p.role != null || it.key.isNotEmpty() }, p.role ?: "-") { r -> close { person = null; if (r != p.role) asking = p to r } }
        }
    }
    powers?.let { p -> PowersSheet(p, onDismiss = { powers = null }) { reload++ } }
    asking?.let { (p, r) -> ConfirmRole(p.id.orEmpty(), p.displayName.orEmpty(), r, onClose = { asking = null }) { reload++ } }
}

@Composable
internal fun StaffTeamBody(rows: List<StaffMember>?, failed: String?, me: String, can: (String) -> Boolean, onAdd: () -> Unit, onRetry: () -> Unit, onOpen: (String) -> Unit, onChange: (StaffMember) -> Unit) = Column {
    if (can("roles.manage")) SettingsCard { ItemRow("Add staff", "Search anyone by name or @username", PorchIcons.AddPeople, onClick = onAdd) }
    if (rows == null) { if (failed != null) SettingsCard { ItemRow("Couldn't load the staff", failed, PorchIcons.Refresh, onClick = onRetry) } else Loading(); return@Column }
    SettingsCard("Staff", footer = if (can("roles.manage")) "Tap someone to change their role or remove them. Every change is in the audit log." + (if (rows.any { it.custom }) " * has their own powers." else "") else null) {
        rows.filter { it.id != null }.forEach { s ->
            val change = s.id != me && rolesToGive(s.role, can).isNotEmpty()
            Row(Modifier.fillMaxWidth().clickable { if (change) onChange(s) else onOpen(s.username.orEmpty()) }.heightIn(min = 64.dp).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(s.avatarUrl, s.displayName.orEmpty(), 44.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(s.displayName.orEmpty(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("@${s.username}" + (s.grantedBy?.let { " · added by @$it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Text(roleLabel(s.role) + if (s.custom) " *" else "", Modifier.padding(start = Space.sm), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** The owner's switches for one person on the team. Saved together, with the button. */
@Composable
private fun PowersSheet(p: StaffMember, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(p.permissions.toSet()) }
    var busy by remember { mutableStateOf(false) }
    PorchSheet(p.displayName.orEmpty(), "${roleLabel(p.role)}. Private chats, IDs, coins and safety reviews always stay with you.", onDismiss = onDismiss) { close ->
        PowersBody(p, on, busy, onChange = { on = it }) {
            busy = true
            scope.launch {
                attempt { Repo.setStaffPowers(p.id.orEmpty(), if (on == p.usual.toSet()) null else on.toList()) }
                    .onSuccess { AppState.toast("Saved. They see it the next time they open Porch."); close(onSaved) }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

@Composable
internal fun PowersBody(p: StaffMember, on: Set<String>, busy: Boolean, onChange: (Set<String>) -> Unit, onSave: () -> Unit) = Column(Modifier.fillMaxWidth()) {
    (STAFF_POWERS + if (p.role == "admin") ADMIN_POWERS else emptyList()).forEach { w ->
        ToggleRow(w.label, w.key in on, w.text, enabled = !busy) { yes -> onChange(if (yes) on + w.key else on - w.key) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        androidx.compose.material3.OutlinedButton(onClick = { onChange(p.usual.toSet()) }, enabled = !busy && on != p.usual.toSet(), modifier = Modifier.weight(1f)) { Text("The usual") }
        androidx.compose.material3.Button(onClick = onSave, enabled = !busy && on != p.permissions.toSet(), modifier = Modifier.weight(1f)) { Text("Save") }
    }
}
