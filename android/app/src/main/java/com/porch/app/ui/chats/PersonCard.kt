package com.porch.app.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.CallActivity
import com.porch.app.calls.Calls
import com.porch.app.data.AppState
import com.porch.app.data.CallPerson
import com.porch.app.data.ChatMember
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What tapping someone's picture in a group opens: who they are, and what you can do. The group's admins make them an
 * admin or take them out from here; the database checks it again. [scope] is the chat's, so it goes on when the card closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonCard(
    m: ChatMember, meId: String, amAdmin: Boolean, scope: CoroutineScope, onDismiss: () -> Unit, onOpenProfile: (String) -> Unit,
    onOpenChat: ((String) -> Unit)?, onMention: ((String) -> Unit)?, onAdmin: suspend (Boolean) -> Unit, onRemove: suspend () -> Unit,
) {
    val context = LocalContext.current
    val p = m.profile ?: return
    val name = m.nickname ?: p.displayName
    var sure by remember { mutableStateOf<String?>(null) }
    fun go(block: suspend () -> Unit) { onDismiss(); scope.launch { attempt { block() }.onFailure { AppState.toast(Errors.message(it)) } } }
    val other = m.profileId != meId && !ViewAs.on
    ModalBottomSheet(onDismissRequest = onDismiss) {
        PersonCardBody(m, listOfNotNull(
            if (other && onOpenChat != null) PersonAction(PorchIcons.Message, "Message") { go { onOpenChat(Repo.startDirectChat(m.profileId)) } } else null,
            if (other && Calls.available && !p.isBot) PersonAction(PorchIcons.Call, "Call") {
                go {
                    if (Calls.now.value?.on == true) CallActivity.show(context)
                    else CallActivity.dial(context, Repo.startDirectChat(m.profileId), CallPerson(m.profileId, p.displayName, p.avatarUrl))
                }
            } else null,
            if (other && onMention != null) PersonAction(PorchIcons.At, "Mention") { onDismiss(); onMention(p.username) } else null,
            PersonAction(PorchIcons.Person, "Profile") { onDismiss(); onOpenProfile(p.username) },
        ), listOfNotNull(
            if (other && amAdmin && !p.isBot) (if (m.role == "admin") PersonAction(PorchIcons.RemovePerson, "Remove as admin") { sure = "admin" }
                else PersonAction(PorchIcons.ShieldCheck, "Make admin") { go { onAdmin(true); AppState.toast("$name is an admin now") } }) else null,
            if (other && amAdmin) PersonAction(PorchIcons.Leave, "Remove from group", danger = true) { sure = "remove" } else null,
            if (other) PersonAction(PorchIcons.Block, "Block", danger = true) { sure = "block" } else null,
        ))
    }
    when (sure) {
        "admin" -> ConfirmDialog("Remove $name as admin?", "They stay in the group, but can't add or remove people or change the group any more.", "Remove as admin",
            onConfirm = { sure = null; go { onAdmin(false) } }, onDismiss = { sure = null })
        "remove" -> ConfirmDialog("Remove $name from the group?", "They won't see new messages here. An admin can add them again.", "Remove", danger = true,
            onConfirm = { sure = null; go { onRemove() } }, onDismiss = { sure = null })
        "block" -> ConfirmDialog("Block $name?", "They won't be able to message you, see your posts or find your profile. They aren't told. You both stay in this group.", "Block", danger = true,
            onConfirm = { sure = null; go { Repo.setBlocked(meId, m.profileId, true); AppState.toast("Blocked"); AppState.bumpChats() } }, onDismiss = { sure = null })
    }
}

internal class PersonAction(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

@Composable
internal fun PersonCardBody(m: ChatMember, quick: List<PersonAction>, more: List<PersonAction>) {
    val p = m.profile ?: return
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.avatarUrl, p.displayName, 64.dp, id = m.profileId)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                NameLine(m.nickname ?: p.displayName, p.verified, p.isBot, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text((if (m.nickname != null) "${p.displayName} · " else "") + "@${p.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (m.role == "admin") Text("Admin", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            quick.forEach { a ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = a.onClick).padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(a.icon, null, Modifier.size(24.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(a.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
        if (more.isNotEmpty()) Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            more.forEachIndexed { n, a ->
                if (n > 0) HorizontalDivider(Modifier.padding(start = 54.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                val color = if (a.danger) MaterialTheme.colorScheme.error else Color.Unspecified
                Row(Modifier.fillMaxWidth().clickable(onClick = a.onClick).padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(a.icon, null, Modifier.size(22.dp), tint = if (a.danger) color else MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(16.dp))
                    Text(a.label, style = MaterialTheme.typography.bodyLarge, color = color)
                }
            }
        }
    }
}
