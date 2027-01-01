package com.porch.app.ui.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatMember
import com.porch.app.data.Message
import com.porch.app.data.parseInstant
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

// "Message info": when it was sent, who has seen it, who has it on their device and who doesn't yet. Everything here is
// known already, nothing is asked. The website says the same (src/lib/messageInfo.js, same examples in both tests).

internal class Reached(val seen: List<ChatMember>, val delivered: List<ChatMember>, val notYet: List<ChatMember>)

/** Nobody hears that someone waiting to answer a request, or who declined it, has read it: they are "not yet". Bots don't read. */
internal fun reached(m: Message, members: Collection<ChatMember>, me: String): Reached {
    val others = members.filter { it.profileId != me && it.profileId != m.senderId && it.profile?.isBot != true }
    val (seen, rest) = others.partition { it.requestState == "open" && it.lastReadId >= m.id }
    val (delivered, notYet) = rest.partition { it.requestState == "open" && it.lastDeliveredId >= m.id }
    return Reached(seen, delivered, notYet)
}

/** For your own messages everywhere, and in a group for everyone's. */
internal fun hasInfo(m: Message, me: String, group: Boolean): Boolean = m.id > 0 && m.deletedAt == null && m.kind != "system" && (group || m.senderId == me)

/** "Friday, 1 January 2027 at 4:06 AM" */
internal fun fullTime(iso: String?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
    iso?.let { runCatching { parseInstant(it)!!.atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy 'at' h:mm a", java.util.Locale.ENGLISH)) }.getOrNull() }.orEmpty()

@Composable
internal fun MessageInfoSheet(m: Message, members: Collection<ChatMember>, me: String, nameOf: (String?) -> String?, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) =
    PorchSheet("Message info", onDismiss = onDismiss) { close ->
        MessageInfoBody(m, reached(m, members, me), nameOf) { u -> close { onOpenProfile(u) } }
    }

@Composable
internal fun MessageInfoBody(m: Message, r: Reached, nameOf: (String?) -> String?, onOpen: (String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    InfoLine("Sent", fullTime(m.createdAt))
    if (m.editedAt != null) InfoLine("Edited", fullTime(m.editedAt))
    InfoPeople(PorchIcons.Eye, "Seen by", r.seen, nameOf, onOpen)
    InfoPeople(PorchIcons.Check, "Delivered to", r.delivered, nameOf, onOpen)
    InfoPeople(PorchIcons.Clock, "Not yet", r.notYet, nameOf, onOpen)
}

@Composable
private fun InfoLine(what: String, says: String) = Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
    Text(what, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(says)
}

@Composable
private fun InfoPeople(icon: ImageVector, title: String, people: List<ChatMember>, nameOf: (String?) -> String?, onOpen: (String) -> Unit) {
    if (people.isEmpty()) return
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(start = Space.lg, end = Space.lg, top = Space.lg, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(16.dp), tint = grey)
        Text("$title · ${people.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = grey)
    }
    Column(Modifier.padding(horizontal = Space.sm)) {
        people.sortedBy { nameOf(it.profileId).orEmpty().lowercase() }.forEach { p ->
            val name = nameOf(p.profileId) ?: "Someone"
            com.porch.app.ui.settings.ItemRow(name, p.profile?.let { "@${it.username}" }, arrow = false, leading = { Avatar(p.profile?.avatarUrl, name, 40.dp) }, onClick = p.profile?.let { w -> { onOpen(w.username) } })
        }
    }
}
