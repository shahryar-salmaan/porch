package com.porch.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.OwnerQuest
import com.porch.app.data.OwnerQuests
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.dateText
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** What a quest can count, in the order offered: its key, and the words the owner picks it by. */
private val GOALS = listOf("talk" to "Talk with friends", "play" to "Finish games", "comment" to "Comment on posts", "reacted" to "Get reactions", "post" to "Write posts", "follow" to "Follow people", "picture" to "Add a picture")
private val ENDS = listOf(null to "Never", 3 to "In 3 days", 7 to "In 7 days", 30 to "In 30 days")

/** Staff tools → Coins → Quests (owner only): what people can collect coins for. Totals only, never who. */
@Composable
internal fun QuestsTab(onRules: (() -> Unit)?) {
    var d by remember { mutableStateOf<OwnerQuests?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var edit by remember { mutableStateOf<OwnerQuest?>(null) }
    LaunchedEffect(reload) { attempt { Repo.ownerQuests() }.onSuccess { d = it; error = null }.onFailure { error = Errors.message(it) } }
    val now = d
    if (now == null) { if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ }; return }
    QuestsList(now, onRules, onNew = { edit = OwnerQuest() }) { edit = it }
    edit?.let { q -> PorchSheet(if (q.id == null) "New quest" else "Change quest", onDismiss = { edit = null }) { close -> QuestForm(q) { close { reload++ } } } }
}

@Composable
internal fun QuestsList(d: OwnerQuests, onRules: (() -> Unit)?, onNew: () -> Unit, onEdit: (OwnerQuest) -> Unit) {
    SettingsCard(lineStart = Space.lg, footer = "You see how often something was collected, never by whom.") {
        if (!d.on) ItemRow("Collecting is switched off", "Nobody sees quests until you turn them on in Rules")
        ItemRow("Coins collected this week", value = "%,d".format(d.coinsWeek), arrow = false)
        ItemRow("People who collected", value = "%,d".format(d.peopleWeek), arrow = false)
        ItemRow("New quest", icon = PorchIcons.Plus, onClick = onNew)
        if (onRules != null) ItemRow("Switch it all off or on", onClick = onRules)
    }
    listOf("day" to "Every day", "week" to "Every week", "once" to "Once").forEach { (key, title) ->
        val list = d.quests.filter { it.every == key && it.goal != "gift" }.sortedBy { !it.live || it.ended }
        if (list.isNotEmpty()) SettingsCard(title, lineStart = Space.lg) {
            list.forEach { q ->
                val state = when { !q.live -> "Off"; q.ended -> "Ended"; q.endsAt != null -> "Until ${dateText(q.endsAt)}"; else -> null }
                val got = when (key) { "day" -> "${q.now} today"; "week" -> "${q.now} this week"; else -> "${q.total} in all" }
                ItemRow(q.words, listOfNotNull(state, "collected by $got").joinToString(" · ").replaceFirstChar { it.uppercase() }, value = "${q.coins}", onClick = { onEdit(q) })
            }
        }
    }
}

@Composable
private fun QuestForm(q: OwnerQuest, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    QuestFields(q, busy) { changed, days, keepEnd ->
        busy = true
        scope.launch {
            val ends = if (keepEnd) q.endsAt else days?.let { java.time.Instant.now().plus(java.time.Duration.ofDays(it.toLong())).toString() }
            attempt { Repo.saveQuest(changed.copy(endsAt = ends)) }.onSuccess { AppState.toast("Saved"); onSaved() }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }
}

@Composable
internal fun QuestFields(q: OwnerQuest, busy: Boolean, onSave: (OwnerQuest, days: Int?, keepEnd: Boolean) -> Unit) {
    val new = q.id == null
    var goal by remember { mutableIntStateOf(GOALS.indexOfFirst { it.first == q.goal }.coerceAtLeast(0)) }
    var once by remember { mutableStateOf(q.every == "once") }
    var target by remember { mutableStateOf(q.target.toString()) }
    var coins by remember { mutableStateOf(q.coins.toString()) }
    var title by remember { mutableStateOf(q.title) }
    var live by remember { mutableStateOf(q.live) }
    val ends = if (q.endsAt != null) listOf(0 to "Keep it") + ENDS else ENDS
    var end by remember { mutableIntStateOf(0) }
    val kind = if (new) GOALS[goal].first else q.goal
    val counts = kind != "picture" && kind != "daily"
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        if (new) {
            Label("What people do")
            PillTabs(GOALS.map { it.second }, goal, { goal = it; if (GOALS[it].first == "picture") once = true })
            if (kind != "picture") { Label("How often"); PillTabs(listOf("Every week", "Once"), if (once) 1 else 0, { once = it == 1 }) }
        } else Text(q.words, Modifier.padding(horizontal = Space.xl), style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.padding(horizontal = Space.xl), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            if (counts) Number("How many", target, { target = it }, Modifier.weight(1f))
            Number("Coins", coins, { coins = it }, Modifier.weight(1f))
        }
        OutlinedTextField(title, { title = it.take(80) }, Modifier.fillMaxWidth().padding(horizontal = Space.xl), singleLine = true, shape = RoundedCornerShape(14.dp),
            label = { Text("Your own words (optional)") }, supportingText = { Text("Empty: Porch writes it, with the right number") })
        Label("Ends")
        PillTabs(ends.map { it.second }, end, { end = it })
        if (!new) ToggleRow("People see it", live) { live = it }
        val many = target.toIntOrNull() ?: 0; val give = coins.toIntOrNull() ?: 0
        if (give > 1000 || many > 50) Text("At most 50 times and 1,000 coins.", Modifier.padding(horizontal = Space.xl), style = MaterialTheme.typography.bodySmall, color = soft)
        BusyButton("Save", busy, {
            onSave(q.copy(goal = kind, every = if (!new) q.every else if (once) "once" else "week", target = if (counts) many else 1, coins = give, title = title.trim(), live = live),
                ends[end].first?.takeIf { it > 0 }, ends[end].first == 0)
        }, Modifier.fillMaxWidth().padding(horizontal = Space.xl), enabled = give in 1..1000 && (!counts || many in 1..50))
    }
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(horizontal = Space.xl), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Number(label: String, text: String, onText: (String) -> Unit, modifier: Modifier) = OutlinedTextField(text, { v -> onText(v.filter { it in '0'..'9' }.take(4).trimStart('0')) }, modifier,
    singleLine = true, shape = RoundedCornerShape(14.dp), label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
