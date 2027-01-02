package com.porch.app.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatSummary
import com.porch.app.data.DeclinedRequest
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.NameBadges
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.timeAgo

/** Decline (quiet) and Accept, side by side. */
@Composable
internal fun Answers(busy: Boolean, onAnswer: (Boolean) -> Unit, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val scheme = MaterialTheme.colorScheme
    Button({ onAnswer(false) }, Modifier.weight(1f).heightIn(min = 44.dp), enabled = !busy, shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = scheme.surfaceContainerHighest, contentColor = scheme.onSurface)) { Text("Decline", fontWeight = FontWeight.SemiBold) }
    Button({ onAnswer(true) }, Modifier.weight(1f).heightIn(min = 44.dp), enabled = !busy, shape = RoundedCornerShape(14.dp)) { Text("Accept", fontWeight = FontWeight.SemiBold) }
}

/** Under the first message of someone you don't know: accept, decline or block. */
@Composable
internal fun RequestBar(name: String, busy: Boolean, onAnswer: (Boolean) -> Unit, onBlock: (() -> Unit)?) = Bar {
    Text("$name wants to message you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text("They won't see that you've read this until you accept.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
    Answers(busy, onAnswer, Modifier.fillMaxWidth())
    if (onBlock != null) TextButton(onBlock, enabled = !busy) { Text("Block $name", color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    else Spacer(Modifier.height(12.dp))
}

/** You declined this one: not the end, you can still accept. */
@Composable
internal fun DeclinedBar(name: String, busy: Boolean, onAccept: () -> Unit) = Bar {
    Text("You declined this request", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text("Changed your mind? Accept it and you can both write here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
    Button(onAccept, Modifier.fillMaxWidth().heightIn(min = 44.dp), enabled = !busy, shape = RoundedCornerShape(14.dp)) {
        Text("Accept $name", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(12.dp))
}

/** You wrote first and they haven't said yes. The same words whether they declined or haven't looked: that is theirs to tell. */
@Composable
internal fun WaitingBar(name: String) = Bar {
    Text("Message request sent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text("You can write more once $name accepts it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
}

@Composable
private fun Bar(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(start = 20.dp, end = 20.dp, top = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally, content = content,
)

/** One request in "Message requests": who, what they wrote, and the two answers. Tap it to read it first. */
@Composable
internal fun RequestCard(c: ChatSummary, meId: String, busy: Boolean, onOpen: () -> Unit, onAnswer: (Boolean) -> Unit, modifier: Modifier = Modifier) = Column(
    modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(onClickLabel = if (c.kind == "group") "See who is in ${c.title}" else "Read the message from ${c.title}", onClick = onOpen).padding(14.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(c.picture, c.title.ifEmpty { "?" }, 52.dp, id = c.otherId)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Who(c.title, c.otherVerified, c.otherIsBot == true, c.otherId.takeIf { c.kind != "group" })
            Text(listOfNotNull(if (c.kind == "group") "Group · ${peopleCount(c.memberCount.toInt())}" else c.otherUsername?.let { "@$it" }, c.lastMessageAt?.let { timeAgo(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Text(chatPreview(c, meId), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp, bottom = 12.dp))
    Answers(busy, onAnswer, Modifier.fillMaxWidth())
}

/** One request you declined: still here, with Accept. */
@Composable
internal fun DeclinedRow(d: DeclinedRequest, busy: Boolean, onOpen: () -> Unit, onAccept: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Avatar(d.avatarUrl, d.displayName.ifEmpty { "?" }, 44.dp, id = d.otherId)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Who(d.displayName, d.verified, d.isBot, d.otherId)
        Text(if (d.username.isEmpty()) "Group" else "@${d.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Button(onAccept, enabled = !busy, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = 40.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface)) { Text("Accept", fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun Who(name: String, verified: String?, bot: Boolean, id: String?) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    Spacer(Modifier.width(4.dp))
    NameBadges(verified, bot, of = id)
}
