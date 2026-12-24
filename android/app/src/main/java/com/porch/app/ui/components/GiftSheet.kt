package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.GiftInfo
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.apps.CoinMark
import com.porch.app.ui.apps.coins
import com.porch.app.ui.apps.lastBalance
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Coins on a post (database update 098): give some to its author, or, on your own post, see who gave. */
@Composable
fun GiftSheet(post: FeedPost, onTotal: (Long) -> Unit, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) {
    val mine = post.authorId == AppState.me?.id
    val scope = rememberCoroutineScope()
    var info by rememberLast<GiftInfo?>("gift/${post.id}", null)
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    // one number for each gift: trying again after a lost connection can't give twice
    var request by remember { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    LaunchedEffect(post.id) { attempt { Repo.giftInfo(post.id) }.onSuccess { info = it; lastBalance = it.balance; onTotal(it.coins) }.onFailure { error = Errors.message(it) } }
    PorchSheet(if (mine) "Coins on your post" else "Give coins to ${post.authorName}", onDismiss = onDismiss) { close ->
        if (mine) Givers(info, error) { user -> close { onOpenProfile(user) } }
        else GiftBody(info, error, busy, known = lastBalance) { amount ->
            busy = true
            scope.launch {
                attempt { Repo.giftPost(post.id, amount, request) }
                    .onSuccess { info = it; lastBalance = it.balance; onTotal(it.coins); AppState.toast("You gave ${post.authorName} ${coins(amount)} coins"); close {} }
                    .onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

@Composable
internal fun GiftBody(info: GiftInfo?, error: String?, busy: Boolean, known: Long? = null, onGive: (Long) -> Unit) {
    var amount by remember { mutableStateOf(10L) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // what we last heard counts until the answer comes; the database checks it again when giving
    val balance = info?.balance ?: known
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        // Always one line here and two at the bottom: the sheet keeps its height while it loads.
        Text(when {
            balance == null -> error ?: "Checking your coins…"
            balance == 0L -> "You have no coins yet"
            else -> "You have ${coins(balance)}" + if ((info?.mine ?: 0) > 0) " · you gave this post ${coins(info!!.mine)}" else ""
        }, color = quiet, maxLines = if (error != null) 2 else 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            listOf(5L, 10L, 25L, 50L).forEach { n ->
                val can = balance != null && n <= balance
                val on = can && n == amount
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .selectable(on, enabled = can && !busy, role = Role.RadioButton) { amount = n }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.then(if (can) Modifier else Modifier.alpha(0.4f))) { CoinMark(30.dp) }
                    Text("$n", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = if (on) MaterialTheme.colorScheme.surface else if (can) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                }
            }
        }
        DialogConfirm({ onGive(amount) }, Modifier.fillMaxWidth(), enabled = !busy && balance != null && amount <= balance) { Text(if (busy) "Giving…" else "Give $amount coins") }
        Text(if (balance == 0L) "Friends can send you coins, and Porch gives them as prizes. Then you can give them here."
            else "They'll see it's from you. Everyone else sees only the post's total.", style = MaterialTheme.typography.bodySmall, color = quiet, minLines = 2)
    }
}

@Composable
internal fun Givers(info: GiftInfo?, error: String?, onOpenProfile: (String) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(horizontal = Space.xl), verticalAlignment = Alignment.CenterVertically) {
        CoinMark(36.dp)
        Spacer(Modifier.width(Space.md))
        Column {
            Text(info?.let { coins(it.coins) } ?: "–", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Only you see who gave them", style = MaterialTheme.typography.bodySmall, color = quiet)
        }
    }
    Spacer(Modifier.height(Space.sm))
    if (info == null) Box(Modifier.height(64.dp), contentAlignment = Alignment.CenterStart) { SheetNote(error ?: "Loading…") }   // as tall as one person
    info?.givers?.forEach { g ->
        PersonRow(g.avatarUrl, g.displayName, g.username, g.verified, trailing = { Text(coins(g.amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }) { onOpenProfile(g.username) }
    }
}
