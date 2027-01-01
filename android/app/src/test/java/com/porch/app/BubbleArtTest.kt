package com.porch.app

import com.porch.app.data.ShopItem
import com.porch.app.ui.components.BubbleArt
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Chat bubbles from the shop: the same examples as in the website's tests/bubbles.test.mjs. */
@RunWith(RobolectricTestRunner::class)
class BubbleArtTest {
    private val panda = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(ShopItem.serializer(),
        """{"id":"p","name":"P","kind":"bubble","price":1,"colors":["#ffffff","#eeeeee","#111111","#111111"],"style":"20 10 20 20 100|tl 40 -8 -20|br 40 10 0|bl 20 20 8|<tr 20 0 0",
            "art":[{"d":"M0 0"},{"d":"M0 0","g":1},{"d":"M0 0","g":2},{"d":"M0 0","g":3}]}""")

    private fun sizes(first: Boolean, last: Boolean) = BubbleArt.of(panda, first, last)!!.run {
        listOf(above, below, left, right, least, outLeft, outRight).map { Math.round(it.value * 10) / 10.0 }
    }

    @Test fun drawingsOnTopBelongToTheFirstAndThoseBelowToTheLast() {
        assertEquals(listOf(4, 2, 0, 2), listOf(true to true, true to false, false to false, false to true).map { (f, l) -> BubbleArt.of(panda, f, l)!!.places.size })
        assertEquals(listOf(17.0, 8.5, 17.0, 16.5, 85.0, 6.8, 8.5), sizes(true, true))
        assertEquals(listOf(17.0, 0.0, 17.0, 4.0, 85.0, 6.8, 8.5), sizes(true, false))
        assertEquals(listOf(0.0, 0.0, 4.0, 4.0, 0.0, 6.8, 8.5), sizes(false, false))
        assertEquals(listOf(0.0, 8.5, 4.0, 16.5, 85.0, 6.8, 8.5), sizes(false, true))
        // a little room is kept by the whole row, so the words start at the same place
        val game = panda.copy(id = "g", style = "20 10 10 20 100|tl 40 -8 -20|br 40 10 0")
        assertEquals(listOf(8.5f to 4f, 8.5f to 4f, 8.5f to 16.5f), listOf(true to false, false to false, false to true).map { (f, l) -> BubbleArt.of(game, f, l)!!.run { left.value to right.value } })
    }

    /** A number box that says "password" brings up saved passwords, and many phones then refuse screenshots. */
    @Test fun noNumberBoxIsAPassword() {
        val found = java.io.File("src/main/java").walkTopDown().filter { it.extension == "kt" && "KeyboardType.NumberPassword" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
