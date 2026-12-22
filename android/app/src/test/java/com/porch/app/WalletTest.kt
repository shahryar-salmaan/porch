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

    @Test fun balancesFollowMoneyInOutAndMoved() {
        val list = listOf(
            e("1", "expense", 120.5, "cash"), e("2", "income", 5000.0, "bkash"),
            e("3", "transfer", 300.0, "cash", "bkash"), e("4", "expense", 999.0, "cash", deleted = true),
        )
        assertEquals(579.5, balance(cash, list), 0.001)
        assertEquals(5300.0, balance(bkash, list), 0.001)
    }
}
