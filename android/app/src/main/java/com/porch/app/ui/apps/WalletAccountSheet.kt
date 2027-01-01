package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.MiniApps
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

private val accountKinds = listOf("cash" to "Cash", "mobile" to "Mobile money", "bank" to "Bank", "card" to "Card", "savings" to "Savings", "other" to "Other")

/** An account: how it will look on top, and every choice in sight without sliding (the owner's wish). */
@Composable
internal fun AccountSheet(start: WalletAccount, entries: List<WalletEntry>, onDismiss: () -> Unit) {
    val exists = remember { MiniApps.accounts.get(start.id) != null }
    PorchSheet(if (exists) "Edit account" else "New account", onDismiss = onDismiss) { close -> AccountFields(start, exists, entries, close, onDismiss) }
}

@Composable
internal fun AccountFields(start: WalletAccount, exists: Boolean, entries: List<WalletEntry>, close: (() -> Unit) -> Unit, onGone: () -> Unit = {}) {
    var a by remember { mutableStateOf(start) }
    val now = remember { if (exists) cents(balance(start, entries)) else 0.0 }
    val owes = start.kind == "card" && (start.creditLimit != null || now < 0)   // a credit card: what you owe is written as it is, and kept as a minus
    var amount by remember { mutableStateOf(if (!exists) "" else money(if (owes) -now else now).replace(",", "").replace("−", "-").let { if (it == "-0") "0" else it }) }
    var credit by remember { mutableStateOf(owes || !exists) }
    var limit by remember { mutableStateOf(start.creditLimit?.takeIf { it > 0 }?.let { money(it).replace(",", "") } ?: "") }
    var due by remember { mutableStateOf(start.dueDay?.toString() ?: "") }
    var confirm by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(exists) }   // the kind was chosen by hand; before that the name says it ("DBBL Bank")
    val card = a.kind == "card" && credit
    val typed = if (amount.isBlank()) 0.0 else amount.toDoubleOrNull()
    val real = typed?.let { if (card && it != 0.0) -it else it }
    val limitValue = if (limit.isBlank()) 0.0 else limit.toDoubleOrNull(); val dueValue = due.toIntOrNull()
    val ok = a.name.isNotBlank() && real != null && kotlin.math.abs(real) < 1e12 && (!card || limitValue != null && limitValue < 1e12 && (due.isBlank() || dueValue in 1..31))
    val inside = remember(entries) { entries.filter { it.accountId == start.id || it.toAccountId == start.id } }
    Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // how it will stand in the Wallet
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colorOf(accountColor(a))).padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(kindIcon(a.kind), null, Modifier.size(22.dp), tint = Color.White)
            Text(a.name.ifBlank { "Your account" }, Modifier.weight(1f).padding(horizontal = 10.dp), color = Color.White.copy(alpha = if (a.name.isBlank()) 0.7f else 1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (card && (real ?: 0.0) < 0) "Owe " + symbol(a.currency) + seen(-real!!) else signedSeen(symbol(a.currency), real ?: 0.0)), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
        OutlinedTextField(a.name, { n ->
            val kind = accountKind(n).takeIf { !picked && it != "other" } ?: a.kind
            a = a.copy(name = n.take(40), kind = kind)
        }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true, placeholder = { Text("Like Cash, bKash or DBBL") })
        KindGrid(a.kind) { a = a.copy(kind = it); picked = true }
        if (a.kind == "card") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(credit, { credit = true }, { Text("Credit card") }); FilterChip(!credit, { credit = false }, { Text("Debit card") })
        }
        ColorRow(accountColor(a)) { a = a.copy(color = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' || it == '-' }.take(14) }, Modifier.weight(1f), singleLine = true,
                label = { Text(if (card) "You owe now" else "In it now") }, prefix = { Text(symbol(a.currency) + " ") }, placeholder = { Text("0") }, isError = typed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            CurrencyButton(a.currency, start.currency) { a = a.copy(currency = it) }
        }
        if (card) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(limit, { v -> limit = v.filter { it.isDigit() || it == '.' }.take(13) }, Modifier.weight(1f), singleLine = true, label = { Text("Limit") }, prefix = { Text(symbol(a.currency) + " ") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(due, { v -> due = v.filter { it.isDigit() }.take(2) }, Modifier.weight(1f), singleLine = true, label = { Text("Pay by day") }, placeholder = { Text("Like 15") }, isError = due.isNotBlank() && dueValue !in 1..31, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (exists) {
                TextButton(onClick = { close { MiniApps.accounts.put(start.copy(archived = !start.archived)) } }) { Text(if (a.archived) "Show again" else "Hide") }
                TextButton(onClick = { confirm = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { close {
                // another amount only changes what it started with, so nothing counts as spent or got
                MiniApps.accounts.put(withBalance(a, now, real ?: 0.0).copy(name = a.name.trim(), creditLimit = if (card) limitValue ?: 0.0 else null, dueDay = if (card) dueValue else null))
            } }, enabled = ok) { Text("Save") }
        }
    }
    if (confirm) PorchDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete ${start.name}?") },
        text = { Text(if (inside.isEmpty()) "It goes from all your devices." else "Its ${if (inside.size == 1) "1 entry goes" else "${inside.size} entries go"} too, from all your devices. To keep them, hide the account instead.") },
        confirmButton = { DialogConfirm(danger = true, onClick = {
            MiniApps.entries.putAll(inside.map { it.copy(deleted = true) }); MiniApps.accounts.put(start.copy(deleted = true)); confirm = false; onGone()
        }) { Text("Delete") } },
        dismissButton = { DialogCancel(onClick = { confirm = false }) { Text("Cancel") } },
    )
}

@Composable
private fun KindGrid(chosen: String, onPick: (String) -> Unit) {
    val line = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        accountKinds.chunked(3).forEach { three ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                three.forEach { (kind, words) ->
                    val on = kind == chosen
                    Column(
                        Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp)).background(if (on) line.surfaceContainerHighest else line.surfaceContainerLow)
                            .border(1.5.dp, if (on) line.onSurface else Color.Transparent, RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { onPick(kind) }.padding(horizontal = 4.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(kindIcon(kind), null, Modifier.size(20.dp), tint = if (on) line.onSurface else line.onSurfaceVariant)
                        Text(words, style = MaterialTheme.typography.labelMedium, color = if (on) line.onSurface else line.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** All eight beside each other. */
@Composable
private fun ColorRow(chosen: String, onPick: (String) -> Unit) = Row(Modifier.fillMaxWidth()) {
    walletColors.forEachIndexed { i, c ->
        Box(Modifier.weight(1f).height(48.dp).selectable(c == chosen, interactionSource = null, indication = null, role = Role.RadioButton) { onPick(c) }, contentAlignment = Alignment.Center) {
            Box(Modifier.padding(horizontal = 3.dp).widthIn(max = 40.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(colorOf(c)), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Check, "Colour ${i + 1}", Modifier.size(20.dp), tint = if (c == chosen) Color.White else Color.Transparent)
            }
        }
    }
}

@Composable
private fun CurrencyButton(chosen: String, own: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(top = 8.dp)) {
        Row(Modifier.height(56.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClickLabel = "Change the currency") { open = true }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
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
