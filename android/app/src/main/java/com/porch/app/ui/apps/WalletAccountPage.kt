package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.data.MiniApps
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

private val accountKinds = listOf("cash" to "Cash", "mobile" to "Mobile money", "bank" to "Bank", "card" to "Card", "savings" to "Savings", "other" to "Other")

/** Where money can be: what it is called, its kind and its colour. Choosing one sets all three, so nothing ends up with a wrong sign. */
private class MoneyPlace(val name: String, val kind: String, val color: String = "", val named: Boolean = true)
private val places = listOf(
    MoneyPlace("Cash", "cash"), MoneyPlace("bKash", "mobile"), MoneyPlace("Nagad", "mobile", walletColors[4]), MoneyPlace("Rocket", "mobile", walletColors[3]),
    MoneyPlace("Bank", "bank", named = false), MoneyPlace("Card", "card", named = false), MoneyPlace("Savings", "savings", walletColors[5]), MoneyPlace("Other", "other", named = false),
)

/** The colour a place gets by itself, so Nagad and bKash don't look the same. */
internal fun placeColor(name: String) = places.firstOrNull { it.name == name }?.color.orEmpty()

/** A new account (first what it is, then its name and amount) or changing one. */
@Composable
internal fun AccountPage(start: WalletAccount, entries: List<WalletEntry>, onDismiss: () -> Unit) {
    val exists = remember { MiniApps.accounts.get(start.id) != null }
    var from by remember { mutableStateOf(start) }
    var chosen by remember { mutableStateOf(exists) }
    WalletPage({ if (chosen && !exists) chosen = false else onDismiss() }) {
        if (!chosen) {
            PageTop(onDismiss) { PageTitle("New account") }
            Text("What is it?", Modifier.padding(start = 20.dp, top = Space.md, bottom = Space.md), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                places.chunked(2).forEach { two -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { two.forEach { p ->
                    Row(Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(role = Role.Button) {
                        from = start.copy(name = if (p.named) p.name else "", kind = p.kind, color = p.color); chosen = true
                    }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        KindSign(p.kind, colorOf(accountColor(WalletAccount("", "", p.name, p.kind, color = p.color))), 38.dp)
                        Text(p.name, Modifier.padding(start = 12.dp), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                } } }
            }
        } else AccountFields(from, exists, entries, onDismiss)
    }
}

@Composable
internal fun ColumnScope.AccountFields(start: WalletAccount, exists: Boolean, entries: List<WalletEntry>, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf(start) }
    val now = remember { if (exists) cents(balance(start, entries)) else 0.0 }
    val owes = start.kind == "card" && (start.creditLimit != null || now < 0)   // a credit card: what you owe is written as it is, and kept as a minus
    var amount by remember { mutableStateOf(if (!exists) "" else money(if (owes) -now else now).replace(",", "").replace("−", "-").let { if (it == "-0") "0" else it }) }
    var credit by remember { mutableStateOf(owes || !exists) }
    var limit by remember { mutableStateOf(start.creditLimit?.takeIf { it > 0 }?.let { money(it).replace(",", "") } ?: "") }
    var due by remember { mutableStateOf(start.dueDay?.toString() ?: "") }
    var confirm by remember { mutableStateOf(false) }
    val card = a.kind == "card" && credit
    val typed = if (amount.isBlank()) 0.0 else amount.toDoubleOrNull()
    val real = typed?.let { if (card && it != 0.0) -it else it }
    val limitValue = if (limit.isBlank()) 0.0 else limit.toDoubleOrNull(); val dueValue = due.toIntOrNull()
    val ok = a.name.isNotBlank() && real != null && kotlin.math.abs(real) < 1e12 && (!card || limitValue != null && limitValue < 1e12 && (due.isBlank() || dueValue in 1..31))
    val inside = remember(entries) { entries.filter { it.accountId == start.id || it.toAccountId == start.id } }
    val name = remember { FocusRequester() }; val sum = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!exists) runCatching { (if (start.name.isBlank()) name else sum).requestFocus() } }
    PageTop(onDismiss, if (!exists) emptyList() else listOf(
        (if (start.archived) "Show again" else "Hide it") to { MiniApps.accounts.put(start.copy(archived = !start.archived)); onDismiss() },
        "Delete" to { confirm = true },
    )) { PageTitle(if (exists) "Edit account" else "New account") }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        KindButton(a, Modifier.align(Alignment.CenterHorizontally)) { a = a.copy(kind = it) }
        OutlinedTextField(a.name, { a = a.copy(name = it.take(40)) }, Modifier.fillMaxWidth().focusRequester(name), label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(16.dp),
            placeholder = { Text(when (a.kind) { "bank" -> "Like City Bank"; "card" -> "Like Visa"; else -> "Like Cash or bKash" }) })
        if (a.kind == "card") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(credit, { credit = true }, { Text("Credit card") }); FilterChip(!credit, { credit = false }, { Text("Debit card") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' || it == '-' }.take(14) }, Modifier.weight(1f).focusRequester(sum), singleLine = true, shape = RoundedCornerShape(16.dp),
                label = { Text(if (card) "What do you owe now?" else "How much is in it now?") }, prefix = { Text(symbol(a.currency) + " ") }, placeholder = { Text("0") }, isError = typed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            CurrencyButton(a.currency, start.currency) { a = a.copy(currency = it) }
        }
        if (card) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(limit, { v -> limit = v.filter { it.isDigit() || it == '.' }.take(13) }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(16.dp), label = { Text("Limit") }, prefix = { Text(symbol(a.currency) + " ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(due, { v -> due = v.filter { it.isDigit() }.take(2) }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(16.dp), label = { Text("Pay by day") }, placeholder = { Text("Like 15") }, isError = due.isNotBlank() && dueValue !in 1..31, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        ColorRow(accountColor(a)) { a = a.copy(color = it) }
    }
    BigSave(ok) {
        // another amount only changes what it started with, so nothing counts as spent or got
        MiniApps.accounts.put(withBalance(a, now, real ?: 0.0).copy(name = a.name.trim(), creditLimit = if (card) limitValue ?: 0.0 else null, dueDay = if (card) dueValue else null))
        onDismiss()
    }
    if (confirm) PorchDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete ${start.name}?") },
        text = { Text(if (inside.isEmpty()) "It goes from all your devices." else "Its ${if (inside.size == 1) "1 entry goes" else "${inside.size} entries go"} too, from all your devices. To keep them, hide the account instead.") },
        confirmButton = { DialogConfirm(danger = true, onClick = {
            MiniApps.entries.putAll(inside.map { it.copy(deleted = true) }); MiniApps.accounts.put(start.copy(deleted = true)); confirm = false; onDismiss()
        }) { Text("Delete") } },
        dismissButton = { DialogCancel(onClick = { confirm = false }) { Text("Cancel") } },
    )
}

/** The account's sign, as it will look; tap it to say it is something else. */
@Composable
private fun KindButton(a: WalletAccount, modifier: Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = "Change what it is") { open = true }.padding(horizontal = 16.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            KindSign(a.kind, colorOf(accountColor(a)), 60.dp)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(accountKinds.firstOrNull { it.first == a.kind }?.second ?: "Other", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center); Icon(PorchIcons.Down, null, Modifier.padding(start = 2.dp).size(18.dp)) }
        }
        DropdownMenu(open, { open = false }) { accountKinds.forEach { (k, words) -> DropdownMenuItem({ Text(words) }, { onPick(k); open = false }, leadingIcon = { Icon(kindIcon(k), null, Modifier.size(20.dp)) }, trailingIcon = { if (k == a.kind) Icon(PorchIcons.Check, "Chosen", Modifier.size(18.dp)) }) } }
    }
}

/** All eight beside each other. */
@Composable
private fun ColorRow(chosen: String, onPick: (String) -> Unit) = Row(Modifier.fillMaxWidth()) {
    walletColors.forEachIndexed { i, c ->
        Box(Modifier.weight(1f).height(48.dp).selectable(c == chosen, interactionSource = null, indication = null, role = Role.RadioButton) { onPick(c) }, contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 40.dp).fillMaxWidth().aspectRatio(1f).border(2.dp, if (c == chosen) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape).padding(5.dp).background(colorOf(c), CircleShape), contentAlignment = Alignment.Center) {
                if (c == chosen) Icon(PorchIcons.Check, "Colour ${i + 1}", Modifier.size(16.dp), tint = Color.White) else Icon(PorchIcons.Check, "Colour ${i + 1}", Modifier.size(16.dp), tint = Color.Transparent)
            }
        }
    }
}

@Composable
private fun CurrencyButton(chosen: String, own: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 8.dp)) {
        Row(Modifier.height(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClickLabel = "Change the currency") { open = true }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(chosen, fontWeight = FontWeight.SemiBold); Spacer(Modifier.width(4.dp)); Icon(PorchIcons.Down, null, Modifier.size(18.dp))
        }
        DropdownMenu(open, { open = false }) {
            (listOf(own) + walletCurrencies).distinct().forEach { c -> DropdownMenuItem({ Text(c) }, { onPick(c); open = false }, trailingIcon = { if (c == chosen) Icon(PorchIcons.Check, "Chosen", Modifier.size(18.dp)) }) }
        }
    }
}

/** A month without entries: words, and the way to the last month that has some. */
@Composable
internal fun EmptyMonth(words: String, earlier: java.time.YearMonth?, onGo: (java.time.YearMonth) -> Unit) = Column(Modifier.fillMaxWidth().padding(Space.lg), horizontalAlignment = Alignment.Start) {
    Text(words, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (earlier != null) com.porch.app.ui.components.ProfileButton("See " + earlier.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH)), { onGo(earlier) }, Modifier.padding(top = Space.md))
}
