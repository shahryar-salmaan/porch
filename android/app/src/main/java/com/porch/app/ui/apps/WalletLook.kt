package com.porch.app.ui.apps

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.ViewAs
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletCategory
import com.porch.app.data.WalletEntry
import com.porch.app.data.parseInstant
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// How the Wallet looks: its colours, amounts that can be hidden, the number pad, an account's page, the month as a calendar.

/** Amounts can be hidden, for when someone sits beside you. Kept on this phone only. */
internal object WalletEyes {
    var closed by mutableStateOf(false)
        private set
    private var read = false
    fun open(c: Context) { if (!read) { read = true; closed = c.getSharedPreferences("wallet", Context.MODE_PRIVATE).getBoolean("hidden", false) } }
    fun turn(c: Context) { closed = !closed; c.getSharedPreferences("wallet", Context.MODE_PRIVATE).edit().putBoolean("hidden", closed).apply() }
    internal fun setForTests(v: Boolean) { read = true; closed = v }
}

/** An amount to read, or dots while amounts are hidden. */
internal fun seen(v: Double): String = if (WalletEyes.closed) "•••" else money(v)
internal fun seenShort(v: Double): String = if (WalletEyes.closed) "••" else shortMoney(v)

internal fun colorOf(hex: String) = Color(android.graphics.Color.parseColor(hex))
/** A category's own colour, the same everywhere it is shown. */
internal fun categoryColor(name: String) = colorOf(categoryHex(name))

/** "9:41 PM", when it was written down on its own day; an entry added later for another day has no time. */
internal fun entryTime(e: WalletEntry, zone: ZoneId = ZoneId.systemDefault()): String? {
    val at = parseInstant(e.createdAt)?.atZone(zone) ?: return null
    return if (at.toLocalDate().toString() == e.happenedOn) at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)) else null
}

/** Your accounts, two beside each other in their colours. Tap one to open it. */
@Composable
internal fun AccountTiles(accounts: List<WalletAccount>, now: Map<String, Double>, icon: (String) -> ImageVector, onOpen: (WalletAccount) -> Unit, onAdd: (() -> Unit)?) {
    val tiles: List<WalletAccount?> = accounts + if (onAdd != null) listOf(null) else emptyList()
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { two ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                two.forEach { a ->
                    if (a != null) AccountTile(a, now[a.id] ?: 0.0, icon(a.kind), Modifier.weight(1f)) { onOpen(a) }
                    else Row(Modifier.weight(1f).height(if (two.size == 1) 48.dp else 84.dp).clip(RoundedCornerShape(18.dp)).border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)).clickable(role = Role.Button) { onAdd?.invoke() },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(PorchIcons.Plus, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Add account", fontWeight = FontWeight.SemiBold)
                    }
                }
                if (two.size == 1 && two[0] != null) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AccountTile(a: WalletAccount, balance: Double, icon: ImageVector, modifier: Modifier, onOpen: () -> Unit) {
    val owes = a.kind == "card" && balance < 0
    Column(modifier.height(84.dp).clip(RoundedCornerShape(18.dp)).background(colorOf(accountColor(a)).copy(alpha = if (a.archived) 0.45f else 1f)).clickable(role = Role.Button, onClickLabel = "Open ${a.name}", onClick = onOpen)
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
            Text(a.name, Modifier.padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (owes) "Owe " + symbol(a.currency) + seen(-balance) else signedSeen(symbol(a.currency), balance), color = Color.White, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
internal fun signedSeen(sign: String, v: Double) = (if (v < 0) "−" else "") + sign + seen(kotlin.math.abs(v))

/** The top of one account's page: what is in it, this month, and what you can do. */
@Composable
internal fun AccountHead(a: WalletAccount, balance: Double, earned: Double, spent: Double, month: String, icon: ImageVector, canMove: Boolean, onMove: () -> Unit, onSet: () -> Unit, onShow: (() -> Unit)? = null, onEdit: () -> Unit) {
    val sign = symbol(a.currency); val credit = a.kind == "card" && (a.creditLimit != null || balance < 0)
    val limit = a.creditLimit?.takeIf { it > 0 }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(24.dp)).background(colorOf(accountColor(a))).padding(Space.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
            Text(if (credit) "You owe" else "In it now", Modifier.weight(1f).padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
            EyeButton()
        }
        Text(if (credit) sign + seen(maxOf(0.0, -balance)) else signedSeen(sign, balance), color = Color.White, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
        if (credit && limit != null) {
            val used = (maxOf(0.0, -balance) / limit).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { used }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).clip(CircleShape), color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), drawStopIndicator = {})
            Text("$sign${seen(maxOf(0.0, cents(limit + balance)))} left of $sign${seen(limit)}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        if (credit && a.dueDay != null) Text("Pay by " + dueNext(a.dueDay, LocalDate.now()).format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), color = Color.White, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.padding(top = Space.sm)) {
            listOf("In $month" to "+$sign${seen(earned)}", "Out $month" to "−$sign${seen(spent)}").forEach { (l, v) ->
                Column(Modifier.weight(1f)) { Text(l, color = Color.White, style = MaterialTheme.typography.labelSmall); Text(v, color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
    if (!ViewAs.on) Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canMove) HeadButton(PorchIcons.Swap, if (credit) "Pay the card" else "Move money", Modifier.weight(1f), onMove)
        if (onShow != null) HeadButton(PorchIcons.Eye, "Show again", Modifier.weight(1f), onShow)
        HeadButton(PorchIcons.Check, if (credit) "Set what you owe" else "Set balance", Modifier.weight(1f), onSet)
        HeadButton(PorchIcons.Edit, "Edit", Modifier.weight(1f), onEdit)
    }
}

@Composable
private fun HeadButton(icon: ImageVector, words: String, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.heightIn(min = 68.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(20.dp)); Text(words, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }

/** Hides or shows every amount in the Wallet; stands on a coloured card. */
@Composable
internal fun EyeButton() {
    val c = LocalContext.current
    IconButton(onClick = { WalletEyes.turn(c) }, Modifier.size(40.dp)) { Icon(if (WalletEyes.closed) PorchIcons.Hide else PorchIcons.Eye, if (WalletEyes.closed) "Show amounts" else "Hide amounts", Modifier.size(20.dp), tint = Color.White) }
}

/** Tell the Wallet what is really there. */
@Composable
internal fun SetBalanceDialog(a: WalletAccount, now: Double, onDismiss: () -> Unit, onSave: (WalletAccount) -> Unit) {
    val credit = a.kind == "card" && (a.creditLimit != null || now < 0)
    var text by remember { mutableStateOf(money(if (credit) maxOf(0.0, -now) else now).replace(",", "").replace("−", "-")) }
    val v = calc(text)
    PorchDialog(onDismissRequest = onDismiss, title = { Text(if (credit) "What do you owe now?" else "How much is really in it?") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            AmountField(text, symbol(a.currency), { text = it })
            Text("The Wallet starts counting from here. It isn't counted as spent or got.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } },
        confirmButton = { DialogConfirm(onClick = { v?.let { onSave(withBalance(a, now, if (credit) -it else it)) }; onDismiss() }, enabled = v != null && kotlin.math.abs(v) < 1e12) { Text("Save") } },
        dismissButton = { DialogCancel(onClick = onDismiss) { Text("Cancel") } })
}

// ---------- the number pad ----------

/** What the amount is after pressing [key]: a digit, "000", ".", "+", "-", "×", "÷" or "back". */
internal fun padKey(text: String, key: String): String {
    val part = text.takeLastWhile { it.isDigit() || it == '.' }
    return when (key) {
        "back" -> text.dropLast(1)
        "+", "-", "×", "÷" -> if (text.isEmpty()) text else if (text.last() in "+-×÷") text.dropLast(1) + key else text + key
        "." -> if ('.' in part) text else if (part.isEmpty()) text + "0." else "$text."
        "000" -> if (part.isEmpty() || part == "0") text else if ('.' in part || part.length > 9) text else text + key
        else -> when {
            '.' in part -> if (part.substringAfter('.').length >= 2) text else text + key
            part == "0" -> text.dropLast(1) + key
            part.length >= 12 -> text
            else -> text + key
        }
    }.takeIf { it.length <= 40 } ?: text
}

@Composable
internal fun NumberPad(text: String, onText: (String) -> Unit) {
    val feel = LocalHapticFeedback.current
    val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp   // lower keys on a short phone, so the categories have room
    val key = if (tall < 700) 38.dp else if (tall < 860) 43.dp else 48.dp
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"), listOf("1", "2", "3", "-"), listOf("000", "0", ".", "+")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    val sum = k in listOf("÷", "×", "-", "+")
                    Box(Modifier.weight(1f).height(key).clip(RoundedCornerShape(14.dp)).background(if (sum) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Button) { feel.performHapticFeedback(HapticFeedbackType.KeyboardTap); onText(padKey(text, k)) }, contentAlignment = Alignment.Center) {
                        Text(if (k == "-") "−" else k, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** The amount in big, as the pad writes it; a sum shows what it makes. */
@Composable
internal fun BigAmount(text: String, sign: String, onTap: () -> Unit, onText: (String) -> Unit) {
    val v = calc(text); val sum = text.trimStart('-').any { it in "+-×÷*/" }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "Write the amount", onClick = onTap).padding(start = 16.dp, end = 4.dp).heightIn(min = 72.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(sign + grouped(text).ifEmpty { "0" }, fontSize = if (text.length > 14) 22.sp else 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                color = if (text.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            if (sum) Text(if (v == null) "Finish the sum" else "= $sign${money(v)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (text.isNotEmpty()) IconButton(onClick = { onText(padKey(text, "back")) }) { Icon(PorchIcons.Backspace, "Take the last one away") }
    }
}
/** "12500+300" as "12,500+300", easier to read while writing. */
internal fun grouped(text: String) = Regex("\\d+(\\.\\d*)?").replace(text) { m ->
    val whole = m.value.substringBefore('.')
    whole.reversed().chunked(3).joinToString(",").reversed() + m.value.drop(whole.length)
}.replace("-", "−")

// ---------- choosing a category ----------

/** Round pictures, five beside each other, the ones you use most first; the rest open with "More". */
@Composable
internal fun CategoryGrid(list: List<Cat>, chosen: String, cats: List<WalletCategory>, onNew: () -> Unit, onPick: (String) -> Unit) {
    var all by remember { mutableStateOf(false) }
    val first = if (all || list.size <= 10) list else list.take(9).let { top -> if (chosen.isBlank() || top.any { it.name.equals(chosen, true) }) top else top.take(8) + (list.firstOrNull { it.name.equals(chosen, true) }
        ?: Cat(chosen, categoryEmoji(chosen, cats), false, false, null, null)) }   // an old entry's category you've since hidden still shows
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val cells: List<Cat?> = first + null
        cells.chunked(5).forEach { row ->
            Row {
                row.forEach { c ->
                    val on = c != null && c.name.equals(chosen, true)
                    val label = c?.name ?: if (all || list.size <= 10) "New" else "More"
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { if (c != null) onPick(c.name) else if (label == "New") onNew() else all = true }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        // the chosen one gets a ring with a little room around the colour
                        Box(Modifier.size(50.dp).then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier).padding(4.dp).then(if (c == null) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                            if (c != null) WalletSign(c.emoji, categoryColor(c.name), 42.dp) else Icon(if (label == "New") PorchIcons.Plus else PorchIcons.MoreRow, null, Modifier.size(22.dp))
                        }
                        Text(label, Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelSmall, lineHeight = 13.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (on) FontWeight.Bold else null, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- the month as a calendar ----------

/** Each day with what came in and went out. Tap one to see only that day. */
@Composable
internal fun MoneyCalendar(ym: YearMonth, days: Map<Int, Pair<Double, Double>>, chosen: Int?, onPick: (Int?) -> Unit) {
    val lead = ym.atDay(1).dayOfWeek.value % 7   // Sunday first, like the Calendar
    val today = LocalDate.now().takeIf { YearMonth.from(it) == ym }?.dayOfMonth
    Column(Modifier.padding(horizontal = Space.md, vertical = 4.dp)) {
        Row { listOf("S", "M", "T", "W", "T", "F", "S").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        for (w in 0 until (lead + ym.lengthOfMonth() + 6) / 7) Row {
            for (i in 0..6) {
                val d = w * 7 + i - lead + 1
                if (d !in 1..ym.lengthOfMonth()) { Spacer(Modifier.weight(1f)); continue }
                val (got, spent) = days[d] ?: (0.0 to 0.0)
                Column(Modifier.weight(1f).height(56.dp).padding(1.dp).clip(RoundedCornerShape(12.dp)).background(if (chosen == d) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                    .clickable(onClickLabel = "Show day $d") { onPick(if (chosen == d) null else d) }.padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$d", style = MaterialTheme.typography.bodyMedium, fontWeight = if (d == today || chosen == d) FontWeight.Bold else null, color = if (d == today) WalletGreen else MaterialTheme.colorScheme.onSurface)
                    if (got > 0) Text("+" + seenShort(got), fontSize = 10.sp, lineHeight = 12.sp, color = WalletGreen, maxLines = 1, softWrap = false)
                    if (spent > 0) Text("−" + seenShort(spent), fontSize = 10.sp, lineHeight = 12.sp, color = SpendRed, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// ---------- where it went, as a ring ----------

@Composable
internal fun SpentRing(byCategory: List<Pair<String, Double>>, sign: String) {
    val parts = remember(byCategory) { sharesOf(byCategory) }
    val all = parts.sumOf { it.second }
    if (all <= 0) return
    val rest = MaterialTheme.colorScheme.outline
    fun tint(name: String) = if (name.isEmpty()) rest else categoryColor(name)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(132.dp).semantics { contentDescription = "Where it went" }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(132.dp)) {
                val thick = 20.dp.toPx(); val gap = if (parts.size > 1) 2.5f else 0f
                var from = -90f
                parts.forEach { (n, v) ->
                    val sweep = (v / all * 360).toFloat()
                    drawArc(tint(n), from + gap / 2, (sweep - gap).coerceAtLeast(0.8f), false, Offset(thick / 2, thick / 2), Size(size.width - thick, size.height - thick), style = Stroke(thick))
                    from += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(sign + seenShort(all), fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            parts.forEach { (n, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(tint(n), CircleShape))
                    Text(if (n.isEmpty()) "The rest" else n, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Math.round(v * 100 / all)}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
