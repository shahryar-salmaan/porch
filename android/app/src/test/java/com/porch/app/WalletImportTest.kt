package com.porch.app

import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.ui.apps.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same examples as tests/wallet-import.test.mjs. */
class WalletImportTest {
    private fun n(v: Double) = if (v % 1 == 0.0) v.toLong().toString() else v.toString()
    private fun lines(text: String) = readEntries(text)!!.rows.map { "${it.date} ${it.kind} ${n(it.amount)} ${it.account}>${it.to} ${it.currency} ${it.category} \"${it.note}\"" }

    @Test fun `amounts as other apps write them`() {
        assertEquals(listOf(1234.5, -120.0, 1234.5, 100000.0, -45.0, 12.5, 120.0, 5.0, null, null, 1000000.0, -20.0),
            listOf("৳ 1,234.50", "(120)", "1.234,50", "1,00,000", "-45", "12,5", "১২০", "$5.00", "free", "", "1.000.000", "20-").map(::amountOf))
        assertEquals(listOf(listOf("a", "b;1", "say \"hi\""), listOf("1", "2", "3")), readTable("a;\"b;1\";\"say \"\"hi\"\"\"\n\n1;2;3"))
    }

    @Test fun `tables of different apps`() {
        assertEquals(listOf("2026-01-05 expense 250 Cash> BDT Food \"Lunch\"", "2026-01-06 transfer 500 Cash>Bank BDT  \"\""),
            lines("TIME,TYPE,AMOUNT,CATEGORY,ACCOUNT,NOTES\n\"Jan 05, 2026 10:11 AM\",(-) Expense,250,Foods,Cash,Lunch\n\"Jan 06, 2026 1:00 PM\",(*) Transfer,500,,Cash -> Bank,"))
        assertEquals(listOf("2026-02-13 expense 90 Cash> BDT Transport \"home\"", "2026-03-01 income 45000 Cash> BDT Salary \"\""),
            lines("date,account,category,amount,currency,converted amount,currency,description\n13/02/2026,Cash,Taxi,-90,BDT,-90,BDT,home\n01/03/2026,Cash,Salary,45000,BDT,45000,BDT,"))
        assertEquals(listOf("2026-01-05 expense 2000 > BDT Other \"ATM\"", "2026-01-06 income 30000 > BDT Other \"Pay\""),
            lines("Statement of account\nDate;Details;Debit;Credit\n05-Jan-26;ATM;2.000,00;\n06-Jan-26;Pay;;30.000,00\nTotal;;2.000,00;30.000,00"))
        assertEquals(listOf("2026-02-25 expense 300 Cash> BDT Pets \"Miu · Vet\""), lines("Date\tAccount\tCategory\tSubcategory\tNote\tIncome/Expense\tAmount\n02/25/2026\tCash\tPets\tVet\tMiu\tExp.\t300"))
        assertNull(readEntries("name,age\nRafi,20"))
    }

    @Test fun `a day that could be either way round is asked`() {
        val text = "Date,Amount\n03/04/2026,10"
        assertEquals("2026-04-03" to "2026-03-04", readEntries(text)!!.unsure)
        assertEquals(listOf("2026-04-03", "2026-03-04"), listOf(true, false).map { readEntries(text, dayFirst = it)!!.rows[0].date })
        assertEquals(1, readEntries("Date,Amount\n31/02/2026,10")!!.skipped)
    }

    @Test fun `what is added, and nothing twice`() {
        val cash = WalletAccount("a", "me", "Cash", opening = 500.0); val old = listOf(WalletEntry("x", "me", "a", "expense", 100.0, category = "Food", happenedOn = "2026-03-01"))
        val found = readEntries("Date,Type,Amount,Account,To,Category,Note\n2026-01-01,Expense,20,Cash,,Food,tea\n2026-01-01,Expense,20,Cash,,Food,tea\n2026-01-02,Transfer,50,Cash,City Bank,,\n2026-03-01,Expense,100,cash,,Food,\n2026-01-03,Income,70,City Bank,,Cat shop,")!!
        val plan = planImport(found, "me", listOf(cash), old, emptyList(), cash)
        assertEquals(4, plan.entries.size); assertEquals(1, plan.already); assertEquals(4, plan.entries.map { it.id }.toSet().size)
        assertEquals("the same id as the website gives", "4e8c1b7a-40b9-b062-c547-76fbacfad42f", plan.entries[0].id)
        assertEquals(listOf("City Bank" to "bank"), plan.newAccounts.map { it.name to it.kind })
        assertEquals(listOf("income" to "Cat shop"), plan.categories)
        val all = old + plan.entries
        assertEquals(balances(listOf(cash), old)["a"], balances(plan.kept, all)["a"]); assertEquals(120.0, balances(plan.newAccounts, all).values.single(), 0.0)
        // renamed since: still the same account, and nothing twice
        val renamed = planImport(found, "me", plan.kept + plan.newAccounts[0].copy(name = "My bank"), all, emptyList(), cash)
        assertEquals(listOf(0, 0), listOf(renamed.entries.size, renamed.newAccounts.size))
        val dollars = WalletAccount("d", "me", "Cash", currency = "USD")
        fun where(text: String, accounts: List<WalletAccount>) = planImport(readEntries(text)!!, "me", accounts, emptyList(), emptyList(), null).let { p -> p.newAccounts.joinToString { it.name + it.currency }.ifEmpty { p.entries[0].accountId } }
        assertEquals(listOf("d", "CashPKR", "CashBDT"), listOf(where("Date,Amount,Account\n2026-01-01,5,Cash", listOf(dollars)), where("Date,Amount,Account,Currency\n2026-01-01,5,Cash,PKR", listOf(dollars)), where("Date,Amount\n2026-01-01,5", emptyList())))
        val again = planImport(found, "me", plan.kept + plan.newAccounts, all, emptyList(), cash)
        assertEquals(listOf(0, 5, 0), listOf(again.entries.size, again.already, again.kept.size))
    }

    @Test fun `Porch's own table can be read back`() {
        val csv = walletCsv(listOf(WalletEntry("1", "me", "a", "transfer", 12.5, "b", note = "=1+1, \"tea\"", happenedOn = "2026-12-01")), mapOf("a" to WalletAccount("a", "me", "Cash"), "b" to WalletAccount("b", "me", "bKash")))
        assertEquals(listOf("2026-12-01 transfer 12.5 Cash>bKash BDT  \"=1+1, \"tea\"\""), lines(csv))
    }
}
