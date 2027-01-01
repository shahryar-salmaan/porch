package com.porch.app.ui.apps

import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletCategory
import com.porch.app.data.WalletEntry
import java.time.LocalDate

// A table exported by another money app (or by Porch itself), read on the phone. The website reads it the same way
// (src/lib/apps/walletImport.js); nothing is saved before the person has seen what was found.

/** Lines and cells of a CSV file; the separator is the one the first lines use most. */
internal fun readTable(file: String): List<List<String>> {
    val text = file.removePrefix("\uFEFF")
    val head = text.lineSequence().take(5).joinToString("\n")
    val sep = listOf(',', ';', '\t').maxBy { c -> head.count { it == c } }
    val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val cell = StringBuilder(); var inside = false
    fun endCell() { row += cell.toString().trim(); cell.setLength(0) }
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (inside) { if (c != '"') cell.append(c) else if (text.getOrNull(i + 1) == '"') { cell.append('"'); i++ } else inside = false }
        else if (c == '"' && cell.isBlank()) { inside = true; cell.setLength(0) }
        else if (c == sep) endCell()
        else if (c == '\n') { endCell(); rows += row; row = mutableListOf() }
        else if (c != '\r') cell.append(c)
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) { endCell(); rows += row }
    return rows.filter { r -> r.any { it.isNotEmpty() } }
}

/** What other apps call each column. */
private val columnNames = mapOf(
    "date" to listOf("date", "time", "date and time", "datetime", "day", "transaction date", "period", "happened on"),
    "kind" to listOf("type", "income/expense", "transaction type", "kind"),
    "amount" to listOf("amount", "value", "sum", "money"),
    "out" to listOf("expense", "expenses", "debit", "withdrawal", "money out", "spent", "paid out"),
    "into" to listOf("income", "credit", "deposit", "money in", "received", "paid in"),
    "currency" to listOf("currency", "currency code"),
    "account" to listOf("account", "wallet", "account name", "from account", "from", "accounts", "payment method"),
    "to" to listOf("to", "to account", "to account / to category", "transfer to"),
    "category" to listOf("category", "category name", "categories"),
    "sub" to listOf("subcategory", "sub category", "sub-category"),
    "note" to listOf("note", "notes", "description", "comment", "memo", "details", "title", "payee"),
)
private val spaces = Regex("\\s+")
private fun columnsOf(row: List<String>): Map<String, Int>? {
    val names = row.map { it.lowercase().replace(spaces, " ") }
    val out = columnNames.mapNotNull { (k, list) -> list.firstNotNullOfOrNull { n -> names.indexOf(n).takeIf { it >= 0 } }?.let { k to it } }.toMap()
    return out.takeIf { "date" in it && ("amount" in it || "out" in it || "into" in it) }
}

private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private fun digits(s: String) = s.map { if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("")

/** A date's numbers; [a] and [b] when it isn't said which one is the day. */
private class DateParts(val y: Int, val m: Int? = null, val d: Int? = null, val a: Int? = null, val b: Int? = null)
private val yearFirst = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?!\\d)"); private val packed = Regex("^(\\d{4})(\\d{2})(\\d{2})(?!\\d)")
private val numbers = Regex("^(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4}|\\d{2})(?!\\d)")
private val dayMonth = Regex("^(?:[a-z]+,? )?(\\d{1,2})[ -]([a-z]{3})[a-z]*\\.?,?[ -](\\d{4}|\\d{2})(?!\\d)"); private val monthDay = Regex("^(?:[a-z]+, )?([a-z]{3})[a-z]*\\.? (\\d{1,2}),? (\\d{4})(?!\\d)")
private fun dateParts(text: String): DateParts? {
    val s = digits(text).lowercase()
    fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()
    (yearFirst.find(s) ?: packed.find(s))?.destructured?.let { (y, m, d) -> return DateParts(y.toInt(), m.toInt(), d.toInt()) }
    numbers.find(s)?.destructured?.let { (a, b, y) -> return DateParts(year(y), a = a.toInt(), b = b.toInt()) }
    dayMonth.find(s)?.destructured?.let { (d, m, y) -> return DateParts(year(y), months.indexOf(m) + 1, d.toInt()) }
    monthDay.find(s)?.destructured?.let { (m, d, y) -> return DateParts(y.toInt(), months.indexOf(m) + 1, d.toInt()) }
    return null
}
private fun DateParts.iso(dayFirst: Boolean): String? {
    if (y !in 1970..2100) return null
    val month = m ?: (if (dayFirst) b else a) ?: return null; val day = d ?: (if (dayFirst) a else b) ?: return null
    return runCatching { LocalDate.of(y, month, day).toString() }.getOrNull()
}

/** "৳ 1,234.50", "(120)", "1.234,50", "1,00,000": the number, or null. */
internal fun amountOf(text: String): Double? {
    var s = digits(text).replace('−', '-')
    val minus = Regex("^\\s*\\(.*\\)\\s*$").matches(s) || Regex("^[^\\d]*-").containsMatchIn(s) || Regex("-\\s*$").containsMatchIn(s)
    s = s.replace(Regex("[^\\d.,]"), "").replace(Regex("^[.,]+(?=\\d{3,})|[.,]+$"), "")
    if (s.none { it.isDigit() }) return null
    val comma = s.lastIndexOf(','); val dot = s.lastIndexOf('.')
    s = when {
        comma >= 0 && dot >= 0 -> if (comma > dot) s.replace(".", "").replaceFirst(",", ".") else s.replace(",", "")
        comma >= 0 -> if (Regex("^\\d+,\\d{1,2}$").matches(s)) s.replace(",", ".") else s.replace(",", "")
        s.count { it == '.' } > 1 -> s.replace(".", "")
        else -> s
    }
    val v = cents(s.toDoubleOrNull() ?: return null)
    return if (v >= 1e12) null else if (minus) -v else v
}

private fun kindOf(text: String): String? {
    val s = text.lowercase()
    fun any(vararg w: String) = w.any { it in s }
    return if (any("transfer", "moved")) "transfer" else if (any("inc", "got", "credit", "deposit")) "income" else if (any("exp", "spen", "debit", "withdraw")) "expense" else null
}

/** Other apps' names for Porch's own categories. */
private val others = listOf("others", "misc", "miscellaneous", "uncategorized")
private val sameCategories = mapOf(
    "expense" to mapOf("Food" to listOf("food & drinks", "food & drink", "food & dining", "food and drinks", "foods", "eating out", "restaurant", "restaurants", "dining", "meals"), "Transport" to listOf("transportation", "bus", "taxi", "fuel", "cng", "rickshaw", "commute"),
        "Bills" to listOf("bill", "utilities", "utility", "electricity", "bills & utilities"), "Mobile & internet" to listOf("phone", "internet", "telephone", "mobile", "communications", "mobile recharge"), "Shopping" to listOf("clothes", "clothing", "apparel"),
        "Rent" to listOf("house rent"), "Health" to listOf("medical", "healthcare", "medicine", "doctor"), "Education" to listOf("study", "books"), "Fun" to listOf("entertainment", "movies", "leisure"), "Gifts" to listOf("gift"), "Charity" to listOf("donation", "donations", "zakat"),
        "Groceries" to listOf("grocery", "bazar"), "Snacks & tea" to listOf("snacks", "tea", "coffee"), "Fees" to listOf("fee", "charges", "bank fees"), "Other" to others),
    "income" to mapOf("Salary" to listOf("wage", "wages", "paycheck"), "Gift" to listOf("gifts"), "Other" to others),
)
internal fun accountKind(name: String): String {
    val n = name.lowercase(); fun any(vararg w: String) = w.any { it in n }
    return if (any("bkash", "nagad", "rocket", "upay", "mobile")) "mobile" else if (any("card", "visa", "amex")) "card" else if (any("sav")) "savings" else if (any("bank")) "bank" else if (any("cash", "wallet", "hand")) "cash" else "other"
}

internal data class FoundEntry(val date: String, val kind: String, val amount: Double, val account: String, val to: String, val currency: String, val category: String, val note: String)
/** What a file holds. [unsure]: 03/04 could be either way round: (the day first, the month first) of one such date. */
internal data class FoundEntries(val rows: List<FoundEntry>, val skipped: Int, val unsure: Pair<String?, String?>?, val saysCurrency: Boolean) { val hasAccounts = rows.any { it.account.isNotEmpty() } }

private val arrow = Regex("\\s*(?:->|→|=>)\\s*")
/** The entries in a file, or null when it isn't a table of them. */
internal fun readEntries(text: String, mine: List<WalletCategory> = emptyList(), currency: String = "BDT", dayFirst: Boolean = true): FoundEntries? {
    val table = readTable(text)
    val at = table.take(15).indexOfFirst { columnsOf(it) != null }
    if (at < 0) return null
    val col = columnsOf(table[at])!!; val data = table.drop(at + 1)
    fun List<String>.of(k: String) = col[k]?.let { getOrNull(it) } ?: ""
    val dates = data.map { dateParts(it.of("date")) }; val open = dates.filter { it?.a != null }
    val mustDay = open.any { it!!.a!! > 12 }; val mustMonth = open.any { it!!.b!! > 12 }
    val unsure = open.firstOrNull { it!!.a != it.b }?.takeIf { !mustDay && !mustMonth }?.let { it.iso(true) to it.iso(false) }
    val first = if (unsure != null) dayFirst else !mustMonth
    val minus = "amount" in col && data.any { (amountOf(it.of("amount")) ?: 0.0) < 0 }
    // Porch's own table marks a cell that looks like a formula
    fun clean(s: String) = (if (s.length > 1 && s[0] == '\'' && s[1] in "=+-@") s.drop(1) else s).replace(spaces, " ").trim()
    val names = listOf("expense", "income").associateWith { k -> walletCategories(k, mine, true).associate { it.name.lowercase() to it.name } }
    fun categoryFor(name: String, kind: String): String {
        val n = name.take(40).trim(); val low = n.lowercase()
        return if (n.isEmpty()) "Other" else names[kind]!![low] ?: sameCategories[kind]!!.entries.firstOrNull { low in it.value }?.key ?: n
    }
    var skipped = 0
    val rows = data.mapIndexedNotNull { i, r ->
        val date = dates[i]?.iso(first); var kind = kindOf(r.of("kind")); val amount: Double?
        if ("amount" in col) { amount = amountOf(r.of("amount")); kind = kind ?: if (minus) (if ((amount ?: 0.0) < 0) "expense" else "income") else "expense" }
        else { val o = amountOf(r.of("out")).takeIf { it != 0.0 }; amount = o ?: amountOf(r.of("into")); kind = kind ?: if (o != null) "expense" else "income" }
        if (date == null || amount == null || amount == 0.0) { skipped++; return@mapIndexedNotNull null }
        var account = clean(r.of("account")); var to = clean(r.of("to")); var category = clean(r.of("category"))
        if (kind == "transfer") {
            val two = account.split(arrow); if (two.size == 2) { account = two[0]; to = two[1] }
            to = to.ifEmpty { category }
            if (to.isEmpty() || account.isEmpty() || to.equals(account, true)) { skipped++; return@mapIndexedNotNull null }
        } else { if ("category" !in col) category = to; to = "" }
        val cur = r.of("currency").uppercase().takeIf { it.length == 3 && it.all { c -> c in 'A'..'Z' } } ?: currency
        val note = listOf(clean(r.of("note")), clean(r.of("sub"))).filter { it.isNotEmpty() }.joinToString(" · ").take(300).trim()
        FoundEntry(date, kind, kotlin.math.abs(amount), account.take(40).trim(), to.take(40).trim(), cur, if (kind == "transfer") "" else categoryFor(category, kind), note)
    }
    return FoundEntries(rows, skipped, unsure, "currency" in col)
}

/** A fixed id for the same thing, the same on every device and on the website. */
private fun fixedId(key: String): String {
    val h = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20, 32)}"
}

/** [kept]: accounts people already have, so that they go on showing the amount they show now. [sums]: what the file adds up to for each account. */
internal data class ImportPlan(val entries: List<WalletEntry>, val newAccounts: List<WalletAccount>, val kept: List<WalletAccount>, val categories: List<Pair<String, String>>, val already: Int, val sums: Map<String, Double>)

/**
 * What would be added. [fallback] is the account for rows that don't say one (null: Cash). Every row has a fixed id, so the same file
 * twice adds nothing twice. Accounts people already have keep the amount they show (only what they started with changes);
 * new ones hold what the file adds up to.
 */
internal fun planImport(found: FoundEntries, who: String, accounts: List<WalletAccount>, entries: List<WalletEntry>, mine: List<WalletCategory>, fallback: WalletAccount?): ImportPlan {
    val made = mutableListOf<WalletAccount>(); val known = HashMap<String, WalletAccount>()
    fun account(said: String, currency: String, strict: Boolean = false): WalletAccount = if (said.isEmpty() && fallback?.currency == currency) fallback else {
        val name = said.ifEmpty { "Cash" }; val key = "${name.lowercase()}/$currency"
        known.getOrPut(key) {
            val id = fixedId("$who\naccount\n$key"); val named = accounts.filter { !it.deleted && it.name.trim().equals(name, true) }
            // brought in before and renamed since: still the same one
            named.firstOrNull { it.currency == currency } ?: accounts.firstOrNull { it.id == id } ?: named.firstOrNull()?.takeIf { !strict && !found.saysCurrency }
                ?: WalletAccount(id, who, name, accountKind(name), currency).also { made += it }
        }
    }
    fun same(a: String, to: String?, kind: String, amount: Double, date: String, category: String, note: String) = listOf(a, to ?: "", kind, Math.round(amount * 100), date, category.lowercase(), note.trim()).joinToString("\n")
    val have = HashMap<String, Int>(); val ids = entries.mapTo(HashSet()) { it.id }; val seen = HashMap<String, Int>()
    entries.forEach { have.merge(same(it.accountId, it.toAccountId, it.kind, it.amount, it.happenedOn, it.category, it.note), 1, Int::plus) }
    val out = mutableListOf<WalletEntry>(); val sums = HashMap<String, Double>(); var already = 0
    for (r in found.rows) {
        val a = account(r.account, r.currency); val to = if (r.kind == "transfer") account(r.to, a.currency, true) else null
        val key = same(a.id, to?.id, r.kind, r.amount, r.date, r.category, r.note); val n = seen.merge(key, 1, Int::plus)!!
        val id = fixedId("$who\n$key\n$n")
        if (id in ids || n <= (have[key] ?: 0)) { already++; continue }
        out += WalletEntry(id, who, a.id, r.kind, r.amount, to?.id, r.category, r.note, r.date)
        sums.merge(a.id, if (r.kind == "income") r.amount else -r.amount, Double::plus)
        if (to != null) sums.merge(to.id, r.amount, Double::plus)
    }
    val used = out.flatMapTo(HashSet()) { listOfNotNull(it.accountId, it.toAccountId) }
    val total = sums.mapValues { cents(it.value) }
    val names = listOf("expense", "income").associateWith { k -> walletCategories(k, mine, true).mapTo(HashSet()) { it.name.lowercase() } }
    return ImportPlan(out, made.filter { it.id in used }, accounts.filter { (total[it.id] ?: 0.0) != 0.0 }.map { it.copy(opening = cents(it.opening - total[it.id]!!)) },
        out.filter { it.kind != "transfer" && it.category.lowercase() !in names[it.kind]!! }.distinctBy { it.kind to it.category.lowercase() }.map { it.kind to it.category }, already, total)
}
