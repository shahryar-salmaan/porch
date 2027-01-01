package com.porch.app

import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.ui.apps.balance
import org.junit.Assert.assertEquals
import org.junit.Test

class WalletTest {
    private val cash = WalletAccount("cash", "p", "Cash", opening = 1000.0)
    private val bkash = WalletAccount("bkash", "p", "bKash", "mobile")
    private fun e(id: String, kind: String, amount: Double, from: String, to: String? = null, deleted: Boolean = false) =
        WalletEntry(id, "p", from, kind, amount, to, happenedOn = "2026-12-22", deleted = deleted)

    /** Notes to tap instead of typing, and the sign of a bank that was left as "Cash". */
    @Test fun ideasAndSigns() {
        val day = java.time.LocalDate.parse("2026-12-24")
        fun e(note: String, category: String = "Food", on: String = "2026-12-01") = WalletEntry(note + on + category, "me", "a", "expense", 10.0, category = category, note = note, happenedOn = on)
        val list = listOf(e("Lunch"), e("Tea"), e("tea ", on = "2026-12-03"), e("Bus", "Transport"), e("Old", on = "2026-01-01"))
        assertEquals(listOf("Tea", "Lunch"), com.porch.app.ui.apps.noteIdeas(list, "expense", "Food", "", day))
        assertEquals(listOf("Lunch"), com.porch.app.ui.apps.noteIdeas(list, "expense", "", "lu", day)); assertEquals(emptyList<String>(), com.porch.app.ui.apps.noteIdeas(list, "expense", "", "bus", day))
        fun kind(name: String, kind: String) = com.porch.app.ui.apps.lookKind(WalletAccount("a", "me", name, kind))
        assertEquals(listOf("bank", "cash", "mobile", "savings"), listOf(kind("City Bank", "cash"), kind("Pocket", "cash"), kind("bKash", "other"), kind("City Bank", "savings")))
    }

    @Test fun balancesFollowMoneyInOutAndMoved() {
        val list = listOf(
            e("1", "expense", 120.5, "cash"), e("2", "income", 5000.0, "bkash"),
            e("3", "transfer", 300.0, "cash", "bkash"), e("4", "expense", 999.0, "cash", deleted = true),
        )
        assertEquals(579.5, balance(cash, list), 0.001)
        assertEquals(5300.0, balance(bkash, list), 0.001)
    }
}

/** Accounts, cards and the calendar: the website has the same examples (tests/mini-apps.test.mjs). */
class WalletCardsTest {
    private fun e(kind: String, amount: Double, day: String, category: String = "Food", to: String? = null) = WalletEntry("$kind$amount$day$category", "me", "a", kind, amount, to, category, happenedOn = day)
    private val today = java.time.LocalDate.of(2026, 12, 20)

    @Test fun `a card in minus is owed, not missing`() {
        val accounts = listOf(WalletAccount("a", "me", "Cash"), WalletAccount("v", "me", "Visa", "card"), WalletAccount("d", "me", "Debit", "card"), WalletAccount("u", "me", "Dollars", currency = "USD"))
        assertEquals(150.5 to 40.0, com.porch.app.ui.apps.haveAndOwe(accounts, mapOf("a" to 100.0, "v" to -40.0, "d" to 50.5, "u" to 9.0), "BDT"))
        assertEquals("2026-12-20", com.porch.app.ui.apps.dueNext(20, today).toString()); assertEquals("2027-01-15", com.porch.app.ui.apps.dueNext(15, today).toString())
        assertEquals("2027-02-28", com.porch.app.ui.apps.dueNext(31, java.time.LocalDate.of(2027, 2, 3)).toString())
        assertEquals(130.0, com.porch.app.ui.apps.withBalance(accounts[0].copy(opening = 30.0), 100.0, 200.0).opening, 0.0)
    }
    @Test fun `the last month with something in it, in all accounts or one`() {
        fun e(a: String, on: String, to: String? = null, gone: Boolean = false) = WalletEntry(a + on, "me", a, "expense", 1.0, to, happenedOn = on, deleted = gone)
        val old = listOf(e("a", "2026-09-30"), e("b", "2026-10-02", "c"), e("a", "2026-11-30", gone = true), e("a", "2027-01-01"))
        fun before(m: String, a: String? = null) = com.porch.app.ui.apps.monthBefore(old, java.time.YearMonth.parse(m), a)?.toString()
        assertEquals("2026-10", before("2027-01")); assertEquals("2026-09", before("2027-01", "a")); assertEquals("2026-10", before("2027-01", "c")); assertEquals(null, before("2026-09"))
    }
    @Test fun `a card is due until something is paid into it`() {
        val visa = WalletAccount("v", "me", "Visa", "card", dueDay = 31); val now = mapOf("v" to -40.0)
        fun due(day: java.time.LocalDate, vararg paid: String) = com.porch.app.ui.apps.cardsDue(listOf(visa, visa.copy(id = "d"), visa.copy(id = "n", dueDay = null)), now, paid.map { e("transfer", 5.0, it, "", "v") }, day).map { it.nextOn to it.amount }
        assertEquals(listOf("2026-12-31" to 40.0), due(today))
        assertEquals(listOf("2027-01-31" to 40.0), due(today, "2026-12-05"))
        assertEquals(listOf("2026-12-31" to 40.0), due(today, "2026-11-30"))   // that was for the month before
        assertEquals(listOf("2027-02-28" to 40.0), due(java.time.LocalDate.of(2027, 2, 1), "2027-01-30"))
        val zone = java.time.ZoneId.of("Asia/Dhaka")
        val rings = com.porch.app.notify.Reminders.upcoming(emptyList(), emptyList(), emptyList(), today.atStartOfDay(zone).toInstant(), zone, plans = com.porch.app.ui.apps.cardsDue(listOf(visa), now, emptyList(), today))
        assertEquals(listOf("Visa" to "Due tomorrow", "Visa" to "Due today"), rings.map { it.title to it.text })
    }
    @Test fun `every built-in category has an icon`() {
        val all = com.porch.app.ui.apps.expenseCategories.map { it.second } + com.porch.app.ui.apps.incomeCategories.map { it.second } + com.porch.app.ui.apps.walletIconPicks + listOf("💳", "🎯", "🤝", "🫴", "✅", "🏷️")
        assertEquals(emptyList<String>(), all.filter { com.porch.app.ui.apps.walletIcon(it) == null })
    }
    @Test fun `days, most used and shares`() {
        val list = listOf(e("expense", 30.0, "2026-12-02"), e("expense", 5.5, "2026-12-02", "Rent"), e("income", 90.0, "2026-12-02", "Salary"), e("transfer", 7.0, "2026-12-03", "", "b"), e("expense", 1.0, "2026-11-30", "Rent"), e("expense", 2.0, "2026-08-01", "Fun"))
        assertEquals(mapOf(2 to (90.0 to 35.5)), com.porch.app.ui.apps.dayTotals(list, java.time.YearMonth.of(2026, 12)))
        assertEquals(listOf("Rent", "Food", "Transport", "Fun"), com.porch.app.ui.apps.usedFirst(listOf("Food", "Transport", "Rent", "Fun"), list, "expense", today))
        assertEquals(listOf("a" to 9.0, "b" to 8.0, "c" to 7.0, "d" to 6.0, "e" to 5.0, "" to 5.0), com.porch.app.ui.apps.sharesOf(listOf("a" to 9.0, "b" to 8.0, "c" to 7.0, "d" to 6.0, "e" to 5.0, "f" to 3.0, "g" to 2.0)))
    }
    @Test fun `a fee is its own entry`() {
        val move = e("transfer", 500.0, "2026-12-20", "", "b")
        com.porch.app.ui.apps.feeEntry(move, 9.25, "f", "bKash")!!.let { assertEquals(listOf("expense", 9.25, "Fees", "Moved to bKash", "a"), listOf(it.kind, it.amount, it.category, it.note, it.accountId)) }
        assertEquals(null, com.porch.app.ui.apps.feeEntry(move, 0.0, "f", "x")); assertEquals(null, com.porch.app.ui.apps.feeEntry(e("expense", 5.0, "2026-12-20"), 9.0, "f", "x"))
    }
    @Test fun `colours`() {
        assertEquals("#C2185B", com.porch.app.ui.apps.accountColor(WalletAccount("b", "me", "bKash", "mobile"))); assertEquals("#0B7285", com.porch.app.ui.apps.accountColor(WalletAccount("b", "me", "x", color = "#0B7285")))
        assertEquals(listOf("#E8743B", "#7A8594", "#E8743B"), listOf("Food", " fees", "Pets").map { com.porch.app.ui.apps.categoryHex(it) })
    }
    @Test fun `the number pad`() {
        fun type(vararg k: String) = k.fold("") { t, x -> com.porch.app.ui.apps.padKey(t, x) }
        assertEquals("5000", type("5", "000")); assertEquals("", type("000", "+")); assertEquals("0.25", type(".", "2", "5", "9", ".")); assertEquals("12×3", type("1", "2", "+", "×", "3")); assertEquals("7", type("0", "7", "1", "back"))
        assertEquals("12,500+0.50", com.porch.app.ui.apps.grouped("12500+0.50"))
    }
}
