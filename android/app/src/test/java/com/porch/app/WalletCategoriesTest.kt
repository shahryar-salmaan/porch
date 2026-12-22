package com.porch.app

import com.porch.app.data.WalletCategory
import com.porch.app.ui.apps.walletCategories
import com.porch.app.ui.apps.categoryEmoji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletCategoriesTest {
    private fun row(name: String, emoji: String = "", hidden: Boolean = false, kind: String = "expense", budget: Double? = null, deleted: Boolean = false) =
        WalletCategory(name + kind, "p", kind, name, emoji, hidden, budget, deleted = deleted)

    @Test fun builtInsThenYoursThenOther() {
        val list = walletCategories("expense", listOf(row("Tea", "☕"), row("Rent", hidden = true), row("food", "🍔", budget = 5000.0)))
        assertEquals("Food", list.first().name)
        assertEquals("🍔", list.first().emoji)                 // your emoji on a built-in one
        assertEquals(5000.0, list.first().budget)
        assertFalse(list.any { it.name == "Rent" })             // hidden
        assertEquals("Tea", list[list.size - 2].name)           // yours after the built-in ones
        assertEquals("Other", list.last().name)
        assertTrue(walletCategories("expense", listOf(row("Rent", hidden = true)), withHidden = true).first { it.name == "Rent" }.hidden)
    }

    @Test fun deletedAndOtherKindsAreLeftOut() {
        val list = walletCategories("income", listOf(row("Tea", "☕"), row("Bonus", "🎊", kind = "income"), row("Gone", kind = "income", deleted = true)))
        assertTrue(list.any { it.name == "Bonus" })
        assertFalse(list.any { it.name == "Tea" || it.name == "Gone" })
        assertEquals("☕", categoryEmoji("tea", listOf(row("Tea", "☕"))))
    }
}
