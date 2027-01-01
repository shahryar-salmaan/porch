package com.porch.app.ui.apps

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.CoinRow
import com.porch.app.data.Coins
import com.porch.app.data.Errors
import com.porch.app.data.Quest
import com.porch.app.data.Quests
import com.porch.app.data.together
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.chats.PeoplePicker
import com.porch.app.ui.chats.PickedPerson
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BarTitle
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.LastSeen
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.rememberLast
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

internal val CoinGold = Color(0xFFE0A100)
internal fun coins(n: Long): String = java.text.DecimalFormat("#,##0", java.text.DecimalFormatSymbols(java.util.Locale.US)).format(n)

/** Your coins as last heard (memory only), so a sheet can show them before the database answers. */
internal var lastBalance: Long?
    get() = LastSeen.get("${AppState.me?.id}/coin-balance") as? Long
    set(v) = LastSeen.put("${AppState.me?.id}/coin-balance", v)

/** Porch coins (database update 097): points inside Porch, not money. The database moves them; this only asks. */
@Composable
fun CoinsScreen(onBack: () -> Unit, onOpenPost: (Long) -> Unit = {}, onShop: () -> Unit = {}, onGo: (goal: String) -> Unit = {}) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var data by rememberLast<Coins?>("coins", null)
    var totals by rememberLast<Pair<Long, Long>?>("coin-totals", null)
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var giving by remember { mutableStateOf(false) }   // the owner's "Give coins" instead of sending your own
    var to by remember { mutableStateOf<PickedPerson?>(null) }
    val owner = me.staffRole == "owner"
    var quests by rememberLast<Quests?>("quests", null)
    var collecting by remember { mutableStateOf<Long?>(null) }
    val buzz = androidx.compose.ui.platform.LocalHapticFeedback.current
    suspend fun load() {
        val (mine, todo) = together({ attempt { Repo.myCoins() } }, { attempt { Repo.myQuests() } })
        mine.onSuccess { data = it; lastBalance = it.balance; TodayCoins.note(me.id, it.today); error = null }.onFailure { error = Errors.message(it) }
        todo.onSuccess { quests = it }   // without it only the quests are missing
        if (owner) attempt { Repo.coinTotals() }.onSuccess { totals = it }
        refreshing = false
    }
    LaunchedEffect(me.id) { load() }
    Scaffold(topBar = { PorchTopBar(title = { BarTitle("Coins") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        PullToRefreshBox(refreshing, { refreshing = true; scope.launch { load() } }, Modifier.padding(pad).fillMaxSize()) {
            CoinsBody(data, error, totals.takeIf { owner }, quests = quests, collecting = collecting, onGo = { onGo(it.goal) }, onCollect = { q ->
                if (collecting == null) { collecting = q.id; scope.launch {
                    attempt { Repo.claimQuest(q.id) }.onSuccess { now ->
                        buzz.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        quests = quests?.let { all -> all.copy(quests = all.quests.map { if (it.id == q.id) it.copy(collected = true, done = it.target) else it }) }
                        data = data?.copy(balance = now); lastBalance = now
                        if (q.goal == "daily" || q.goal == "gift") TodayCoins.note(me.id, TodayCoins.of(me.id)?.minus(q.coins)?.takeIf { it > 0 })
                        attempt { Repo.myCoins() }.onSuccess { data = it }   // its line in the history
                    }.onFailure { AppState.toast(Errors.message(it)); load() }
                    collecting = null
                } }
            }, onSend = { giving = false; picking = true }, onGive = { giving = true; picking = true }, onOpenPost = onOpenPost, onShop = onShop)
        }
    }
    if (picking) PeoplePicker(if (giving) "Whose coins?" else "Send coins to", multi = false, noBots = true, withMe = giving, onDismiss = { picking = false }) { to = it.first() }
    to?.let { person ->
        if (giving) OwnerCoins(person, onDismiss = { to = null }) { scope.launch { load() } }
        else SendCoins(person, data?.balance ?: 0, onDismiss = { to = null }) { load() }
    }
}

@Composable
private fun SendCoins(person: PickedPerson, balance: Long, onDismiss: () -> Unit, chat: String? = null, group: Boolean = false, onSent: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    val request = remember(person.id) { java.util.UUID.randomUUID().toString() }   // a retry of this send can't count twice
    var busy by remember { mutableStateOf(false) }
    PorchSheet("Send coins", onDismiss = onDismiss) { close ->
        CoinAmount(person, balance, busy, about = if (group) "Everyone in this group will see it, with your note." else null) { amount, note ->
            busy = true
            scope.launch {
                attempt { Repo.sendCoins(person.id, amount, note, request, chat) }
                    .onSuccess { onSent(); AppState.toast("${coins(amount)} ${if (amount == 1L) "coin" else "coins"} sent to ${person.name}"); close {} }
                    .onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

/** Coins from a chat: straight to the person you're writing with; in a group you pick who first. A card about it appears in the chat (120). */
@Composable
fun ChatCoins(chatId: String, group: Boolean, people: List<PickedPerson>, onSent: suspend () -> Unit = {}, onDismiss: () -> Unit) {
    var to by remember { mutableStateOf(people.singleOrNull()) }
    var balance by remember { mutableStateOf(lastBalance) }
    suspend fun load() { attempt { Repo.myCoins() }.onSuccess { balance = it.balance; lastBalance = it.balance } }
    LaunchedEffect(Unit) { load() }
    // The list closes just before it says who was picked, so look at both together.
    var closed by remember { mutableStateOf(false) }
    LaunchedEffect(closed) { if (closed && to == null) onDismiss() }
    to?.let { SendCoins(it, balance ?: 0, onDismiss, chatId, group) { onSent(); load() } }
        ?: PeoplePicker("Send coins to", multi = false, from = people, onDismiss = { closed = true }) { to = it.first() }
}

/** The owner adds coins to a profile (their own too) or takes some away. The database checks it and logs it. */
@Composable
fun OwnerCoins(person: PickedPerson, onDismiss: () -> Unit, onDone: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var has by remember(person.id) { mutableStateOf<Long?>(null) }
    var take by remember(person.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var request by remember(person.id) { mutableStateOf(java.util.UUID.randomUUID().toString()) }
    var tried by remember(person.id) { mutableStateOf<Pair<Long, String>?>(null) }
    LaunchedEffect(person.id) { attempt { Repo.coinsOf(person.id) }.onSuccess { has = it } }   // without it only the "has" line is missing
    PorchSheet("Add or take coins", onDismiss = onDismiss) { close ->
        CoinAmount(person, null, busy, OwnerSide(has, take) { take = it }) { amount, note ->
            val change = if (take) -amount else amount
            // the same try again keeps its number, so it can't count twice; another amount is a new one
            if (tried != null && tried != change to note) request = java.util.UUID.randomUUID().toString()
            tried = change to note
            busy = true
            scope.launch {
                attempt { Repo.giveCoins(person.id, change, note, request) }
                    .onSuccess { AppState.toast("${coins(amount)} ${if (amount == 1L) "coin" else "coins"} ${if (take) "taken from" else "added to"} ${person.name}"); close {}; onDone() }
                    .onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

/** What only the owner's sheet has: how many the person [has] (null until known), and adding or taking. */
internal class OwnerSide(val has: Long?, val take: Boolean, val onTake: (Boolean) -> Unit)

@Composable
internal fun CoinMark(size: androidx.compose.ui.unit.Dp) = Box(Modifier.size(size).background(CoinGold, CircleShape), contentAlignment = Alignment.Center) {
    Icon(PorchIcons.HomeFull, null, Modifier.size(size * 0.52f), tint = Color.White)
}

@Composable
internal fun CoinsBody(data: Coins?, error: String?, totals: Pair<Long, Long>?, onSend: () -> Unit, onGive: () -> Unit, onOpenPost: (Long) -> Unit = {}, onShop: () -> Unit = {},
    quests: Quests? = null, collecting: Long? = null, onCollect: (Quest) -> Unit = {}, onGo: (Quest) -> Unit = {}) {
    // Collect stands first while there is something to collect; without quests the page is what it was.
    val collects = quests?.on == true
    var history by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Column(Modifier.padding(horizontal = Space.lg).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(Space.xl)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoinMark(44.dp)
                    Spacer(Modifier.width(Space.md))
                    Column {
                        Text("Your coins", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(data?.let { counted(it.balance) } ?: "–", style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold))
                    }
                }
                Spacer(Modifier.height(Space.lg))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    ProfileButton(if (totals == null) "Send coins" else "Send", onSend, Modifier.weight(1f), primary = true, enabled = (data?.balance ?: 0) > 0, icon = PorchIcons.Send)
                    if (totals != null) ProfileButton("Add or take", onGive, Modifier.weight(1f), icon = PorchIcons.Plus)
                }
                if (totals != null) Text("${coins(totals.first)} coins exist · ${totals.second} ${if (totals.second == 1L) "person has" else "people have"} some (only you see this)",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.md))
            }
            Text("Porch coins are points to enjoy inside Porch. They aren't money and can't be bought, sold or cashed out.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.md))
            Row(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.md).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(onClick = onShop).padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(MiniApp.Shop.tint, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Shop, null, Modifier.size(22.dp), tint = Color.White) }
                Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
                    Text("Shop", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Frames, name styles and themes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(PorchIcons.Right, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (collects) com.porch.app.ui.components.PillTabs(listOf("Collect", "History"), if (history) 1 else 0, { history = it == 1 })
            else Text("History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))
        }
        if (collects && !history) { item { CollectBody(quests!!, collecting, onCollect, onGo) }; return@LazyColumn }
        val rows = data?.history
        when {
            rows == null -> item { if (error == null) com.porch.app.ui.settings.ListLoading(4) else Text(error, Modifier.padding(horizontal = Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            rows.isEmpty() -> item { Text("Nothing yet. Coins you get or send show up here.", Modifier.padding(horizontal = Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> items(rows, key = { it.id }) { CoinLine(it, onOpenPost) }
        }
    }
}

/** The number counts up when coins come in, and stands still otherwise. */
@Composable
private fun counted(balance: Long): String {
    val shown by androidx.compose.animation.core.animateIntAsState(balance.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), androidx.compose.animation.core.tween(500), label = "coins")
    return if (balance > Int.MAX_VALUE) coins(balance) else coins(shown.toLong())
}

@Composable
private fun CoinLine(r: CoinRow, onOpenPost: (Long) -> Unit) {
    val porch = r.kind == "given" || r.kind == "taken" || (r.kind == "spent" && r.otherName == null)
    val who = r.otherName ?: if (porch) "Porch" else "Deleted profile"
    Row(Modifier.fillMaxWidth().then(r.postId?.let { id -> Modifier.clickable(onClickLabel = "Open the post") { onOpenPost(id) } } ?: Modifier).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (porch) CoinMark(44.dp) else Avatar(r.otherAvatar, who, 44.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(when (r.kind) { "sent" -> "To $who"; "received" -> "From $who"; "taken" -> "Taken back by Porch"; "spent" -> if (r.otherName != null) "A gift for $who" else "Shop"; "match_in" -> "Coin match with $who"; "match_won" -> "Won against $who"; "match_back" -> "Back from a match with $who"; else -> "From Porch" },
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(timeAgo(r.createdAt), if (r.postId != null) "for a post" else "", r.note).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.sm))
        Text((if (r.amount > 0) "+" else "−") + coins(kotlin.math.abs(r.amount)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            color = if (r.amount > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How many, and a few words with it. [balance]: what you can send from; null for the [owner], who makes or removes coins. */
@Composable
internal fun CoinAmount(to: PickedPerson, balance: Long?, busy: Boolean, owner: OwnerSide? = null, about: String? = null, onSend: (Long, String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = text.toLongOrNull() ?: 0
    val most = if (balance != null) minOf(balance, 100_000L) else if (owner?.take == true) minOf(owner.has ?: 1_000_000L, 1_000_000L) else 1_000_000L
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(to.avatar, to.name, 44.dp)
            Spacer(Modifier.width(Space.md))
            Column {
                com.porch.app.ui.components.NameLine(to.name, to.verified, style = MaterialTheme.typography.bodyLarge)
                Text("@${to.username}" + (owner?.has?.let { " · has ${coins(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (owner != null) Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            listOf(false to "Add", true to "Take away").forEach { (t, label) ->
                val on = owner.take == t
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .selectable(on, enabled = !busy, role = Role.RadioButton) { owner.onTake(t) }, contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        OutlinedTextField(text, { v -> text = v.filter { it in '0'..'9' }.take(7).trimStart('0') }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
            leadingIcon = { CoinMark(24.dp) }, label = { Text("How many coins?") }, isError = amount > most,
            supportingText = { Text(if (owner != null) owner.has?.let { h -> if (owner.take && amount > h) "They have ${coins(h)}" else "${coins(if (owner.take) h - amount else h + amount)} after this" } ?: if (owner.take) "Taken back by Porch" else "New coins from Porch"
                else if (balance == null) "" else if (amount > balance) "You have ${coins(balance)}" else "${coins(balance - amount)} left after this") },
            textStyle = MaterialTheme.typography.titleLarge, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            listOf(10L, 50L, 100L, 500L).forEach { n ->
                val can = n <= most
                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(enabled = can) { text = n.toString() }, contentAlignment = Alignment.Center) {
                    Text("$n", style = MaterialTheme.typography.labelLarge, color = if (can) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                }
            }
        }
        OutlinedTextField(note, { note = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp), label = { Text("Add a note (optional)") })
        if (about != null) Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DialogConfirm({ onSend(amount, note.trim()) }, Modifier.fillMaxWidth(), enabled = !busy && amount in 1..most) {
            val verb = if (owner == null) "Send" else if (owner.take) "Take away" else "Add"
            Text(when { busy -> "One moment…"; amount > 0 -> "$verb ${coins(amount)}"; else -> verb })
        }
    }
}
