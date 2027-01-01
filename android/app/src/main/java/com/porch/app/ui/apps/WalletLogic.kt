package com.porch.app.ui.apps

import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.data.WalletPlan
import java.time.LocalDate
import java.time.YearMonth

// The Wallet's sums, without drawing anything. The website counts the same (src/lib/apps/wallet.js).

internal fun cents(v: Double) = Math.round(v * 100) / 100.0

/** What's in every account now, in one walk through the entries. */
internal fun balances(accounts: List<WalletAccount>, entries: List<WalletEntry>): Map<String, Double> {
    val sums = HashMap<String, Double>()
    accounts.forEach { sums[it.id] = it.opening }
    fun add(id: String?, by: Double) { if (id != null) sums[id]?.let { sums[id] = it + by } }
    for (e in entries) {
        if (e.deleted) continue
        when (e.kind) { "income" -> add(e.accountId, e.amount); "expense" -> add(e.accountId, -e.amount); "transfer" -> { add(e.accountId, -e.amount); add(e.toAccountId, e.toAmount ?: e.amount) } }
    }
    return sums.mapValues { cents(it.value) }
}

/** What was spent in each of the [n] months up to [last], oldest first. */
internal fun spentByMonth(entries: List<WalletEntry>, last: YearMonth, n: Int = 6): List<Pair<YearMonth, Double>> {
    val sums = HashMap<String, Double>()
    for (e in entries) if (e.kind == "expense") sums.merge(e.happenedOn.take(7), e.amount, Double::plus)
    return (n - 1 downTo 0).map { last.minusMonths(it.toLong()) }.map { it to cents(sums[it.toString()] ?: 0.0) }
}

/** Spent this month up to today against the month before up to the same day: (now, then). Null when there is nothing to compare. */
internal fun paceOf(entries: List<WalletEntry>, today: LocalDate): Pair<Double, Double>? {
    val month = YearMonth.from(today); val before = month.minusMonths(1)
    val until = before.atDay(minOf(today.dayOfMonth, before.lengthOfMonth())).toString()
    fun sum(m: YearMonth, to: String) = cents(entries.filter { it.kind == "expense" && it.happenedOn.startsWith(m.toString()) && it.happenedOn <= to }.sumOf { it.amount })
    val then = sum(before, until)
    return if (then == 0.0) null else sum(month, today.toString()) to then
}

/** The last month before [month] with something in it (in one account, when one is open). */
internal fun monthBefore(entries: List<WalletEntry>, month: YearMonth, account: String? = null): YearMonth? =
    entries.filter { !it.deleted && (account == null || it.accountId == account || it.toAccountId == account) && it.happenedOn < "$month-01" }.maxOfOrNull { it.happenedOn }?.let { YearMonth.parse(it.take(7)) }

/** What you add again and again (the same thing for the same amount, twice or more lately), most often first. */
internal fun usuals(entries: List<WalletEntry>, kind: String, today: LocalDate, accounts: Set<String>): List<WalletEntry> =
    entries.filter { it.kind == kind && kind != "transfer" && it.accountId in accounts && it.happenedOn >= today.minusDays(90).toString() }
        .groupBy { Triple(it.category.lowercase(), it.amount, it.note.trim().lowercase()) }.values.filter { it.size >= 2 }
        .sortedByDescending { it.size }.take(5).map { list -> list.maxBy { it.happenedOn } }

internal fun entryMatches(e: WalletEntry, query: String, names: Map<String, String>): Boolean {
    val q = query.trim()
    return e.note.contains(q, true) || e.category.contains(q, true) || names[e.accountId].orEmpty().contains(q, true) || names[e.toAccountId].orEmpty().contains(q, true) ||
        q.replace(",", "").toDoubleOrNull() == e.amount
}

// ---------- bills, debts, goals and budgets (update 174) ----------

/** "120+45*2" as 210. Null when it isn't a sum. Understands + - * / × ÷, brackets and commas in numbers. */
internal fun calc(text: String): Double? {
    val s = text.filter { !it.isWhitespace() && it != ',' }.replace('×', '*').replace('÷', '/').replace('−', '-')
    var at = 0
    var bad = s.isEmpty()
    lateinit var sum: () -> Double
    fun one(): Double {
        if (at < s.length && s[at] == '-') { at++; return -one() }
        if (at < s.length && s[at] == '(') { at++; val v = sum(); if (at < s.length && s[at] == ')') at++ else bad = true; return v }
        val from = at
        while (at < s.length && (s[at].isDigit() || s[at] == '.')) at++
        return s.substring(from, at).toDoubleOrNull() ?: 0.0.also { bad = true }
    }
    fun times(): Double { var v = one(); while (at < s.length && s[at] in "*/") { if (s[at++] == '*') v *= one() else v /= one() }; return v }
    sum = { var v = times(); while (at < s.length && s[at] in "+-") { if (s[at++] == '+') v += times() else v -= times() }; v }
    val v = sum()
    return if (bad || at != s.length || v.isNaN() || v.isInfinite()) null else cents(v)
}

/** The day after [date] on which it comes again; [day] keeps "the 31st" through short months. */
internal fun nextTime(date: LocalDate, repeats: String, day: Int?): LocalDate? {
    val months = when (repeats) { "week" -> return date.plusDays(7); "month" -> 1L; "quarter" -> 3L; "year" -> 12L; else -> return null }
    val m = YearMonth.from(date).plusMonths(months)
    return m.atDay(minOf(day ?: date.dayOfMonth, m.lengthOfMonth()))
}

internal fun WalletPlan.due(): LocalDate? = nextOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
internal fun isDebt(p: WalletPlan) = p.kind == "lent" || p.kind == "borrowed"

/** Lending isn't spending and getting it back isn't earning: these entries change what an account holds, but not the month's sums. */
internal fun withoutDebts(entries: List<WalletEntry>, plans: List<WalletPlan>): List<WalletEntry> {
    val debts = plans.filter(::isDebt).map { it.id }.toSet()
    return if (debts.isEmpty()) entries else entries.filter { it.planId !in debts }
}

/** What is still to come back (or to give back). */
internal fun debtLeft(p: WalletPlan, entries: List<WalletEntry>): Double {
    val back = if (p.kind == "lent") "income" else "expense"
    return cents(maxOf(0.0, p.amount - p.saved - entries.filter { it.planId == p.id && it.kind == back }.sumOf { it.amount }))
}

/** How much of a goal is there: what is in its account, or what was put aside by hand. */
internal fun goalSaved(p: WalletPlan, now: Map<String, Double>): Double = if (p.accountId != null) maxOf(0.0, now[p.accountId] ?: 0.0) else p.saved
/** What to put aside each month to reach a goal in time; null without a date or when it is reached. */
internal fun goalEachMonth(p: WalletPlan, saved: Double, today: LocalDate): Double? {
    val by = p.due() ?: return null
    val left = p.amount - saved
    if (left <= 0 || by <= today) return null
    return cents(left / maxOf(1L, java.time.temporal.ChronoUnit.MONTHS.between(YearMonth.from(today), YearMonth.from(by))))
}

/** Bills still to come between [today] and [until] (late ones too), every time each falls due: (plan, day), earliest first. */
internal fun billsUntil(plans: List<WalletPlan>, until: LocalDate): List<Pair<WalletPlan, LocalDate>> =
    plans.filter { it.kind == "bill" && !it.done && !it.deleted }.flatMap { p ->
        generateSequence(p.due()) { nextTime(it, p.repeats, p.day) }.takeWhile { it <= until }.take(60).map { p to it }.toList()
    }.sortedWith(compareBy({ it.second }, { it.first.name.lowercase() }))

/** What the Calendar shows from the Wallet: every bill on its days, and debts on the day they were promised back. */
internal fun moneyDays(plans: List<WalletPlan>, until: LocalDate): Map<LocalDate, List<WalletPlan>> =
    (billsUntil(plans, until) + plans.filter { (it.kind == "lent" || it.kind == "borrowed") && !it.done && !it.deleted }.mapNotNull { p -> p.due()?.let { p to it } }).groupBy({ it.second }, { it.first })

/** The entry for a bill due on [date]. Always the same id for the same day, so two devices never write it twice. */
internal fun billEntry(p: WalletPlan, date: LocalDate, account: String, on: LocalDate = date, amount: Double = p.amount) = WalletEntry(
    p.id.take(28) + date.toString().replace("-", ""), p.profileId, account, p.flow, amount, category = p.category.ifBlank { if (p.flow == "expense") "Bills" else "Other" }, note = p.name, happenedOn = on.toString(), planId = p.id)
/** The bill after it was paid for its day: the next day, or done. */
internal fun billAfter(p: WalletPlan): WalletPlan {
    val next = p.due()?.let { nextTime(it, p.repeats, p.day) }
    return if (next == null) p.copy(done = true) else p.copy(nextOn = next.toString())
}

/** What is left of the month's budget, and how much a day that is (today counts). */
internal fun budgetLeft(budget: Double, spent: Double, today: LocalDate): Pair<Double, Double> {
    val left = cents(budget - spent)
    return left to cents(maxOf(0.0, left) / (today.lengthOfMonth() - today.dayOfMonth + 1))
}

internal data class MonthReport(val spent: Double, val earned: Double, /** Spent a day, so far. */ val aDay: Double, val biggest: WalletEntry?, /** What was spent on it this month and the month before, the biggest change first. */ val changes: List<Triple<String, Double, Double>>)
internal fun reportOf(entries: List<WalletEntry>, month: YearMonth, today: LocalDate): MonthReport {
    fun of(m: YearMonth) = entries.filter { it.happenedOn.startsWith(m.toString()) }
    fun byCat(l: List<WalletEntry>) = l.filter { it.kind == "expense" }.groupBy { it.category.ifBlank { "Other" } }.mapValues { (_, v) -> cents(v.sumOf { it.amount }) }
    val now = of(month); val a = byCat(now); val b = byCat(of(month.minusMonths(1)))
    val spent = cents(a.values.sum())
    val days = if (month == YearMonth.from(today)) today.dayOfMonth else month.lengthOfMonth()
    return MonthReport(spent, cents(now.filter { it.kind == "income" }.sumOf { it.amount }), cents(spent / days), now.filter { it.kind == "expense" }.maxByOrNull { it.amount },
        if (b.isEmpty()) emptyList() else (a.keys + b.keys).map { Triple(it, a[it] ?: 0.0, b[it] ?: 0.0) }.filter { it.second != it.third }.sortedWith(compareByDescending<Triple<String, Double, Double>> { kotlin.math.abs(it.second - it.third) }.thenBy { it.first }).take(5))
}

/** Everything together at the end of each of the [n] months up to [last]. [accounts] must have one currency. */
internal fun worthByMonth(accounts: List<WalletAccount>, entries: List<WalletEntry>, last: YearMonth, n: Int = 12): List<Pair<YearMonth, Double>> {
    val ids = accounts.map { it.id }.toSet()
    val sums = HashMap<String, Double>()
    for (e in entries) {
        var by = 0.0
        if (e.accountId in ids) by += if (e.kind == "income") e.amount else -e.amount
        if (e.kind == "transfer" && e.toAccountId in ids) by += e.toAmount ?: e.amount
        sums.merge(e.happenedOn.take(7), by, Double::plus)
    }
    val open = accounts.sumOf { it.opening }
    return (n - 1 downTo 0).map { last.minusMonths(it.toLong()) }.map { m -> m to cents(open + sums.filterKeys { it <= m.toString() }.values.sum()) }
}

/** Every entry as a table other apps can open (Excel, Google Sheets). */
internal fun walletCsv(entries: List<WalletEntry>, accounts: Map<String, WalletAccount>): String {
    // a cell that begins like a formula would be worked out by Excel
    fun cell(s: String) = (if (s.firstOrNull()?.let { it in "=+-@\t\r" } == true) "'$s" else s).let { if (it.any { c -> c in ",\"\n\r" }) "\"" + it.replace("\"", "\"\"") + "\"" else it }
    fun num(v: Double) = java.math.BigDecimal.valueOf(cents(v)).setScale(2).toPlainString()
    return "\uFEFFDate,Type,Amount,Currency,Account,To,Category,Note\r\n" + entries.sortedWith(compareBy({ it.happenedOn }, { it.createdAt ?: "9" })).joinToString("") { e ->
        val a = accounts[e.accountId]
        listOf(e.happenedOn, when (e.kind) { "income" -> "Got"; "expense" -> "Spent"; else -> "Moved" }, num(e.amount), a?.currency ?: "BDT", cell(a?.name ?: ""), cell(accounts[e.toAccountId]?.name ?: ""), cell(e.category), cell(e.note)).joinToString(",") + "\r\n"
    }
}

// ---------- accounts, cards and the calendar (update 182) ----------

/** What you have and what you owe on cards, in one currency. A card in minus is a debt, not money you have less of. */
internal fun haveAndOwe(accounts: List<WalletAccount>, now: Map<String, Double>, currency: String): Pair<Double, Double> {
    val (owed, rest) = accounts.filter { it.currency == currency }.partition { it.kind == "card" && (now[it.id] ?: 0.0) < 0 }
    return cents(rest.sumOf { now[it.id] ?: 0.0 }) to cents(-owed.sumOf { now[it.id] ?: 0.0 })
}

/** The next day a card must be paid, today included. */
internal fun dueNext(day: Int, today: LocalDate): LocalDate {
    fun on(m: YearMonth) = m.atDay(minOf(day, m.lengthOfMonth()))
    val m = YearMonth.from(today)
    return on(m).takeIf { it >= today } ?: on(m.plusMonths(1))
}

/** Cards that must be paid, as bills to show and remind of; never saved. Once something was paid into a card it is quiet until its next day. */
internal fun cardsDue(accounts: List<WalletAccount>, now: Map<String, Double>, entries: List<WalletEntry>, today: LocalDate): List<WalletPlan> =
    accounts.mapNotNull { a ->
        val day = a.dueDay; val owed = cents(-(now[a.id] ?: 0.0))
        if (a.kind != "card" || a.archived || a.deleted || day == null || owed <= 0) return@mapNotNull null
        val next = dueNext(day, today); val before = dueNext(day, next.withDayOfMonth(1).minusMonths(1)).toString()
        val paid = entries.any { !it.deleted && it.kind == "transfer" && it.toAccountId == a.id && it.happenedOn > before }
        WalletPlan(CARD + a.id, a.profileId, "bill", a.name, "💳", owed, a.currency, accountId = a.id, category = "Bills", nextOn = (if (paid) dueNext(day, next.plusDays(1)) else next).toString())
    }
private const val CARD = "card:"
/** The card a pretend bill of [cardsDue] stands for; null for a real bill. */
internal fun cardOf(p: WalletPlan): String? = p.id.takeIf { it.startsWith(CARD) }?.removePrefix(CARD)

/** What came in and went out on each day of a month: day of the month to (in, out). */
internal fun dayTotals(entries: List<WalletEntry>, month: YearMonth): Map<Int, Pair<Double, Double>> =
    entries.filter { !it.deleted && it.kind != "transfer" && it.happenedOn.startsWith(month.toString()) }.groupBy { it.happenedOn.substring(8, 10).toInt() }
        .mapValues { (_, l) -> cents(l.filter { it.kind == "income" }.sumOf { it.amount }) to cents(l.filter { it.kind == "expense" }.sumOf { it.amount }) }

/** What you wrote lately for the same thing, most often first, to tap instead of typing. */
internal fun noteIdeas(entries: List<WalletEntry>, kind: String, category: String, typed: String, today: LocalDate): List<String> {
    val from = today.minusDays(180).toString(); val t = typed.trim()
    return entries.filter { !it.deleted && it.kind == kind && (category.isBlank() || it.category.equals(category, true)) && it.happenedOn >= from && it.planId == null }
        .map { it.note.trim() }.filter { it.isNotEmpty() && it.length <= 30 && it.startsWith(t, true) && !it.equals(t, true) }
        .groupBy { it.lowercase() }.values.sortedByDescending { it.size }.take(6).map { it.first() }
}

/** The sign an account gets: what it was said to be, unless its name clearly says a bank or card was left as "Cash". */
internal fun lookKind(a: WalletAccount): String = if (a.kind != "cash" && a.kind != "other") a.kind else accountKind(a.name).takeIf { it != "other" && it != "cash" } ?: a.kind

/** The names you used most in the last 90 days first, the others in the order they had. */
internal fun usedFirst(names: List<String>, entries: List<WalletEntry>, kind: String, today: LocalDate): List<String> {
    val from = today.minusDays(90).toString()
    val count = entries.filter { !it.deleted && it.kind == kind && it.happenedOn >= from }.groupingBy { it.category.lowercase() }.eachCount()
    return names.sortedByDescending { count[it.lowercase()] ?: 0 }
}

/** The biggest five, and the rest together under "". */
internal fun sharesOf(byCategory: List<Pair<String, Double>>): List<Pair<String, Double>> =
    if (byCategory.size <= 6) byCategory else byCategory.take(5) + ("" to cents(byCategory.drop(5).sumOf { it.second }))

/** What moving money cost, written down as its own entry; null when it cost nothing. */
internal fun feeEntry(move: WalletEntry, fee: Double?, id: String, to: String): WalletEntry? =
    if (move.kind != "transfer" || fee == null || cents(fee) <= 0) null
    else WalletEntry(id, move.profileId, move.accountId, "expense", cents(fee), category = "Fees", note = "Moved to $to".take(300), happenedOn = move.happenedOn)

/** The account with [real] in it: only what it started with changes, so nothing counts as spent or got. */
internal fun withBalance(a: WalletAccount, now: Double, real: Double) = a.copy(opening = cents(a.opening + real - now))

/** An account's colour: the one you chose, or one for its kind. */
internal val walletColors = listOf("#157A45", "#C2185B", "#1D5FBF", "#6A3FC0", "#B4530A", "#0B7285", "#B3261E", "#4A5568")
internal fun accountColor(a: WalletAccount): String = a.color.takeIf { it in walletColors } ?: when (a.kind) {
    "cash" -> walletColors[0]; "mobile" -> walletColors[1]; "bank" -> walletColors[2]; "card" -> walletColors[3]; "savings" -> walletColors[4]; else -> walletColors[7] }

/** A category's colour: its own, or for one of yours always the same one, worked out from its name. */
private val categoryHexes = listOf("#E8743B", "#2F8FD8", "#C99700", "#12A594", "#D6409F", "#8E6C4E", "#E5484D", "#5B5BD6", "#30A46C", "#9D5BD2", "#6BA539", "#7A8594")
private val categoryPlaces = listOf("food", "transport", "bills", "mobile & internet", "shopping", "rent", "health", "education", "family", "fun", "groceries", "fees")
internal fun categoryHex(name: String): String {
    val n = name.trim().lowercase()
    val at = categoryPlaces.indexOf(n)
    return categoryHexes[if (at >= 0) at else n.sumOf { it.code } % categoryHexes.size]
}
