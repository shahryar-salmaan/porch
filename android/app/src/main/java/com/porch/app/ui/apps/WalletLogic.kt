package com.porch.app.ui.apps

import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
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
        when (e.kind) { "income" -> add(e.accountId, e.amount); "expense" -> add(e.accountId, -e.amount); "transfer" -> { add(e.accountId, -e.amount); add(e.toAccountId, e.amount) } }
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
