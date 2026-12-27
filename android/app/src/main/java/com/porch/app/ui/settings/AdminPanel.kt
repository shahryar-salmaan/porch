package com.porch.app.ui.settings

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextOverflow
import com.porch.app.data.AdminDay
import com.porch.app.data.AdminItem
import com.porch.app.data.AdminUser
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.timeAgo
import kotlinx.coroutines.delay
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import com.porch.app.ui.components.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppRule
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.StaffBots
import com.porch.app.ui.theme.Space
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The Admin dashboard: the main numbers at a glance; tap one that needs attention to open it. */
@Composable
fun AdminDashboard(tools: List<String>, onOpenTab: (String) -> Unit, onOpenProfile: (String) -> Unit = {}) {
    // The last numbers show at once when you come back; fresh ones replace them as each arrives.
    var data by remember { mutableStateOf(DashboardCache.data) }
    var error by remember { mutableStateOf<String?>(null) }
    var days by remember { mutableStateOf(DashboardCache.days) }
    var usage by remember { mutableStateOf(DashboardCache.usage) }
    var bots by remember { mutableStateOf(0) }
    var newest by remember { mutableStateOf(DashboardCache.newest) }
    val me = AppState.me
    // counted again every 30 seconds, only while this page is on screen
    var active by remember { mutableStateOf(DashboardCache.active) }
    var people by remember { mutableStateOf(DashboardCache.people) }
    val here = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(here) {
        here.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                com.porch.app.data.attempt { Repo.adminActive() }.onSuccess { active = it; DashboardCache.active = it }
                if (me?.staffRole == "owner") com.porch.app.data.attempt { Repo.activePeople() }.onSuccess { people = it; DashboardCache.people = it }
                kotlinx.coroutines.delay(30_000)
            }
        }
    }
    LaunchedEffect(Unit) {
        // all four at once, not one after another
        kotlinx.coroutines.coroutineScope {
            launch { runCatching { Repo.adminOverview() }.onSuccess { data = it; DashboardCache.data = it }.onFailure { if (data == null) error = Errors.message(it) } }
            if (me?.can("bots.review") == true) launch { runCatching { StaffBots.waiting() }.onSuccess { bots = it } }
            launch { runCatching { Repo.adminActivity() }.onSuccess { days = it; DashboardCache.days = it } }
            launch { runCatching { Repo.adminUsage() }.onSuccess { usage = it; DashboardCache.usage = it } }
            if (me?.can("users.view") == true) launch { runCatching { Repo.adminUsers("", "people", limit = 6) }.onSuccess { newest = it; DashboardCache.newest = it } }
        }
    }
    val d = data
    if (d == null) { Text(error ?: "Loading…", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    fun n(k: String) = d[k]?.jsonPrimitive?.intOrNull ?: 0
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (me?.can("users.view") == true) FindPerson { onOpenTab("People") }
        ToolGrid(tools, mapOf("Reports" to n("open_reports"), "Verification" to n("pending_verification"), "Bots" to bots), onOpenTab)
        active?.let { ActiveNow(it, people, onOpenProfile) }
        if (days.size >= 2) TodayCard(days.last(), days[days.size - 2])
        if (me?.staffRole == "owner") TopPeople(onOpenProfile)
        if (days.isNotEmpty()) {
            Heading("Last 14 days")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Bars("Sign-ups", days.map { it.signups.toDouble() }, Modifier.weight(1f))
                Bars("Posts", days.map { it.posts.toDouble() }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Bars("Comments", days.map { it.comments.toDouble() }, Modifier.weight(1f))
                Bars("Messages", days.map { it.messages.toDouble() }, Modifier.weight(1f))
            }
        }
        if (usage.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Bars("People active", usage.map { it.active.toDouble() }, Modifier.weight(1f), total = false)
            Bars("Minutes each", usage.map { it.avgMinutes }, Modifier.weight(1f), total = false)
        }
        Heading("In total")
        Totals(listOf("Accounts" to n("accounts"), "New this week" to n("new_accounts_7d"), "Here this week" to n("active_7d"),
            "Posts" to n("posts"), "Posts this week" to n("posts_7d"), "Comments" to n("comments"),
            "Groups" to n("groups"), "Pages" to n("pages"), "Bots" to n("bots"), "Banned" to n("banned"), "Staff" to n("staff")))
        if (newest.isNotEmpty()) {
            Heading("Newest people")
            newest.forEach { u -> PersonRow(u, onOpenProfile) }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.sm))

/** Looks like a search box and opens the People tab, where you type. */
@Composable
internal fun FindPerson(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(PorchIcons.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Find a person", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val TOOL_ICONS = mapOf("People" to PorchIcons.People, "Reports" to PorchIcons.Flag, "Verification" to PorchIcons.Verified, "Posts" to PorchIcons.Edit, "Announce" to PorchIcons.Bell,
    "Staff" to PorchIcons.Shield, "Videos" to PorchIcons.Video, "Bots" to PorchIcons.Bot, "Problems" to PorchIcons.Alert, "Rules" to PorchIcons.Settings, "Audit log" to PorchIcons.History)

/** Every staff tool in view at once, four in a row; a red number says how many things wait there. */
@Composable
internal fun ToolGrid(tools: List<String>, waiting: Map<String, Int>, onOpen: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.chunked(4).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { name ->
                    val n = waiting[name] ?: 0
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable { onOpen(name) }) {
                        Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(TOOL_ICONS[name] ?: PorchIcons.Settings, null, Modifier.size(24.dp))
                            Text(name, Modifier.padding(top = 7.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                        if (n > 0) Text(if (n > 99) "99+" else "$n", Modifier.align(Alignment.TopEnd).padding(6.dp).background(com.porch.app.ui.theme.LikeRed, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
                    }
                }
                repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Two or three parts of one page, side by side in one bar; not another row of buttons under the tabs. */
@Composable
internal fun PartsBar(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(4.dp)) {
        labels.forEachIndexed { i, name ->
            val on = i == selected
            Text(name, Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent)
                .selectable(on, role = androidx.compose.ui.semantics.Role.Tab) { onPick(i) }.padding(vertical = 10.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
        }
    }
}

/** Today so far, with yesterday's whole day under it. */
@Composable
internal fun TodayCard(today: AdminDay, before: AdminDay) {
    Heading("Today so far")
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp)) {
        listOf(Triple("New people", today.signups, before.signups), Triple("Posts", today.posts, before.posts), Triple("Comments", today.comments, before.comments), Triple("Messages", today.messages, before.messages)).forEach { (label, now, then) ->
            Column(Modifier.weight(1f)) {
                Text(com.porch.app.ui.components.compactCount(now.toLong()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Text("${com.porch.app.ui.components.compactCount(then.toLong())} yesterday", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun Totals(rows: List<Pair<String, Int>>) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.chunked(3).forEach { line ->
            Row { line.forEach { (label, v) ->
                Column(Modifier.weight(1f)) {
                    Text(java.text.NumberFormat.getIntegerInstance().format(v), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }; repeat(3 - line.size) { Spacer(Modifier.weight(1f)) } }
        }
    }
}

/** The Overview's last numbers, kept while the app is open (only staff with stats.view ever see this tab). */
private object DashboardCache {
    var data: JsonObject? = null
    var active: JsonObject? = null
    var people: List<com.porch.app.data.ActivePerson> = emptyList()
    var days: List<AdminDay> = emptyList()
    var usage: List<AdminDay> = emptyList()
    var newest: List<AdminUser> = emptyList()
}

/** How many people have Porch open right now, with the last hour and day beside it. For the owner, also who. */
@Composable
internal fun ActiveNow(d: JsonObject, people: List<com.porch.app.data.ActivePerson> = emptyList(), onOpenProfile: (String) -> Unit = {}) {
    fun n(k: String) = java.text.NumberFormat.getIntegerInstance().format(d[k]?.jsonPrimitive?.intOrNull ?: 0)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    var all by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).background(androidx.compose.ui.graphics.Color(0xFF31A24C), androidx.compose.foundation.shape.CircleShape))
                Text("Active now", style = MaterialTheme.typography.labelLarge, color = soft)
            }
            Text(n("now"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        listOf("Last hour" to "hour", "Last 24 hours" to "day").forEach { (label, k) ->
            Column(Modifier.padding(start = 20.dp), horizontalAlignment = Alignment.End) {
                Text(n(k), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelMedium, color = soft)
            }
        }
    }
    (if (all) people else people.take(5)).forEach { p ->
        Row(Modifier.fillMaxWidth().clickable { onOpenProfile(p.username) }.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Avatar(p.avatarUrl, p.displayName, 38.dp, id = p.id)
                if (p.here) Box(Modifier.align(Alignment.BottomEnd).size(12.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, androidx.compose.foundation.shape.CircleShape)
                    .padding(2.dp).background(androidx.compose.ui.graphics.Color(0xFF31A24C), androidx.compose.foundation.shape.CircleShape))
            }
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                com.porch.app.ui.components.NameLine(p.displayName, p.verified, style = MaterialTheme.typography.bodyLarge)
                Text((if (p.here) "Active now" else "Active " + com.porch.app.ui.components.timeAgo(p.seenAt) + " ago") + (if (p.hidden) " · Hides status" else ""), style = MaterialTheme.typography.labelMedium, color = soft)
            }
            if (p.today >= 60) Text(spent(p.today) + " today", style = MaterialTheme.typography.labelMedium, color = soft)
        }
    }
    if (people.size > 5) Text(if (all) "Show fewer" else "Show all ${people.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clickable { all = !all }.padding(horizontal = 14.dp, vertical = 12.dp))
    else if (people.isNotEmpty()) Spacer(Modifier.height(7.dp))
    }
}

/** 45 -> "under 1m", 300 -> "5m", 7500 -> "2h 5m". */
internal fun spent(seconds: Int): String {
    val m = seconds / 60
    return when { m < 1 -> "under 1m"; m < 60 -> "${m}m"; m % 60 == 0 -> "${m / 60}h"; else -> "${m / 60}h ${m % 60}m" }
}

/** Owner only: the people who use Porch the most, by time, by messages or by posts. Only numbers; whom someone writes to is in an investigation, with a reason. */
@Composable
private fun TopPeople(onOpenProfile: (String) -> Unit) {
    var by by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("time") }
    var days by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(7) }
    var rows by com.porch.app.ui.components.rememberLast<List<Ranked>?>("top-people/$by/$days", null)
    var together by com.porch.app.ui.components.rememberLast<List<com.porch.app.data.AppTimeDay>>("time-together", emptyList())
    var error by remember(by, days) { mutableStateOf<String?>(null) }
    LaunchedEffect(by, days) {
        com.porch.app.data.attempt {
            when (by) {
                "messages" -> Repo.topChatters(days).map { Ranked(it.username, it.displayName, it.avatarUrl, it.verified, it.sent, "${it.sent}", if (it.chats == 1L) "1 chat" else "${it.chats} chats") }
                "calls" -> Repo.topCallers(days).map { Ranked(it.username, it.displayName, it.avatarUrl, it.verified, it.seconds, spent(it.seconds.toInt()), "${it.calls} ${if (it.calls == 1L) "call" else "calls"}, ${it.started} started") }
                "posts" -> Repo.topPosters(days).map { Ranked(it.username, it.displayName, it.avatarUrl, it.verified, it.posts + it.comments, "${it.posts + it.comments}", "${it.posts} ${if (it.posts == 1L) "post" else "posts"}") }
                else -> Repo.mostActive(days).also { together = it.days }.people
                    .map { Ranked(it.username, it.displayName, it.avatarUrl, it.verified, it.seconds.toLong(), spent(it.seconds), if (it.days == 1) "1 day" else "${it.days} days") }
            }
        }.onSuccess { rows = it }.onFailure { error = Errors.message(it) }
    }
    TopPeopleBody(by, { by = it }, days, { days = it }, rows, together, error, onOpenProfile)
}

@Composable
internal fun TopPeopleBody(by: String, onBy: (String) -> Unit, days: Int, onDays: (Int) -> Unit, rows: List<Ranked>?, together: List<com.porch.app.data.AppTimeDay>, error: String?, onOpenProfile: (String) -> Unit) {
    Heading("Top people")
    // side by side when there is room, otherwise one under the other; never a word broken in two
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Choices(listOf("time" to "Time", "messages" to "Messages", "calls" to "Calls", "posts" to "Posts"), by, onBy)
        Choices(listOf(1 to "Day", 7 to "Week", 30 to "Month", 36500 to "All"), days, onDays)
    }
    when {
        rows == null -> Text(error ?: "Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        rows.isEmpty() -> Text("Nothing in this time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> RankList(rows, onOpenProfile)
    }
    if (by == "posts" && !rows.isNullOrEmpty()) Text("Posts and comments together.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (by == "calls" && !rows.isNullOrEmpty()) Text("Talk time and answered calls; \"started\" also counts calls nobody answered. With whom is in an investigation.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (by == "time" && together.isNotEmpty()) Bars("Time in Porch, everyone together", together.map { it.minutes.toDouble() }, Modifier.fillMaxWidth()) { spent(it.toInt() * 60) }
}

@Composable
private fun <T> Choices(options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp)) {
        options.forEach { (k, name) ->
            val on = k == value
            Text(name, style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) MaterialTheme.colorScheme.onSurface else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onPick(k) }.padding(horizontal = 9.dp, vertical = 7.dp))
        }
    }
}

internal class Ranked(val username: String, val name: String, val avatar: String?, val verified: String?, val amount: Long, val shown: String, val under: String)

/** The first ten, each with a bar against the first one. */
@Composable
private fun RankList(rows: List<Ranked>, onOpenProfile: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 6.dp)) {
        val most = rows.first().amount.coerceAtLeast(1)
        rows.take(10).forEachIndexed { i, r ->
            Row(Modifier.fillMaxWidth().clickable { onOpenProfile(r.username) }.padding(horizontal = Space.md, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                Avatar(r.avatar, r.name, 38.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    com.porch.app.ui.components.NameLine(r.name, r.verified, style = MaterialTheme.typography.bodyLarge)
                    Box(Modifier.padding(top = 5.dp).fillMaxWidth((r.amount.toFloat() / most).coerceIn(0.03f, 1f)).height(4.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface))
                }
                Spacer(Modifier.width(Space.md))
                Column(horizontalAlignment = Alignment.End) {
                    Text(r.shown, fontWeight = FontWeight.Bold)
                    Text(r.under, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The app's rules (limits against spam, sign-ups). Staff can look; only the owner changes them. */
@Composable
fun RulesPanel(canChange: Boolean) {
    var rules by remember { mutableStateOf<List<AppRule>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<AppRule?>(null) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(reload) { runCatching { Repo.adminRules() }.onSuccess { rules = it; error = null }.onFailure { error = Errors.message(it) } }
    val list = rules
    if (list == null) { Text(error ?: "Loading…", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    Column(Modifier.padding(vertical = Space.sm)) {
        Text(if (canChange) "Tap a rule to change it. Every change is written in the audit log."
             else "Only the owner can change these.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg))
        list.groupBy { it.grp }.forEach { (group, items) ->
            Text(group, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.lg, bottom = 4.dp))
            items.forEach { r ->
                val onOff = r.min == 0 && r.max == 1
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = canChange && !onOff) { editing = r }.padding(horizontal = Space.lg, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.label, style = MaterialTheme.typography.bodyLarge)
                        if (r.help.isNotBlank()) Text(r.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.value != r.def) Text("Default: ${r.def}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(Space.md))
                    if (onOff) Switch(r.value == 1, enabled = canChange, onCheckedChange = { on ->
                        scope.launch { runCatching { Repo.setRule(r.key, if (on) 1 else 0) }.onSuccess { reload++ }.onFailure { AppState.toast(Errors.message(it)) } }
                    })
                    else Text(if (r.value == 0 && r.min == 0 && !r.key.endsWith(".age_hours")) "No limit" else r.value.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (canChange) ReservedWordsCard()
    }
    editing?.let { r ->
        var text by remember(r.key) { mutableStateOf(r.value.toString()) }
        val v = text.toIntOrNull()
        val ok = v != null && v in r.min..r.max
        PorchDialog(
            onDismissRequest = { editing = null },
            title = { Text(r.label) },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.filter(Char::isDigit).take(5) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text("Between ${r.min} and ${r.max}. Default ${r.def}.") }, isError = !ok)
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { text = r.def.toString() }) { Text("Use the default") }
                }
            },
            confirmButton = {
                DialogConfirm(enabled = ok, onClick = {
                    editing = null
                    scope.launch { runCatching { Repo.setRule(r.key, v!!) }.onSuccess { reload++; AppState.toast("Saved") }.onFailure { AppState.toast(Errors.message(it)) } }
                }) { Text("Save") }
            },
            dismissButton = { DialogCancel(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}


/** A small bar chart: one bar a day, today on the right. Shows the total, or today's number. */
@Composable
private fun Bars(label: String, values: List<Double>, modifier: Modifier, total: Boolean = true, words: ((Double) -> String)? = null) {
    val color = MaterialTheme.colorScheme.primary
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val shown = if (total) values.sum() else values.lastOrNull() ?: 0.0
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(words?.invoke(shown) ?: if (shown % 1.0 == 0.0) java.text.NumberFormat.getIntegerInstance().format(shown.toLong()) else "%.1f".format(shown),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(if (total) "in 14 days" else "today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(44.dp)) {
            val n = values.size.coerceAtLeast(1)
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            values.forEachIndexed { i, v ->
                val h = if (v <= 0) 0f else ((v / max).toFloat() * size.height).coerceAtLeast(3f)
                if (h > 0) drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3f, 3f))
            }
        }
    }
}

@Composable
private fun PersonRow(u: AdminUser, onOpen: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(u.username.ifBlank { u.id }) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(u.avatarUrl, u.displayName, 40.dp, id = u.id)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(u.displayName.ifBlank { u.username }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                val tags = listOfNotNull(
                    u.role?.replaceFirstChar { it.uppercase() },
                    "Page".takeIf { u.isPage }, "Bot".takeIf { u.isBot },
                    when (u.banState) { "banned" -> "Banned"; "suspended" -> "Suspended"; else -> null },
                    "${u.reportCount} reports".takeIf { u.reportCount > 0 },
                )
                tags.forEach { tag ->
                    val bad = tag == "Banned" || tag == "Suspended" || tag.endsWith("reports")
                    Text(tag, style = MaterialTheme.typography.labelSmall,
                        color = if (bad) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(50))
                            .background(if (bad) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
            Text(listOfNotNull("@${u.username}", u.email, "joined ${timeAgo(u.createdAt)}", u.lastSignInAt?.let { "seen ${timeAgo(it)}" }, "${u.postCount} posts").joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
internal fun SearchBox(value: String, onChange: (String) -> Unit, hint: String) {
    val back = MaterialTheme.colorScheme.surfaceContainerHigh
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(horizontal = Space.lg), singleLine = true,
        leadingIcon = { Icon(PorchIcons.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }, placeholder = { Text(hint) }, shape = RoundedCornerShape(50),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedContainerColor = back, unfocusedContainerColor = back, unfocusedBorderColor = back, focusedBorderColor = MaterialTheme.colorScheme.outlineVariant))
}

/** Admin → People: find anyone; tap to open their profile, where the staff actions are (suspend, ban, restrict, badges...). */
@Composable
fun AdminPeople(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    var q by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("all") }
    var rows by remember { mutableStateOf<List<AdminUser>?>(null) }
    var more by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(q, filter) {
        delay(300)
        runCatching { Repo.adminUsers(q.trim(), filter) }.onSuccess { rows = it; more = it.size == 50 }.onFailure { rows = emptyList(); AppState.toast(Errors.message(it)) }
    }
    Column(Modifier.padding(vertical = Space.sm)) {
        SearchBox(q, { q = it }, if (me.can("users.email")) "Name, username or email" else "Name or username")
        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = Space.lg, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all" to "All", "people" to "People", "new" to "New", "reported" to "Reported", "suspended" to "Suspended",
                "banned" to "Banned", "staff" to "Staff", "pages" to "Pages", "bots" to "Bots").forEach { (k, l) ->
                FilterChip(filter == k, { filter = k }, { Text(l) })
            }
        }
        Column(Modifier.padding(horizontal = Space.lg)) {
            val list = rows
            when {
                list == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                list.isEmpty() -> Text("Nobody found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> list.forEach { PersonRow(it, onOpenProfile) }
            }
            if (more) TextButton(onClick = {
                scope.launch {
                    runCatching { Repo.adminUsers(q.trim(), filter, offset = rows?.size ?: 0) }
                        .onSuccess { page -> rows = (rows.orEmpty() + page).distinctBy { it.id }; more = page.size == 50 }
                }
            }) { Text("Show more") }
        }
    }
}


/** Ask for the reason (shown to the person and kept in the audit log). Null means cancelled. */
@Composable
private fun ReasonDialog(title: String, onDone: (String?) -> Unit) {
    var reason by remember { mutableStateOf("") }
    PorchDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(title) },
        text = { OutlinedTextField(reason, { reason = it.take(300) }, label = { Text("Reason (they will see it)") }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { DialogConfirm(danger = true, onClick = { onDone(reason.trim()) }) { Text("Remove") } },
        dismissButton = { DialogCancel(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

/** Admin → Posts: the newest posts or comments (or search them); remove what breaks the rules. */
@Composable
fun AdminContent(onOpenProfile: (String) -> Unit) {
    var comments by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var q by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<AdminItem>?>(null) }
    var removing by remember { mutableStateOf<AdminItem?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(q, comments) {
        delay(300)
        runCatching { Repo.adminContent(comments, q.trim()) }.onSuccess { rows = it }.onFailure { rows = emptyList(); AppState.toast(Errors.message(it)) }
    }
    Column(Modifier.padding(vertical = Space.sm)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 4.dp)) {
            SegmentedButton(!comments, { rows = null; comments = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Posts") }
            SegmentedButton(comments, { rows = null; comments = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Comments") }
        }
        SearchBox(q, { q = it }, "Search the text")
        Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
            val list = rows
            when {
                list == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                list.isEmpty() -> Text("Nothing found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> list.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                        Box(Modifier.clickable { onOpenProfile(item.authorUsername.ifBlank { item.authorId }) }) { Avatar(item.authorAvatar, item.authorName, 36.dp) }
                        Spacer(Modifier.width(Space.sm))
                        Column(Modifier.weight(1f)) {
                            Text(listOfNotNull(item.authorName, "@${item.authorUsername}", timeAgo(item.createdAt), item.communityName).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!item.body.isNullOrBlank()) Text(item.body, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            if (item.imageUrl != null) coil3.compose.AsyncImage(item.imageUrl, null, Modifier.padding(top = 4.dp).size(120.dp).clip(RoundedCornerShape(10.dp)),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                            if (!comments) Text("❤ ${item.likes}   💬 ${item.comments}" + if (item.reports > 0) "   ⚑ ${item.reports} reports" else "",
                                style = MaterialTheme.typography.labelSmall, color = if (item.reports > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { removing = item }) { Icon(PorchIcons.Trash, "Remove", tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    removing?.let { item ->
        ReasonDialog(if (comments) "Remove this comment?" else "Remove this post?") { reason ->
            removing = null
            if (reason != null) scope.launch {
                runCatching { if (comments) Repo.modRemoveComment(item.id, reason) else Repo.modRemovePost(item.id, reason) }
                    .onSuccess { rows = rows?.filter { it.id != item.id }; AppState.toast("Removed") }
                    .onFailure { AppState.toast(Errors.message(it)) }
            }
        }
    }
}

/** Admin → Announce: a message to everyone (owner and admins), and the banner at the top of the app (owner). */
@Composable
fun AdminAnnounce() {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (me.can("announce.send")) {
            var title by remember { mutableStateOf("") }
            var body by remember { mutableStateOf("") }
            var link by remember { mutableStateOf("") }
            var confirm by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            Text("Message to everyone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("It goes to everyone's notifications and phones. Use it rarely.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Heading") }, singleLine = true)
            OutlinedTextField(body, { body = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Message") }, minLines = 3)
            OutlinedTextField(link, { link = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Link (optional)") }, placeholder = { Text("https://") }, singleLine = true)
            FromPorchPreview(title, body, link.takeIf { it.startsWith("https://") }.orEmpty())
            Button(onClick = { confirm = true }, enabled = !busy && title.isNotBlank() && body.isNotBlank()) { Text("Send to everyone") }
            if (confirm) PorchDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Send to everyone?") },
                text = { Text("\"$title\" will go to every account's notifications and phone. This can't be taken back.") },
                confirmButton = { DialogConfirm(onClick = {
                    confirm = false; busy = true
                    scope.launch {
                        runCatching { Repo.sendBroadcast(title.trim(), body.trim(), link) }
                            .onSuccess { n -> AppState.toast("Sent to $n people"); title = ""; body = ""; link = "" }
                            .onFailure { AppState.toast(if ("broadcast_too_soon" in (it.message ?: "")) "Please wait before sending another message to everyone." else Errors.message(it)) }
                        busy = false
                    }
                }) { Text("Send") } },
                dismissButton = { DialogCancel(onClick = { confirm = false }) { Text("Cancel") } },
            )
        }
        if (me.can("platform.config")) {
            var loaded by remember { mutableStateOf(false) }
            var live by remember { mutableStateOf(false) }
            var body by remember { mutableStateOf("") }
            var link by remember { mutableStateOf("") }
            var tone by remember { mutableStateOf("info") }
            LaunchedEffect(Unit) {
                runCatching { Repo.siteBanner() }.onSuccess { b -> if (b != null) { body = b.body; link = b.link.orEmpty(); tone = b.tone; live = true } }
                loaded = true
            }
            Text("Banner at the top of the app", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.md))
            Text(if (live) "A banner is showing now." else "No banner is showing.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(body, { body = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Text") }, minLines = 2, enabled = loaded)
            OutlinedTextField(link, { link = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Link (optional)") }, placeholder = { Text("https://") }, singleLine = true, enabled = loaded)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("info" to "Info", "warning" to "Warning", "celebrate" to "Celebrate").forEachIndexed { i, (k, l) ->
                    SegmentedButton(tone == k, { tone = k }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Button(onClick = {
                    scope.launch { runCatching { Repo.setBanner(body.trim(), link, tone) }.onSuccess { live = true; AppState.toast("The banner is live") }.onFailure { AppState.toast(Errors.message(it)) } }
                }, enabled = loaded && body.isNotBlank()) { Text("Publish") }
                if (live) OutlinedButton(onClick = {
                    scope.launch { runCatching { Repo.setBanner("", "", "info") }.onSuccess { live = false; body = ""; link = ""; AppState.toast("Banner taken down") }.onFailure { AppState.toast(Errors.message(it)) } }
                }) { Text("Take down") }
            }
        }
    }
}
