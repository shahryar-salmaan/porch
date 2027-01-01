package com.porch.app.ui.apps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.Quest
import com.porch.app.data.Quests
import com.porch.app.data.parseInstant
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

/** How many coins wait for today, for the line on the Apps screen (null: none, or not known). Collecting them clears it there too. */
internal object TodayCoins {
    private var who: String? = null
    private var waits by mutableStateOf<Int?>(null)
    fun of(profile: String): Int? = waits.takeIf { who == profile }
    fun note(profile: String, coins: Int?) { who = profile; waits = coins }
}

/** When this week's quests end: "until Sunday", "until tonight". */
internal fun weekEnds(iso: String?, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): String {
    val last = iso?.let(::parseInstant)?.minusSeconds(1)?.atZone(now.zone)?.toLocalDate() ?: return ""
    return when (last) {
        now.toLocalDate() -> "until tonight"
        now.toLocalDate().plusDays(1) -> "until tomorrow"
        else -> "until " + last.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
    }
}

/** Collecting coins (database update 190): today's, this week's quests and those you can do once. [busy]: the one being collected. */
@Composable
internal fun CollectBody(q: Quests, busy: Long?, onCollect: (Quest) -> Unit, onGo: (Quest) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        q.quests.filter { it.goal == "gift" }.forEach { gift ->
            QuestCard {
                Row(Modifier.fillMaxWidth().padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(CoinGold, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Gift, null, Modifier.size(22.dp), tint = androidx.compose.ui.graphics.Color.White) }
                    Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
                        Text(gift.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("From Porch · " + com.porch.app.ui.settings.endsIn(gift.endsAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    QuestEnd(gift, busy, onCollect)
                }
            }
        }
        q.quests.filter { it.every == "day" }.forEach { today ->
            QuestCard {
                Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = Space.lg, vertical = Space.md), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = Space.md)) {
                        Text(today.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(if (today.collected) "More tomorrow" else "Miss a day? Nothing is lost.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    QuestEnd(today, busy, onCollect)
                }
            }
        }
        Part("This week", weekEnds(q.weekEnds), q.quests.filter { it.every == "week" }, busy, onCollect, onGo)
        Part("Once", "", q.quests.filter { it.every == "once" && it.goal != "gift" }, busy, onCollect, onGo)
        if (q.quests.isEmpty()) Text("Nothing to collect right now.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Space.sm))
    }
}

@Composable
private fun QuestCard(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) { content() }

@Composable
private fun Part(title: String, note: String, list: List<Quest>, busy: Long?, onCollect: (Quest) -> Unit, onGo: (Quest) -> Unit) {
    if (list.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = Space.md), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    QuestCard {
        list.forEachIndexed { n, quest ->
            if (n > 0) HorizontalDivider(Modifier.padding(horizontal = Space.lg), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            QuestRow(quest, busy, onCollect, onGo)
        }
    }
}

/** What to do, how far you are, and the coins. Tapping one that isn't done goes to where you can do it. */
@Composable
private fun QuestRow(quest: Quest, busy: Long?, onCollect: (Quest) -> Unit, onGo: (Quest) -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().then(if (quest.open) Modifier.clickable { onGo(quest) } else Modifier).heightIn(min = 64.dp).padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Space.md)) {
            Text(quest.title, style = MaterialTheme.typography.bodyLarge, color = if (quest.collected) soft else MaterialTheme.colorScheme.onSurface)
            if (quest.open && quest.target > 1) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val part by animateFloatAsState(quest.done.toFloat() / quest.target, label = "quest")
                Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(CoinGold, CircleShape))
                }
                Text("${quest.done} of ${quest.target}", Modifier.padding(start = Space.sm), style = MaterialTheme.typography.labelMedium, color = soft)
            }
        }
        QuestEnd(quest, busy, onCollect)
    }
}

/** The right end of a row: how many coins, the button to collect them, or that you have them. */
@Composable
private fun QuestEnd(quest: Quest, busy: Long?, onCollect: (Quest) -> Unit) {
    when {
        quest.collected -> Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Collected", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        quest.ready -> ProfileButton("Collect ${quest.coins}", { onCollect(quest) }, primary = true, enabled = busy == null || busy == quest.id, waiting = busy == quest.id)
        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            CoinMark(20.dp)
            Spacer(Modifier.width(6.dp))
            Text("${quest.coins}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}
