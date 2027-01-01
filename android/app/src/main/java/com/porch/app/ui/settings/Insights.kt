package com.porch.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.Counted
import com.porch.app.data.Errors
import com.porch.app.data.Insights
import com.porch.app.data.OwnerTools
import com.porch.app.data.StaffWork
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.rememberLast
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space

private val GENDERS = mapOf("female" to "Female", "male" to "Male", "private" to "Prefer not to say", "unknown" to "Not said yet")
private val AGE_ORDER = listOf("under 18", "18-24", "25-34", "35-44", "45-54", "55+", "unknown")

/** "BD" → "Bangladesh"; "Dhaka, BD" → "Dhaka, Bangladesh". */
internal fun placeName(name: String): String {
    val code = name.takeLast(2)
    if (code.length != 2 || !code.all { it in 'A'..'Z' } || name.length > 2 && !name.endsWith(", $code")) return name
    return name.dropLast(2) + java.util.Locale("", code).getDisplayCountry(java.util.Locale.ENGLISH)
}
internal fun hourName(h: Int) = when (h % 24) { 0 -> "12 am"; 12 -> "12 pm"; in 1..11 -> "${h % 24} am"; else -> "${h % 24 - 12} pm" }
internal fun percent(n: Int, of: Int) = if (of <= 0) "0%" else (n * 100.0 / of).let { if (it > 0 && it < 1) "<1%" else "${Math.round(it)}%" }

/** Admin → Overview → Who uses Porch (owner only): totals, never who. */
@Composable
internal fun InsightsTab() {
    var data by rememberLast<Insights?>("owner-insights", null)
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { attempt { OwnerTools.insights() }.onSuccess { data = it; error = null }.onFailure { error = Errors.message(it) } }
    val d = data
    if (d != null) InsightsBody(d) else if (error == null) ListLoading() else Note(error!!)
}

@Composable
internal fun InsightsBody(d: Insights) {
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Totals(listOf("People" to d.people, "Here today" to d.active.day, "In 7 days" to d.active.week, "In 30 days" to d.active.month, "Away 30+ days" to d.active.away))
        Panel("New people who stay", "Of the ${d.stay.joined} who joined 8 to 37 days ago") {
            Text(if (d.stay.joined == 0) "Nobody joined then." else "${d.stay.here} were here in the last 7 days (${percent(d.stay.here, d.stay.joined)})", style = MaterialTheme.typography.bodyLarge)
        }
        CountPanel("Countries", d.countries, d.people, "Roughly, from the internet connection") { if (it == "unknown") "Not known yet" else placeName(it) }
        CountPanel("Cities", d.cities, d.people, "Mobile internet often shows a bigger city nearby", ::placeName)
        CountPanel("Regions", d.regions, d.people, null, ::placeName)
        CountPanel("Gender", d.gender, d.people, "What people said themselves") { GENDERS[it] ?: it }
        CountPanel("Age", d.ages.sortedBy { AGE_ORDER.indexOf(it.name) }, d.people, "From the birthday on their profile") { if (it == "unknown") "No birthday" else it.replaceFirstChar { c -> c.uppercase() }.replace('-', '–') }
        CountPanel("What people use", d.uses, d.active.week, "How many people, in the last 7 days") { it }
        ColumnPanel("New people each week", d.weeks.map { it.n }, d.weeks.map { w -> runCatching { java.time.LocalDate.parse(w.week).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)) }.getOrDefault("") })
        val busiest = d.hours.indices.maxByOrNull { d.hours[it] }?.takeIf { d.hours[it] > 0 }
        ColumnPanel("Busiest time of day", d.hours, d.hours.indices.map(::hourName), busiest?.let { "Most happens around ${hourName(it)}, Bangladesh time" })
        CountPanel("Apps", d.apps, d.people, null) { if (it == "unknown") "Not known yet" else it }
        CountPanel("Phones and computers", d.systems, d.people, null) { it }
        CountPanel("Language of the device", d.languages, d.people, null) { java.util.Locale(it).getDisplayLanguage(java.util.Locale.ENGLISH).ifBlank { it } }
    }
}

@Composable
private fun Panel(title: String, note: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (!note.isNullOrBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

/** Names with a thin bar, how many, and which part of everyone. The first six; the rest with a tap. */
@Composable
private fun CountPanel(title: String, rows: List<Counted>, of: Int, note: String?, words: (String) -> String) {
    if (rows.isEmpty()) return
    var all by rememberSaveable(title) { mutableStateOf(false) }
    val most = rows.maxOf { it.n }.coerceAtLeast(1)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Panel(title, note) {
        (if (all || rows.size <= 7) rows else rows.take(6)).forEach { r ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(words(r.name), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${r.n}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(percent(r.n, of), Modifier.width(48.dp), style = MaterialTheme.typography.bodySmall, color = quiet, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(r.n / most.toFloat()).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        if (rows.size > 7) TextButton(onClick = { all = !all }) { Text(if (all) "Show less" else "Show all ${rows.size}") }
    }
}

@Composable
private fun ColumnPanel(title: String, values: List<Int>, names: List<String>, note: String? = null) {
    if (values.isEmpty()) return
    val color = MaterialTheme.colorScheme.primary
    val base = MaterialTheme.colorScheme.outlineVariant
    val most = values.max().coerceAtLeast(1)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Panel(title, note) {
        Canvas(Modifier.fillMaxWidth().height(72.dp).semantics { contentDescription = values.indices.joinToString { "${names[it]}: ${values[it]}" } }) {
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (values.size - 1)) / values.size
            values.forEachIndexed { i, v ->
                val h = if (v == 0) 0f else (v / most.toFloat() * size.height).coerceAtLeast(3.dp.toPx())
                if (h > 0) drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3.dp.toPx(), 3.dp.toPx()))
            }
            drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        Row {
            Text(names.first(), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = quiet)
            Text("Most: $most", style = MaterialTheme.typography.labelSmall, color = quiet)
            Text(names.last(), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = quiet, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

// ------------------------------------------------------------------ what each staff member did

private val SPANS = listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 365 to "A year")

@Composable
internal fun StaffWorkTab(onOpenProfile: (String) -> Unit) {
    var span by rememberSaveable { mutableStateOf(1) }
    var rows by rememberLast<List<StaffWork>?>("staff-work/$span", null)
    var error by remember(span) { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<StaffWork?>(null) }
    LaunchedEffect(span) { attempt { OwnerTools.staffWork(SPANS[span].first) }.onSuccess { rows = it; error = null }.onFailure { error = Errors.message(it) } }
    PillTabs(SPANS.map { it.second }, span, { span = it })
    StaffWorkBody(rows, error) { open = it }
    open?.let { w -> PorchSheet(w.name, "@${w.username} · ${w.role?.let(::roleLabel) ?: "No longer staff"}", onDismiss = { open = null }) { close -> StaffWorkDetails(w) { user -> close { onOpenProfile(user) } } } }
}

@Composable
internal fun StaffWorkBody(rows: List<StaffWork>?, error: String?, onOpen: (StaffWork) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (rows == null) { if (error == null) ListLoading() else Note(error); return }
    if (rows.isEmpty()) { Note("Nothing here yet."); return }
    rows.forEach { w ->
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "See what they did") { onOpen(w) }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(w.avatar, w.name, 44.dp, id = w.profileId)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(w.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(w.role?.let(::roleLabel) ?: "No longer staff", w.lastAt?.let { "last ${timeAgo(it)}" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = quiet)
                w.actions.firstOrNull()?.let { a -> Text("Most: ${workWords(a.name)}", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${w.total}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (w.total == 1) "action" else "actions", style = MaterialTheme.typography.labelSmall, color = quiet)
            }
        }
    }
}

/** "Removed a post by {who}" → "Removed a post by someone". */
internal fun workWords(action: String) = auditKind(action).words.replace("{who}'s", "someone's").replace("{who}", "someone")
private fun hoursText(s: Int) = when { s < 60 -> "none"; s < 3600 -> "${s / 60} min"; else -> "${s / 3600} h ${s % 3600 / 60} min" }

@Composable
internal fun StaffWorkDetails(w: StaffWork, onOpenProfile: (String) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = Space.lg)) { Totals(listOf("Actions" to w.total, "Days with work" to w.days, "You undid" to w.undone)) }
        Note("Time in Porch in these days: ${hoursText(w.seconds)}")
        w.actions.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(auditKind(a.name).icon, null, Modifier.size(20.dp), tint = quiet)
                Text(workWords(a.name), Modifier.weight(1f).padding(horizontal = Space.md), style = MaterialTheme.typography.bodyMedium)
                Text("${a.n}", fontWeight = FontWeight.SemiBold)
            }
        }
        if (w.total > 0) StaffLog(w.actorId, onOpenProfile)
        TextButton(onClick = { onOpenProfile(w.username) }, modifier = Modifier.padding(horizontal = Space.md)) { Text("Open @${w.username}") }
    }
}

/** Each thing they did, newest first; tap one for everything about it, and to undo it. */
@Composable
private fun StaffLog(actorId: String, onOpenProfile: (String) -> Unit) {
    var on by remember(actorId) { mutableStateOf(false) }
    if (!on) { ItemRow("See each action", icon = PorchIcons.History, onClick = { on = true }); return }
    AdminAudit(onOpenProfile, actorId)
}
