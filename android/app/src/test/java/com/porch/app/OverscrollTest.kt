package com.porch.app

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Velocity
import com.porch.app.ui.theme.PressableOverscroll
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A stretch that never quite ended must not swallow presses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OverscrollTest {
    @get:Rule val rule = createComposeRule()

    private val stuck = object : OverscrollFactory {
        override fun createOverscrollEffect() = object : OverscrollEffect {
            override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset) = performScroll(delta)
            override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) { performFling(velocity) }
            override val isInProgress = true
        }
        override fun equals(other: Any?) = this === other
        override fun hashCode() = 1
    }

    private fun presses(factory: OverscrollFactory): Int {
        var n = 0
        rule.setContent {
            CompositionLocalProvider(LocalOverscrollFactory provides factory) {
                LazyColumn { items(60) { i -> Text("Row $i", Modifier.clickable { n++ }) } }
            }
        }
        rule.onNodeWithText("Row 2").performTouchInput { click() }
        rule.waitForIdle()
        return n
    }

    @Test fun withoutOursThePressIsLost() = assertEquals(0, presses(stuck))
    @Test fun withOursItWorks() = assertEquals(1, presses(PressableOverscroll(stuck)))
}
