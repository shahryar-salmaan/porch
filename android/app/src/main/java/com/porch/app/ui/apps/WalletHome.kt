package com.porch.app.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.ViewAs
import com.porch.app.data.WalletAccount
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// The pieces the Wallet is made of (the owner's wish, 1 Jan 2027: calm, and nothing that jumps): what you have on top, small
// cards for the accounts, the month in one card, a bar at the bottom with + in it, and whole pages to write on instead of sheets.

/** A whole page over the Wallet. Unlike a sheet it stands still while the keyboard comes and goes: only what is at the bottom moves with it. */
@Composable
internal fun WalletPage(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onDismiss)
    val up = remember { Animatable(0f) }
    LaunchedEffect(Unit) { up.animateTo(1f, tween(180)) }
    Surface(Modifier.fillMaxSize().graphicsLayer { alpha = up.value; translationY = (1 - up.value) * 40.dp.toPx() }, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(), content = content)
    }
}

/** ✕, what the page is about, and the rest behind three dots. */
@Composable
internal fun PageTop(onClose: () -> Unit, menu: List<Pair<String, () -> Unit>> = emptyList(), middle: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClose) { Icon(PorchIcons.Close, "Close") }
    middle()
    if (menu.isEmpty()) Spacer(Modifier.width(48.dp)) else MoreMenu(menu)
}

@Composable
internal fun MoreMenu(menu: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(PorchIcons.More, "More") }
        DropdownMenu(open, { open = false }) { menu.forEach { (words, act) -> DropdownMenuItem({ Text(words, color = if (words == "Delete") MaterialTheme.colorScheme.error else Color.Unspecified) }, { open = false; act() }) } }
    }
}

@Composable
internal fun RowScope.PageTitle(words: String) = Text(words, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The one big button of a page, always in sight at its bottom. */
@Composable
internal fun BigSave(ok: Boolean, modifier: Modifier = Modifier, onSave: () -> Unit) = Button(onSave, modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp).height(54.dp), enabled = ok) { Text("Save", fontWeight = FontWeight.Bold) }

/** An account's round sign: its kind in white on its colour. */
@Composable
internal fun AccountSign(a: WalletAccount, size: Dp, modifier: Modifier = Modifier) = lookKind(a).let { k -> KindSign(k, colorOf(accountColor(a.copy(kind = k))), size, modifier) }

@Composable
internal fun KindSign(kind: String, color: Color, size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) { Icon(kindIcon(kind), null, Modifier.size(size * 0.52f), tint = Color.White) }

/** Something chosen, or to choose: round ends, a small picture and a word. */
@Composable
internal fun Pill(words: String, modifier: Modifier = Modifier, dim: Boolean = false, on: Boolean = false, onClick: () -> Unit, sign: @Composable () -> Unit) = Row(
    modifier.height(42.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick).padding(start = 12.dp, end = 15.dp), verticalAlignment = Alignment.CenterVertically) {
    sign()
    Text(words, Modifier.padding(start = 8.dp).widthIn(max = 150.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (on) MaterialTheme.colorScheme.surface else if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
}

// ---------- the first page ----------

/** What you have, in every currency, and what you owe on cards. */
@Composable
internal fun TotalHead(live: List<WalletAccount>, now: Map<String, Double>, main: String) = Column(Modifier.padding(start = 20.dp, end = Space.sm, bottom = Space.sm)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text("You have", color = MaterialTheme.colorScheme.onSurfaceVariant); EyeButton() }
    (listOf(main) + live.map { it.currency }).distinct().forEachIndexed { i, cur ->
        val (have, owe) = haveAndOwe(live, now, cur)
        RollingMoney(symbol(cur), have, if (i == 0) 44 else 24)
        if (owe > 0) Text("You owe ${symbol(cur)}${seen(owe)} on cards", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The accounts, three beside each other. Tap one to open it. */
@Composable
internal fun AccountCards(accounts: List<WalletAccount>, now: Map<String, Double>, onOpen: (WalletAccount) -> Unit, onAdd: (() -> Unit)?) {
    val cells: List<WalletAccount?> = accounts + if (onAdd != null && (accounts.size % 3 != 0 || accounts.isEmpty())) listOf(null) else emptyList()   // no row of its own just for "Add": it is in the menu too
    Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        cells.chunked(3).forEach { three ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                three.forEach { a -> if (a != null) AccountCard(a, now[a.id] ?: 0.0, Modifier.weight(1f)) { onOpen(a) } else AddCard(Modifier.weight(1f)) { onAdd?.invoke() } }
                repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AccountCard(a: WalletAccount, balance: Double, modifier: Modifier, onOpen: () -> Unit) {
    val owes = a.kind == "card" && balance < 0
    val words = if (owes) symbol(a.currency) + seen(-balance) else signedSeen(symbol(a.currency), balance)
    Column(modifier.heightIn(min = CARD).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button, onClickLabel = "Open ${a.name}", onClick = onOpen)
        .graphicsLayer { alpha = if (a.archived) 0.55f else 1f }.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { AccountSign(a, 30.dp); if (owes) Text("you owe", Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        Text(a.name, Modifier.padding(top = 9.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // a long amount gets smaller letters, never cut off
        Text(words, fontWeight = FontWeight.Bold, fontSize = when { words.length <= 8 -> 16.sp; words.length <= 10 -> 14.sp; else -> 12.sp }, lineHeight = 21.sp, maxLines = 1, softWrap = false)
    }
}
private val CARD = 104.dp

@Composable
private fun AddCard(modifier: Modifier, onAdd: () -> Unit) = Column(modifier.height(CARD).clip(RoundedCornerShape(20.dp)).border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onAdd),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Icon(PorchIcons.Plus, null, Modifier.size(22.dp)); Text("Add account", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
}

/** This month in one card: what was spent, and what is left of the budget (or how it compares, without one). */
@Composable
internal fun MonthCard(spent: Double, earned: Double, budget: Double?, pace: Pair<Double, Double>?, sign: String, onClick: () -> Unit) {
    val today = LocalDate.now(); val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(horizontal = Space.lg).padding(top = 9.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(role = Role.Button, onClickLabel = if (budget != null) "Change the budget" else "Open the reports", onClick = onClick).padding(horizontal = 15.dp, vertical = 13.dp)) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(today.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)), fontWeight = FontWeight.Bold)
                Text("$sign${seen(spent)} spent", style = MaterialTheme.typography.bodySmall, color = soft)
            }
            Column(horizontalAlignment = Alignment.End) {
                if (budget != null) {
                    val (left, aDay) = budgetLeft(budget, spent, today)
                    Text(if (left < 0) "$sign${seen(-left)} over" else "$sign${seen(Math.floor(aDay))} a day", fontWeight = FontWeight.Bold, color = if (left < 0) SpendRed else Color.Unspecified)
                    Text(if (left < 0) "your $sign${seen(budget)} budget" else "left of $sign${seen(budget)}", style = MaterialTheme.typography.bodySmall, color = soft)
                } else if (earned > 0) {
                    Text("+$sign${seen(earned)}", fontWeight = FontWeight.Bold, color = WalletGreen); Text("came in", style = MaterialTheme.typography.bodySmall, color = soft)
                } else if (pace != null) {
                    val by = cents(pace.first - pace.second)
                    Text(if (by == 0.0) "The same" else sign + seen(kotlin.math.abs(by)) + if (by > 0) " more" else " less", fontWeight = FontWeight.Bold); Text("than by now last month", style = MaterialTheme.typography.bodySmall, color = soft)
                }
            }
        }
        if (budget != null) LinearProgressIndicator(progress = { (spent / budget).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 11.dp).height(7.dp).clip(CircleShape),
            color = if (spent > budget) SpendRed else MaterialTheme.colorScheme.onSurface, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
    }
}

/** What came in and what went out, beside each other. */
@Composable
internal fun InAndOut(earned: Double, spent: Double, sign: String, sub: String = "") = Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
    listOf(Triple("Came in$sub", earned, WalletGreen), Triple("Went out$sub", spent, Color.Unspecified)).forEach { (name, v, color) ->
        Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 15.dp, vertical = 11.dp)) {
            Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sign + seen(v), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (v > 0) color else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Which account the calendar and the reports are about: all of them, or one. */
@Composable
internal fun LookAt(live: List<WalletAccount>, chosen: WalletAccount?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) { Box {
        Pill(chosen?.name ?: "All accounts", onClick = { open = true }) { if (chosen != null) AccountSign(chosen, 24.dp) else Icon(PorchIcons.Wallet, null, Modifier.size(18.dp)) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("All accounts") }, { open = false; onPick(null) })
            live.forEach { a -> DropdownMenuItem({ Text(a.name) }, { open = false; onPick(a.id) }, leadingIcon = { AccountSign(a, 28.dp) }) }
        }
    } }
}

// ---------- the bar at the bottom ----------

private val parts = listOf("money" to ("Money" to PorchIcons.Wallet), "calendar" to ("Calendar" to PorchIcons.Calendar), "plans" to ("Plans" to PorchIcons.Flag), "reports" to ("Reports" to PorchIcons.Poll))

/** The Wallet's four parts, with + in the middle: in its own place it never lies on an entry. */
@Composable
internal fun WalletBar(page: String?, onPage: (String) -> Unit, onAdd: (() -> Unit)?) = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
    Row(Modifier.navigationBarsPadding().fillMaxWidth().height(68.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { i, (key, look) ->
            if (i == 2 && onAdd != null) Box(Modifier.padding(horizontal = 4.dp).size(width = 66.dp, height = 50.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.onSurface).clickable(role = Role.Button, onClick = onAdd), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Plus, "Add money in or out", Modifier.size(26.dp), tint = MaterialTheme.colorScheme.surface)
            }
            val ink = if (page == key) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            Column(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(16.dp)).selectable(page == key, role = Role.Tab) { onPage(key) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(look.second, null, Modifier.size(23.dp), tint = ink)
                Text(look.first, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium, fontWeight = if (page == key) FontWeight.Bold else null, color = ink, maxLines = 1, softWrap = false)
            }
        }
    }
}

// ---------- one account, one category ----------

/** The top of one account's page: what is in it, this month, and what you can do. */
@Composable
internal fun AccountHead(a: WalletAccount, balance: Double, earned: Double, spent: Double, canMove: Boolean, onMove: () -> Unit, onSet: () -> Unit, onShow: (() -> Unit)? = null, onEdit: () -> Unit) = Column {
    val sign = symbol(a.currency); val credit = a.kind == "card" && (a.creditLimit != null || balance < 0); val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val limit = a.creditLimit?.takeIf { it > 0 }
    Row(Modifier.padding(start = 20.dp, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        AccountSign(a, 30.dp); Text(if (credit) "You owe" else "In it now", Modifier.padding(start = 10.dp), color = soft); EyeButton()
    }
    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = Space.sm)) {
        val words = if (credit) sign + seen(maxOf(0.0, -balance)) else signedSeen(sign, balance)
        Text(words, fontSize = if (words.length > 11) 32.sp else 44.sp, lineHeight = 52.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
        if (credit && limit != null) {
            LinearProgressIndicator(progress = { (maxOf(0.0, -balance) / limit).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(7.dp).clip(CircleShape), color = MaterialTheme.colorScheme.onSurface, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {})
            Text("$sign${seen(maxOf(0.0, cents(limit + balance)))} left of $sign${seen(limit)}", color = soft)
        }
        if (credit && a.dueDay != null) Text("Pay by " + dueNext(a.dueDay, LocalDate.now()).format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), color = soft)
    }
    InAndOut(earned, spent, sign, " this month")
    if (!ViewAs.on) Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (canMove) HeadButton(PorchIcons.Swap, if (credit) "Pay the card" else "Move money", Modifier.weight(1f), onMove)
        if (onShow != null) HeadButton(PorchIcons.Eye, "Show again", Modifier.weight(1f), onShow)
        HeadButton(PorchIcons.Check, if (credit) "Set what you owe" else "Set balance", Modifier.weight(1f), onSet)
        HeadButton(PorchIcons.Edit, "Edit", Modifier.weight(1f), onEdit)
    }
}

@Composable
private fun HeadButton(icon: ImageVector, words: String, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.heightIn(min = 68.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(20.dp)); Text(words, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }

/** The top of one category's page: how much of the month went there. */
@Composable
internal fun CategoryHead(name: String, emoji: String, amount: Double, all: Double, month: YearMonth, sign: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
    WalletSign(emoji, categoryColor(name), 56.dp)
    Column(Modifier.padding(start = 16.dp)) {
        Text(sign + seen(amount), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold)
        Text((if (all > 0) "${Math.round(amount * 100 / all)}% of what you spent in " else "Spent in ") + month.format(DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
