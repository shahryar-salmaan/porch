package com.porch.app.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

// How disappearing messages look. The website does the same with the same words: src/lib/disappearing.js.

/** The line a chat gets when somebody changes the timer: who, and for how long (null: turned off). */
internal data class TimerNews(val who: String, val after: String?) {
    fun title(mine: Boolean) = (if (mine) "You" else who) + if (after == null) " turned off disappearing messages" else " turned on disappearing messages"

    companion object {
        private const val ON = " set new text messages to disappear after "
        private const val OFF = " turned off disappearing messages"
        fun of(line: String): TimerNews? = when {
            ON in line -> TimerNews(line.substringBeforeLast(ON), line.substringAfterLast(ON).trimEnd('.'))
            line.endsWith(OFF) -> TimerNews(line.removeSuffix(OFF), null)
            else -> null
        }
    }
}

/** How long a message still has, short: "45 sec", "12 min", "5 h", "6 days". */
// (a little over a whole number still is that number: the phone's clock is often some seconds behind the server's, and an hour was "2 h")
internal fun timeLeft(ms: Long): String = when {
    ms < 60_000 -> "${(ms / 1000).coerceAtLeast(1)} sec"
    ms < 3_600_000 -> "${(ms - 20_000 + 59_999) / 60_000} min"
    ms < 48 * 3_600_000L -> "${(ms - 300_000 + 3_599_999) / 3_600_000} h"
    else -> "${(ms - 3_600_000 + 86_399_999) / 86_400_000} days"
}

@Composable
internal fun TimerEvent(news: TimerNews, mine: Boolean) = Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(PorchIcons.Timer, null, Modifier.padding(bottom = 3.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
        Text(news.title(mine), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(if (news.after == null) "New messages stay in the chat." else "New messages disappear after ${news.after}.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Above the message box while the timer is on. [onClick] opens the timer (null: you can't change it). */
@Composable
internal fun TimerPill(after: String, onClick: (() -> Unit)?) = Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center) {
    Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).then(if (onClick != null) Modifier.clickable(onClickLabel = "Change the timer", onClick = onClick) else Modifier)
        .heightIn(min = 28.dp).padding(start = 10.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(PorchIcons.Timer, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Messages disappear after $after", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Under the last of someone's messages: how long it still has. Counts by itself, only for messages that end. */
@Composable
internal fun LeftLine(until: Long, mine: Boolean) {
    val now by produceState(System.currentTimeMillis(), until) {
        while (true) { value = System.currentTimeMillis(); val left = until - value; if (left <= 0) break; kotlinx.coroutines.delay(if (left < 60_000) 1_000 else 20_000) }
    }
    if (until <= now) return
    Row(Modifier.fillMaxWidth().padding(start = if (mine) 6.dp else 42.dp, end = 6.dp, top = 3.dp, bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp, if (mine) Alignment.End else Alignment.Start), verticalAlignment = Alignment.CenterVertically) {
        Icon(PorchIcons.Timer, "Disappears in", Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(timeLeft(until - now), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
