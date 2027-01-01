package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.MiniApps
import com.porch.app.data.ViewAs
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletCategory
import com.porch.app.data.WalletEntry
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import java.time.LocalDate

/**
 * Writing something down, on a page of its own: the amount, what it was, and Save. The number pad is part of the page;
 * the phone's keyboard comes only for the note, and then the note and Save stand right above it while everything chosen stays in sight.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryPage(start: WalletEntry, accounts: List<WalletAccount>, cats: List<WalletCategory>, entries: List<WalletEntry>, onDismiss: () -> Unit, onSaved: (WalletEntry) -> Unit = {}) {
    var newCategory by remember { mutableStateOf(false) }
    var e by remember { mutableStateOf(start) }
    var amount by remember { mutableStateOf(if (start.amount > 0) money(start.amount).replace(",", "") else "") }
    var arrives by remember { mutableStateOf(start.toAmount?.let { money(it).replace(",", "") } ?: "") }
    var fee by remember { mutableStateOf<String?>(null) }
    var into by remember { mutableStateOf("amount") }   // which of the three the pad writes
    var picking by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val exists = remember { MiniApps.entries.get(start.id) != null }
    val value = calc(amount); val arrived = calc(arrives)
    val currency = accounts.firstOrNull { it.id == e.accountId }?.currency ?: MiniApps.accounts.get(e.accountId)?.currency ?: "BDT"
    val targets = accounts.filter { it.id != e.accountId }.sortedByDescending { it.currency == currency }
    val move = e.kind == "transfer"
    // one amount can't stand for two currencies: then both are written down
    val other = if (move) (accounts.firstOrNull { it.id == e.toAccountId } ?: e.toAccountId?.let { MiniApps.accounts.get(it) })?.currency?.takeIf { it != currency } else null
    val ok = value != null && value > 0 && value < 1e12 && (!move || e.toAccountId != null && e.toAccountId != e.accountId && (other == null || arrived != null && arrived > 0 && arrived < 1e12))
    val target = if (!move || into == "arrives" && other == null || into == "fee" && fee == null) "amount" else into
    fun write(t: String) { when (target) { "arrives" -> arrives = t; "fee" -> fee = t; else -> amount = t } }
    fun ready() = e.copy(amount = cents(value!!), category = if (move) "" else e.category.ifBlank { "Other" }, toAccountId = if (move) e.toAccountId else null, toAmount = if (other != null) arrived else null, note = e.note.trim())
    fun save() {
        if (!ok) return
        val row = ready()
        MiniApps.entries.put(row)
        if (!exists) { feeEntry(row, calc(fee.orEmpty()), MiniApps.newId(), accounts.firstOrNull { it.id == row.toAccountId }?.name.orEmpty())?.let(MiniApps.entries::put); onSaved(row) }
        onDismiss()
    }
    fun again() {
        val row = ready().copy(id = MiniApps.newId(), planId = null, happenedOn = LocalDate.now().toString(), createdAt = null, updatedAt = null)
        MiniApps.entries.put(row); onDismiss()
        if (!ViewAs.on) AppState.toast("Added again for today", "Undo") { MiniApps.entries.put(row.copy(deleted = true)) }
    }
    // the keyboard put away by hand: back to the pad
    val keyboard = WindowInsets.isImeVisible; var wasUp by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard, typing) { if (!typing) wasUp = false else if (keyboard) wasUp = true else if (wasUp) typing = false }
    val focus = LocalFocusManager.current
    fun pad() { focus.clearFocus(); typing = false }

    WalletPage({ if (typing) pad() else onDismiss() }) {
        PageTop(onDismiss, if (!exists) emptyList() else listOfNotNull(("Add again today" to ::again).takeIf { ok }, "Delete" to { removeEntry(start); onDismiss() })) {
            if (start.planId != null) PageTitle(if (exists) "Entry" else "New entry")
            else Kinds(e.kind) { k -> if (e.kind != k) { e = e.copy(kind = k, category = "", toAccountId = if (k == "transfer") targets.firstOrNull()?.id else null); into = "amount" } }
        }
        BigAmount(amount, symbol(currency), typing || target != "amount") { pad(); into = "amount" }
        if (typing) {
            Chosen(e, accounts, cats, { pad() }, { e = withAccount(e, it, accounts) }) { picking = true }
            Spacer(Modifier.weight(1f))
            NoteBar(e.note, if (move) "Add a note" else "What for?", remember(entries, e.kind, e.category, e.note) { noteIdeas(entries, e.kind, e.category, e.note, LocalDate.now()) }, ok, { e = e.copy(note = it.take(300)) }, { pad() }, ::save)
        } else {
            val usual = remember(entries, e.kind) { if (exists) emptyList() else usuals(entries, e.kind, LocalDate.now(), accounts.map { it.id }.toSet()) }
            // the same place for what you add often and for what a sum makes, so nothing below moves
            Box(Modifier.fillMaxWidth().height(42.dp), contentAlignment = Alignment.Center) {
                if (amount.trimStart('-').any { it in "+-×÷*/" }) Text(if (value == null) "Finish the sum" else "= ${symbol(currency)}${money(value)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (amount.isEmpty() && usual.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    usual.forEach { u -> Idea("${u.note.ifBlank { u.category }.take(24)} · ${money(u.amount)}") { e = e.copy(category = u.category, note = u.note, accountId = u.accountId); amount = money(u.amount).replace(",", "") } }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.md, vertical = 4.dp)) {
                if (move) MoveRows(e, accounts, targets, { e = it }, other?.let { "How much arrives there" to symbol(it) + grouped(arrives).ifEmpty { "0" } }, fee?.let { symbol(currency) + grouped(it).ifEmpty { "0" } }, target, exists) { if (it == "fee" && fee == null) fee = ""; into = it }
                else {
                    val list = remember(e.kind, cats) {
                        val every = walletCategories(e.kind, cats); val byName = every.associateBy { it.name }
                        usedFirst(every.map { it.name }, entries, e.kind, LocalDate.now()).mapNotNull { byName[it] }
                    }
                    CategoryGrid(list, e.category, cats, { newCategory = true }) { e = e.copy(category = it) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!move) AccountPill(e.accountId, accounts) { e = withAccount(e, it, accounts) }
                DayPill(e.happenedOn) { picking = true }
                Pill(e.note.ifBlank { "Note" }, Modifier.weight(1f), dim = e.note.isBlank(), onClick = { typing = true }) { Icon(PorchIcons.Edit, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            NumberPad(when (target) { "arrives" -> arrives; "fee" -> fee.orEmpty(); else -> amount }, ::write)
            BigSave(ok) { save() }
        }
    }
    if (picking) PickDate(LocalDate.parse(e.happenedOn), allowClear = false, onDismiss = { picking = false }) { d -> if (d != null) e = e.copy(happenedOn = d.toString()); picking = false }
    if (newCategory) CategoryDialog(null, e.kind, start.profileId, cats, onDismiss = { newCategory = false }) { name -> e = e.copy(category = name); newCategory = false }
}

/** Another account; a move never goes into the account it comes from. */
private fun withAccount(e: WalletEntry, id: String, accounts: List<WalletAccount>) = e.copy(accountId = id, toAccountId = if (e.kind != "transfer") null else e.toAccountId?.takeIf { it != id }
    ?: accounts.filter { it.id != id }.maxByOrNull { a -> a.currency == accounts.firstOrNull { it.id == id }?.currency }?.id)

@Composable
private fun RowScope.Kinds(chosen: String, onPick: (String) -> Unit) = Row(Modifier.weight(1f).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(4.dp)) {
    listOf("expense" to "Spent", "income" to "Got", "transfer" to "Moved").forEach { (k, l) ->
        Box(Modifier.weight(1f).height(38.dp).clip(CircleShape).background(if (chosen == k) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent).selectable(chosen == k, role = Role.Tab) { onPick(k) }, contentAlignment = Alignment.Center) {
            Text(l, fontWeight = FontWeight.SemiBold, color = if (chosen == k) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AccountPill(id: String, accounts: List<WalletAccount>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val a = accounts.firstOrNull { it.id == id } ?: MiniApps.accounts.get(id)
    Box {
        Pill(a?.name ?: "Account", onClick = { open = true }) { if (a != null) AccountSign(a, 24.dp) else Icon(PorchIcons.Wallet, null, Modifier.size(18.dp)) }
        DropdownMenu(open, { open = false }) { AccountItems(accounts, id) { open = false; onPick(it) } }
    }
}

@Composable
private fun DayPill(day: String, onClick: () -> Unit) = Pill(dayLabel(LocalDate.parse(day)), onClick = onClick) { Icon(PorchIcons.Calendar, null, Modifier.size(18.dp)) }

/** While a note is written: what was chosen, small, each still there to change. */
@Composable
private fun Chosen(e: WalletEntry, accounts: List<WalletAccount>, cats: List<WalletCategory>, onCategory: () -> Unit, onAccount: (String) -> Unit, onDay: () -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (e.kind != "transfer") Pill(e.category.ifBlank { "Category" }, dim = e.category.isBlank(), onClick = onCategory) { if (e.category.isBlank()) Icon(PorchIcons.Shapes, null, Modifier.size(18.dp)) else WalletSign(categoryEmoji(e.category, cats), categoryColor(e.category), 26.dp) }
    AccountPill(e.accountId, accounts, onAccount)
    DayPill(e.happenedOn, onDay)
}

@Composable
private fun Idea(words: String, onClick: () -> Unit) = Box(Modifier.height(36.dp).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
    Text(words, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/** The note with Save beside it, standing on the keyboard; what you wrote before for the same thing is one tap away. */
@Composable
private fun NoteBar(note: String, hint: String, ideas: List<String>, ok: Boolean, onNote: (String) -> Unit, onDone: () -> Unit, onSave: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    if (ideas.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) { ideas.forEach { Idea(it) { onNote(it) } } }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        var words by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(note, androidx.compose.ui.text.TextRange(note.length))) }
        if (words.text != note) words = androidx.compose.ui.text.input.TextFieldValue(note, androidx.compose.ui.text.TextRange(note.length))
        Box(Modifier.weight(1f).height(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(words, { v -> val cut = if (v.text.length > 300) v.copy(v.text.take(300)) else v; words = cut; onNote(cut.text) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Note" }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { onDone() })
            if (note.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onSave, Modifier.height(52.dp), enabled = ok) { Text("Save", fontWeight = FontWeight.Bold) }
    }
}

/** From one account to another, what arrives when it is another currency, and a fee when it cost something. */
@Composable
private fun MoveRows(e: WalletEntry, accounts: List<WalletAccount>, targets: List<WalletAccount>, onChange: (WalletEntry) -> Unit, arrives: Pair<String, String>?, fee: String?, target: String, exists: Boolean, onWrite: (String) -> Unit) = Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SidePick("From", accounts, e.accountId, Modifier.weight(1f)) { onChange(withAccount(e, it, accounts)) }
        Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        SidePick("To", targets, e.toAccountId, Modifier.weight(1f)) { onChange(e.copy(toAccountId = it)) }
    }
    if (targets.isEmpty()) Text("Add a second account to move money between them.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (arrives != null) PadRow(arrives.first, arrives.second, target == "arrives") { onWrite("arrives") }
    if (fee != null) PadRow("Fee", fee, target == "fee") { onWrite("fee") }
    else if (!exists && targets.isNotEmpty()) TextButton({ onWrite("fee") }) { Icon(PorchIcons.Plus, null, Modifier.size(16.dp)); Text("Add a fee", Modifier.padding(start = 6.dp)) }
}

/** One side of a move; tap it for the others. */
@Composable
private fun SidePick(word: String, list: List<WalletAccount>, id: String?, modifier: Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val a = list.firstOrNull { it.id == id } ?: id?.let { MiniApps.accounts.get(it) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().height(66.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(enabled = list.isNotEmpty(), role = Role.Button) { open = true }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (a != null) AccountSign(a, 30.dp)
            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Text(word, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(a?.name ?: "Choose", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DropdownMenu(open, { open = false }) { AccountItems(list, id) { open = false; onPick(it) } }
    }
}
@Composable
private fun AccountItems(list: List<WalletAccount>, id: String?, onPick: (String) -> Unit) = list.forEach { x -> DropdownMenuItem({ Text(x.name) }, { onPick(x.id) }, leadingIcon = { AccountSign(x, 28.dp) }, trailingIcon = { if (x.id == id) Icon(PorchIcons.Check, "Chosen", Modifier.size(18.dp)) }) }

/** Another amount the pad can write; the one it writes now has a ring. */
@Composable
private fun PadRow(words: String, amount: String, on: Boolean, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(2.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(words, Modifier.weight(1f)); Text(amount, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
