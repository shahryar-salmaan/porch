package com.porch.app.ui.chats

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.ViewAs
import com.porch.app.notify.ChatHeads
import com.porch.app.ui.components.Setup
import com.porch.app.ui.components.Text

/** In the chats list's menu: chat heads for new messages on or off, and the way to all notification settings. */
@Composable
internal fun ChatHeadsChoice(onSettings: (() -> Unit)?, close: () -> Unit) {
    if (ViewAs.on) return
    val context = LocalContext.current
    var on by remember { mutableStateOf(ChatHeads.active(context)) }
    fun flip() {
        if (on) { ChatHeads.setEnabled(context, false); on = false; AppState.toast("Chat heads are off"); return close() }
        if (!ChatHeads.canDraw(context)) { AppState.toast("Allow Porch to display over other apps, then come back."); Setup.askChatHeads(context); return close() }
        ChatHeads.setEnabled(context, true); on = true; AppState.toast("New messages now show as chat heads"); close()
    }
    HorizontalDivider(Modifier.fillMaxWidth().padding(vertical = 4.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    DropdownMenuItem(text = { Text("Chat heads") }, trailingIcon = { Switch(on, onCheckedChange = null) }, onClick = ::flip)
    if (onSettings != null) DropdownMenuItem(text = { Text("Notification settings") }, onClick = { close(); onSettings() })
}
