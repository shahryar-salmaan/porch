package com.porch.app.ui.chats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.CallActivity
import com.porch.app.calls.Calls
import com.porch.app.calls.callTime
import com.porch.app.data.AppState
import com.porch.app.data.CallPerson
import com.porch.app.data.Errors
import com.porch.app.data.RecentCall
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

internal data class CallRow(val call: RecentCall, val times: Int, val seconds: Int)

/** Calls with the same person right after each other become one row; missed ones stay apart from answered ones. The website does the same (recentCalls.js). */
internal fun groupCalls(calls: List<RecentCall>): List<CallRow> = buildList {
    for (c in calls) {
        val last = lastOrNull()
        if (last != null && last.call.chatId == c.chatId && last.call.mine == c.mine && last.call.answered == c.answered)
            set(lastIndex, last.copy(times = last.times + 1, seconds = last.seconds + (c.seconds ?: 0)))
        else add(CallRow(c, 1, c.seconds ?: 0))
    }
}

/** Your calls, newest first (update 143). A tap opens the chat; the phone calls again. */
@Composable
internal fun RecentCalls(version: Int, onOpenChat: (String) -> Unit, modifier: Modifier = Modifier) {
    val me = AppState.me?.id
    var calls by com.porch.app.ui.components.rememberLast<List<RecentCall>?>("recent-calls/$me", null)
    var error by remember { mutableStateOf<String?>(null) }
    var end by remember { mutableStateOf(false) }
    var older by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    suspend fun load() = attempt { Repo.recentCalls() }.onSuccess { calls = it; end = it.size < 40; error = null }.onFailure { error = Errors.message(it) }
    LaunchedEffect(me, version) { load() }
    val shown = calls
    when {
        shown == null && error != null -> ErrorState(error!!) { scope.launch { load() } }
        shown == null -> Column(modifier) { repeat(6) { ChatRowSkeleton() } }
        else -> RecentCallsList(groupCalls(shown), modifier, onOpenChat,
            onCall = if (!Calls.available) null else ({ c ->
                if (Calls.now.value?.on == true) CallActivity.show(context) else CallActivity.dial(context, c.chatId, CallPerson(c.personId, c.displayName, c.avatarUrl))
            }),
            onEnd = {
                if (!end && !older && shown.isNotEmpty()) {
                    older = true
                    scope.launch {
                        attempt { Repo.recentCalls(shown.last().id) }.onSuccess { more -> calls = (shown + more).distinctBy { it.id }; end = more.size < 40 }.onFailure { end = true }
                        older = false
                    }
                }
            })
    }
}

@Composable
internal fun RecentCallsList(rows: List<CallRow>, modifier: Modifier = Modifier, onOpenChat: (String) -> Unit, onCall: ((RecentCall) -> Unit)?, onEnd: () -> Unit = {}) {
    if (rows.isEmpty()) { Column(modifier) { EmptyState(PorchIcons.Call, "No calls yet", "Open a chat and tap the phone to call.") }; return }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(rows, key = { it.call.id }) { r ->
            val c = r.call
            val missed = !c.answered && !c.mine
            Row(Modifier.fillMaxWidth().clickable { onOpenChat(c.chatId) }.padding(start = Space.lg, end = Space.sm, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(c.avatarUrl, c.displayName, 50.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (r.times > 1) "${c.displayName} (${r.times})" else c.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                        color = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(PorchIcons.Call, null, Modifier.size(13.dp).graphicsLayer { rotationZ = if (c.answered) 0f else 135f }, tint = soft)
                        val words = when { c.answered -> if (c.mine) "You called" else "Called you"; c.mine -> "No answer"; else -> "Missed" }
                        Text(listOfNotNull(words, if (c.answered) callTime(r.seconds.toLong()) else null, listTime(c.at)).joinToString(" · "),
                            Modifier.padding(start = 5.dp), style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (onCall != null) IconButton(onClick = { onCall(c) }) { Icon(PorchIcons.Call, "Call ${c.displayName}") }
            }
        }
        item(key = "end") { LaunchedEffect(rows.size) { onEnd() } }
    }
}
