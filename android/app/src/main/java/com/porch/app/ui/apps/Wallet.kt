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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.foundation.layout.heightIn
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

/** One category as the Wallet shows it: built in or yours, with what you changed. */
data class Cat(val name: String, val emoji: String, val builtIn: Boolean, val hidden: Boolean, val budget: Double?, val row: com.porch.app.data.WalletCategory?)

/**
 * The categories for money out ("expense") or in ("income"): the built-in ones (with your emoji,
 * budget or hiding applied), then yours, with "Other" always last. [withHidden] for the manage screen.
 */
fun walletCategories(kind: String, mine: List<com.porch.app.data.WalletCategory>, withHidden: Boolean = false): List<Cat> {
    val rows = mine.filter { it.kind == kind && !it.deleted }
    val byName = rows.associateBy { it.name.trim().lowercase() }
    val builtIn = (if (kind == "income") incomeCategories else expenseCategories)
    val builtNames = builtIn.map { it.first.lowercase() }.toSet()
    val base = builtIn.filter { it.first != "Other" }.map { (n, e) ->
        val r = byName[n.lowercase()]
        Cat(n, r?.emoji?.ifBlank { null } ?: e, true, r?.hidden == true, r?.budget, r)
    }
    val own = rows.filter { it.name.trim().lowercase() !in builtNames }
        .sortedWith(compareBy<com.porch.app.data.WalletCategory> { it.position }.thenBy { it.name.lowercase() })
        .map { Cat(it.name.trim(), it.emoji.ifBlank { "🏷️" }, false, it.hidden, it.budget, it) }
    val other = byName["other"].let { r -> Cat("Other", r?.emoji?.ifBlank { null } ?: "📦", true, false, r?.budget, r) }
    return (base + own).filter { withHidden || !it.hidden } + other
}

/** The emoji for a category name, your changes and own categories included. */
fun categoryEmoji(c: String, mine: List<com.porch.app.data.WalletCategory>): String =
    (walletCategories("expense", mine, true) + walletCategories("income", mine, true)).firstOrNull { it.name.equals(c, ignoreCase = true) }?.emoji ?: categoryEmoji(c)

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

private fun symbol(currency: String) = when (currency) { "BDT" -> "৳"; "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "INR" -> "₹"; "SAR" -> "SAR "; "AED" -> "AED "; "MYR" -> "RM"; else -> "$currency " }
private val walletCurrencies = listOf("BDT", "USD", "EUR", "GBP", "INR", "SAR", "AED", "MYR", "SGD", "CAD", "AUD", "JPY")

/** Your money: accounts, what came in and went out, and where it went this month. */
@Composable
fun WalletScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.accounts.open(me.id); MiniApps.entries.open(me.id); MiniApps.categories.open(me.id) }
    val cats by MiniApps.categories.rows.collectAsState()
    var managing by remember { mutableStateOf(false) }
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
                actions = {
                    if (accounts.isNotEmpty()) IconButton(onClick = { managing = true }) { Icon(Icons.Outlined.Category, "Categories and budgets") }
                },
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
                Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    Text("Accounts", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { editingAccount = WalletAccount(MiniApps.newId(), me.id, "", "cash") }) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add account")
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
                    val budgets = walletCategories("expense", cats, withHidden = true).associate { it.name.lowercase() to it.budget }
                    var all by remember { mutableStateOf(false) }
                    (if (all) byCategory else byCategory.take(6)).forEach { (cat, amount) ->
                        val budget = budgets[cat.lowercase()]
                        val over = budget != null && amount > budget
                        Column {
                            Row {
                                Text("${categoryEmoji(cat, cats)}  $cat", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (budget != null) symbol(main) + money(amount) + " of " + money(budget) + (if (over) "  ·  over by " + money(amount - budget) else "  ·  " + money(budget - amount) + " left")
                                    else symbol(main) + money(amount) + "  ·  ${(amount * 100 / spent).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (over) SpendRed else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (over) FontWeight.SemiBold else null)
                            }
                            val share = if (budget != null) (amount / budget).coerceAtMost(1.0) else amount / spent
                            val barColor = if (budget != null && !over) WalletGreen else SpendRed
                            LinearProgressIndicator(progress = { share.toFloat() }, Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).clip(CircleShape),
                                color = barColor, trackColor = barColor.copy(alpha = 0.12f), drawStopIndicator = {})
                        }
                    }
                    if (byCategory.size > 6) TextButton(onClick = { all = !all }) { Text(if (all) "Show less" else "Show all ${byCategory.size}") }
                    // budgets with nothing spent yet this month
                    val unused = walletCategories("expense", cats).filter { it.budget != null && byCategory.none { (c, _) -> c.equals(it.name, true) } }
                    if (unused.isNotEmpty()) Text("Nothing spent yet on " + unused.joinToString { it.emoji + " " + it.name } + ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    adding?.let { e -> EntrySheet(e, live.ifEmpty { accounts }, cats, onDismiss = { adding = null }) }
    if (managing) CategoriesSheet(me.id, cats, onDismiss = { managing = false })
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
            if (e.kind == "transfer") Icon(Icons.Outlined.SwapHoriz, null) else Text(categoryEmoji(e.category, MiniApps.categories.rows.collectAsState().value), fontSize = 20.sp)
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
private fun EntrySheet(start: WalletEntry, accounts: List<WalletAccount>, cats: List<com.porch.app.data.WalletCategory>, onDismiss: () -> Unit) {
    var newCategory by remember { mutableStateOf(false) }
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
                val list = walletCategories(e.kind, cats)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    list.forEach { c -> FilterChip(e.category.equals(c.name, true), { e = e.copy(category = c.name) }, { Text("${c.emoji} ${c.name}") }) }
                    // an old entry's category you've since hidden or removed still shows, so it isn't lost
                    if (e.category.isNotBlank() && list.none { it.name.equals(e.category, true) })
                        FilterChip(true, {}, { Text("${categoryEmoji(e.category, cats)} ${e.category}") })
                    AssistChip({ newCategory = true }, { Text("New") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(16.dp)) })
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
    if (newCategory) CategoryDialog(null, e.kind, start.profileId, cats, onDismiss = { newCategory = false }) { name -> e = e.copy(category = name); newCategory = false }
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
            Text("Currency", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(a.currency) + walletCurrencies).distinct().forEach { c -> FilterChip(a.currency == c, { a = a.copy(currency = c) }, { Text(c) }) }
            }
            OutlinedTextField(opening, { v -> opening = v.filter { it.isDigit() || it == '.' || it == '-' }.take(14) }, Modifier.fillMaxWidth(),
                label = { Text(if (exists) "Starting balance" else "How much is in it now?") }, prefix = { Text(symbol(a.currency) + " ") }, singleLine = true,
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


/** The first character as a person sees it (one emoji, even one made of several parts). */
private fun firstGrapheme(text: String): String {
    val t = text.trim()
    if (t.isEmpty()) return ""
    val it = java.text.BreakIterator.getCharacterInstance()
    it.setText(t)
    val end = it.next()
    return if (end == java.text.BreakIterator.DONE) t else t.substring(0, end)
}

private val pickEmoji = listOf("🏷️", "☕", "🍔", "🚌", "⛽", "🏍️", "✈️", "🏥", "💄", "👕", "🎮", "📱", "🐄", "🌾", "🕌", "🧾", "🐟", "🍼", "🎓", "💰")

/** Add a category, or change one: emoji, name (yours only), monthly budget, hide (built-in) or delete (yours). */
@Composable
private fun CategoryDialog(cat: Cat?, kind: String, profileId: String, cats: List<com.porch.app.data.WalletCategory>, onDismiss: () -> Unit, onSaved: (String) -> Unit = {}) {
    var name by remember { mutableStateOf(cat?.name ?: "") }
    var emoji by remember { mutableStateOf(cat?.emoji ?: "🏷️") }
    var budget by remember { mutableStateOf(cat?.budget?.let { money(it).replace(",", "") } ?: "") }
    val budgetValue = budget.toDoubleOrNull()
    val taken = cat == null && walletCategories(kind, cats, withHidden = true).any { it.name.equals(name.trim(), true) }
    val ok = name.isNotBlank() && !taken && (budget.isBlank() || (budgetValue != null && budgetValue > 0 && budgetValue < 1e12))
    fun save(hidden: Boolean = cat?.hidden ?: false, deleted: Boolean = false) {
        val row = cat?.row ?: com.porch.app.data.WalletCategory(MiniApps.newId(), profileId, kind, name.trim())
        MiniApps.categories.put(row.copy(name = if (cat?.builtIn == true) cat.name else name.trim().take(40), emoji = firstGrapheme(emoji),
            hidden = hidden, budget = if (kind == "expense") budgetValue else null, deleted = deleted,
            position = row.position.takeIf { cat != null } ?: (cats.maxOfOrNull { it.position } ?: 0) + 1))
        onSaved(name.trim())
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cat == null) "New category" else cat.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(emoji, { emoji = firstGrapheme(it.takeLast(16)) }, Modifier.width(72.dp), singleLine = true, label = { Text("Icon") })
                    if (cat?.builtIn != true) OutlinedTextField(name, { name = it.take(40) }, Modifier.weight(1f), singleLine = true, label = { Text("Name") },
                        isError = taken, supportingText = { if (taken) Text("You already have this one") })
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pickEmoji.forEach { e -> Text(e, fontSize = 24.sp, modifier = Modifier.clip(CircleShape).clickable { emoji = e }.padding(4.dp)) }
                }
                if (kind == "expense") OutlinedTextField(budget, { v -> budget = v.filter { it.isDigit() || it == '.' }.take(13) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("Monthly budget (optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText = { Text("See how much is left each month.") })
                if (cat != null && cat.name != "Other") Row {
                    if (cat.builtIn) TextButton(onClick = { save(hidden = !cat.hidden) }) { Text(if (cat.hidden) "Show it again" else "Hide it") }
                    else TextButton(onClick = { save(deleted = true) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save() }, enabled = ok) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Categories and budgets: money out and money in, built-in and yours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoriesSheet(profileId: String, cats: List<com.porch.app.data.WalletCategory>, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf("expense") }
    var editing by remember { mutableStateOf<Cat?>(null) }
    var adding by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg)) {
            Text("Categories", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Add your own, hide ones you don't use, and set a monthly budget.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.sm))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("expense" to "Money out", "income" to "Money in").forEachIndexed { i, (k, l) ->
                    SegmentedButton(kind == k, { kind = k }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                }
            }
            LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = Space.sm)) {
                items(walletCategories(kind, cats, withHidden = true), key = { it.name }) { c ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { editing = c }.padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(c.emoji, fontSize = 22.sp, modifier = Modifier.width(36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = if (c.hidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            val sub = listOfNotNull(c.budget?.let { "Budget ৳" + money(it) + " a month" }, "Hidden".takeIf { c.hidden }, "Yours".takeIf { !c.builtIn })
                            if (sub.isNotEmpty()) Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Outlined.Edit, "Change", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Button(onClick = { adding = true }, Modifier.fillMaxWidth().padding(top = Space.sm)) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("New category")
            }
        }
    }
    editing?.let { c -> CategoryDialog(c, kind, profileId, cats, onDismiss = { editing = null }) }
    if (adding) CategoryDialog(null, kind, profileId, cats, onDismiss = { adding = false })
}
