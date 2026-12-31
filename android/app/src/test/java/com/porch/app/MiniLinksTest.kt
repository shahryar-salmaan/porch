package com.porch.app

import com.porch.app.data.CheckItem
import com.porch.app.data.MiniNote
import com.porch.app.data.WalletPlan
import com.porch.app.ui.apps.moneyDays
import com.porch.app.ui.apps.taskFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The mini apps working together; the same examples in tests/mini-apps.test.mjs. */
class MiniLinksTest {
    private fun pick(title: String, body: String, list: List<CheckItem>? = null) = taskFrom(MiniNote("n", "me", title, body, list), "i")?.let { Triple(it.title, it.notes, it.steps?.map { s -> s.t }) }

    @Test fun `a note becomes a task`() {
        assertEquals(Triple("Trip", "Pack\nBuy tickets", null), pick("Trip", " Pack\nBuy tickets "))
        assertEquals(Triple("Call Abbu", "about Eid", null), pick("", "Call Abbu\nabout Eid"))
        assertEquals(Triple("Shopping", "", listOf("Rice", "Oil")), pick("Shopping", "", listOf(CheckItem("Rice", true), CheckItem(" "), CheckItem("Oil"))))
        assertEquals(Triple("Rice", "", listOf("Oil")), pick("", "", listOf(CheckItem("Rice"), CheckItem("Oil"))))
        assertNull(pick(" ", " "))
    }

    @Test fun `the Wallet stands in the Calendar`() {
        fun p(id: String, kind: String) = WalletPlan(id, "me", kind, id, amount = 5.0, nextOn = "2026-12-31")
        val days = moneyDays(listOf(p("rent", "bill").copy(repeats = "month", day = 31), p("tanvir", "lent"), p("phone", "goal"), p("old", "borrowed").copy(done = true)), LocalDate.of(2027, 2, 28))
        assertEquals(listOf("2026-12-31 rent,tanvir", "2027-01-31 rent", "2027-02-28 rent"), days.toSortedMap().map { (d, l) -> "$d ${l.joinToString(",") { it.id }}" })
    }
}
