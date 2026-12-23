package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.porch.app.ui.chats.ChatMessageBar
import com.porch.app.ui.chats.ComposerActions
import com.porch.app.ui.chats.PlusBody
import com.porch.app.ui.chats.PlusChoice
import com.porch.app.ui.components.PorchIcons
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h700dp-xxhdpi")
class PlusPanelShots {
    private val all = listOf(PlusChoice(PorchIcons.Camera, "Camera") {}, PlusChoice(PorchIcons.Photos, "Photos") {}, PlusChoice(PorchIcons.Mic, "Voice") {},
        PlusChoice(PorchIcons.Game, "Game") {}, PlusChoice(PorchIcons.Coins, "Coins") {})

    @Test fun plusPanel() = listOf(false, true).forEach { dark -> shot("plus-panel", dark) {
        val tile = MaterialTheme.colorScheme.surfaceContainerHighest
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            listOf(all to false, all to true, all.filter { it.label != "Voice" } to false).forEach { (choices, paste) ->
                ChatMessageBar(TextFieldValue(""), {}, tile, ComposerActions({}, {}, {}, {}, {}, {}), Modifier.padding(8.dp), plusOpen = true)
                PlusBody(tile, choices, paste) {}
            }
        }
    } }
}
