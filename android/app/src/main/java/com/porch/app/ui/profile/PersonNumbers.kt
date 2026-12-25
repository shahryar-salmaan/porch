package com.porch.app.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.PersonStats
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.compactCount
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.settings.spent
import com.porch.app.ui.theme.Space

/** How active someone is, in words. Null for bots and pages. */
internal fun levelWords(level: String?): String? = when (level) {
    "very" -> "Very active"; "active" -> "Active"; "sometimes" -> "Now and then"; "quiet" -> "Quiet"; "new" -> "New here"; else -> null
}

private val Green = Color(0xFF31A24C)
@Composable
private fun levelColor(level: String?): Color = when (level) {
    "very", "active" -> Green; "sometimes" -> Color(0xFFE0A100); "new" -> Color(0xFF1877F2); else -> MaterialTheme.colorScheme.outline
}

/** The owner's numbers about one person, remembered while the app is open and asked again each time. */
@Composable
internal fun rememberPersonStats(p: Profile, again: Any? = Unit): PersonStats? {
    var stats by com.porch.app.ui.components.rememberLast<PersonStats?>("person-stats/${p.id}", null)
    LaunchedEffect(p.id, again) { if (AppState.me?.staffRole == "owner") attempt { Repo.personStats(p.id) }.onSuccess { stats = it } }
    return stats
}

/** Owner only, on a profile: "Very active · 5h 12m this week". Tap for all the numbers. */
@Composable
internal fun OwnerGlance(p: Profile, onOpen: () -> Unit) {
    val s = rememberPersonStats(p) ?: return
    val words = levelWords(s.level) ?: return
    GlancePill(words, s, onOpen)
}

@Composable
internal fun GlancePill(words: String, s: PersonStats, onOpen: () -> Unit) {
    Row(
        Modifier.padding(bottom = Space.md).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = "See their numbers", onClick = onOpen).padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).background(levelColor(s.level), CircleShape))
        Text("$words · ${if (s.week >= 60) spent(s.week) else "no time"} this week", Modifier.padding(start = 8.dp, end = 4.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(PorchIcons.Right, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** All the numbers, on top of the owner's staff tools. */
@Composable
internal fun PersonNumbers(s: PersonStats) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(top = Space.md).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(Space.lg)) {
        levelWords(s.level)?.let { words ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(levelColor(s.level), CircleShape))
                Text(words, Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (s.here) "Here now" else s.seenAt?.let { "Last here ${timeAgo(it).let { a -> if (a == "now") "just now" else "$a ago" }}" } ?: "Not seen yet", style = MaterialTheme.typography.labelMedium, color = if (s.here) Green else soft)
            }
            Row(Modifier.padding(top = Space.md)) {
                listOf("Today" to s.today, "7 days" to s.week, "30 days" to s.month).forEach { (label, n) -> Number(if (n >= 60) spent(n) else "0m", label, Modifier.weight(1f)) }
            }
            if (s.byDay.isNotEmpty()) DayBars(s.byDay.map { it.minutes.toInt() })
            Text(listOfNotNull("Here on ${s.daysWeek} of the last 7 days", s.rank?.let { "#$it this week for time" }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = soft)
            Box(Modifier.padding(vertical = Space.md).fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Text("Last 30 days", style = MaterialTheme.typography.labelMedium, color = soft)
        Row(Modifier.padding(top = 6.dp)) {
            Number(compactCount(s.messages), "messages", Modifier.weight(1f)); Number(compactCount(s.posts), "posts", Modifier.weight(1f)); Number(compactCount(s.comments), "comments", Modifier.weight(1f))
        }
        Row(Modifier.padding(top = Space.sm)) {
            Number(compactCount(s.chats), if (s.chats == 1L) "chat used" else "chats used", Modifier.weight(1f)); Number(compactCount(s.likes), "likes received", Modifier.weight(1f))
            Number(compactCount(s.reports), "reports, ever", Modifier.weight(1f), bad = s.reports > 0)
        }
        countedFrom(s.since)?.takeIf { s.level != null }?.let { Text("Time in Porch is counted from $it.", Modifier.padding(top = Space.md), style = MaterialTheme.typography.labelSmall, color = soft) }
    }
}

/** "23 Dec", when the counting began less than 30 days ago; after that the 30 days are whole and it need not be said. */
internal fun countedFrom(since: String?, today: java.time.LocalDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Dhaka"))): String? {
    val day = runCatching { java.time.LocalDate.parse(since) }.getOrNull() ?: return null
    return if (day > today.minusDays(29)) day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)) else null
}

@Composable
private fun Number(value: String, label: String, modifier: Modifier, bad: Boolean = false) = Column(modifier) {
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, maxLines = 1)
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

@Composable
private fun DayBars(minutes: List<Int>) {
    val ink = MaterialTheme.colorScheme.onSurface
    val faint = MaterialTheme.colorScheme.outlineVariant
    val most = minutes.max().coerceAtLeast(1)
    Canvas(Modifier.padding(top = Space.md, bottom = 6.dp).fillMaxWidth().height(48.dp).semantics { contentDescription = "Minutes a day, last ${minutes.size} days: " + minutes.joinToString() }) {
        val gap = 4.dp.toPx(); val w = (size.width - gap * (minutes.size - 1)) / minutes.size
        minutes.forEachIndexed { i, m ->
            val h = if (m == 0) 2.dp.toPx() else (m.toFloat() / most * size.height).coerceAtLeast(5.dp.toPx())
            drawRoundRect(if (m == 0) faint else ink, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3.dp.toPx(), 3.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("${minutes.size} days", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
