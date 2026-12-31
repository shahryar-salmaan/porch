package com.porch.app

import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.data.WalletPlan
import com.porch.app.notify.Reminders
import com.porch.app.ui.apps.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Bills, debts, goals and reports. The website has the same examples (mini-apps.test.mjs). */
class WalletPlansTest {
    private val id = "11112222-3333-4444-5555-666677778888"
    private val rent = WalletPlan(id, "me", "bill", "Rent", amount = 9000.0, category = "Rent", repeats = "month", day = 31, nextOn = "2026-12-31")
    private fun e(kind: String, amount: Double, day: String, plan: String? = null, category: String = "Food") = WalletEntry("$kind$amount$day", "me", "a", kind, amount, null, category, "", day, planId = plan)
    private val lent = WalletPlan("d", "me", "lent", "Sam", amount = 500.0, saved = 100.0)
    private val list = listOf(e("expense", 500.0, "2026-12-01", "d", "Lent"), e("income", 150.0, "2026-12-05", "d", "Lent"), e("expense", 310.0, "2026-12-10"), e("expense", 200.0, "2026-11-10"), e("expense", 60.0, "2026-11-11", null, "Fun"), e("income", 1000.0, "2026-12-02", null, "Salary"))
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun smallSums() {
        assertEquals(listOf(210.0, 200.0, 5.0, 1.5), listOf("120+45*2", "(1,000−200)÷4", "-5+10", ".5×3").map(::calc))
        listOf("", "12+", "1/0", "1.2.3", "5)", "abc").forEach { assertNull(it, calc(it)) }
    }

    @Test fun billsComeAgain() {
        fun n(from: String, r: String, day: Int? = null) = nextTime(d(from), r, day)?.toString()
        assertEquals(listOf("2027-02-28", "2027-03-31", "2027-01-07", "2027-02-28", "2029-02-28", null),
            listOf(n("2027-01-31", "month", 31), n("2027-02-28", "month", 31), n("2026-12-31", "week"), n("2026-11-30", "quarter", 30), n("2028-02-29", "year", 29), n("2027-01-01", "none")))
        assertEquals(listOf("Rent2026-12-31", "Gym2027-01-20", "Gym2027-01-27", "Rent2027-01-31"), billsUntil(listOf(rent, rent.copy(id = "x", name = "Gym", repeats = "week", nextOn = "2027-01-20")), d("2027-01-31")).map { it.first.name + it.second })
        val paid = billEntry(rent, d("2026-12-31"), "a")
        assertEquals(listOf("11112222-3333-4444-5555-666620261231", id, "Rent"), listOf(paid.id, paid.planId, paid.category)); java.util.UUID.fromString(paid.id)
        assertEquals("2027-01-31", billAfter(rent).nextOn); assertTrue(billAfter(rent.copy(repeats = "none")).done)
    }

    @Test fun billsWriteThemselvesDownOnce() {
        val a = WalletAccount("a", "me", "Cash"); val auto = rent.copy(auto = true, accountId = "a", nextOn = "2026-11-30")
        val (entries, after) = writeAutoBills(listOf(auto, rent), listOf(a), d("2027-01-05")) { false }
        assertEquals(listOf("2026-11-30", "2026-12-31"), entries.map { it.happenedOn }); assertEquals("2027-01-31", after.single().nextOn)
        assertTrue(writeAutoBills(after, listOf(a), d("2027-01-05")) { false }.let { it.first.isEmpty() && it.second.isEmpty() })
        // written down on another phone already: only the day moves on
        assertTrue(writeAutoBills(listOf(auto), listOf(a), d("2027-01-05")) { true }.let { it.first.isEmpty() && it.second.size == 1 })
        // its account is gone or in another currency: nothing is guessed
        assertTrue(writeAutoBills(listOf(auto), listOf(a.copy(currency = "USD")), d("2027-01-05")) { false }.second.isEmpty())
    }

    @Test fun debtsGoalsAndBudgets() {
        assertEquals(250.0, debtLeft(lent, list), 0.0); assertEquals(4, withoutDebts(list, listOf(lent)).size)
        assertEquals(2_100.0 to 100.0, budgetLeft(3_100.0, 1_000.0, d("2026-12-11"))); assertEquals(-50.0 to 0.0, budgetLeft(100.0, 150.0, d("2026-12-11")))
        val goal = WalletPlan("g", "me", "goal", "Phone", amount = 12_000.0, nextOn = "2027-06-01")
        assertEquals(1666.67, goalEachMonth(goal, 2_000.0, d("2026-12-31"))!!, 0.0); assertNull(goalEachMonth(goal, 12_000.0, d("2026-12-31")))
    }

    @Test fun reports() {
        val r = reportOf(withoutDebts(list, listOf(lent)), YearMonth.of(2026, 12), d("2026-12-31"))
        assertEquals(listOf(310.0, 1000.0, 10.0, 310.0), listOf(r.spent, r.earned, r.aDay, r.biggest!!.amount)); assertEquals(listOf(Triple("Food", 310.0, 200.0), Triple("Fun", 0.0, 60.0)), r.changes)
        val usd = WalletAccount("usd", "me", "Dollars", currency = "USD", opening = 1.0)
        val all = list + e("transfer", 1220.0, "2026-12-20").copy(toAccountId = "usd", toAmount = 10.0)
        assertEquals(11.0, balance(usd, all), 0.0); assertEquals(11.0, balances(listOf(usd), all)["usd"]!!, 0.0)
        assertEquals(listOf(2000.0, 1740.0, 860.0), worthByMonth(listOf(WalletAccount("a", "me", "Cash", opening = 2000.0)), all, YearMonth.of(2026, 12), 3).map { it.second })
        assertEquals("\uFEFFDate,Type,Amount,Currency,Account,To,Category,Note\r\n2026-12-01,Spent,12.50,BDT,Cash,,Food,\"'=1+1, \"\"tea\"\"\"\r\n",
            walletCsv(listOf(e("expense", 12.5, "2026-12-01").copy(note = "=1+1, \"tea\"")), mapOf("a" to WalletAccount("a", "me", "Cash"))))
    }

    @Test fun remindersSayNothingPrivate() {
        val zone = ZoneId.of("Asia/Dhaka"); val now = d("2026-12-30").atStartOfDay(zone).toInstant()
        val items = Reminders.upcoming(emptyList(), emptyList(), emptyList(), now, zone, plans = listOf(rent, lent.copy(nextOn = "2027-01-02"), rent.copy(id = "z", auto = true), rent.copy(id = "y", remind = false)))
        assertEquals(listOf("Rent: Due today", "Wallet: Something you lent or borrowed is due back today"), items.map { "${it.title}: ${it.text}" })
        assertEquals(d("2026-12-31").atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), items.first().at)
    }
}
