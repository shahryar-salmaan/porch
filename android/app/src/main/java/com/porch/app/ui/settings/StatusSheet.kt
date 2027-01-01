package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.MyStatus
import com.porch.app.data.Profile
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.PickMark
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val RED = Color(0xFFFF453A)

/** The dot's colour and the name of a status. */
internal fun statusLook(status: String): Pair<Color, String> = when (status) {
    "dnd" -> RED to "Do not disturb"
    "away" -> Color(0xFFF5A623) to "Idle"
    "invisible" -> Color(0xFF8E8E93) to "Invisible"
    else -> Color(0xFF31C653) to "Online"
}

/** "until 22:30", "until tomorrow 08:00", "until Fri 08:00"; empty when it has no end. */
internal fun untilText(end: Instant?, now: ZonedDateTime, clock: (ZonedDateTime) -> String): String {
    if (end == null) return ""
    val at = end.atZone(now.zone)
    return "until " + when (at.toLocalDate()) { now.toLocalDate() -> ""; now.toLocalDate().plusDays(1) -> "tomorrow "; else -> at.format(DateTimeFormatter.ofPattern("EEE ", java.util.Locale.ENGLISH)) } + clock(at)
}

@Composable
private fun untilWords(end: Instant?): String {
    val c = androidx.compose.ui.platform.LocalContext.current
    return untilText(end, ZonedDateTime.now()) { android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date.from(it.toInstant())) }
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(44.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) { Box(Modifier.size(15.dp).background(color, CircleShape)) }

/** Choose your status. "Do not disturb" keeps the phone quiet, for a while or until you turn it off. */
@Composable
fun StatusSheet(p: Profile, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val until by MyStatus.until.collectAsState()
    var status by remember(p.status) { mutableStateOf(if (p.status == "playing") "auto" else p.status) }
    var busy by remember { mutableStateOf(false) }
    fun set(s: String, end: Instant? = null) {
        if (busy) return
        val before = status; status = s; busy = true
        scope.launch { attempt { MyStatus.set(s, end) }.onFailure { status = before; AppState.toast(Errors.message(it)) }; busy = false }
    }
    PorchSheet("Your status", onDismiss = onDismiss) { StatusChoices(status, until, ::set) }
}

@Composable
internal fun StatusChoices(status: String, until: Instant?, onSet: (String, Instant?) -> Unit) = Column {
    listOf(
        "auto" to "Friends see you while you use Porch",
        "dnd" to "Porch stays quiet: no calls, messages or other notifications. They wait here for you, and friends see that you're busy.",
        "away" to "You look away from your phone",
        "invisible" to "You look offline to everyone. Notifications still come.",
    ).forEach { (key, about) ->
        val (color, name) = statusLook(key)
        ItemRow(name, about, leading = { Dot(color) }, trailing = { PickMark(status == key) }, onClick = { onSet(key, null) })
        if (key == "dnd" && status == "dnd") {
            val now = ZonedDateTime.now()
            FlowRow(Modifier.fillMaxWidth().padding(start = 72.dp, end = Space.lg, bottom = Space.sm), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(until == null, { onSet("dnd", null) }, { Text("Until I turn it off") })
                listOf("1 hour" to now.plusHours(1), "3 hours" to now.plusHours(3), "Until 8 in the morning" to MyStatus.morning(now)).forEach { (label, end) -> FilterChip(false, { onSet("dnd", end.toInstant()) }, { Text(label) }) }
            }
            if (until != null) Text("Ends by itself, " + untilWords(until) + ".", Modifier.padding(start = 72.dp, bottom = Space.sm), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Your status as a small pill on your own profile. */
@Composable
fun StatusPill(p: Profile, modifier: Modifier = Modifier) {
    if (p.isPage || ViewAs.on) return
    var open by remember { mutableStateOf(false) }
    val until by MyStatus.until.collectAsState()
    val (color, name) = statusLook(p.status)
    Row(modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClickLabel = "Change your status") { open = true }.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(listOf(name, if (p.status == "dnd") untilWords(until) else "").filter { it.isNotEmpty() }.joinToString(" "), style = MaterialTheme.typography.labelLarge)
        Icon(PorchIcons.Down, null, Modifier.padding(start = 4.dp).size(16.dp))
    }
    if (open) StatusSheet(p) { open = false }
}

/** At the top of the chats while "Do not disturb" is on, so nobody forgets it and wonders why the phone is quiet. */
@Composable
fun QuietLine() {
    // listens itself: the chats list isn't built again when only your status changes (the line stayed after "Turn off", 1 Jan 2027)
    val state by AppState.status.collectAsState()
    val p = (state as? com.porch.app.data.AppStatus.SignedIn)?.me?.active ?: return
    if (p.status != "dnd" || ViewAs.on) return
    val until by MyStatus.until.collectAsState()
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs).clip(RoundedCornerShape(16.dp)).background(RED.copy(alpha = 0.12f)).clickable(onClickLabel = "Change your status") { open = true }.padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(RED, CircleShape))
        Text(listOf("Do not disturb", untilWords(until)).filter { it.isNotEmpty() }.joinToString(" "), Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { scope.launch { attempt { MyStatus.set("auto") }.onFailure { AppState.toast(Errors.message(it)) } } }) { Text("Turn off") }
    }
    if (open) StatusSheet(p) { open = false }
}

/** Learns when "Do not disturb" ends, and ends it on time while Porch is open or when it opens again. */
@Composable
fun StatusClock() {
    val state by AppState.status.collectAsState()
    val p = (state as? com.porch.app.data.AppStatus.SignedIn)?.me?.active ?: return
    if (p.isPage || ViewAs.on) return
    val until by MyStatus.until.collectAsState()
    LaunchedEffect(p.id, p.status) { if (p.status == "dnd") attempt { MyStatus.load(p.id) } }
    LaunchedEffect(p.id, p.status, until) {
        val end = until ?: return@LaunchedEffect
        if (p.status != "dnd") return@LaunchedEffect
        while (!MyStatus.over(p, end)) kotlinx.coroutines.delay((java.time.Duration.between(Instant.now(), end).toMillis()).coerceIn(500, 30_000))
        attempt { MyStatus.set("auto") }
    }
}
