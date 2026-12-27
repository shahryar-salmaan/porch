package com.porch.app.ui.chats

import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.porch.app.ui.components.Text
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** "Active 5 min ago", "Last seen 9:40 pm", "Seen yesterday 9:40 pm", "Seen Wed 9:40 pm", "Last seen 3 Dec": short, because the chat's top has little room. */
fun lastSeenLabel(iso: String, now: ZonedDateTime = ZonedDateTime.now()): String {
    val t = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(now.zone) }.getOrNull() ?: return ""
    val mins = Duration.between(t, now).toMinutes()
    fun say(pattern: String) = t.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
    val time = say("h:mm a").lowercase()
    return when {
        mins < 1 -> "Active just now"
        mins < 60 -> "Active $mins min ago"
        t.toLocalDate() == now.toLocalDate() -> "Last seen $time"
        t.toLocalDate() == now.toLocalDate().minusDays(1) -> "Seen yesterday $time"
        mins < 6 * 24 * 60 -> "Seen ${say("EEE")} $time"
        t.year == now.year -> "Last seen ${say("d MMM")}"
        else -> "Last seen ${say("d MMM yyyy")}"
    }
}

/** The time, again every minute, so "5 min ago" goes on counting while the chat is open. */
@Composable
internal fun minuteNow(): ZonedDateTime {
    val now by produceState(ZonedDateTime.now()) { while (true) { delay(60_000); value = ZonedDateTime.now() } }
    return now
}

/** The small line under a chat's name. Too long for a narrow phone: it slides along, never cut off with dots. */
@Composable
internal fun HeaderLine(text: String) = Text(text, Modifier.basicMarquee(iterations = 3), style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
