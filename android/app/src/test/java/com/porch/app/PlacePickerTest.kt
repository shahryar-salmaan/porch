package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.placeLabel
import com.porch.app.ui.apps.readPlaces
import com.porch.app.ui.apps.searchPlaces
import com.porch.app.ui.home.PostPieces
import com.porch.app.ui.home.FirstPlaces
import com.porch.app.ui.home.PlacePickerBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Picking a place for a post. The website's places.test.mjs has the same examples. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PlacePickerTest {
    @get:Rule val rule = createComposeRule()
    private val all = readPlaces(File("src/main/assets/places_bd.tsv").readText())
    private fun first(q: String) = searchPlaces(all, q).firstOrNull()?.let(::placeLabel)

    @Test fun findsPlaces() {
        assertEquals("Dhanmondi, Dhaka", first("dhanm"))
        assertEquals("Sylhet", first("সিলেট"))
        assertEquals("Cox's Bazar", first("cox"))
        assertEquals(null, first("  ")); assertEquals(null, first("zzzz"))
        FirstPlaces.forEach { n -> assertTrue(n, all.any { it.kind == 'c' && it.name == n }) }
    }

    @Test fun pictures() = listOf(false, true).forEach { dark ->
        shot("place-first", dark) { Column { PlacePickerBody("", {}, listOf("Tea stall, Lane 7"), all.filter { it.kind == 'c' && it.name in FirstPlaces }, emptyList(), null, false, {}, "Only the name is added to your post.", {}) } }
        shot("place-found", dark) { Column { PlacePickerBody("dhan", {}, emptyList(), emptyList(), searchPlaces(all, "dhan").take(5), null, false, {}, "", {}); PostPieces("", "Dhanmondi, Dhaka", emptyList(), {}, {}, {}, {}, {}, {}) } }
    }

    @Test fun profilePlaces() = listOf(false, true).forEach { dark ->
        shot("place-profile", dark) { Column(androidx.compose.ui.Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            com.porch.app.ui.profile.PlaceField("Current city", "Dhanmondi, Dhaka", {}, {}); com.porch.app.ui.profile.PlaceField("Hometown", "", {}, {})
            com.porch.app.ui.profile.LivedPlaces(mutableListOf("Sylhet", "London")) {}
        } }
    }

    @Test fun tapsPick() {
        val got = mutableListOf<String>()
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Column { PlacePickerBody("dhanm", {}, emptyList(), emptyList(), searchPlaces(all, "dhanm"), null, false, { got += it }, "", null) } } }
        rule.onNodeWithText("Dhanmondi").performClick()
        rule.onNodeWithText("Use \"dhanm\"").performClick()
        rule.runOnIdle { assertEquals(listOf("Dhanmondi, Dhaka", "dhanm"), got) }
    }
}
