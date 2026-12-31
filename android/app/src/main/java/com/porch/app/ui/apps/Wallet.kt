package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.porch.app.ui.components.Text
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

internal val WalletGreen = Color(0xFF1FA35B)
internal val SpendRed = Color(0xFFE5484D)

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
    "mobile" -> PorchIcons.Phone
    "bank" -> PorchIcons.Bank
    "card" -> PorchIcons.Card
    "savings" -> PorchIcons.Savings
    "cash" -> PorchIcons.Money
    else -> PorchIcons.Wallet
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
            e.kind == "transfer" && e.toAccountId == account.id -> b += e.toAmount ?: e.amount
        }
    }
    return Math.round(b * 100) / 100.0
}

internal fun symbol(currency: String) = when (currency) { "BDT" -> "৳"; "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "INR" -> "₹"; "SAR" -> "SAR "; "AED" -> "AED "; "MYR" -> "RM"; else -> "$currency " }
private val walletCurrencies = listOf("BDT", "USD", "EUR", "GBP", "INR", "SAR", "AED", "MYR", "SGD", "CAD", "AUD", "JPY")

/** Your money: accounts, what came in and went out, where it went, how months compare, and search. */
@Composable
fun WalletScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.accounts.open(me.id); MiniApps.entries.open(me.id); MiniApps.categories.open(me.id); MiniApps.plans.open(me.id) }
    val cats by MiniApps.categories.rows.collectAsState()
    val accounts by MiniApps.accounts.rows.collectAsState()
    val entries by MiniApps.entries.rows.collectAsState()
    val plans by MiniApps.plans.rows.collectAsState()
    var page by rememberSaveable { mutableStateOf("money") }
    var editingPlan by remember { mutableStateOf<com.porch.app.data.WalletPlan?>(null) }
    var paying by remember { mutableStateOf<com.porch.app.data.WalletPlan?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var managing by remember { mutableStateOf(false) }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var adding by remember { mutableStateOf<WalletEntry?>(null) }
    var editingAccount by remember { mutableStateOf<WalletAccount?>(null) }
    var accountFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    if (accountFilter != null && accounts.none { it.id == accountFilter }) accountFilter = null
    val ym = YearMonth.parse(month)
    // everything below is worked out once per change, not on every frame
    val live = remember(accounts) { accounts.filter { !it.archived } }
    val byId = remember(accounts) { accounts.associateBy { it.id } }
    val names = remember(accounts) { accounts.associate { it.id to it.name } }
    val now = remember(accounts, entries) { balances(accounts, entries) }
    val currencies = remember(live) { live.map { it.currency }.distinct() }
    // Money of different currencies is never added together: the month shows one at a time.
    val main = accountFilter?.let { byId[it]?.currency } ?: currencies.singleOrNull() ?: currencies.firstOrNull { it == "BDT" } ?: currencies.firstOrNull() ?: "BDT"
    val counted = remember(entries, byId, accountFilter, main) {
        entries.filter { (byId[it.accountId]?.currency ?: "BDT") == main && (accountFilter == null || it.accountId == accountFilter || it.toAccountId == accountFilter) || accountFilter != null && it.toAccountId == accountFilter }
    }
    val inMonth = remember(counted, month) { counted.filter { it.happenedOn.startsWith(month) } }
    // lent, borrowed and paid back isn't spending or earning
    val flows = remember(counted, plans) { withoutDebts(counted, plans) }
    val flowed = remember(flows, month) { flows.filter { it.happenedOn.startsWith(month) } }
    val spent = remember(flowed) { cents(flowed.filter { it.kind == "expense" }.sumOf { it.amount }) }
    val earned = remember(flowed) { cents(flowed.filter { it.kind == "income" }.sumOf { it.amount }) }
    val byCategory = remember(flowed) {
        flowed.filter { it.kind == "expense" }.groupBy { it.category.ifBlank { "Other" } }.mapValues { (_, v) -> cents(v.sumOf { it.amount }) }.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }
    if (category != null && byCategory.none { it.first == category }) category = null
    val finding = searching && query.isNotBlank()
    val shown = remember(inMonth, flowed, category, finding, query, entries) {
        (if (finding) entries.filter { entryMatches(it, query, names) } else if (category != null) flowed.filter { it.kind == "expense" && it.category.ifBlank { "Other" } == category } else inMonth)
            .sortedWith(compareByDescending<WalletEntry> { it.happenedOn }.thenByDescending { it.createdAt ?: "9" }).take(if (finding) 200 else Int.MAX_VALUE).groupBy { it.happenedOn }
    }
    fun newEntry() = WalletEntry(MiniApps.newId(), me.id, accountFilter?.takeIf { id -> live.any { it.id == id } }
        ?: entries.maxByOrNull { it.createdAt ?: "9" }?.accountId?.takeIf { id -> live.any { it.id == id } } ?: live.first().id,   // where you last added something
        "expense", 0.0, happenedOn = LocalDate.now().toString())
    LaunchedEffect(Unit) { if (MiniStart.take(MiniApp.Wallet)) { kotlinx.coroutines.delay(260); if (live.isNotEmpty()) adding = newEntry() } }
    // bills that write themselves down, once accounts and bills are both here
    LaunchedEffect(plans, accounts) {
        if (com.porch.app.data.ViewAs.on || accounts.isEmpty() || MiniApps.entries.openFor != me.id) return@LaunchedEffect
        val (due, after) = writeAutoBills(plans, accounts, LocalDate.now()) { MiniApps.entries.get(it) != null }
        if (due.isNotEmpty()) MiniApps.entries.putAll(due)
        if (after.isNotEmpty()) MiniApps.plans.putAll(after)
    }
    fun newPlan(kind: String) { editingPlan = com.porch.app.data.WalletPlan(MiniApps.newId(), me.id, kind, amount = 0.0, currency = main, repeats = if (kind == "bill") "month" else "none") }
    fun pay(p: com.porch.app.data.WalletPlan) {
        val a = accountFor(p, live, entries)
        if (a == null) { AppState.toast("Add an account in ${p.currency} first"); return }
        val today = LocalDate.now()
        paying = p
        adding = if (p.kind == "bill") billEntry(p, p.due() ?: today, a.id, today)
            else WalletEntry(MiniApps.newId(), me.id, a.id, if (p.kind == "lent") "income" else "expense", debtLeft(p, entries), category = if (p.kind == "lent") "Lent" else "Borrowed", note = p.name, happenedOn = today.toString(), planId = p.id)
    }
    /** After the entry of a bill or debt was saved. */
    fun paid(e: WalletEntry) {
        val p = paying ?: return
        if (p.kind == "bill") MiniApps.plans.put(billAfter(p))
        else if (debtLeft(p, entries.filter { it.id != e.id } + e) == 0.0) { MiniApps.plans.put(p.copy(done = true)); AppState.toast("All settled with ${p.name}") }
    }
    val budget = plans.firstOrNull { it.kind == "budget" && !it.done && it.currency == main }
    fun stopSearch() { searching = false; query = "" }
    androidx.activity.compose.BackHandler(searching) { stopSearch() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { if (searching) stopSearch() else onBack() }) { Icon(PorchIcons.Back, "Back") } },
                title = {
                    if (searching) SearchField(query, "Search your money") { query = it }
                    else Text("Wallet", fontWeight = FontWeight.Bold)
                },
                actions = {
                    if (accounts.isNotEmpty() && !searching) {
                        IconButton(onClick = { searching = true }) { Icon(PorchIcons.Search, "Search") }
                        IconButton(onClick = { managing = true }) { Icon(PorchIcons.Shapes, "Categories and budgets") }
                    }
                },
            )
        },
        floatingActionButton = {
            if (live.isNotEmpty() && !searching && page == "money") FloatingActionButton(onClick = { adding = newEntry() }) { Icon(PorchIcons.Plus, "Add money in or out") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            if (accounts.isEmpty() && com.porch.app.data.ViewAs.on) {
                item { Text("Nothing to show in their wallet.", Modifier.padding(Space.xl), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                return@LazyColumn
            }
            if (accounts.isEmpty()) {
                item { FirstAccount(onPick = { name, kind -> editingAccount = WalletAccount(MiniApps.newId(), me.id, name, kind) }) }
                return@LazyColumn
            }
            if (!searching) item(key = "pages") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 4.dp)) {
                    listOf("money" to "Money", "plans" to "Plans", "reports" to "Reports").forEachIndexed { i, (k, l) -> SegmentedButton(page == k, { page = k }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) } }
                }
            }
            if (!searching && page == "plans") {
                item(key = "plans") {
                    val spentNow = remember(entries, plans, main) { val m = YearMonth.now().toString(); cents(withoutDebts(entries, plans).filter { it.kind == "expense" && it.happenedOn.startsWith(m) && (byId[it.accountId]?.currency ?: "BDT") == main }.sumOf { it.amount }) }
                    PlansPage(plans, entries, now, cats, main, spentNow, ::newPlan, { editingPlan = it }, ::pay, MiniApps.plans::put)
                }
                return@LazyColumn
            }
            if (!searching && page == "reports") {
                item(key = "reportMonth") { MonthTitle(ym, canGoOn = ym < YearMonth.now()) { n -> month = ym.plusMonths(n.toLong()).toString(); category = null } }
                item(key = "reports") {
                    val same = remember(accounts, main, accountFilter) { accounts.filter { it.currency == main && (accountFilter == null || it.id == accountFilter) } }
                    ReportsPage(ym, flows, entries, same, cats, symbol(main)) { shareCsv(context, entries, byId) }
                }
                return@LazyColumn
            }
            if (!searching) {
                item(key = "total") {
                    // the total, by currency
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF1FA35B), Color(0xFF0E7C6B)))).padding(Space.lg),
                    ) {
                        Text("Total balance", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                        currencies.ifEmpty { listOf("BDT") }.forEach { cur ->
                            RollingMoney(symbol(cur), cents(live.filter { it.currency == cur }.sumOf { now[it.id] ?: 0.0 }))
                        }
                        Spacer(Modifier.height(Space.sm))
                        val thisMonth = ym == YearMonth.now()
                        val which = if (thisMonth) "this month" else "· " + ym.format(DateTimeFormatter.ofPattern("MMMM", java.util.Locale.ENGLISH))
                        Row {
                            Column(Modifier.weight(1f)) {
                                Text("In $which", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                                Text("+" + symbol(main) + money(earned), color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Out $which", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                                Text("−" + symbol(main) + money(spent), color = Color.White, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (budget != null && accountFilter == null && ym == YearMonth.now()) item(key = "budget") { BudgetLine(budget.amount, spent, symbol(main)) { editingPlan = budget } }
                item(key = "soon") { ComingUp(plans, cats, ::pay) { editingPlan = it } }
                item(key = "accounts") {
                    Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                        Text("Accounts", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { editingAccount = WalletAccount(MiniApps.newId(), me.id, "", "cash") }) {
                            Icon(PorchIcons.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add account")
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        accounts.filter { !it.archived || showHidden || it.id == accountFilter }.forEach { a ->
                            AccountCard(a, now[a.id] ?: 0.0, accountFilter == a.id, onPick = { accountFilter = if (accountFilter == a.id) null else a.id; category = null }) { editingAccount = a }
                        }
                    }
                    val hidden = accounts.size - live.size
                    if (hidden > 0) TextButton(onClick = { showHidden = !showHidden }, Modifier.padding(start = Space.xs)) { Text(if (showHidden) "Don't show hidden accounts" else "Show hidden accounts ($hidden)") }
                }
                item(key = "month") {
                    MonthTitle(ym, canGoOn = ym < YearMonth.now()) { n -> month = ym.plusMonths(n.toLong()).toString(); category = null }
                }
                item(key = "months") {
                    val last = remember(month) { maxOf(ym, minOf(YearMonth.now(), ym.plusMonths(5))) }
                    val bars = remember(flows, last) { spentByMonth(flows, last) }
                    if (bars.count { it.second > 0 } > 1) MonthBars(bars, ym, symbol(main)) { month = it.toString(); category = null }
                    if (ym == YearMonth.now()) remember(flows, month) { paceOf(flows, LocalDate.now()) }?.let { (a, b) -> Pace(a, b, symbol(main)) }
                }
                if (byCategory.isNotEmpty()) item(key = "where") {
                    WhereItWent(byCategory, cats, spent, symbol(main), category) { category = if (category == it) null else it }
                }
            }
            if (shown.isEmpty()) item(key = "none") {
                Text(if (finding) "Nothing found." else if (searching) "Type a note, a category, an account or an amount." else "Nothing this month yet. Tap + when you spend or get money.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Space.lg))
            }
            if (!searching && category != null) item(key = "only") {
                Row(Modifier.animateItem().padding(horizontal = Space.lg)) {
                    androidx.compose.material3.InputChip(true, { category = null }, { Text("Only ${category.orEmpty()}") }, trailingIcon = { Icon(PorchIcons.Close, "Show everything", Modifier.size(16.dp)) })
                }
            }
            if (!searching || finding) shown.forEach { (day, list) ->
                item(key = "d$day") {
                    val net = cents(list.filter { (byId[it.accountId]?.currency ?: "BDT") == main }.sumOf { if (it.kind == "income") it.amount else if (it.kind == "expense") -it.amount else 0.0 })
                    Row(Modifier.animateItem().padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = 2.dp)) {
                        Text(dayLabel(LocalDate.parse(day)), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (net != 0.0) Text((if (net >= 0) "+" else "−") + symbol(main) + money(kotlin.math.abs(net)), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(list, key = { it.id }) { e ->
                    SwipeRow(Modifier.animateItem(), onDelete = { removeEntry(e) }) { EntryRow(e, names, cats, symbol(byId[e.accountId]?.currency ?: "BDT")) { adding = e } }
                }
            }
            val others = entries.count { it.happenedOn.startsWith(month) } - inMonth.size
            if (!searching && accountFilter == null && others > 0) item(key = "others") {
                Text("$others more in another currency. Tap that account to see ${if (others == 1) "it" else "them"}.", Modifier.padding(Space.lg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    adding?.let { e -> EntrySheet(e, live.ifEmpty { accounts }, cats, entries, onDismiss = { adding = null; paying = null }, onSaved = ::paid) }
    editingPlan?.let { p -> PlanSheet(p, live, cats, entries, onDismiss = { editingPlan = null }) }
    if (managing) CategoriesSheet(me.id, cats, onDismiss = { managing = false })
    editingAccount?.let { a -> AccountSheet(a, entries, onDismiss = { editingAccount = null }) }
}

private fun removeEntry(e: WalletEntry) {
    MiniApps.entries.put(e.copy(deleted = true))
    if (!com.porch.app.data.ViewAs.on) AppState.toast("Entry deleted", "Undo") { MiniApps.entries.put(e) }
}

/** The big total; when it changes it counts to the new number instead of jumping. */
@Composable
private fun RollingMoney(sign: String, value: Double) {
    val at = remember { androidx.compose.animation.core.Animatable(1f) }
    var from by remember { mutableStateOf(value) }
    var to by remember { mutableStateOf(value) }
    LaunchedEffect(value) { if (value != to) { from = from + (to - from) * at.value; to = value; at.snapTo(0f); at.animateTo(1f, androidx.compose.animation.core.tween(450)) } }
    // while it counts only whole numbers show, so the cents don't flicker
    val now = if (at.value == 1f) to else Math.round(from + (to - from) * at.value).toDouble()
    Text((if (now < 0) "−" else "") + sign + money(kotlin.math.abs(now)), color = Color.White, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun AccountCard(a: WalletAccount, balance: Double, on: Boolean, onPick: () -> Unit, onEdit: () -> Unit) {
    val back by androidx.compose.animation.animateColorAsState(if (on) WalletGreen.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerLow, label = "account")
    Column(Modifier.width(164.dp).clip(RoundedCornerShape(18.dp)).background(back).clickable(onClickLabel = if (on) "Show every account" else "Show only ${a.name}", onClick = onPick).padding(start = 12.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(kindIcon(a.kind), null, Modifier.size(18.dp), tint = WalletGreen)
            Text(a.name, Modifier.weight(1f).padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge,
                color = if (a.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            IconButton(onClick = onEdit, Modifier.size(44.dp)) { Icon(PorchIcons.Edit, "Edit ${a.name}", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text((if (balance < 0) "−" else "") + symbol(a.currency) + money(kotlin.math.abs(balance)), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (balance < 0) SpendRed else MaterialTheme.colorScheme.onSurface)
    }
}

/** What was spent in each of six months, the open one in full colour. Tap one to open it. */
@Composable
private fun MonthBars(bars: List<Pair<YearMonth, Double>>, open: YearMonth, sign: String, onPick: (YearMonth) -> Unit) {
    val most = bars.maxOf { it.second }.coerceAtLeast(1.0)
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
        Text("Spent each month", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            bars.forEach { (m, v) ->
                val on = m == open
                val tall by androidx.compose.animation.core.animateFloatAsState((v / most).toFloat(), androidx.compose.animation.core.tween(400), label = "bar")
                val name = m.format(DateTimeFormatter.ofPattern("MMM", java.util.Locale.ENGLISH))
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Open $name") { onPick(m) }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (v > 0) shortMoney(v) else "", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.padding(top = 4.dp).height(72.dp).width(22.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().height(if (v > 0) (72.dp * tall).coerceAtLeast(3.dp) else 2.dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (v > 0) SpendRed.copy(alpha = if (on) 1f else 0.4f) else MaterialTheme.colorScheme.outlineVariant))
                    }
                    Text(name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else null,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** 950, 1.2k, 45k, 1.3m */
internal fun shortMoney(v: Double): String {
    fun one(x: Double) = java.text.DecimalFormat("0.#", java.text.DecimalFormatSymbols(java.util.Locale.ENGLISH)).format(if (x >= 10) Math.round(x).toDouble() else x)
    return when { v >= 999_500 -> one(v / 1_000_000) + "m"; v >= 1000 -> one(v / 1000) + "k"; else -> Math.round(v).toString() }
}

/** "৳400 less than by this day last month" */
@Composable
private fun Pace(now: Double, then: Double, sign: String) {
    val by = cents(now - then)
    Row(Modifier.padding(horizontal = Space.lg, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (by > 0) PorchIcons.Up else PorchIcons.Down, null, Modifier.size(18.dp), tint = if (by > 0) SpendRed else WalletGreen)
        Text(if (by == 0.0) "The same as by this day last month" else sign + money(kotlin.math.abs(by)) + (if (by > 0) " more" else " less") + " than by this day last month",
            Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Each category with its share or budget. Tap one to see only its entries. */
@Composable
private fun WhereItWent(byCategory: List<Pair<String, Double>>, cats: List<com.porch.app.data.WalletCategory>, spent: Double, sign: String, chosen: String?, onPick: (String) -> Unit) {
    val every = remember(cats) { walletCategories("expense", cats, withHidden = true) }
    val budgets = remember(every) { every.associate { it.name.lowercase() to it.budget } }
    var all by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = Space.sm)) {
        Row(Modifier.padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Text("Where it went", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            val planned = every.mapNotNull { it.budget }.sum()
            if (planned > 0) {
                val used = byCategory.filter { budgets[it.first.lowercase()] != null }.sumOf { it.second }
                val left = cents(planned - used)
                Text(if (left >= 0) sign + money(left) + " left in budgets" else sign + money(-left) + " over budget", style = MaterialTheme.typography.labelLarge, color = if (left >= 0) WalletGreen else SpendRed)
            }
        }
        (if (all) byCategory else byCategory.take(6)).forEach { (cat, amount) ->
            val budget = budgets[cat.lowercase()]
            val over = budget != null && amount > budget
            val back by androidx.compose.animation.animateColorAsState(if (chosen == cat) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent, label = "chosen")
            Column(Modifier.padding(horizontal = Space.sm).clip(RoundedCornerShape(12.dp)).background(back).clickable(onClickLabel = "Show only $cat") { onPick(cat) }.padding(horizontal = Space.sm, vertical = 7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${every.firstOrNull { it.name.equals(cat, true) }?.emoji ?: categoryEmoji(cat, cats)}  $cat", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (budget != null) sign + money(amount) + " of " + money(budget) + (if (over) "  ·  over by " + money(cents(amount - budget)) else "  ·  " + money(cents(budget - amount)) + " left")
                        else sign + money(amount) + "  ·  ${Math.round(amount * 100 / spent)}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (over) SpendRed else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (over) FontWeight.SemiBold else null)
                }
                val share by androidx.compose.animation.core.animateFloatAsState((if (budget != null) (amount / budget).coerceAtMost(1.0) else amount / spent).toFloat(), androidx.compose.animation.core.tween(450), label = "share")
                val barColor = if (budget != null && !over) WalletGreen else SpendRed
                LinearProgressIndicator(progress = { share }, Modifier.fillMaxWidth().padding(top = 5.dp).height(6.dp).clip(CircleShape),
                    color = barColor, trackColor = barColor.copy(alpha = 0.12f), drawStopIndicator = {})
            }
        }
        if (byCategory.size > 6) TextButton(onClick = { all = !all }, Modifier.padding(start = Space.xs)) { Text(if (all) "Show less" else "Show all ${byCategory.size}") }
        // budgets with nothing spent yet this month
        val unused = every.filter { !it.hidden && it.budget != null && byCategory.none { (c, _) -> c.equals(it.name, true) } }
        if (unused.isNotEmpty()) Text("Nothing spent yet on " + unused.joinToString { it.emoji + " " + it.name } + ".", Modifier.padding(horizontal = Space.lg),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FirstAccount(onPick: (String, String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(PorchIcons.Wallet, null, Modifier.size(72.dp), tint = WalletGreen)
        Spacer(Modifier.height(Space.md))
        Text("Know where your money goes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Add the places you keep money, then note what you spend and get. Other people on Porch can't see it, and it works offline.",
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
private fun EntryRow(e: WalletEntry, names: Map<String, String>, cats: List<com.porch.app.data.WalletCategory>, sign: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (e.kind == "transfer") Icon(PorchIcons.Swap, null) else Text(categoryEmoji(e.category, cats), fontSize = 20.sp)
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(if (e.kind == "transfer") "To ${names[e.toAccountId] ?: "account"}" else e.category.ifBlank { "Other" }, fontWeight = FontWeight.SemiBold)
            Text(listOfNotNull(names[e.accountId], e.note.takeIf { it.isNotBlank() }).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(when (e.kind) { "income" -> "+"; "expense" -> "−"; else -> "" } + sign + money(e.amount), fontWeight = FontWeight.Bold,
            color = when (e.kind) { "income" -> WalletGreen; "expense" -> MaterialTheme.colorScheme.onSurface; else -> MaterialTheme.colorScheme.onSurfaceVariant })
    }
}

@Composable
private fun EntrySheet(start: WalletEntry, accounts: List<WalletAccount>, cats: List<com.porch.app.data.WalletCategory>, entries: List<WalletEntry>, onDismiss: () -> Unit, onSaved: (WalletEntry) -> Unit = {}) {
    var newCategory by remember { mutableStateOf(false) }
    var e by remember { mutableStateOf(start) }
    var amount by remember { mutableStateOf(if (start.amount > 0) money(start.amount).replace(",", "") else "") }
    var picking by remember { mutableStateOf(false) }
    val exists = remember { MiniApps.entries.get(start.id) != null }
    val value = calc(amount)
    var arrives by remember { mutableStateOf(start.toAmount?.let { money(it).replace(",", "") } ?: "") }
    val currency = accounts.firstOrNull { it.id == e.accountId }?.currency ?: MiniApps.accounts.get(e.accountId)?.currency ?: "BDT"
    val targets = accounts.filter { it.id != e.accountId }.sortedByDescending { it.currency == currency }
    // one amount can't stand for two currencies: then both are written down
    val other = if (e.kind == "transfer") (accounts.firstOrNull { it.id == e.toAccountId } ?: e.toAccountId?.let { MiniApps.accounts.get(it) })?.currency?.takeIf { it != currency } else null
    val arrived = calc(arrives)
    val ok = value != null && value > 0 && value < 1e12 && (e.kind != "transfer" || e.toAccountId != null && e.toAccountId != e.accountId && (other == null || arrived != null && arrived > 0 && arrived < 1e12))
    val usual = remember(entries, e.kind) { if (exists) emptyList() else usuals(entries, e.kind, LocalDate.now(), accounts.map { it.id }.toSet()) }
    fun ready() = e.copy(amount = cents(value!!), category = if (e.kind == "transfer") "" else e.category.ifBlank { "Other" }, toAccountId = if (e.kind == "transfer") e.toAccountId else null, toAmount = if (other != null) arrived else null, note = e.note.trim())
    PorchSheet(if (exists) "Entry" else "New entry", onDismiss = onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (start.planId == null) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("expense" to "Spent", "income" to "Got", "transfer" to "Moved").forEachIndexed { i, (k, l) ->
                    SegmentedButton(e.kind == k, { if (e.kind != k) e = e.copy(kind = k, category = "", toAccountId = if (k == "transfer") targets.firstOrNull()?.id else null) },
                        SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                }
            }
            if (usual.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                usual.forEach { u -> AssistChip({ e = e.copy(category = u.category, note = u.note, accountId = u.accountId); amount = money(u.amount).replace(",", "") },
                    { Text("${categoryEmoji(u.category, cats)} ${u.note.ifBlank { u.category }.take(24)} · ${money(u.amount)}") }) }
            }
            AmountField(amount, symbol(currency), { amount = it }, big = true)
            Text(if (e.kind == "transfer") "From" else "Account", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { a -> FilterChip(e.accountId == a.id, {
                    e = e.copy(accountId = a.id, toAccountId = if (e.kind != "transfer") null else e.toAccountId?.takeIf { t -> t != a.id }
                        ?: accounts.filter { it.id != a.id }.maxByOrNull { it.currency == a.currency }?.id)
                }, { Text(a.name) }, leadingIcon = { Icon(kindIcon(a.kind), null, Modifier.size(16.dp)) }) }
            }
            if (e.kind == "transfer") {
                Text("To", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    targets.forEach { a -> FilterChip(e.toAccountId == a.id, { e = e.copy(toAccountId = a.id) }, { Text(a.name) }) }
                }
                if (other != null) AmountField(arrives, symbol(other), { arrives = it }, label = "How much arrives there?")
                if (targets.isEmpty()) Text("Add a second account to move money between them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                val list = remember(e.kind, cats) { walletCategories(e.kind, cats) }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    list.forEach { c -> FilterChip(e.category.equals(c.name, true), { e = e.copy(category = c.name) }, { Text("${c.emoji} ${c.name}") }) }
                    // an old entry's category you've since hidden or removed still shows, so it isn't lost
                    if (e.category.isNotBlank() && list.none { it.name.equals(e.category, true) })
                        FilterChip(true, {}, { Text("${categoryEmoji(e.category, cats)} ${e.category}") })
                    AssistChip({ newCategory = true }, { Text("New") }, leadingIcon = { Icon(PorchIcons.Plus, null, Modifier.size(16.dp)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(true, { picking = true }, { Text(dayLabel(LocalDate.parse(e.happenedOn))) }, leadingIcon = { Icon(PorchIcons.Calendar, null, Modifier.size(16.dp)) })
                OutlinedTextField(e.note, { e = e.copy(note = it.take(300)) }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Note (optional)") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) {
                    TextButton(onClick = { close { removeEntry(start) } }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    // the same thing once more, today
                    TextButton(enabled = ok, onClick = {
                        val again = ready().copy(id = MiniApps.newId(), planId = null, happenedOn = LocalDate.now().toString(), createdAt = null, updatedAt = null)
                        close { MiniApps.entries.put(again); if (!com.porch.app.data.ViewAs.on) AppState.toast("Added again for today", "Undo") { MiniApps.entries.put(again.copy(deleted = true)) } }
                    }) { Text("Add again") }
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { val row = ready(); close { MiniApps.entries.put(row); if (!exists) onSaved(row) } }, enabled = ok) { Text("Save") }
            }
        }
    }
    if (picking) PickDate(LocalDate.parse(e.happenedOn), allowClear = false, onDismiss = { picking = false }) { d -> if (d != null) e = e.copy(happenedOn = d.toString()); picking = false }
    if (newCategory) CategoryDialog(null, e.kind, start.profileId, cats, onDismiss = { newCategory = false }) { name -> e = e.copy(category = name); newCategory = false }
}

@Composable
private fun AccountSheet(start: WalletAccount, entries: List<WalletEntry>, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf(start) }
    var opening by remember { mutableStateOf(if (start.opening != 0.0) money(start.opening).replace(",", "") else "") }
    var confirm by remember { mutableStateOf(false) }
    val exists = remember { MiniApps.accounts.get(start.id) != null }
    val openingValue = if (opening.isBlank()) 0.0 else opening.toDoubleOrNull()
    val ok = a.name.isNotBlank() && openingValue != null
    val inside = remember(entries) { entries.filter { it.accountId == start.id || it.toAccountId == start.id } }
    PorchSheet(if (exists) "Account" else "New account", onDismiss = onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            OutlinedTextField(a.name, { a = a.copy(name = it.take(40)) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
                placeholder = { Text("Like Cash, bKash or DBBL") })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("cash" to "Cash", "mobile" to "Mobile money", "bank" to "Bank", "card" to "Card", "savings" to "Savings", "other" to "Other").forEach { (k, l) ->
                    FilterChip(a.kind == k, { a = a.copy(kind = k) }, { Text(l) }, leadingIcon = { Icon(kindIcon(k), null, Modifier.size(16.dp)) })
                }
            }
            Text("Currency", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(start.currency) + walletCurrencies).distinct().forEach { c -> FilterChip(a.currency == c, { a = a.copy(currency = c) }, { Text(c) }) }
            }
            OutlinedTextField(opening, { v -> opening = v.filter { it.isDigit() || it == '.' || it == '-' }.take(14) }, Modifier.fillMaxWidth(),
                label = { Text(if (exists) "Starting balance" else "How much is in it now?") }, prefix = { Text(symbol(a.currency) + " ") }, singleLine = true,
                supportingText = if (a.kind == "card") ({ Text("For a credit card, what you owe as a minus number, like -5000.") }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) {
                    TextButton(onClick = { close { MiniApps.accounts.put(start.copy(archived = !start.archived)) } }) { Text(if (a.archived) "Show again" else "Hide") }
                    TextButton(onClick = { confirm = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { close { MiniApps.accounts.put(a.copy(name = a.name.trim(), opening = openingValue ?: 0.0)) } }, enabled = ok) { Text("Save") }
            }
        }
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
    PorchDialog(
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
        confirmButton = { DialogConfirm(onClick = { save() }, enabled = ok) { Text("Save") } },
        dismissButton = { DialogCancel(onClick = onDismiss) { Text("Cancel") } },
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
                        Icon(PorchIcons.Edit, "Change", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Button(onClick = { adding = true }, Modifier.fillMaxWidth().padding(top = Space.sm)) {
                Icon(PorchIcons.Plus, null); Spacer(Modifier.width(6.dp)); Text("New category")
            }
        }
    }
    editing?.let { c -> CategoryDialog(c, kind, profileId, cats, onDismiss = { editing = null }) }
    if (adding) CategoryDialog(null, kind, profileId, cats, onDismiss = { adding = false })
}
