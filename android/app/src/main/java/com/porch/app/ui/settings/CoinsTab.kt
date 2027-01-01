package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.CoinSupply
import com.porch.app.data.Errors
import com.porch.app.data.OwnerQuest
import com.porch.app.data.OwnerQuests
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.data.parseInstant
import com.porch.app.ui.apps.CoinGold
import com.porch.app.ui.apps.coins
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Staff tools → Coins (owner only): all coins at a glance, the quests, and a gift to everybody (database update 190). */
@Composable
internal fun CoinsTab(onOpenProfile: (String) -> Unit, onRules: (() -> Unit)?) {
    var part by rememberSaveable { mutableIntStateOf(0) }
    PartsBar(listOf("Overview", "People", "Quests", "Gift"), part) { part = it }
    when (part) { 0 -> SupplyTab(); 1 -> PeopleTab(onOpenProfile); 2 -> QuestsTab(onRules); else -> GiftTab() }
}

@Composable
private fun SupplyTab() {
    var d by remember { mutableStateOf<CoinSupply?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { attempt { Repo.coinSupply() }.onSuccess { d = it; error = null }.onFailure { error = Errors.message(it) } }
    d?.let { SupplyBody(it) } ?: if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ }
}

/** One plain sentence about the last seven full weeks and this one: are coins piling up? */
internal fun supplySays(s: CoinSupply): String {
    val made = s.month.made; val gone = s.month.shop + s.month.taken
    return when {
        made == 0L && gone == 0L -> "No coins came in or went in the last 30 days."
        made > gone * 2 && made >= 1000 -> "Many more coins came in than went in the last 30 days. They pile up: new things in the shop help, or smaller gifts."
        made > gone -> "A few more coins came in than went in the last 30 days."
        else -> "People spend about as much as they get, or more."
    }
}

@Composable
internal fun SupplyBody(s: CoinSupply) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsCard(lineStart = Space.lg, footer = supplySays(s)) {
        Column(Modifier.padding(Space.lg)) {
            Text(coins(s.coins), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text("coins exist, held by ${coins(s.holders.toLong())} of ${coins(s.people.toLong())} profiles", style = MaterialTheme.typography.bodyMedium, color = soft)
            if (s.holders > 0) Text("Half of them have ${coins(s.middle)} or less", style = MaterialTheme.typography.bodyMedium, color = soft)
        }
    }
    SettingsCard("Each week", lineStart = Space.lg) { WeekBars(s.weeks) }
    SettingsCard("Last 30 days", lineStart = Space.lg, footer = "Sending coins and Coin matches only move them from one person to another, so they don't count here.") {
        val m = s.month
        listOf("From quests and daily coins" to m.quests, "From gifts to everyone" to m.gifts, "Welcome gifts" to m.welcome, "Given by you" to m.byHand, "Spent in the shop" to -m.shop, "Taken back" to -m.taken)
            .filter { it.second != 0L }.forEach { (label, n) -> ItemRow(label, value = (if (n > 0) "+" else "−") + coins(kotlin.math.abs(n)), arrow = false) }
        ItemRow("Together", value = (m.made - m.shop - m.taken).let { (if (it >= 0) "+" else "−") + coins(kotlin.math.abs(it)) }, arrow = false)
    }
    SettingsCard("Who has how many", lineStart = Space.lg) {
        val most = s.groups.maxOfOrNull { it.people }?.coerceAtLeast(1) ?: 1
        s.groups.forEach { g ->
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (g.to == 0L) "None" else if (g.to == null) "${coins(g.from)} or more" else "${coins(g.from)}–${coins(g.to)}", Modifier.width(112.dp), style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth((g.people.toFloat() / most).coerceIn(0.01f, 1f)).height(10.dp).clip(CircleShape).background(CoinGold)) }
                Text(coins(g.people.toLong()), Modifier.padding(start = Space.md), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Everybody, from the most coins to the fewest or the other way round. */
@Composable
private fun PeopleTab(onOpenProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var least by rememberSaveable { mutableStateOf(false) }
    var list by remember(least) { mutableStateOf<List<CoinSupply.Top>?>(null) }
    var more by remember(least) { mutableStateOf(false) }
    var busy by remember(least) { mutableStateOf(false) }
    var error by remember(least) { mutableStateOf<String?>(null) }
    suspend fun load() {
        val side = least; val had = list.orEmpty()
        busy = true
        val got = attempt { Repo.coinPeople(had.size, side) }
        if (side != least) return
        got.onSuccess { list = (had + it).distinctBy { p -> p.id }; more = it.size == 50; error = null }.onFailure { error = Errors.message(it) }
        busy = false
    }
    LaunchedEffect(least) { load() }
    PeopleBody(list, least, more, busy, error, { least = it }, { scope.launch { load() } }, onOpenProfile)
}

@Composable
internal fun PeopleBody(list: List<CoinSupply.Top>?, least: Boolean, more: Boolean, busy: Boolean, error: String?, onLeast: (Boolean) -> Unit, onMore: () -> Unit, onOpenProfile: (String) -> Unit) {
    PillTabs(listOf("Most first", "Fewest first"), if (least) 1 else 0, { onLeast(it == 1) })
    if (list != null) SettingsCard(lineStart = 72.dp, footer = "Only you see this. Tap someone to open their profile.") {
        list.forEachIndexed { n, p ->
            ItemRow((if (least) "" else "${n + 1}. ") + p.name, "@${p.username}", value = coins(p.coins), leading = { Avatar(p.avatar, p.name, 40.dp) }, arrow = false) { onOpenProfile(p.username) }
        }
    }
    when {
        error != null -> RetryNote(error, onMore)
        list == null -> ListLoading()
        more -> BusyButton("Show more", busy, onMore, Modifier.fillMaxWidth().padding(Space.lg))
    }
}

/** Eight weeks, two bars each: coins that came in, and coins that went. */
@Composable
private fun WeekBars(weeks: List<CoinSupply.Week>) {
    val gone = MaterialTheme.colorScheme.onSurfaceVariant
    val most = weeks.maxOfOrNull { maxOf(it.made, it.gone) }?.coerceAtLeast(1) ?: 1
    val day = remember { java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH) }
    Column(Modifier.padding(Space.lg)) {
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            weeks.forEach { w ->
                val said = "Week of ${runCatching { java.time.LocalDate.parse(w.week).format(day) }.getOrDefault(w.week)}: ${coins(w.made)} in, ${coins(w.gone)} out"
                Row(Modifier.weight(1f).clearAndSetSemantics { contentDescription = said }, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                    listOf(w.made to CoinGold, w.gone to gone).forEach { (n, c) -> Box(Modifier.weight(1f).height((110f * n / most).coerceAtLeast(2f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(c)) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(weeks.firstOrNull()?.week?.let { runCatching { java.time.LocalDate.parse(it).format(day) }.getOrNull() }.orEmpty(), style = MaterialTheme.typography.labelSmall, color = gone)
            Text("This week", style = MaterialTheme.typography.labelSmall, color = gone)
        }
        val now = weeks.lastOrNull() ?: return@Column
        Row(Modifier.padding(top = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.lg)) { Sign(CoinGold, "Came in: ${coins(now.made)}"); Sign(gone, "Went: ${coins(now.gone)}") }
    }
}

@Composable
private fun Sign(color: Color, words: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).background(color, CircleShape)); Text(words, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium)
}

private val LASTS = listOf(24 to "1 day", 48 to "2 days", 72 to "3 days", 168 to "7 days")

/** "ends in 5 hours", "ends in 2 days". */
internal fun endsIn(iso: String?, now: java.time.Instant = java.time.Instant.now()): String {
    val left = iso?.let(::parseInstant)?.let { java.time.Duration.between(now, it) } ?: return ""
    val hours = left.toHours()
    return when { left.isNegative || left.isZero -> "over"; hours < 1 -> "ends within the hour"; hours == 1L -> "ends in 1 hour"; hours < 48 -> "ends in $hours hours"; else -> "ends in ${hours / 24} days" }
}

@Composable
private fun GiftTab() {
    val scope = rememberCoroutineScope()
    var d by remember { mutableStateOf<OwnerQuests?>(null) }
    var supply by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf<OwnerQuest?>(null) }
    var sent by remember { mutableIntStateOf(0) }   // a sent gift empties the form
    LaunchedEffect(reload) {
        attempt { Repo.ownerQuests() }.onSuccess { d = it; error = null }.onFailure { error = Errors.message(it) }
        attempt { Repo.coinTotals() }.onSuccess { supply = it.first }
    }
    val now = d
    if (now == null) { if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ }; return }
    androidx.compose.runtime.key(sent) {
        GiftForm(now.people, supply, busy) { title, body, n, hours ->
            busy = true
            scope.launch {
                attempt { Repo.giftToAll(title, body, n, hours) }.onSuccess { AppState.toast("Sent to $it people"); sent++; reload++ }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
    GiftsSoFar(now) { ending = it }
    ending?.let { g -> ConfirmDialog("End this gift now?", "Nobody can claim it any more. Who claimed it keeps the coins.", "End it", danger = true, onConfirm = {
        ending = null
        scope.launch { attempt { Repo.endGift(g.id!!) }.onSuccess { AppState.toast("Ended"); reload++ }.onFailure { AppState.toast(Errors.message(it)) } }
    }, onDismiss = { ending = null }) }
}

@Composable
internal fun GiftsSoFar(d: OwnerQuests, onEnd: (OwnerQuest) -> Unit) {
    val gifts = d.quests.filter { it.goal == "gift" }.sortedByDescending { it.id }
    if (gifts.isNotEmpty()) SettingsCard("Gifts so far", lineStart = Space.lg, footer = "You see how many claimed it, never who. Tap one that is still on to end it.") {
        gifts.forEach { g ->
            ItemRow(g.words, "Claimed by ${coins(g.total)} of ${coins(d.people.toLong())} · ${if (g.ended) "over" else endsIn(g.endsAt)}", value = coins(g.coins.toLong()), arrow = false, onClick = if (g.ended) null else ({ onEnd(g) }))
        }
    }
}

@Composable
internal fun GiftForm(people: Int, supply: Long?, busy: Boolean, onSend: (title: String, body: String, coins: Int, hours: Int) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var lasts by rememberSaveable { mutableIntStateOf(1) }
    var sure by remember { mutableStateOf(false) }
    val n = amount.toIntOrNull() ?: 0
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(vertical = Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Text("Everyone gets a message from Porch and can claim the coins once. What isn't claimed in time is gone.", Modifier.padding(horizontal = Space.lg), style = MaterialTheme.typography.bodyMedium, color = soft)
        OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth().padding(horizontal = Space.lg), singleLine = true, shape = RoundedCornerShape(14.dp), label = { Text("Title, like Happy New Year") })
        OutlinedTextField(body, { body = it.take(500) }, Modifier.fillMaxWidth().padding(horizontal = Space.lg), minLines = 2, shape = RoundedCornerShape(14.dp), label = { Text("A few words") })
        OutlinedTextField(amount, { v -> amount = v.filter { it in '0'..'9' }.take(6).trimStart('0') }, Modifier.fillMaxWidth().padding(horizontal = Space.lg), singleLine = true, shape = RoundedCornerShape(14.dp),
            label = { Text("Coins for each person") }, isError = n > 100_000, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text(when { n > 100_000 -> "100,000 at most"; n > 0 -> "If everyone claims it: ${coins(n.toLong() * people)} new coins" + (supply?.let { ". Now ${coins(it)} exist" } ?: ""); else -> "For $people people" }) })
        Text("How long people can claim it", Modifier.padding(horizontal = Space.lg), style = MaterialTheme.typography.labelLarge, color = soft)
        PillTabs(LASTS.map { it.second }, lasts, { lasts = it })
        Box(Modifier.padding(horizontal = Space.lg)) { FromPorchPreview(title, body, com.porch.app.ui.people.COINS_LINK) }
        BusyButton("Send the gift", busy, { sure = true }, Modifier.fillMaxWidth().padding(horizontal = Space.lg), enabled = title.isNotBlank() && body.isNotBlank() && n in 1..100_000)
    }
    if (sure) ConfirmDialog("Give everyone ${coins(n.toLong())} coins?", "$people people get a message now and can claim the coins for ${LASTS[lasts].second}. The message can't be taken back.", "Send",
        onConfirm = { sure = false; onSend(title.trim(), body.trim(), n, LASTS[lasts].first) }, onDismiss = { sure = false })
}
