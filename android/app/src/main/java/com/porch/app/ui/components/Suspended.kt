package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.BanInfo
import com.porch.app.ui.theme.Space

/** "Suspended" is for a while, "banned" is for good. */
internal fun BanInfo.title() = if (until != null) "Your account is suspended" else "Your account is banned"
internal fun BanInfo.whenOver() = until?.let { "Until ${dateText(it)}, ${clockText(it)}" }

/** At the top of Home: one calm line. Why, and what still works, open with a tap. */
@Composable
fun SuspendedNotice() {
    androidx.compose.runtime.LaunchedEffect(Unit) { AppState.recheckBan(soon = true) }
    AppState.me?.ban?.let { SuspendedLine(it) }
}

@Composable
internal fun SuspendedLine(ban: BanInfo) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = "See why") { open = true }.padding(horizontal = Space.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Icon(PorchIcons.Alert, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f)) {
            Text(ban.title(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(ban.whenOver() ?: "Tap to see why", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) PorchSheet(ban.title(), onDismiss = { open = false }) { SuspendedDetails(ban) }
}

@Composable
internal fun SuspendedDetails(ban: BanInfo) = Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.lg)) {
    @Composable fun part(name: String, words: String) = Column {
        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(words, style = MaterialTheme.typography.bodyLarge)
    }
    ban.until?.let { part("Until", "${dateText(it)}, ${clockText(it)}. It ends by itself.") }
    part("Why", ban.reason.trim().ifBlank { "No reason was written down." })
    part("What still works", "You can look around, read your chats and change your settings. You can't post, comment, react or send messages.")
    Spacer(Modifier.height(Space.sm))
}
