package com.porch.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.StaffMember
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Powers of one kind. The same groups are on the website (src/lib/staffPowers.js), the same list in the database (194). */
internal class PowerGroup(val title: String, val icon: ImageVector, val powers: List<Pick>)

internal val POWER_GROUPS = listOf(
    PowerGroup("Reports", PorchIcons.Flag, listOf(
        Pick("reports.view", "See reports", "What people report, and who"),
        Pick("reports.messages", "Read reported messages", "Only the message that was reported, never the chat"),
        Pick("reports.resolve", "Close reports"),
    )),
    PowerGroup("Removing", PorchIcons.Trash, listOf(
        Pick("content.remove", "Posts"), Pick("comments.remove", "Comments"), Pick("stories.remove", "Stories"),
        Pick("messages.remove", "Reported messages"),
    )),
    PowerGroup("People", PorchIcons.People, listOf(
        Pick("users.view", "Look people up", "Search anyone and see how their account stands"),
        Pick("users.email", "See email addresses"),
        Pick("users.restrict", "Limit", "Stop only messages, comments or posts"),
        Pick("users.suspend", "Suspend", "The whole account, for some days"),
        Pick("users.ban", "Ban for good"),
    )),
    PowerGroup("Answering people", PorchIcons.Message, listOf(
        Pick("appeals.handle", "Answer appeals", "Look again at a limit, suspension or ban. Never at their own decisions"),
        Pick("problems.handle", "Answer problem reports", "What people send in Settings → Report a problem"),
        Pick("notice.send", "Message as Porch", "To one person or page; they see Porch, not the name"),
        Pick("announce.send", "Message everyone", "It goes to every phone"),
    )),
    PowerGroup("Verified ticks and badges", PorchIcons.Verified, listOf(
        Pick("verification.review", "Verified ticks", "The sign beside a name. Never the ID pictures: only you open those"),
        Pick("badges.manage", "Badges", "The ones people collect on their profile, like Bug hunter"),
    )),
    PowerGroup("Running Porch", PorchIcons.Settings, listOf(
        Pick("stats.view", "See numbers and rules", "How many people, posts and messages"),
        Pick("content.boost", "Reach in For You", "Show a post or person more or less"),
        Pick("bots.review", "Look after bots"),
        Pick("audit.view", "Read the audit log", "Everything the team did, also you"),
        Pick("roles.manage", "Choose staff", "Everyone but Operations Directors, and only they can have this"),
    )),
)

/** What a power can't work without: these go on with it, and it goes off with them. */
private val NEEDS = mapOf("reports.messages" to "reports.view", "reports.resolve" to "reports.view", "messages.remove" to "reports.view",
    "users.email" to "users.view", "users.restrict" to "users.view", "users.suspend" to "users.view", "users.ban" to "users.view")

internal fun turnPower(on: Set<String>, key: String, yes: Boolean): Set<String> =
    if (yes) on + listOfNotNull(key, NEEDS[key]) else on - key - NEEDS.filterValues { it == key }.keys

/** The ones of a group this person can have: choosing staff only with the admin role. */
internal fun powersFor(group: PowerGroup, role: String?) = group.powers.filter { it.key != "roles.manage" || role == "admin" }

internal val POWER_DAYS = listOf(1, 3, 7, 14, 30)
private fun daysWord(n: Int) = if (n == 1) "1 day" else "$n days"

/** The owner's choices for one person on the team. Saved together, with the button, which always stays in sight. */
@Composable
internal fun PowersSheet(p: StaffMember, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(p.permissions.toSet()) }
    var days by remember { mutableStateOf(p.mostDays) }
    var busy by remember { mutableStateOf(false) }
    PorchSheet(p.displayName.orEmpty(), "${roleLabel(p.role)}. Private chats, ID pictures, coins and safety reviews always stay with you.", scroll = false, onDismiss = onDismiss) { close ->
        PowersBody(p, on, days, busy, onChange = { on = it }, onDays = { days = it }) {
            busy = true
            scope.launch {
                attempt { Repo.setStaffPowers(p.id.orEmpty(), if (on == p.usual.toSet()) null else on.toList(), days) }
                    .onSuccess { AppState.toast("Saved. They see it the next time they open Porch."); close(onSaved) }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

@Composable
internal fun ColumnScope.PowersBody(p: StaffMember, on: Set<String>, days: Int, busy: Boolean, open: String? = null, onChange: (Set<String>) -> Unit, onDays: (Int) -> Unit, onSave: () -> Unit) {
    var opened by remember { mutableStateOf(open) }
    val usual = p.usual.toSet()
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        POWER_GROUPS.forEach { g ->
            GroupCard(g, powersFor(g, p.role), on, usual, opened == g.title, busy, { opened = if (opened == g.title) null else g.title }, onChange) {
                if (g.title == "People" && ("users.restrict" in on || "users.suspend" in on)) LongestTime(days, busy, onDays)
            }
        }
        Spacer(Modifier.height(2.dp))
    }
    val same = on == usual && days == 30
    Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.lg, top = Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { onChange(usual); onDays(30) }, enabled = !busy && !same, modifier = Modifier.weight(1f)) { Text("The usual", maxLines = 1) }
        Button(onClick = onSave, enabled = !busy && (on != p.permissions.toSet() || days != p.mostDays), modifier = Modifier.weight(1f)) { Text("Save") }
    }
}

/** One kind of power: how many are on, a switch for all of them, and each one by itself when opened. */
@Composable
private fun GroupCard(g: PowerGroup, powers: List<Pick>, on: Set<String>, usual: Set<String>, open: Boolean, busy: Boolean, onOpen: () -> Unit, onChange: (Set<String>) -> Unit, more: @Composable () -> Unit) {
    val count = powers.count { it.key in on }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Close" else "Open", onClick = onOpen).heightIn(min = 64.dp).padding(start = Space.lg, end = Space.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(g.icon, null, Modifier.size(22.dp), tint = if (count > 0) MaterialTheme.colorScheme.onSurface else soft)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(g.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text(if (count == 0) "None" else if (count == powers.size) "All" else powers.filter { it.key in on }.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodySmall, color = soft,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Switch(count > 0, enabled = !busy, modifier = Modifier.semantics { contentDescription = "${g.title}: all" },
                    onCheckedChange = { yes -> onChange(powers.fold(on) { now, w -> turnPower(now, w.key, yes) }) })
                Icon(PorchIcons.Down, null, Modifier.padding(start = 6.dp).size(20.dp).rotate(if (open) 180f else 0f), tint = soft)
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    powers.forEach { w ->
                        val changed = (w.key in on) != (w.key in usual)
                        ToggleRow(w.label, w.key in on, listOfNotNull(w.text, if (changed) (if (w.key in on) "Given by you" else "Taken away by you") else null).joinToString(". ").ifEmpty { null }, enabled = !busy) { onChange(turnPower(on, w.key, it)) }
                    }
                    more()
                }
            }
        }
    }
}

@Composable
private fun LongestTime(days: Int, busy: Boolean, onDays: (Int) -> Unit) = Column(Modifier.padding(horizontal = Space.lg, vertical = 8.dp)) {
    Text("Longest limit or suspension", style = MaterialTheme.typography.bodyLarge)
    Text(if (days == 30) "As usual: suspend up to 30 days, limit until lifted" else "Up to ${daysWord(days)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        POWER_DAYS.forEach { d -> DayChip(d, d == days, !busy, Modifier.weight(1f)) { onDays(d) } }
    }
}

@Composable
private fun DayChip(d: Int, chosen: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) = Surface(onClick = onClick, enabled = enabled, modifier = modifier.height(38.dp).semantics { contentDescription = daysWord(d) },
    color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, shape = androidx.compose.foundation.shape.CircleShape) {
    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) { Text("$d", style = MaterialTheme.typography.labelLarge, color = if (chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
}
