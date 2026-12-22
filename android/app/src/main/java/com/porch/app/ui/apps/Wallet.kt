package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.MiniApps
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.ui.theme.Space
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val WalletGreen = Color(0xFF1FA35B)
private val SpendRed = Color(0xFFE5484D)

/** Categories, with an emoji so the list is quick to read. */
val expenseCategories = listOf(
    "Food" to "🍛", "Transport" to "🛺", "Bills" to "💡", "Mobile & internet" to "📶", "Shopping" to "🛍️", "Rent" to "🏠",
    "Health" to "💊", "Education" to "📚", "Family" to "👨‍👩‍👧", "Fun" to "🎉", "Gifts" to "🎁", "Charity" to "🤲", "Other" to "📦",
)
val incomeCategories = listOf("Salary" to "💼", "Business" to "🏪", "Freelance" to "💻", "Gift" to "🎁", "Tuition" to "📖", "Other" to "📦")
fun categoryEmoji(c: String) = (expenseCategories + incomeCategories).firstOrNull { it.first == c }?.second ?: "📦"

private fun kindIcon(kind: String) = when (kind) {
    "mobile" -> Icons.Outlined.PhoneAndroid
    "bank" -> Icons.Outlined.AccountBalance
    "card" -> Icons.Outlined.CreditCard
    "savings" -> Icons.Outlined.Savings
    "cash" -> Icons.Outlined.Payments
    else -> Icons.Outlined.AccountBalanceWallet
}

/** What's in an account now: what it started with, plus money in, minus money out. */
fun balance(account: WalletAccount, entries: List<WalletEntry>): Double {
    var b = account.opening
    for (e in entries) {
        if (e.deleted) continue
        when {
            e.kind == "income" && e.accountId == account.id -> b += e.amount
            e.kind == "expense" && e.accountId == account.id -> b -= e.amount
            e.kind == "transfer" && e.accountId == account.id -> b -= e.amount
            e.kind == "transfer" && e.toAccountId == account.id -> b += e.amount
        }
    }
    return Math.round(b * 100) / 100.0
}

private fun symbol(currency: String) = when (currency) { "BDT" -> "৳"; "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "INR" -> "₹"; else -> "$currency " }

/** Your money: accounts, what came in and went out, and where it went this month. */
@Composable
fun WalletScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.accounts.open(me.id); MiniApps.entries.open(me.id) }
    val accounts by MiniApps.accounts.rows.collectAsState()
    val entries by MiniApps.entries.rows.collectAsState()
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var adding by remember { mutableStateOf<WalletEntry?>(null) }
    var editingAccount by remember { mutableStateOf<WalletAccount?>(null) }
    var accountFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val ym = YearMonth.parse(month)
    val live = accounts.filter { !it.archived }
    val names = accounts.associate { it.id to it.name }
    val inMonth = entries.filter { it.happenedOn.startsWith(month) && (accountFilter == null || it.accountId == accountFilter || it.toAccountId == accountFilter) }
    val spent = inMonth.filter { it.kind == "expense" }.sumOf { it.amount }
    val earned = inMonth.filter { it.kind == "income" }.sumOf { it.amount }
    val byCategory = inMonth.filter { it.kind == "expense" }.groupBy { it.category.ifBlank { "Other" } }
        .mapValues { (_, v) -> v.sumOf { it.amount } }.entries.sortedByDescending { it.value }
    val currencies = live.map { it.currency }.distinct()
    val main = currencies.singleOrNull() ?: "BDT"

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Wallet", fontWeight = FontWeight.Bold) },
            )
        },
        floatingActionButton = {
            if (live.isNotEmpty()) FloatingActionButton(onClick = {
                adding = WalletEntry(MiniApps.newId(), me.id, accountFilter ?: live.first().id, "expense", 0.0, happenedOn = LocalDate.now().toString())
            }) { Icon(Icons.Filled.Add, "Add money in or out") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            if (accounts.isEmpty()) {
                item { FirstAccount(onPick = { name, kind -> editingAccount = WalletAccount(MiniApps.newId(), me.id, name, kind) }) }
                return@LazyColumn
            }
            item {
                // the total, by currency
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF1FA35B), Color(0xFF0E7C6B)))).padding(Space.lg),
                ) {
                    Text("Total balance", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                    currencies.ifEmpty { listOf("BDT") }.forEach { cur ->
                        val total = live.filter { it.currency == cur }.sumOf { balance(it, entries) }
                        Text(symbol(cur) + money(total), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(Space.sm))
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("In this month", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                            Text("+" + symbol(main) + money(earned), color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Out this month", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                            Text("−" + symbol(main) + money(spent), color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    accounts.filter { !it.archived || it.id == accountFilter }.forEach { a ->
                        val on = accountFilter == a.id
                        Column(
                            Modifier.width(150.dp).clip(RoundedCornerShape(18.dp))
                                .background(if (on) WalletGreen.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable(onClickLabel = "Show only ${a.name}") { accountFilter = if (on) null else a.id }.padding(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(kindIcon(a.kind), null, Modifier.size(18.dp), tint = WalletGreen)
                                Spacer(Modifier.width(6.dp))
                                Text(a.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                            }
                            Text(symbol(a.currency) + money(balance(a, entries)), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text("Edit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { editingAccount = a }.padding(top = 2.dp))
                        }
                    }
                    Column(
                        Modifier.width(110.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable { editingAccount = WalletAccount(MiniApps.newId(), me.id, "", "cash") }.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Filled.Add, null); Text("Account", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = ym.minusMonths(1).toString() }) { Icon(Icons.Filled.ChevronLeft, "Previous month") }
                    Text(ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { month = ym.plusMonths(1).toString() }, enabled = ym < YearMonth.now()) { Icon(Icons.Filled.ChevronRight, "Next month") }
                }
            }
            if (byCategory.isNotEmpty()) item {
                Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Where it went", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    byCategory.take(6).forEach { (cat, amount) ->
                        Column {
                            Row {
                                Text("${categoryEmoji(cat)}  $cat", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(symbol(main) + money(amount) + "  ·  ${(amount * 100 / spent).toInt()}%", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(progress = { (amount / spent).toFloat() }, Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).clip(CircleShape),
                                color = SpendRed, trackColor = SpendRed.copy(alpha = 0.12f), drawStopIndicator = {})
                        }
                    }
                }
            }
            if (inMonth.isEmpty()) item {
                Text("Nothing this month yet. Tap + when you spend or get money.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(Space.lg))
            }
            val days = inMonth.sortedWith(compareByDescending<WalletEntry> { it.happenedOn }.thenByDescending { it.createdAt ?: "9" }).groupBy { it.happenedOn }
            days.forEach { (day, list) ->
                item(key = "d$day") {
                    val net = list.sumOf { if (it.kind == "income") it.amount else if (it.kind == "expense") -it.amount else 0.0 }
                    Row(Modifier.padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = 2.dp)) {
                        Text(dayLabel(LocalDate.parse(day)), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text((if (net >= 0) "+" else "−") + symbol(main) + money(kotlin.math.abs(net)), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(list, key = { it.id }) { e -> EntryRow(e, names) { adding = e } }
            }
        }
    }
    adding?.let { e -> EntrySheet(e, live.ifEmpty { accounts }, onDismiss = { adding = null }) }
    editingAccount?.let { a -> AccountSheet(a, onDismiss = { editingAccount = null }) }
}

@Composable
private fun FirstAccount(onPick: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.AccountBalanceWallet, null, Modifier.size(72.dp), tint = WalletGreen)
        Spacer(Modifier.height(Space.md))
        Text("Know where your money goes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Add the places you keep money, then note what you spend and get. Only you can see it, and it works offline.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = Space.sm))
        Text("Start with:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = Space.md))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Cash" to "cash", "bKash" to "mobile", "Nagad" to "mobile", "Bank" to "bank", "Card" to "card").forEach { (n, k) ->
                FilterChip(false, { onPick(n, k) }, { Text(n) }, leadingIcon = { Icon(kindIcon(k), null, Modifier.size(16.dp)) })
            }
        }
    }
}

@Composable
private fun EntryRow(e: WalletEntry, names: Map<String, String>, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (e.kind == "transfer") Icon(Icons.Outlined.SwapHoriz, null) else Text(categoryEmoji(e.category), fontSize = 20.sp)
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(if (e.kind == "transfer") "To ${names[e.toAccountId] ?: "account"}" else e.category.ifBlank { "Other" }, fontWeight = FontWeight.SemiBold)
            Text(listOfNotNull(names[e.accountId], e.note.takeIf { it.isNotBlank() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(when (e.kind) { "income" -> "+"; "expense" -> "−"; else -> "" } + "৳" + money(e.amount), fontWeight = FontWeight.Bold,
            color = when (e.kind) { "income" -> WalletGreen; "expense" -> MaterialTheme.colorScheme.onSurface; else -> MaterialTheme.colorScheme.onSurfaceVariant })
    }
}

@Composable
private fun EntrySheet(start: WalletEntry, accounts: List<WalletAccount>, onDismiss: () -> Unit) {
    var e by remember { mutableStateOf(start) }
    var amount by remember { mutableStateOf(if (start.amount > 0) money(start.amount).replace(",", "") else "") }
    var picking by remember { mutableStateOf(false) }
    val exists = MiniApps.entries.get(start.id) != null
    val value = amount.replace(",", "").toDoubleOrNull()
    val ok = value != null && value > 0 && value < 1e12 && (e.kind != "transfer" || (e.toAccountId != null && e.toAccountId != e.accountId))
    fun save() {
        if (!ok) return
        val cat = if (e.kind == "transfer") "" else e.category.ifBlank { "Other" }
        MiniApps.entries.put(e.copy(amount = Math.round(value!! * 100) / 100.0, category = cat, toAccountId = if (e.kind == "transfer") e.toAccountId else null))
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("expense" to "Spent", "income" to "Got", "transfer" to "Moved").forEachIndexed { i, (k, l) ->
                    SegmentedButton(e.kind == k, { e = e.copy(kind = k, category = "", toAccountId = if (k == "transfer") accounts.firstOrNull { it.id != e.accountId }?.id else null) },
                        SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                }
            }
            OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' }.take(14) }, Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                prefix = { Text("৳ ", style = MaterialTheme.typography.headlineMedium) }, placeholder = { Text("0", style = MaterialTheme.typography.headlineMedium) },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text(if (e.kind == "transfer") "From" else "Account", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { a -> FilterChip(e.accountId == a.id, { e = e.copy(accountId = a.id) }, { Text(a.name) }, leadingIcon = { Icon(kindIcon(a.kind), null, Modifier.size(16.dp)) }) }
            }
            if (e.kind == "transfer") {
                Text("To", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.filter { it.id != e.accountId }.forEach { a -> FilterChip(e.toAccountId == a.id, { e = e.copy(toAccountId = a.id) }, { Text(a.name) }) }
                }
                if (accounts.size < 2) Text("Add a second account to move money between them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                val cats = if (e.kind == "income") incomeCategories else expenseCategories
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    cats.forEach { (c, emoji) -> FilterChip(e.category == c, { e = e.copy(category = c) }, { Text("$emoji $c") }) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(true, { picking = true }, { Text(dayLabel(LocalDate.parse(e.happenedOn))) })
                OutlinedTextField(e.note, { e = e.copy(note = it.take(300)) }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Note (optional)") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) TextButton(onClick = { MiniApps.entries.put(start.copy(deleted = true)); onDismiss() }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                Button(onClick = { save() }, enabled = ok) { Text("Save") }
            }
        }
    }
    if (picking) PickDate(LocalDate.parse(e.happenedOn), allowClear = false, onDismiss = { picking = false }) { d -> if (d != null) e = e.copy(happenedOn = d.toString()); picking = false }
}

@Composable
private fun AccountSheet(start: WalletAccount, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf(start) }
    var opening by remember { mutableStateOf(if (start.opening != 0.0) money(start.opening).replace(",", "") else "") }
    val exists = MiniApps.accounts.get(start.id) != null
    val openingValue = if (opening.isBlank()) 0.0 else opening.toDoubleOrNull()
    val ok = a.name.isNotBlank() && openingValue != null
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            Text(if (exists) "Account" else "New account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(a.name, { a = a.copy(name = it.take(40)) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
                placeholder = { Text("Like Cash, bKash or DBBL") })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("cash" to "Cash", "mobile" to "Mobile money", "bank" to "Bank", "card" to "Card", "savings" to "Savings", "other" to "Other").forEach { (k, l) ->
                    FilterChip(a.kind == k, { a = a.copy(kind = k) }, { Text(l) }, leadingIcon = { Icon(kindIcon(k), null, Modifier.size(16.dp)) })
                }
            }
            OutlinedTextField(opening, { v -> opening = v.filter { it.isDigit() || it == '.' || it == '-' }.take(14) }, Modifier.fillMaxWidth(),
                label = { Text(if (exists) "Starting balance" else "How much is in it now?") }, prefix = { Text("৳ ") }, singleLine = true,
                supportingText = { if (a.kind == "card") Text("For a credit card, what you owe as a minus number, like -5000.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) {
                    TextButton(onClick = { MiniApps.accounts.put(a.copy(archived = !a.archived)); onDismiss() }) { Text(if (a.archived) "Show again" else "Hide") }
                    TextButton(onClick = {
                        // the account and everything in it
                        MiniApps.entries.rows.value.filter { it.accountId == a.id || it.toAccountId == a.id }.forEach { MiniApps.entries.put(it.copy(deleted = true)) }
                        MiniApps.accounts.put(a.copy(deleted = true)); onDismiss()
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { MiniApps.accounts.put(a.copy(name = a.name.trim(), opening = openingValue ?: 0.0)); onDismiss() }, enabled = ok) { Text("Save") }
            }
        }
    }
}
