package com.porch.app.ui.chats

import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.ChatMember
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Grey centred line such as "Ann added Bob". [mine]: you did it yourself. */
@Composable
fun ChatEventLine(text: String, mine: Boolean = false) {
    TimerNews.of(text)?.let { return TimerEvent(it, mine) }
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm))
}

/** Lists everyone in the chat; tap a person to give or clear their nickname. */
@Composable
fun NicknamesDialog(chatId: String, members: List<ChatMember>, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<ChatMember?>(null) }
    var value by remember { mutableStateOf("") }
    PorchSheet("Nicknames", "Everyone in this chat sees them.", onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = Space.sm)) {
            members.forEach { m ->
                val real = m.profile?.displayName ?: "Someone"
                ItemRow(m.nickname ?: real, if (m.nickname != null) real else "Set a nickname",
                    leading = { Avatar(m.profile?.avatarUrl, real, 44.dp) },
                    trailing = { Icon(PorchIcons.Edit, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = { editing = m; value = m.nickname ?: "" })
            }
        }
    }
    editing?.let { m ->
        PorchDialog(
            onDismissRequest = { editing = null },
            title = { Text("Nickname for ${m.profile?.displayName ?: "them"}") },
            text = {
                OutlinedTextField(value, { if (it.length <= 40) value = it }, singleLine = true,
                    placeholder = { Text("Leave empty to remove") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                DialogConfirm(onClick = {
                    val nick = value.trim().ifEmpty { null }
                    editing = null
                    scope.launch {
                        attempt { Repo.setNickname(chatId, m.profileId, nick) }
                            .onSuccess { onChanged() }
                            .onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Save") }
            },
            dismissButton = { DialogCancel(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}
