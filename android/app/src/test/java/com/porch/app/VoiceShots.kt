package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.porch.app.ui.chats.HoldToTalk
import com.porch.app.ui.chats.MicButton
import com.porch.app.ui.chats.Released
import com.porch.app.ui.chats.VoiceBar
import com.porch.app.ui.chats.VoicePlayer
import com.porch.app.ui.chats.waveOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class VoiceShots {
    @get:Rule val rule = createComposeRule()
    private val talk = List(200) { (abs(sin(it * 0.21f)) * abs(sin(it * 0.047f + 1)) * 0.5f) }

    @Test fun pictures() { Fake.signIn(); listOf(false, true).forEach { dark ->
        shot("voice", dark) {
            val bar = MaterialTheme.colorScheme.surfaceContainerHigh
            val send = IconButtonDefaults.filledIconButtonColors()
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Triple(waveOf(talk), 6_000L, true), Triple(null, 31_000L, false), Triple(waveOf(talk.reversed()), 95_000L, false)).forEach { (w, ms, new) ->
                    Column(Modifier.background(bar, RoundedCornerShape(20.dp)).padding(8.dp)) { VoicePlayer("chat-media/a/$ms", ms, MaterialTheme.colorScheme.onSurface, w, unheard = new) }
                }
                val m = Modifier.fillMaxWidth().height(64.dp)
                VoiceBar(true, false, 3_000, talk.take(45), null, bar, send, m)
                VoiceBar(true, false, 14_000, talk, 0f, bar, send, m)
                VoiceBar(true, false, 14_000, talk, 0.5f, bar, send, m)
                VoiceBar(true, false, 14_000, talk, 1f, bar, send, m)
                VoiceBar(true, true, 14_000, talk, null, bar, send, m)
                VoiceBar(true, true, 14_000, talk, null, bar, send, m, review = "/x/voice.m4a")
            }
        }
        shot("emoji-panel", dark) {
            Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) { listOf(true, false).forEach { emoji -> androidx.compose.foundation.layout.Box(Modifier.height(330.dp).padding(bottom = 16.dp)) {
                com.porch.app.ui.chats.EmojiAndStickers(emoji, true, {}, {}, {}, {}) {
                    com.porch.app.ui.chats.StickerBoard(listOf("cat-hello"), emptyList(), emptyList(), false, {}, null, {}, {}, Modifier)
                }
            } } }
        }
    } }

    @Test fun microphone() {
        val done = mutableListOf<String>()
        rule.setContent { MicButton({ done += "tap" }, HoldToTalk({ done += "start"; true }, {}, { done += it.name })) }
        val mic = rule.onNodeWithContentDescription("Record a voice message")
        mic.performTouchInput { down(center); advanceEventTime(60); up() }
        rule.waitForIdle()
        assertEquals(listOf("tap"), done); done.clear()
        mic.performTouchInput { down(center); advanceEventTime(400); moveBy(Offset(-10f, 0f)); advanceEventTime(400); up() }
        rule.waitForIdle()
        assertEquals(listOf("start", Released.Send.name), done); done.clear()
        mic.performTouchInput { down(center); advanceEventTime(400); moveBy(Offset(-900f, 0f)); advanceEventTime(100); up() }
        rule.waitForIdle()
        assertEquals(listOf("start", Released.Cancel.name), done)
    }
}
