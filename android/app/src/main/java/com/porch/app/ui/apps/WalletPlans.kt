package com.porch.app.ui.apps

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.MiniApps
import com.porch.app.data.ViewAs
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletCategory
import com.porch.app.data.WalletEntry
import com.porch.app.data.WalletPlan
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// The Wallet's second and third page: bills, lent and borrowed, goals and the month's budget; and reports.

private fun signed(sign: String, v: Double) = (if (v < 0) "−" else "") + sign + seen(kotlin.math.abs(v))

/** "Today", "in 3 days", "2 days late". */
internal fun dueText(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d)) {
    0L -> "today"; 1L -> "tomorrow"; -1L -> "1 day late"
    else -> if (n < 0) "${-n} days late" else if (n < 14) "in $n days" else d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", java.util.Locale.ENGLISH))
}
internal fun repeatText(r: String) = when (r) { "week" -> "Every week"; "month" -> "Every month"; "quarter" -> "Every 3 months"; "year" -> "Every year"; else -> "Once" }

/** Bills set to write themselves down: every day that has come since, then the next day. */
internal fun writeAutoBills(plans: List<WalletPlan>, accounts: List<WalletAccount>, today: LocalDate, known: (String) -> Boolean): Pair<List<WalletEntry>, List<WalletPlan>> {
    val entries = mutableListOf<WalletEntry>(); val after = mutableListOf<WalletPlan>()
    for (start in plans) {
        val account = accounts.firstOrNull { it.id == start.accountId && it.currency == start.currency && !it.deleted } ?: continue
        if (start.kind != "bill" || !start.auto || start.done || start.deleted) continue
        var p = start; var n = 0
        while (!p.done && n++ < 60) {
            val d = p.due() ?: break
            if (d > today) break
            billEntry(p, d, account.id).let { if (!known(it.id)) entries += it }
            p = billAfter(p)
        }
        if (p != start) after += p
    }
    return entries to after
}

/** The place an entry of a plan goes: its own account, else the one used last, else the first in that currency. */
internal fun accountFor(p: WalletPlan, live: List<WalletAccount>, entries: List<WalletEntry>): WalletAccount? {
    val same = live.filter { it.currency == p.currency }
    return same.firstOrNull { it.id == p.accountId } ?: entries.filter { e -> same.any { it.id == e.accountId } }.maxByOrNull { it.createdAt ?: "9" }?.let { e -> same.first { it.id == e.accountId } } ?: same.firstOrNull()
}

/** "৳3,200 left this month, about ৳320 a day" */
@Composable
internal fun BudgetLine(budget: Double, spent: Double, sign: String, onClick: () -> Unit) {
    val (left, aDay) = budgetLeft(budget, spent, LocalDate.now())
    val color = if (left < 0) SpendRed else if (spent > budget * 0.85) Amber else WalletGreen
    Column(Modifier.padding(horizontal = Space.lg, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClickLabel = "Change the budget", onClick = onClick).padding(14.dp)) {
        Row {
            Text(if (left >= 0) "$sign${seen(left)} left this month" else "$sign${seen(-left)} over budget", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text("of $sign${seen(budget)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Bar((spent / budget).toFloat(), color)
        if (left > 0) Text("About $sign${seen(Math.floor(aDay))} a day until the month ends", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}
private val Amber = Color(0xFFD29A00)

@Composable
private fun Bar(share: Float, color: Color) = LinearProgressIndicator(progress = { share.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).clip(CircleShape), color = color, trackColor = color.copy(alpha = 0.14f), drawStopIndicator = {})

@Composable
private fun Box2(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = Space.lg, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = 6.dp), content = content)

@Composable
private fun Head(title: String, side: String = "", onAdd: (() -> Unit)? = null, add: String = "") = Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.md).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (side.isNotEmpty()) Text(side, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (onAdd != null && !ViewAs.on) TextButton(onAdd) { Icon(PorchIcons.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(add) }
}

@Composable
private fun PlanRow(emoji: String, color: Color, title: String, sub: String, amount: String, late: Boolean = false, button: String? = null, onButton: () -> Unit = {}, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        WalletSign(emoji, color, 38.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = if (late) SpendRed else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Text(amount, fontWeight = FontWeight.Bold)
        if (button != null && !ViewAs.on) FilledTonalButton(onButton, Modifier.padding(start = 10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp)) { Text(button) }
    }
}

/** Bills of the next days, on the Wallet's first page, only when there are any. */
@Composable
internal fun ComingUp(plans: List<WalletPlan>, entries: List<WalletEntry>, cats: List<WalletCategory>, onPay: (WalletPlan) -> Unit, onOpen: (WalletPlan) -> Unit) {
    val today = LocalDate.now()
    val soon = remember(plans, today) { plans.filter { (it.kind == "bill" || isDebt(it)) && !it.done && (it.due() ?: LocalDate.MAX) <= today.plusDays(7) }.sortedBy { it.nextOn } }
    if (soon.isEmpty()) return
    Head("Coming up")
    Box2 { soon.take(4).forEach { p -> if (isDebt(p)) DebtRow(p, entries, today, onPay, onOpen) else BillRow(p, cats, today, onPay, onOpen) } }
}

@Composable
private fun DebtRow(p: WalletPlan, entries: List<WalletEntry>, today: LocalDate, onPay: (WalletPlan) -> Unit, onOpen: (WalletPlan) -> Unit) {
    val left = debtLeft(p, entries); val due = p.due()
    PlanRow(p.emoji.ifBlank { if (p.kind == "lent") "🤝" else "🫴" }, if (p.kind == "lent") WalletGreen else SpendRed, p.name, listOfNotNull(if (p.kind == "lent") "Owes you" else "You owe", "of ${symbol(p.currency)}${seen(p.amount)}".takeIf { left < p.amount }, due?.let { dueText(it, today) }).joinToString(" · "),
        symbol(p.currency) + seen(left), late = due != null && due < today, button = if (p.kind == "lent") "Got back" else "Pay back", onButton = { onPay(p) }) { onOpen(p) }
}

@Composable
private fun BillRow(p: WalletPlan, cats: List<WalletCategory>, today: LocalDate, onPay: (WalletPlan) -> Unit, onOpen: (WalletPlan) -> Unit) {
    val due = p.due()
    PlanRow(p.emoji.ifBlank { categoryEmoji(p.category, cats) }, if (cardOf(p) != null) colorOf(walletColors[3]) else categoryColor(p.category.ifBlank { "Bills" }), p.name, listOfNotNull(due?.let { dueText(it, today).replaceFirstChar { c -> c.uppercase() } }, repeatText(p.repeats).takeIf { p.repeats != "none" }, "adds itself".takeIf { p.auto }).joinToString(" · "),
        (if (p.flow == "income") "+" else "") + symbol(p.currency) + seen(p.amount), late = due != null && due < today, button = if (due != null && due <= today.plusDays(7)) (if (p.flow == "income") "Got it" else if (cardOf(p) != null) "Pay" else "Paid") else null, onButton = { onPay(p) }) { onOpen(p) }
}

@Composable
internal fun PlansPage(plans: List<WalletPlan>, entries: List<WalletEntry>, now: Map<String, Double>, cats: List<WalletCategory>, main: String, spentNow: Double,
    onNew: (String) -> Unit, onOpen: (WalletPlan) -> Unit, onPay: (WalletPlan) -> Unit, onSave: (WalletPlan) -> Unit) {
    val today = LocalDate.now()
    val open = remember(plans) { plans.filter { !it.done } }
    val budgets = open.filter { it.kind == "budget" }
    Column(Modifier.padding(bottom = 24.dp)) {
        Head("Budget for the month", onAdd = if (budgets.isEmpty()) ({ onNew("budget") }) else null, add = "Set")
        val b = budgets.firstOrNull { it.currency == main }
        if (b != null) BudgetLine(b.amount, spentNow, symbol(main)) { onOpen(b) }
        else if (budgets.isEmpty()) Hint("Choose how much you want to spend in a month, and the Wallet tells you how much a day is left.")
        budgets.filter { it !== b }.forEach { Hint("${symbol(it.currency)}${seen(it.amount)} a month in ${it.currency}") { onOpen(it) } }

        val bills = open.filter { it.kind == "bill" }.sortedBy { it.nextOn ?: "9" }
        val rest = remember(bills, today) { billsUntil(bills, YearMonth.from(today).atEndOfMonth()).filter { it.first.currency == main && it.first.flow == "expense" }.sumOf { it.first.amount } }
        Head("Bills and regular money", if (rest > 0) "${symbol(main)}${seen(rest)} still to pay this month" else "", { onNew("bill") }, "Add")
        if (bills.isEmpty()) Hint("Rent, internet, subscriptions, school fees, or your salary. You get a reminder on the day.")
        else Box2 { bills.forEach { BillRow(it, cats, today, onPay, onOpen) } }

        val debts = open.filter(::isDebt).sortedWith(compareBy({ it.nextOn ?: "9" }, { it.name.lowercase() }))
        fun total(kind: String) = debts.filter { it.kind == kind && it.currency == main }.sumOf { debtLeft(it, entries) }
        val sums = remember(debts, entries, main, WalletEyes.closed) { listOfNotNull(total("lent").takeIf { it > 0 }?.let { "${symbol(main)}${seen(it)} to get" }, total("borrowed").takeIf { it > 0 }?.let { "${symbol(main)}${seen(it)} to give back" }).joinToString(" · ") }
        Head("Lent and borrowed", sums, { onNew("lent") }, "Add")
        if (debts.isEmpty()) Hint("Who owes you, and whom you owe. It isn't counted as spending.")
        else Box2 { debts.forEach { DebtRow(it, entries, today, onPay, onOpen) } }

        val goals = open.filter { it.kind == "goal" }.sortedBy { it.nextOn ?: "9" }
        Head("Saving for", onAdd = { onNew("goal") }, add = "Add")
        if (goals.isEmpty()) Hint("A phone, a trip, Eid shopping. See how far you are and what to put aside each month.")
        else Box2 { goals.forEach { p -> GoalRow(p, now, today, onOpen, onSave) } }

        val old = plans.filter { it.done }.sortedByDescending { it.updatedAt ?: "9" }
        var all by remember { mutableStateOf(false) }
        if (old.isNotEmpty()) TextButton({ all = !all }, Modifier.padding(start = Space.xs, top = Space.sm)) { Text(if (all) "Hide finished ones" else "Finished (${old.size})") }
        if (all) Box2 { old.take(50).forEach { p -> PlanRow(p.emoji.ifBlank { "✅" }, colorOf("#7A8594"), p.name, when (p.kind) { "lent" -> "Lent"; "borrowed" -> "Borrowed"; "goal" -> "Saved for"; else -> "Bill" }, symbol(p.currency) + seen(p.amount)) { onOpen(p) } } }
    }
}

@Composable
private fun Hint(text: String, onClick: (() -> Unit)? = null) = Text(text, Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = Space.lg, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun GoalRow(p: WalletPlan, now: Map<String, Double>, today: LocalDate, onOpen: (WalletPlan) -> Unit, onSave: (WalletPlan) -> Unit) {
    val saved = goalSaved(p, now); val sign = symbol(p.currency)
    val each = goalEachMonth(p, saved, today)
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(p) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WalletSign(p.emoji.ifBlank { "🎯" }, colorOf("#2F8FD8"), 38.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$sign${seen(saved)} of ${seen(p.amount)} · ${minOf(100, Math.floor(saved * 100 / p.amount).toInt())}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (saved >= p.amount) { if (!ViewAs.on) FilledTonalButton({ onSave(p.copy(done = true)) }) { Text("Done 🎉") } }
            else if (p.accountId == null && !ViewAs.on) FilledTonalButton({ adding = true }) { Text("Put aside") }
        }
        Bar((saved / p.amount).toFloat(), WalletGreen)
        if (each != null) Text("$sign${seen(Math.ceil(each))} a month to have it by ${p.due()!!.format(DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH))}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (adding) AskAmount("Put aside for ${p.name}", sign, onDismiss = { adding = false }) { onSave(p.copy(saved = cents(maxOf(0.0, p.saved + it)))); adding = false }
}

@Composable
private fun AskAmount(title: String, sign: String, onDismiss: () -> Unit, onOk: (Double) -> Unit) {
    var text by remember { mutableStateOf("") }
    val v = calc(text)
    PorchDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { AmountField(text, sign, { text = it }, "To take some out again, write it with a minus.") },
        confirmButton = { DialogConfirm({ onOk(v!!) }, enabled = v != null && v != 0.0 && kotlin.math.abs(v) < 1e12) { Text("OK") } }, dismissButton = { DialogCancel(onDismiss) { Text("Cancel") } })
}

/** An amount, or a small sum like 120+45: what it makes shows underneath. */
@Composable
internal fun AmountField(text: String, sign: String, onText: (String) -> Unit, help: String? = null, label: String? = null, big: Boolean = false, modifier: Modifier = Modifier) {
    val v = calc(text); val sum = text.trimStart('-').any { it in "+-*/×÷(" }
    Column(modifier) {
        OutlinedTextField(text, { t -> onText(t.filter { it.isDigit() || it in ".+-*/×÷()" }.take(40)) }, Modifier.fillMaxWidth(), singleLine = true, label = label?.let { { Text(it) } },
            textStyle = if (big) MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.bodyLarge,
            prefix = { Text("$sign ", style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge) },
            placeholder = { Text("0", style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge) },
            supportingText = when { sum -> ({ Text(if (v == null) "Finish the sum" else "= $sign${money(v)}") }); help != null -> ({ Text(help) }); else -> null },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        if (big) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("+", "−", "×", "÷").forEach { s ->
                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { if (text.lastOrNull()?.isDigit() == true) onText(text + (if (s == "−") "-" else s)) }, contentAlignment = Alignment.Center) { Text(s, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** Add or change a bill, a debt, a goal or the month's budget. */
@Composable
internal fun PlanSheet(start: WalletPlan, accounts: List<WalletAccount>, cats: List<WalletCategory>, entries: List<WalletEntry>, onDismiss: () -> Unit) {
    val today = LocalDate.now()
    val exists = remember { MiniApps.plans.get(start.id) != null }
    var p by remember { mutableStateOf(start) }
    var amount by remember { mutableStateOf(if (start.amount > 0) money(start.amount).replace(",", "") else "") }
    var picking by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf<String?>(null) }   // a new debt: the account the money came out of, or went into
    val value = calc(amount)
    val same = accounts.filter { it.currency == p.currency }
    val money = remember(accounts) { (listOf(start.currency) + accounts.map { it.currency }).distinct() }
    val ok = value != null && value > 0 && value < 1e12 && (p.kind == "budget" || p.name.isNotBlank()) && (p.kind != "bill" || p.nextOn != null) && (!p.auto || p.kind != "bill" || same.any { it.id == p.accountId })
    val title = when (p.kind) { "bill" -> "Bill or regular money"; "goal" -> "Saving for"; "budget" -> "Budget for the month"; else -> "Lent or borrowed" }
    PorchSheet(title, onDismiss = onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (p.kind == "bill") Pick(listOf("expense" to "I pay it", "income" to "I get it"), p.flow) { p = p.copy(flow = it, category = "") }
            if (isDebt(p) && !exists) Pick(listOf("lent" to "I lent", "borrowed" to "I borrowed"), p.kind) { p = p.copy(kind = it) }
            if (p.kind != "budget") OutlinedTextField(p.name, { p = p.copy(name = it.take(60)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(when (p.kind) { "bill" -> "What is it?"; "goal" -> "What for?"; else -> "Who?" }) },
                placeholder = { Text(when (p.kind) { "bill" -> if (p.flow == "income") "Like Salary" else "Like Rent, Internet or Netflix"; "goal" -> "Like New phone"; else -> "Their name" }) })
            AmountField(amount, symbol(p.currency), { amount = it }, label = if (p.kind == "goal") "How much do you need?" else if (p.kind == "budget") "To spend in a month" else "Amount")
            if (money.size > 1 && !exists) Pick(money.map { it to it }, p.currency) { p = p.copy(currency = it, accountId = null); from = null }
            if (p.kind == "bill") {
                Label("How often")
                Pick(listOf("month", "week", "quarter", "year", "none").map { it to repeatText(it) }, p.repeats) { p = p.copy(repeats = it) }
            }
            if (p.kind != "budget") Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when (p.kind) { "bill" -> if (p.repeats == "none") "Due" else "Next time"; "goal" -> "Have it by"; else -> "Back by" }, Modifier.weight(1f))
                FilterChip(p.nextOn != null, { picking = true }, { Text(p.due()?.let(::dayLabel) ?: "Pick a day") }, leadingIcon = { Icon(PorchIcons.Calendar, null, Modifier.size(16.dp)) })
            }
            if (p.kind == "bill") {
                Label("Category")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    walletCategories(p.flow, cats).forEach { c -> FilterChip(p.category.equals(c.name, true), { p = p.copy(category = c.name) }, { Text(c.name) }, leadingIcon = { SmallSign(c.emoji) }) }
                }
            }
            if (same.isNotEmpty() && (p.kind == "bill" || p.kind == "goal")) {
                Label(if (p.kind == "goal") "The money is kept in" else if (p.flow == "income") "Goes to" else "Paid from")
                Pick((if (p.kind == "goal") listOf("" to "I count it by hand") else listOf("" to "Ask me")) + same.map { it.id to it.name }, p.accountId ?: "") { p = p.copy(accountId = it.ifEmpty { null }, auto = p.auto && it.isNotEmpty()) }
                if (p.kind == "goal" && p.accountId != null) Text("Everything in that account counts for this goal.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isDebt(p) && !exists && same.isNotEmpty()) {
                Label(if (p.kind == "lent") "The money came out of" else "The money went into")
                Pick(listOf("" to "Don't count it") + same.map { it.id to it.name }, from ?: "") { from = it.ifEmpty { null } }
            }
            if (p.kind == "bill" && p.accountId != null) Toggle("Write it down by itself", "On the day, when you open the Wallet", p.auto) { p = p.copy(auto = it) }
            if (p.nextOn != null && p.kind != "budget" && p.kind != "goal") Toggle("Remind me", "At 9 in the morning. It never shows an amount.", p.remind) { p = p.copy(remind = it) }
            if (isDebt(p) || p.kind == "goal") OutlinedTextField(p.note, { p = p.copy(note = it.take(300)) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") })
            if (exists && (isDebt(p) || p.kind == "bill")) {
                val history = remember(entries) { entries.filter { it.planId == p.id }.sortedByDescending { it.happenedOn } }
                if (history.isNotEmpty()) Label("So far")
                history.take(12).forEach { e -> Row { Text(dayLabel(LocalDate.parse(e.happenedOn)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text((if (e.kind == "income") "+" else "−") + symbol(p.currency) + seen(e.amount), style = MaterialTheme.typography.bodyMedium) } }
            }
            // a friendly line to send, in Porch or anywhere else; the person reads and changes it first
            if (!ViewAs.on && exists && start.kind == "lent" && !start.done) TextButton({ close { com.porch.app.ui.components.ShareInto.got = com.porch.app.ui.components.Shared(askBack(start, entries), emptyList(), false) } }) {
                Icon(PorchIcons.Message, null, Modifier.size(18.dp)); Text("  Send a reminder to ${start.name}")
            }
            if (!ViewAs.on) Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) {
                    TextButton({ close { MiniApps.plans.put(start.copy(deleted = true)); AppState.toast("Deleted. What you already wrote down stays.", "Undo") { MiniApps.plans.put(start) } } }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    if (p.kind != "budget") TextButton({ close { MiniApps.plans.put(start.copy(done = !start.done)) } }) { Text(if (start.done) "Open again" else "Finished") }
                }
                Spacer(Modifier.weight(1f))
                Button({
                    // the chosen day decides on which day of the month it comes again
                    val row = p.copy(name = p.name.trim(), note = p.note.trim(), amount = value!!, day = if (p.nextOn != start.nextOn || p.day == null) p.due()?.dayOfMonth else p.day)
                    close {
                        MiniApps.plans.put(row)
                        from?.let { a -> MiniApps.entries.put(WalletEntry(MiniApps.newId(), row.profileId, a, if (row.kind == "lent") "expense" else "income", row.amount, category = if (row.kind == "lent") "Lent" else "Borrowed", note = row.name, happenedOn = today.toString(), planId = row.id)) }
                    }
                }, enabled = ok) { Text("Save") }
            }
        }
    }
    if (picking) PickDate(p.due(), allowClear = p.kind != "bill", onDismiss = { picking = false }) { d -> p = p.copy(nextOn = d?.toString()); picking = false }
}

@Composable private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)
@Composable private fun Pick(options: List<Pair<String, String>>, chosen: String, onPick: (String) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEach { (k, l) -> FilterChip(chosen == k, { onPick(k) }, { Text(l) }) }
}
@Composable private fun Toggle(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Switch) { onChange(!on) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Switch(on, onChange)
}

/** How the month went, what changed, and how everything together grew. [all] is of one currency, debts left out in [flows]. */
@Composable
internal fun ReportsPage(month: YearMonth, flows: List<WalletEntry>, all: List<WalletEntry>, accounts: List<WalletAccount>, cats: List<WalletCategory>, sign: String, onImport: () -> Unit = {}, places: @Composable () -> Unit = {}, onExport: () -> Unit) {
    val today = LocalDate.now()
    val r = remember(flows, month, today) { reportOf(flows, month, today) }
    val worth = remember(accounts, all, month) { worthByMonth(accounts, all, month) }
    Column(Modifier.padding(bottom = 24.dp)) {
        val kept = cents(r.earned - r.spent)
        Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile("Got", sign + seen(r.earned), "", Modifier.weight(1f)); Tile("Spent", sign + seen(r.spent), "$sign${seen(Math.round(r.aDay).toDouble())} a day", Modifier.weight(1f))
        }
        Row(Modifier.padding(horizontal = Space.lg, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(if (kept < 0) "More out than in" else "Kept", signed(sign, kept), if (r.earned > 0 && kept >= 0) "${Math.round(kept * 100 / r.earned)}% of what you got" else "", Modifier.weight(1f))
            Tile("Biggest", r.biggest?.let { sign + seen(it.amount) } ?: "Nothing yet", r.biggest?.let { it.note.ifBlank { it.category } } ?: "", Modifier.weight(1f))
        }
        val where = remember(flows, month) { flows.filter { it.kind == "expense" && it.happenedOn.startsWith(month.toString()) }.groupBy { it.category.ifBlank { "Other" } }.map { (k, v) -> k to cents(v.sumOf { it.amount }) }.sortedByDescending { it.second } }
        if (where.isNotEmpty()) { Head("Where it went"); Box2 { SpentRing(where, sign) }; places() }
        if (r.changes.isNotEmpty()) {
            Head("Against the month before", if (month == YearMonth.from(today)) "This month isn't over yet" else "")
            Box2 { r.changes.forEach { (c, a, b) ->
                val by = cents(a - b)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    WalletSign(categoryEmoji(c, cats), categoryColor(c), 30.dp)
                    Text(c, Modifier.weight(1f).padding(start = 10.dp))
                    Icon(if (by > 0) PorchIcons.Up else PorchIcons.Down, if (by > 0) "more" else "less", Modifier.size(18.dp), tint = if (by > 0) SpendRed else WalletGreen)
                    Text(sign + seen(kotlin.math.abs(by)) + if (by > 0) " more" else " less", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodyMedium)
                }
            } }
        }
        Head("Everything together", "At the end of each month")
        if (accounts.any { it.kind == "card" && it.creditLimit != null }) Text("What you have, less what you owe on cards.", Modifier.padding(horizontal = Space.lg).padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box2 {
            WorthLine(worth, sign)
            if (worth.size > 1) Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                listOf("The month began with" to worth[worth.size - 2].second, (if (month == YearMonth.from(today)) "Now" else "It ended with") to worth.last().second).forEach { (l, v) ->
                    Column(Modifier.weight(1f)) { Text(l, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(signed(sign, v), fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        if (!ViewAs.on) TextButton(onExport, Modifier.padding(start = Space.sm, top = Space.sm)) { Icon(PorchIcons.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save everything as a table (Excel)") }
        if (!ViewAs.on) TextButton(onImport, Modifier.padding(start = Space.sm)) { Icon(PorchIcons.FileIn, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Bring in from another app") }
    }
}

@Composable
private fun Tile(name: String, value: String, sub: String, modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).heightIn(min = 92.dp).padding(14.dp)) {
    Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** One line over twelve months; tap or slide to read a month. */
@Composable
private fun WorthLine(worth: List<Pair<YearMonth, Double>>, sign: String) {
    var at by remember(worth) { mutableStateOf(worth.lastIndex) }
    val line = MaterialTheme.colorScheme.outlineVariant; val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val low = minOf(0.0, worth.minOf { it.second }); val high = maxOf(worth.maxOf { it.second }, low + 1)
    val (m, v) = worth[at]
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(signed(sign, v), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(m.format(DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.fillMaxWidth().height(130.dp).padding(top = 12.dp)) {
            Canvas(Modifier.matchParentSize().semantics { contentDescription = worth.joinToString { (a, b) -> "$a ${seen(b)}" } }) {
                val pad = 6.dp.toPx()
                fun x(i: Int) = (i + 0.5f) * size.width / worth.size
                fun y(d: Double) = pad + ((high - d) / (high - low)).toFloat() * (size.height - 2 * pad)
                drawLine(line, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 1.dp.toPx())
                drawLine(line, Offset(x(at), 0f), Offset(x(at), size.height), 1.dp.toPx())
                val path = Path().apply { worth.forEachIndexed { i, (_, d) -> if (i == 0) moveTo(x(i), y(d)) else lineTo(x(i), y(d)) } }
                drawPath(path, WalletGreen, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(surface, 7.dp.toPx(), Offset(x(at), y(v))); drawCircle(WalletGreen, 5.dp.toPx(), Offset(x(at), y(v)))
            }
            Row(Modifier.matchParentSize()) { worth.indices.forEach { i -> Box(Modifier.weight(1f).height(130.dp).clickable(interactionSource = null, indication = null, onClickLabel = "Show ${worth[i].first}") { at = i }) } }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(worth.first().first.format(DateTimeFormatter.ofPattern("MMM yy", java.util.Locale.ENGLISH)), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(worth.last().first.format(DateTimeFormatter.ofPattern("MMM yy", java.util.Locale.ENGLISH)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun askBack(p: com.porch.app.data.WalletPlan, entries: List<WalletEntry>) = "Hi ${p.name}! A small reminder about the ${symbol(p.currency)}${money(debtLeft(p, entries))} I lent you. Whenever it suits you 😊"

/** Gives the table to another app of the person's choice; nothing is sent by Porch. */
internal fun shareCsv(c: Context, entries: List<WalletEntry>, accounts: Map<String, WalletAccount>) {
    runCatching {
        val dir = java.io.File(c.cacheDir, "updates").apply { mkdirs() }
        val file = java.io.File(dir, "porch-wallet-${LocalDate.now()}.csv").apply { writeText(walletCsv(entries, accounts)) }
        val uri = androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.updates", file)
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Save your Wallet"))
    }.onFailure { AppState.toast("Your phone couldn't open that table.") }
}
