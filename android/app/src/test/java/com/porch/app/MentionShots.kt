package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.data.MentionSuggestion
import com.porch.app.ui.components.MentionTextField
import com.porch.app.ui.components.PostCard
import com.porch.app.ui.components.RichText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How @names look and work: in posts, comments and chats, and while typing. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MentionShots {
    @get:Rule val rule = createComposeRule()
    @org.junit.Before fun settings() { PorchApp.settings = com.porch.app.data.LocalSettings(org.robolectric.RuntimeEnvironment.getApplication()) }
    private val people = listOf(
        MentionSuggestion("chat-everyone", "everyone", "Everyone in this chat"),
        MentionSuggestion("b", "rafi.ahmed", "Rafi Ahmed", isFriend = true),
        MentionSuggestion("a", "rafia_k", "Rafia Karim", verified = "creator"),
        MentionSuggestion("c", "nadia", "Nadia Rahman", isFriend = true),
    )

    @Test fun looks() { Fake.signIn(); com.porch.app.data.MentionNames.forTests(com.porch.app.data.AppState.me!!.id, mapOf("rafi.ahmed" to "Rafi Ahmed", "nadia" to "Nadia Rahman")); listOf(false, true).forEach { dark -> shot("mentions", dark) { Column {
        PostCard(Fake.posts[1].copy(body = "Out by the river with @rafi.ahmed and @nadia"), {}, {}, {})
        PostCard(Fake.posts[0].copy(imageUrl = "x", body = "My old friend @rafi.ahmed 😁 came along, then we met @a_very_long_name_19 and @nadia for #cha at https://example.com/tea."), {}, {}, {})
        RichText("@nadia thank you!", {}, Modifier.padding(16.dp), MaterialTheme.typography.bodyMedium)
        listOf(Color(0xFF7A3DF0) to Color.White, MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurface).forEach { (bubble, ink) ->
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
                RichText("@everyone tea at five? @rafi.ahmed brings biscuits", {}, Modifier.padding(16.dp, 4.dp).clip(RoundedCornerShape(18.dp)).background(bubble).padding(14.dp, 9.dp).width(230.dp),
                    linkColor = ink, mentionColor = ink, chat = true)
            }
        }
    } } } }

    @Test fun typing() {
        Fake.signIn()
        fun at(s: String) = TextFieldValue(s, TextRange(s.length))
        val dark = mutableStateOf(false)
        rule.setContent { com.porch.app.ui.theme.PorchTheme(theme = if (dark.value) "dark" else "light") {
            androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) { Column(Modifier.padding(16.dp)) {
                MentionTextField(at("Tea with @nadia and @ra"), {}, "", plain = true, onImage = {}, localPeople = people.drop(1), minLines = 4)
                MentionTextField(at("@nadia hello @"), {}, "", chat = true, pill = true, onImage = {}, localPeople = people.drop(1), allowEveryone = true)
                MentionTextField(at("@nadia thank you"), {}, "", pill = true)
            } }
        } }
        listOf(false, true).forEach { dark.value = it; rule.waitForIdle(); rule.onRoot().captureRoboImage("build/shots/mentions-typing${if (it) "-dark" else ""}.png") }
    }

    /** Choosing a person finishes the name; the words stay where they were. */
    @Test fun choose() {
        Fake.signIn()
        val text = mutableStateOf(TextFieldValue("Hi @ra there", TextRange(6)))
        rule.setContent { com.porch.app.ui.theme.PorchTheme { MentionTextField(text.value, { text.value = it }, "", plain = true, onImage = {}, localPeople = people) } }
        rule.onNodeWithText("Rafi Ahmed").assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals("Hi @rafi.ahmed there", text.value.text); assertEquals(TextRange(15), text.value.selection) }
    }

    /** In a low window (chat heads with the keyboard up) the list stands over the messages; the box stays whole and in its place. */
    @Test fun lowWindow() {
        Fake.signIn()
        val text = mutableStateOf(TextFieldValue(""))
        rule.setContent { com.porch.app.ui.theme.PorchTheme(theme = "dark") { androidx.compose.material3.Surface(Modifier.width(380.dp).height(230.dp)) { Column {
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { androidx.compose.material3.Text("I'll talk with them", Modifier.padding(16.dp)) }
            val m = com.porch.app.ui.components.rememberMentions(text.value, { text.value = it }, "c", true, people.drop(1) + List(9) { MentionSuggestion("p$it", "person$it", "Person $it") })
            com.porch.app.ui.components.MentionsOver(m) { MentionTextField(text.value, { text.value = it }, "Message", Modifier.padding(8.dp), pill = true, onImage = {}, mentions = m, fieldModifier = Modifier.testTag("box")) }
        } } } }
        val before = rule.onNodeWithTag("box").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("box").performTextInput("@")
        rule.onNodeWithText("Everyone in this chat").assertIsDisplayed()
        assertEquals(before, rule.onNodeWithTag("box").fetchSemanticsNode().boundsInRoot)
        rule.onRoot().captureRoboImage("build/shots/mentions-low.png")
        rule.onNodeWithText("Rafi Ahmed").performClick()
        rule.runOnIdle { assertEquals("@rafi.ahmed ", text.value.text) }
        rule.onNodeWithTag("box").performTextInput("tea?")
        rule.runOnIdle { assertEquals("@rafi.ahmed tea?", text.value.text) }
        rule.onRoot().captureRoboImage("build/shots/mentions-chosen.png")
    }

    /** Backspace: first the space, then the whole name at once. */
    @Test fun backspace() {
        Fake.signIn()
        val text = mutableStateOf(TextFieldValue("Hi @ra", TextRange(6)))
        rule.setContent { com.porch.app.ui.theme.PorchTheme { MentionTextField(text.value, { text.value = it }, "", pill = true, onImage = {}, localPeople = people, fieldModifier = Modifier.testTag("box")) } }
        rule.onNodeWithText("Rafi Ahmed").performClick()
        rule.onNodeWithTag("box").requestFocus()
        fun back() { rule.onNodeWithTag("box").performKeyInput { pressKey(Key.Backspace) }; rule.waitForIdle() }
        back(); assertEquals("Hi @rafi.ahmed", text.value.text); rule.onNodeWithText("Nadia Rahman").assertDoesNotExist()
        back(); assertEquals("Hi ", text.value.text); assertEquals(TextRange(3), text.value.selection)
    }

    /** A tap opens the person; "@everyone" is nobody's profile. */
    @Test fun tap() {
        Fake.signIn()
        val opened = mutableListOf<String>(); val body = mutableStateOf("@Nadia.R")
        rule.setContent { com.porch.app.ui.theme.PorchTheme { RichText(body.value, { opened += it }) } }
        rule.onNodeWithText("@Nadia.R").performClick()
        rule.runOnIdle { body.value = "@everyone" }
        rule.onNodeWithText("@everyone").performClick()
        rule.runOnIdle { assertEquals(listOf("nadia.r"), opened) }
    }
}
