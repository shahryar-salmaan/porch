package com.porch.app.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.LinkedChat
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.SmallLoading
import com.porch.app.ui.components.Text
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

// The secret link of a group chat (database update 195; the website: JoinChat.jsx), porch.bd/j/<secret>. There is none until somebody
// makes it. Who opens it sees the chat's name, picture and how many people are in it, and joins with a tap, or asks an admin first.

/** A link somebody followed: the sheet stands over whatever is open. */
object JoinChat { val code = MutableStateFlow<String?>(null) }

class GroupLink(val chat: String, val name: String)

@Composable
internal fun GroupLinkRow(g: GroupLink, admin: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var known by remember(g.chat) { mutableStateOf(false) }
    var code by remember(g.chat) { mutableStateOf<String?>("") }
    var busy by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    LaunchedEffect(g.chat) { attempt { Repo.groupLink(g.chat) }.onSuccess { code = it; known = true } }
    if (!known || (code == null && !admin)) return
    Column {
        ItemRow("Invite with a link", "Whoever gets it can join and read the chat", PorchIcons.Link, onClick = {
            if (!busy) { busy = true; scope.launch {
                attempt { Repo.makeGroupLink(g.chat) }.onSuccess { code = it; shareLinkOf(context, g.name, it) }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            } }
        })
        if (admin && !code.isNullOrEmpty()) ItemRow("Stop the link", "The one sent around no longer works", PorchIcons.Close, onClick = { stopping = true })
    }
    if (stopping) ConfirmDialog("Stop the link?", "The one you sent around no longer works. You can make a new one.", "Stop", danger = true, onConfirm = {
        stopping = false
        scope.launch { attempt { Repo.stopGroupLink(g.chat) }.onSuccess { code = null; AppState.toast("The link is stopped") }.onFailure { AppState.toast(Errors.message(it)) } }
    }, onDismiss = { stopping = false })
}

private fun shareLinkOf(context: android.content.Context, name: String, code: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, "${BuildConfig.SITE_URL.trimEnd('/')}/j/$code") }
    context.startActivity(android.content.Intent.createChooser(send, "Invite to $name").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
internal fun JoinChatSheet(code: String, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var group by remember(code) { mutableStateOf<LinkedChat?>(null) }
    var failed by remember(code) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var asked by remember(code) { mutableStateOf(false) }
    LaunchedEffect(code) { attempt { Repo.linkedChat(code) }.onSuccess { if (it == null) failed = "This link no longer works. Ask for a new one." else group = it }.onFailure { failed = Errors.message(it) } }
    PorchSheet("Group chat", onDismiss = onDismiss) { close ->
        val g = group
        if (g != null) JoinChatBody(g, asked, busy) {
            if (asked) { close {}; return@JoinChatBody }
            g.chat?.let { chat -> close { onOpen(chat) }; return@JoinChatBody }
            busy = true
            scope.launch {
                attempt { Repo.joinGroupLink(code) }.onSuccess { chat -> com.porch.app.ui.components.GroupCards.forget(); if (chat != null) close { onOpen(chat) } else asked = true }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
        else if (failed != null) Text(failed.orEmpty(), Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else Row(Modifier.fillMaxWidth().height(160.dp), verticalAlignment = Alignment.CenterVertically) { SmallLoading() }
    }
}

@Composable
internal fun JoinChatBody(g: LinkedChat, asked: Boolean, busy: Boolean, onGo: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Avatar(g.avatarUrl, g.name?.ifEmpty { null } ?: "?", 84.dp)
    Text(g.name.orEmpty(), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text(peopleCount(g.members), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = quiet)
    Text(if (asked) "Asked. An admin decides, and then the group is in your chats." else if (g.chat != null) "You're already in this group." else if (g.approval) "An admin says yes before someone comes in." else "You can read and write in it once you join.",
        Modifier.padding(top = 16.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = quiet, textAlign = TextAlign.Center)
    ProfileButton(if (asked) "Done" else if (g.chat != null) "Open the chat" else if (g.approval) "Ask to join" else "Join the group", onGo, Modifier.fillMaxWidth(), primary = !asked, enabled = !busy)
    Spacer(Modifier.height(12.dp))
}
