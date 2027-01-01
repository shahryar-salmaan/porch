package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import com.porch.app.data.*
import com.porch.app.ui.apps.AccountFields
import com.porch.app.ui.apps.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

/** Pictures of the mini apps with made-up things in them, and the Wallet's sums. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class MiniShots {
    private val t = LocalDate.now()
    private fun at(n: Long) = t.plusDays(n).toString()
    private val now = java.time.Instant.now().toString()

    @Before fun fill() {
        fakeApp(); Fake.signIn()
        MiniApps.tasks.showForTests("me", listOf(
            MiniTask("1", "me", "Pay the gas bill", list = "Home", dueOn = at(-1), priority = 2),
            MiniTask("2", "me", "Send Nadia the photos", dueOn = at(0), dueTime = "17:00"),
            MiniTask("3", "me", "Pack for Rajshahi", dueOn = at(0), list = "Travel", steps = listOf(CheckItem("Tickets", true), CheckItem("Charger"), CheckItem("Gift for Khala"))),
            MiniTask("4", "me", "House rent", dueOn = at(4), priority = 1, repeat = "monthly", list = "Home"),
            MiniTask("5", "me", "Read the new novel"),
            MiniTask("6", "me", "Call the landlord", dueOn = at(0), done = true, doneAt = now)))
        MiniApps.events.showForTests("me", listOf(
            MiniEvent("1", "me", "Dinner at Khala's", startsOn = at(0), startTime = "20:00", color = "orange"),
            MiniEvent("2", "me", "Bangla class", startsOn = at(-7), startTime = "17:00", endTime = "18:30", repeat = "weekly", color = "purple"),
            MiniEvent("3", "me", "Trip to Rajshahi", startsOn = at(5), endsOn = at(7), color = "green")))
        MiniApps.notes.showForTests("me", listOf(
            MiniNote("1", "me", "Eid shopping", checklist = listOf(CheckItem("Panjabi for Abbu", true), CheckItem("Bangles for Nadia"), CheckItem("Shemai, 2 packets")), color = "yellow", pinned = true, labels = listOf("Family"), updatedAt = now),
            MiniNote("2", "me", "", "Call the landlord about the water pump before Friday.", updatedAt = now),
            MiniNote("3", "me", "Book ideas", "Himu\nMisir Ali\nFeluda", color = "blue", updatedAt = now, reminderAt = java.time.Instant.now().plusSeconds(90000).toString())))
        MiniApps.accounts.showForTests("me", listOf(WalletAccount("a", "me", "Cash", "cash", opening = 2000.0), WalletAccount("b", "me", "bKash", "mobile", opening = 5400.0), WalletAccount("c", "me", "Dollar card", "card", "USD", 120.0)))
        MiniApps.categories.showForTests("me", listOf(WalletCategory("1", "me", "expense", "Food", budget = 3000.0)))
        val m = YearMonth.now()
        MiniApps.entries.showForTests("me", listOf(
            WalletEntry("1", "me", "a", "expense", 240.0, category = "Food", note = "Kacchi with Tanvir", happenedOn = at(0)), WalletEntry("2", "me", "b", "expense", 1200.0, category = "Bills", note = "Gas", happenedOn = m.atDay(1).toString()),
            WalletEntry("3", "me", "b", "income", 45000.0, category = "Salary", happenedOn = m.atDay(1).toString()), WalletEntry("4", "me", "c", "expense", 9.5, category = "Shopping", happenedOn = at(0))) +
            (1L..5L).map { WalletEntry("m$it", "me", "a", "expense", 1500.0 + it * 700, category = "Food", happenedOn = m.minusMonths(it).atDay(1).toString()) })
    }

    @Test fun tasks() { shot("mini-tasks") { TasksScreen({}, {}) }; shot("mini-tasks", true) { TasksScreen({}, {}) } }
    @Test fun calendar() { shot("mini-calendar") { CalendarScreen({}, {}, {}) }; shot("mini-calendar", true) { CalendarScreen({}, {}, {}) } }
    @Test fun notes() { shot("mini-notes") { NotesScreen {} }; shot("mini-notes", true) { NotesScreen {} }; shot("mini-note", true) { NoteEditor("1") {} } }
    @Test fun apps() { listOf(false, true).forEach { dark -> shot("mini-apps", dark) { AppsScreen {} } } }

    @Test fun notesOpenAndArrange() {
        fun n(id: String, at: String, place: Double? = null, labels: List<String> = emptyList()) = MiniNote(id, "me", id, createdAt = at, position = place, labels = labels)
        val old = n("old", "2026-12-01T00:00:00+00:00"); val mid = n("mid", "2026-12-02T00:00:00+00:00"); val new = n("new", "2026-12-03T00:00:00+00:00", labels = listOf("Work", "Home"))
        fun order(vararg x: MiniNote) = x.sortedByDescending { placeOf(it) }.map { it.id }
        assertEquals(listOf("new", "mid", "old"), order(old, mid, new))
        assertEquals(listOf("new", "old", "mid"), order(old.copy(position = placeBetween(new, mid)), mid, new))
        assertEquals(listOf("old", "new", "mid"), order(old.copy(position = placeBetween(null, new)), mid, new))
        assertEquals(listOf("mid", "old", "new"), order(old, mid, new.copy(position = placeBetween(old, null))))
        assertEquals(listOf(listOf("Home")), relabel(listOf(old, new), "Work", "Home").map { it.labels })
        assertEquals(listOf(listOf("Home")), relabel(listOf(old, new), "Work", null).map { it.labels })
        assertTrue(wiped(new).let { it.deleted && it.title.isEmpty() && it.labels.isEmpty() && it.id == "new" })
        assertEquals(listOf("https://porch.app/a", "www.bbc.com"), linksIn("See https://porch.app/a, and www.bbc.com. Not a.b"))
    }

    /** Tap a card, the note opens out of it; back closes it into the card again. */
    @Test fun noteGrowsOutOfItsCard() {
        val rule = androidx.compose.ui.test.junit4.createComposeRule()
        rule.apply(object : org.junit.runners.model.Statement() { override fun evaluate() {
            rule.setContent { com.porch.app.ui.theme.PorchTheme { NotesScreen {} } }
            rule.mainClock.autoAdvance = false
            rule.onNodeWithText("Book ideas").performClick()
            rule.mainClock.advanceTimeBy(130); save(rule, "mini-note-opening")
            rule.mainClock.autoAdvance = true; rule.waitForIdle()
            rule.onNodeWithContentDescription("Share", useUnmergedTree = true).assertDoesNotExist()
            rule.onNodeWithContentDescription("Pin").assertExists(); save(rule, "mini-note-open")
            rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle()
            rule.onNodeWithText("Search your notes").assertExists(); rule.onNodeWithText("Book ideas").assertExists(); save(rule, "mini-note-closed")
        } }, org.junit.runner.Description.EMPTY).evaluate()
    }
    private fun save(rule: androidx.compose.ui.test.junit4.ComposeContentTestRule, name: String) {
        val b = rule.onRoot().captureToImage().asAndroidBitmap()
        java.io.File("build/shots").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun walletPages() {
        val today = LocalDate.now()
        val plans = listOf(WalletPlan("p1", "me", "budget", amount = 9000.0), WalletPlan("p2", "me", "bill", "Internet", amount = 1000.0, category = "Mobile & internet", repeats = "month", nextOn = today.plusDays(2).toString()), WalletPlan("p3", "me", "bill", "Salary", amount = 45000.0, flow = "income", category = "Salary", repeats = "month", nextOn = today.plusDays(12).toString(), auto = true, accountId = "b"),
            WalletPlan("p4", "me", "lent", "Tanvir", amount = 2000.0, saved = 500.0, nextOn = today.minusDays(3).toString()), WalletPlan("p5", "me", "borrowed", "Nadia", amount = 700.0), WalletPlan("p6", "me", "goal", "New phone", emoji = "📱", amount = 30000.0, saved = 12000.0, nextOn = today.plusMonths(6).toString()))
        MiniApps.plans.showForTests("me", plans)
        val entries = MiniApps.entries.rows.value; val accounts = MiniApps.accounts.rows.value
        shot("mini-wallet-money") { WalletScreen {} }
        shot("mini-wallet-plans") { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) { PlansPage(plans, entries, balances(accounts, entries), emptyList(), "BDT", 5200.0, {}, {}, {}, {}) } }
        shot("mini-wallet-reports", true) { ReportsPage(java.time.YearMonth.now(), entries.filter { it.accountId != "c" }, entries, accounts.filter { it.currency == "BDT" }, emptyList(), "৳") {} }
        MiniApps.plans.showForTests("me", emptyList())
    }
    @Test fun walletAccount() {
        val card = WalletAccount("v", "me", "Visa Platinum", "card", opening = -4200.0, creditLimit = 50000.0, dueDay = 15)
        shot("wallet-account-edit", true) { Column { AccountFields(WalletAccount("b", "me", "DBBL Bank", "bank", opening = 18500.0), true, emptyList()) {} } }
        shot("wallet-account-card") { Column { AccountFields(card, true, emptyList()) {} } }
        val four = listOf(WalletAccount("a", "me", "Cash", "cash"), WalletAccount("b", "me", "bKash", "mobile"), WalletAccount("c", "me", "DBBL Bank", "bank"), card.copy(name = "Visa Platinum"))
        val worth = mapOf("a" to 500.0, "b" to 2480.5, "c" to 7200.25, "v" to -24150.75)
        listOf(true, false).forEach { dark -> shot("wallet-owes", dark) { Column { com.porch.app.ui.apps.TotalHead(four, worth, "BDT"); com.porch.app.ui.apps.AccountCards(four, worth, {}, {}) } } }
        shot("wallet-empty-month", true) { com.porch.app.ui.apps.EmptyMonth("Nothing this month yet. Tap + when you spend or get money.", java.time.YearMonth.of(2026, 12)) {} }
    }
    @Test fun wallet() { shot("mini-wallet") { WalletScreen {} }; shot("mini-wallet", true) { WalletScreen {} } }

    @Test fun sums() {
        fun e(kind: String, amount: Double, day: String, to: String? = null, note: String = "") = WalletEntry(day + amount + kind, "me", "a", kind, amount, to, if (kind == "expense") "Food" else "", note, day)
        val list = listOf(e("expense", 30.1, "2026-12-01"), e("income", 50.0, "2026-12-02"), e("transfer", 20.0, "2026-11-02", "b"), e("expense", 40.0, "2026-11-01"), e("expense", 500.0, "2026-11-28"))
        val b = balances(listOf(WalletAccount("a", "me", "a", opening = 1000.0), WalletAccount("b", "me", "b")), list)
        assertEquals(459.9, b["a"]!!, 0.0); assertEquals(20.0, b["b"]!!, 0.0)
        assertEquals(listOf(0.0, 540.0, 30.1), spentByMonth(list, YearMonth.of(2026, 12), 3).map { it.second })
        assertEquals(30.1 to 40.0, paceOf(list, LocalDate.parse("2026-12-24")))
        val tea = listOf(e("expense", 10.0, "2026-12-01", note = "Tea"), e("expense", 10.0, "2026-12-03", note = "tea "), e("expense", 99.0, "2026-12-03"))
        assertEquals(listOf("2026-12-03"), usuals(tea, "expense", LocalDate.parse("2026-12-24"), setOf("a")).map { it.happenedOn })
        assertTrue(entryMatches(tea[0], "TEA", emptyMap()) && entryMatches(tea[0], "10", emptyMap()) && !entryMatches(tea[0], "9", emptyMap()))
        assertEquals(listOf("950", "1.2k", "45k", "1.3m"), listOf(950.0, 1200.0, 45000.0, 1_300_000.0).map { shortMoney(it) })
    }
}
