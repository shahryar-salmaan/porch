package com.porch.app

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.porch.app.data.MiniApps
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletEntry
import com.porch.app.ui.apps.WalletEyes
import com.porch.app.ui.apps.WalletScreen
import com.porch.app.ui.theme.PorchTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth

/** The Wallet as people use it, with made-up money: an entry on the number pad, an account's page, paying a card with a fee, the calendar, hidden amounts. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w392dp-h850dp-xhdpi")
class WalletLookTest {
    @get:Rule val rule = createComposeRule()

    @Before fun fill() {
        fakeApp(); Fake.signIn(); WalletEyes.setForTests(false)
        val m = YearMonth.now(); val noon = java.time.LocalDate.now().atTime(12, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toString(); val today = java.time.LocalDate.now().toString()
        MiniApps.plans.showForTests("me", emptyList()); MiniApps.categories.showForTests("me", emptyList())
        MiniApps.accounts.showForTests("me", listOf(
            WalletAccount("a", "me", "Cash", "cash", opening = 3000.0), WalletAccount("b", "me", "bKash", "mobile", opening = 8000.0), WalletAccount("c", "me", "City Bank", "bank", opening = 42000.0),
            WalletAccount("d", "me", "Visa", "card", opening = -2000.0, creditLimit = 50000.0, dueDay = 15)))
        MiniApps.entries.showForTests("me", listOf(
            WalletEntry("1", "me", "a", "expense", 60.0, category = "Transport", note = "Rickshaw", happenedOn = today, createdAt = noon), WalletEntry("2", "me", "a", "expense", 320.0, category = "Food", note = "Kacchi", happenedOn = today, createdAt = noon),
            WalletEntry("3", "me", "c", "income", 30000.0, category = "Salary", happenedOn = m.atDay(1).toString()), WalletEntry("4", "me", "d", "expense", 1500.0, category = "Shopping", note = "Shoes", happenedOn = m.atDay(1).toString()),
            WalletEntry("5", "me", "c", "transfer", 5000.0, "b", happenedOn = m.atDay(1).toString())))
    }
    private fun start(dark: Boolean = true) { rule.setContent { PorchTheme(theme = if (dark) "dark" else "light") { WalletScreen {} } }; rule.waitForIdle() }
    private fun save(name: String) {
        // the newest window, so a sheet or question over the screen is what is seen
        val g = Class.forName("android.view.WindowManagerGlobal"); val f = g.getDeclaredField("mViews").apply { isAccessible = true }
        val v = (f.get(g.getMethod("getInstance").invoke(null)) as List<*>).last() as android.view.View
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        java.io.File("build/shots").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun entries() = MiniApps.entries.rows.value

    @Test fun writeSomethingDown() {
        start(); save("wallet-home")
        rule.onNodeWithContentDescription("Add money in or out").performClick(); rule.waitForIdle()
        listOf("1", "2", "0", "+", "4", "5").forEach { rule.onAllNodesWithText(it).onLast().performClick() }
        rule.onNodeWithText("= ৳165").assertExists()
        rule.onAllNodesWithText("Food").onLast().performClick(); rule.waitForIdle(); save("wallet-entry")
        // the note: what was chosen stays in sight, and what was written before is one tap away
        rule.onNodeWithText("Note").performClick(); rule.waitForIdle(); save("wallet-entry-note")
        rule.onAllNodesWithText("Food").onLast().assertIsDisplayed(); rule.onAllNodesWithText("Today").onLast().assertIsDisplayed()
        rule.onAllNodesWithText("Kacchi").onLast().performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Note").performTextInput(" house"); rule.waitForIdle()
        rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        assertEquals("Kacchi house", entries().first { it.amount == 165.0 && it.category == "Food" }.note)
        rule.onAllNodesWithText("Kacchi house").onLast().performClick(); rule.waitForIdle(); rule.onAllNodesWithContentDescription("More").onLast().performClick(); rule.waitForIdle(); save("wallet-entry-again")
        rule.onNodeWithText("Add again today").performClick(); rule.waitForIdle()
        assertEquals(2, entries().count { it.note == "Kacchi house" })
    }

    @Test fun payTheCard() {
        start(false)
        rule.onNodeWithText("You owe ৳3,500 on cards").assertExists()
        rule.onNodeWithText("Visa").performClick(); rule.waitForIdle()
        rule.onNodeWithText("৳46,500 left of ৳50,000").assertExists(); save("wallet-card")
        rule.onNodeWithText("Pay the card").performClick(); rule.waitForIdle(); save("wallet-pay")
        rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        entries().first { it.toAccountId == "d" }.let { assertEquals(3500.0, it.amount, 0.0); assertEquals("b", it.accountId) }
    }

    @Test fun calendarAndHiddenAmounts() {
        start()
        rule.onNodeWithText("Calendar").performClick(); rule.waitForIdle(); rule.onNodeWithText("Went out").assertExists(); save("wallet-calendar")
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Kacchi")); rule.waitForIdle(); save("wallet-calendar-day")
        rule.onNodeWithText("Reports").performClick(); rule.waitForIdle(); save("wallet-reports")
        rule.onNodeWithText("Plans").performClick(); rule.waitForIdle(); save("wallet-plans")
        rule.onNodeWithText("Money").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Hide amounts").performClick(); rule.waitForIdle(); save("wallet-hidden")
        rule.onNodeWithText("You owe ৳••• on cards").assertExists()
        rule.onNodeWithContentDescription("Show amounts").performClick()
    }

    /** History from another app: seen first, then added, and taken out again. What an account shows stays as it was. */
    @Test fun bringInHistory() {
        val before = entries().size
        fun shows() = com.porch.app.ui.apps.balances(MiniApps.accounts.rows.value, entries())["a"]
        val showed = shows()
        val file = "Date,Type,Amount,Account,To,Category,Note\n03/04/2026,Expense,120,cash,,Foods,Lunch\n04/04/2026,Income,9000,Brac Bank,,Salary,\n05/04/2026,Transfer,2000,Brac Bank,Cash,,\n06/04/2026,Expense,80,Cash,,Cat shop,\nTotal,,5,,,,"
        rule.setContent { PorchTheme(theme = "dark") {
            val accounts by MiniApps.accounts.rows.collectAsState(); val entries by MiniApps.entries.rows.collectAsState(); val cats by MiniApps.categories.rows.collectAsState()
            com.porch.app.ui.apps.WalletImportSheet("me", accounts, entries, cats, "BDT", file) {}
        } }
        rule.waitUntil(5000) { rule.onAllNodesWithText("4 entries").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("3 Apr 2026").assertExists(); save("wallet-import")
        rule.onNodeWithText("Add 4 entries").performScrollTo().performClick(); rule.waitForIdle(); save("wallet-imported")
        assertEquals(before + 4, entries().size); assertEquals(showed, shows())
        rule.onNodeWithText("Take them out again").performClick(); rule.waitForIdle()
        assertEquals(before, entries().size); assertEquals(showed, shows())
    }

    /** Categories with Porch's icons, and one of your own with an icon or an emoji. */
    @Test fun icons() {
        MiniApps.categories.showForTests("me", listOf(com.porch.app.data.WalletCategory("k", "me", "expense", "Cat food", "🐾"), com.porch.app.data.WalletCategory("l", "me", "expense", "Pizza night", "🍕")))
        start()
        rule.onNodeWithContentDescription("More").performClick(); rule.waitForIdle(); save("wallet-menu"); rule.onNodeWithText("Categories and budgets").performClick(); rule.waitForIdle(); save("wallet-categories")
    }
    /** The icons to choose from (the whole window is opened by the test phone: typing in a pop-up never settles here). */
    @Test fun chooseIcon() {
        var got = "🏷️"
        rule.setContent { PorchTheme(theme = "dark") { val now = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(got) }; androidx.compose.material3.Surface { com.porch.app.ui.apps.IconChoice(now.value) { now.value = it; got = it } } } }
        rule.onAllNodesWithContentDescription("🍔")[0].performClick(); rule.waitForIdle(); save("wallet-icons")
        assertEquals("🍔", got)
    }

    /** On a small phone, and with a move's extra rows, Save can still be pressed. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi") fun saveInSightOnSmallPhones() {
        start()
        rule.onNodeWithContentDescription("Add money in or out").performClick(); rule.waitForIdle()
        listOf("7", "0", "0", "0").forEach { rule.onAllNodesWithText(it).onLast().performClick() }; rule.waitForIdle()
        save("wallet-small"); rule.onNodeWithText("Save").assertIsDisplayed(); rule.onNodeWithText("Note").assertIsDisplayed()
        rule.onNodeWithText("Moved").performClick(); rule.waitForIdle(); save("wallet-small-move"); rule.onNodeWithText("To").assertIsDisplayed(); rule.onNodeWithText("Add a fee").assertIsDisplayed()
        val screen = 640f; val at = rule.onNodeWithText("Save").fetchSemanticsNode().boundsInWindow
        org.junit.Assert.assertTrue("Save ends at ${at.bottom / 2}", at.bottom / 2 <= screen && at.height / 2 >= 10)
        rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        assertEquals("transfer", entries().first { it.amount == 7000.0 }.kind)
    }

    /** A card that must be paid soon stands under Coming up; Pay moves what is owed into it. */
    @Test fun cardToPay() {
        MiniApps.accounts.showForTests("me", MiniApps.accounts.rows.value.map { if (it.id == "d") it.copy(dueDay = java.time.LocalDate.now().plusDays(3).dayOfMonth) else it })
        MiniApps.entries.showForTests("me", MiniApps.entries.rows.value.filter { it.toAccountId != "d" })
        MiniApps.plans.showForTests("me", listOf(com.porch.app.data.WalletPlan("p", "me", "lent", "Tanvir", amount = 800.0, nextOn = java.time.LocalDate.now().plusDays(1).toString())))
        start()
        rule.onNodeWithText("Got back").assertExists()   // money promised back stands there too
        rule.onNodeWithText("Coming up").assertExists(); save("wallet-coming")
        rule.onNodeWithText("Pay").performClick(); rule.waitForIdle(); save("wallet-coming-pay")
        rule.onNodeWithText("Moved").assertExists()
    }

    /** A new account: what it is comes first, and its sign and colour follow; then only a name and an amount. */
    @Test fun newAccount() {
        start()
        rule.onNodeWithContentDescription("More").performClick(); rule.waitForIdle(); rule.onAllNodesWithText("Add account").onLast().performClick(); rule.waitForIdle(); save("wallet-new-account")
        rule.onNodeWithText("Nagad").performClick(); rule.waitForIdle(); save("wallet-new-account-form")
        rule.onNodeWithText("How much is in it now?").performTextInput("750"); rule.waitForIdle(); rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        MiniApps.accounts.rows.value.first { it.name == "Nagad" }.let { assertEquals("mobile", it.kind); assertEquals(750.0, it.opening, 0.0) }
    }

    /** The first time: each place filled in is an account of its own; its sheet has no note about others (the owner took it out). */
    @Test fun firstTime() {
        MiniApps.accounts.showForTests("me", emptyList()); MiniApps.entries.showForTests("me", emptyList())
        start()
        rule.onNodeWithText("Cash").performTextInput("500"); rule.onNodeWithText("bKash").performTextInput("1200"); rule.waitForIdle(); save("wallet-first")
        rule.onNodeWithText("Start").performClick(); rule.waitForIdle()
        assertEquals(listOf("Cash" to 500.0, "bKash" to 1200.0), MiniApps.accounts.rows.value.map { it.name to it.opening }.sortedBy { it.second })
        rule.onNodeWithText("bKash").performClick(); rule.waitForIdle(); rule.onNodeWithText("Edit").performClick(); rule.waitForIdle(); save("wallet-another")
        rule.onNodeWithText("Add another").assertDoesNotExist(); rule.onNodeWithText("How much is in it now?").assertExists(); rule.onAllNodesWithText("1200").onLast().assertExists()
        assertEquals(2, MiniApps.accounts.rows.value.size)
    }

    @Test fun setBalance() {
        start()
        rule.onNodeWithText("Cash").performClick(); rule.waitForIdle(); save("wallet-account")
        rule.onNodeWithText("Edit").performClick(); rule.waitForIdle(); save("wallet-edit")
    }
}
