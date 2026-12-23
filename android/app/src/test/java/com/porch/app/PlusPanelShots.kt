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

    private val people = listOf("Nadia Rahman", "Arif Hossain", "Rafi", "Mitu Akter").mapIndexed { i, n -> com.porch.app.data.MiniProfile("p$i", n.substringBefore(' ').lowercase(), n) }
    private val poll = com.porch.app.data.ChatPoll(listOf("Kacchi at Sultan's", "Pizza", "ঘরে রান্না করি"), votes = mapOf("p0" to listOf(0), "p1" to listOf(0), "p2" to listOf(1), "p3" to listOf(0)))

    @Test fun chatPoll() = listOf(false, true).forEach { dark -> shot("chat-poll", dark) {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            com.porch.app.ui.chats.ChatPollCard("Where do we eat on Friday?", poll, "p0", { id -> people.find { it.id == id } }, {}, {}, {})
            com.porch.app.ui.chats.ChatPollCard("Which days are you free?", com.porch.app.data.ChatPoll(listOf("Friday", "Saturday"), multi = true), "p0", { null }, {}, {}, {})
        }
    } }
    @Test fun pollSheets() = listOf(false, true).forEach { dark -> shot("poll-sheets", dark) {
        Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow).padding(top = 16.dp)) {
            com.porch.app.ui.chats.ChatPollMaker(false) { _, _, _ -> }
            com.porch.app.ui.chats.PollVotesBody(poll, { id -> people.find { it.id == id } }, { null }, true, {}, {})
        }
    } }
    @Test fun groupPanel() = shot("plus-group", true) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            PlusBody(MaterialTheme.colorScheme.surfaceContainerHighest, all.take(3) + PlusChoice(PorchIcons.Poll, "Poll") {} + all.drop(3), false) {}
        }
    }

    @Test fun votesMoveAndComeBack() {
        org.junit.Assert.assertEquals(listOf(1), poll.tapped("p0", 1))
        org.junit.Assert.assertEquals(emptyList<Int>(), poll.tapped("p0", 0))
        org.junit.Assert.assertEquals(listOf(0, 1), poll.copy(multi = true).tapped("p2", 0))
        org.junit.Assert.assertEquals(3, poll.with("p0", emptyList()).votes.size)
        val m = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<com.porch.app.data.Message>(
            """{"id":1,"chat_id":"c","body":"📊 Dinner?","created_at":"2026-12-23T10:00:00Z","poll":{"options":["a","b"],"multi":false,"ended":false,"votes":{"p1":[1]}}}""")
        org.junit.Assert.assertEquals(listOf("p1"), m.poll!!.votersOf(1))
        org.junit.Assert.assertFalse(m.canBeForwarded())
    }
}
