package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.porch.app.ui.chats.VoicePlayback
import com.porch.app.ui.chats.VoicePlayer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A voice message that is playing: the time moves with it, and the speed stays on one line. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class VoicePlayerTest {
    @get:Rule val rule = createComposeRule()
    private fun set(name: String, value: Any?, type: Class<*>) = VoicePlayback::class.java.getDeclaredMethod("set$name", type).apply { isAccessible = true }.invoke(VoicePlayback, value)
    private fun plays(at: Long) = rule.runOnIdle {
        set("Ref", "clip", String::class.java); set("Duration", 59_000L, Long::class.java); set("Position", at, Long::class.java); set("Speed", 1.5f, Float::class.java)
    }
    @After fun stop() { VoicePlayback.stop(); set("Speed", 1f, Float::class.java) }

    @Test fun theTimeMovesWithTheClip() {
        rule.setContent { com.porch.app.ui.theme.PorchTheme { VoicePlayer("clip", 59_000, Color.White) } }
        rule.onNodeWithText("0:59").assertExists()
        plays(16_000); rule.onNodeWithText("0:16").assertExists()
        plays(17_000); rule.onNodeWithText("0:17").assertExists()
    }

    @Test fun theSpeedStaysOnOneLine() {
        val sizes = listOf(1f, 1.15f, 1.3f, 1.5f)
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Column { sizes.forEach { big ->
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, big)) { VoicePlayer(if (big == now) "clip" else "other$big", 59_000, Color.White) }
        } } } }
        sizes.forEach { big ->
            rule.runOnIdle { now = big }; plays(16_000)
            val b = rule.onNodeWithContentDescription("Playback speed 1.5×").getUnclippedBoundsInRoot()
            assertTrue("$big: ${b.bottom - b.top} high", b.bottom - b.top < 24.dp * big)
            assertTrue("$big: ${b.right - b.left} wide, the letters are not cut", b.right - b.left < 44.dp * big)
        }
    }
    private var now by androidx.compose.runtime.mutableStateOf(1f)
}
