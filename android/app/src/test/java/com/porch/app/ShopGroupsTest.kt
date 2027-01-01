package com.porch.app

import com.porch.app.data.ShopItem
import com.porch.app.ui.apps.shopGroups
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same examples as tests/shop-groups.test.mjs. */
class ShopGroupsTest {
    private fun say(packs: List<String>, together: Boolean = true) =
        shopGroups(packs.mapIndexed { n, pack -> ShopItem(id = "$n", kind = "frame", name = "x", pack = pack) }, together)
            .map { (pack, things) -> "$pack:" + things.joinToString(",") { it.id } }

    @Test fun `single things of neighbouring sets stand together, everything else keeps its heading`() {
        assertEquals(listOf("null:0,1,2", "Anime:3,4"), say(listOf("After Hours", "Polar Glass", "Red Silk", "Anime", "Anime")))
        assertEquals(listOf("Palestine:0", "Anime:1,2", ":3"), say(listOf("Palestine", "Anime", "Anime", "")))
        assertEquals(listOf("Anime:0", "Dark:1"), say(listOf("Anime", "Dark"), together = false))
        assertEquals(emptyList<String>(), say(emptyList()))
    }
}
