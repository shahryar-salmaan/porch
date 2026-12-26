package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.BroadcastSnippet
import com.porch.app.data.Errors
import com.porch.app.data.NotificationRow
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.people.BroadcastItem
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** The words to ask somebody to show that a page or account elsewhere is theirs. */
internal fun proofWords(username: String) = "Your badge request" to
    "Thanks for asking for a verified badge. To be sure the page you sent us is yours, please write \"porch @$username\" in its bio or intro, or post it there, and leave it for two days. We'll look again. You don't need to answer this message."

/** Writes to one person or page as Porch (power notice.send, database update 148). [badge]: from a badge request, with words to ask for proof. */
@Composable
fun MessageAsPorch(profileId: String, name: String, username: String, badge: Boolean = false, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    PorchSheet("Message as Porch", "To $name. They see Porch, not your name. It is saved in the audit log.", onDismiss = { if (!busy) onClose() }) { close ->
        MessageAsPorchForm(username, badge, busy) { title, body ->
            busy = true
            scope.launch {
                attempt { Repo.sendNotice(profileId, title, body) }.onSuccess { AppState.toast("Message sent"); close {} }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

@Composable
internal fun MessageAsPorchForm(username: String, badge: Boolean, busy: Boolean, start: Pair<String, String> = "" to "", onSend: (String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf(start.first) }
    var body by rememberSaveable { mutableStateOf(start.second) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (badge && body.isBlank()) TextButton(onClick = { proofWords(username).let { title = it.first; body = it.second } }) { Text("Ask them to show it's their page") }
        OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true, enabled = !busy)
        OutlinedTextField(body, { body = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text("Message") }, minLines = 3, enabled = !busy)
        FromPorchPreview(title, body)
        Button(onClick = { onSend(title, body) }, enabled = !busy && title.isNotBlank() && body.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Send") }
    }
}

/** How a message from Porch will look in their notifications: drawn by the same piece, so it can't differ. */
@Composable
internal fun FromPorchPreview(title: String, body: String, link: String = "") {
    if (title.isBlank() && body.isBlank()) return
    val now = remember { java.time.Instant.now().toString() }
    Column {
        Text("They will see", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp, top = 4.dp))
        BroadcastItem(NotificationRow(id = 0, kind = "notice", createdAt = now, read = false), BroadcastSnippet(title = title.trim(), body = body.trim(), link = link.trim().ifBlank { null }),
            Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}
