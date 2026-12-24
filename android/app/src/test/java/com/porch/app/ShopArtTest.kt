package com.porch.app

import com.porch.app.data.ArtLayer
import com.porch.app.data.Shop
import com.porch.app.data.ShopArt
import com.porch.app.data.ShopItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ShopArtTest {
    @Test fun `drawings the phone has are put back, new ones stay`() {
        val had = listOf(ArtLayer("M0 0"))
        val new = listOf(ArtLayer("M1 1"))
        val shop = Shop(items = listOf(
            ShopItem("a", "frame", artKey = "k1"), ShopItem("b", "frame", art = new, artKey = "k2"), ShopItem("c", "theme"), ShopItem("d", "frame", artKey = "gone")))
        assertEquals(listOf(had, new, null, null), ShopArt.merge(shop, mapOf("k1" to had)).items.map { it.art })
    }
}
