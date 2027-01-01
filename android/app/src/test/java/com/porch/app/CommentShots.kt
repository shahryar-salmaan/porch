package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.porch.app.data.Comment
import com.porch.app.data.CommentReaction
import com.porch.app.data.MiniProfile
import com.porch.app.ui.home.CommentChoices
import com.porch.app.ui.home.CommentOrderPick
import com.porch.app.ui.home.CommentRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class CommentShots {
    @get:Rule val rule = createComposeRule()
    @org.junit.Before fun settings() { PorchApp.settings = com.porch.app.data.LocalSettings(org.robolectric.RuntimeEnvironment.getApplication()) }
    private fun c(id: Long, who: String, name: String, body: String, to: Long? = null) = Comment(id = id, postId = 1, authorId = who, body = body, replyTo = to,
        createdAt = java.time.Instant.now().minusSeconds(86_400 * 4).toString(), author = MiniProfile(who, name.lowercase().replace(' ', '_'), name, verified = if (who == "b") "creator" else null))
    private fun r(id: Long, vararg e: String) = e.mapIndexed { i, k -> CommentReaction(id, if (i == 0) "me" else "p$i", k) }

    @Test fun comments() { Fake.signIn(); listOf(false, true).forEach { dark -> shot("comments", dark) {
        @androidx.compose.runtime.Composable fun row(c: Comment, re: List<CommentReaction> = emptyList(), pinned: Boolean = false, reply: Boolean = false, author: Boolean = false) =
            CommentRow(c, pinned = pinned, onPin = {}, canDelete = true, canReport = true, onOpenProfile = {}, onReply = {}, onDelete = {}, onReport = {}, isReply = reply, reactions = re, meId = "me", byAuthor = author)
        Column {
            CommentOrderPick("top") {}
            row(c(1, "a", "Sam Hasan", "Hey"), r(1, "love"), pinned = true)
            row(c(2, "me", "Shahryar Salmaan", "@sam Welcome 😁", 1), reply = true, author = true)
            row(c(3, "b", "Ritz", "The lake looked lovely this morning. Who is coming on Friday, and should we bring tea?"), r(3, "love", "haha", "love", "wow"))
            row(c(4, "d", "Arashi", "Hi"), r(4, "love").map { it.copy(profileId = "z") })
            row(c(5, "e", "Khubaib", "👌").copy(failed = true))
            row(c(6, "f", "Nadia", "The view from the roof").copy(imageUrl = "https://x.supabase.co/a.jpg"))
            com.porch.app.ui.home.CommentPhotoPreview("content://x/1") {}
            Column(Modifier.padding(8.dp)) { CommentChoices(c(1, "a", "Sam", "Hey"), false, {}, {}, {}, {}, {}, {}) }
        }
    } } }

    /** Press and hold opens the choices; the heart always gives a heart, whatever your quick reaction is. */
    @Test fun holdAndReact() {
        Fake.signIn()
        var got: String? = null; var deleted = 0
        rule.setContent { com.porch.app.ui.theme.PorchTheme { CommentRow(c(1, "a", "Sam Hasan", "Good morning"), pinned = false, onPin = null, canDelete = true, canReport = true,
            onOpenProfile = {}, onReply = {}, onDelete = { deleted++ }, onReport = {}, meId = "me", reactions = listOf(CommentReaction(1, "z", "haha")), onReact = { got = it }) } }
        rule.onNodeWithContentDescription("React").performClick()
        rule.runOnIdle { assertEquals("love", got) }
        // the pill opens who reacted
        rule.onNodeWithContentDescription("1 reaction, see who").performClick()
        rule.onNodeWithText("Reactions").assertExists()
        androidx.test.espresso.Espresso.pressBack()
        rule.waitForIdle()
        rule.onNodeWithText("Good morning").performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        rule.runOnIdle { assertEquals(1, deleted) }
    }

    /** The sheet over the feed, as it opens, covering the screen, and while it loads. */
    @Test fun sheet() {
        fakeApp(); Fake.signIn()
        val said = listOf(c(1, "a", "Sam Hasan", "The light in this one 😍"), c(2, "me", "Shahryar Salmaan", "Thank you, it was even better there", 1), c(3, "b", "Ritz", "The lake looked lovely this morning. Who is coming on Friday, and should we bring tea?"),
            c(4, "d", "Arashi", "Count me in"), c(5, "e", "Khubaib", "👌"), c(6, "f", "Nadia", "I'll bring the biscuits"), c(7, "g", "Tia", "Is there parking near the gate?"), c(8, "h", "Dip", "Yes, behind the shop"))
        com.porch.app.ui.home.CommentsKept.keep("me", 2, com.porch.app.ui.home.CommentsKept.Kept(said, mapOf(1L to r(1, "love", "love", "love"), 3L to r(3, "love", "haha")), 1))
        val open = androidx.compose.runtime.mutableStateOf(2L)
        rule.setContent { com.porch.app.ui.theme.PorchTheme(theme = "dark") { androidx.compose.material3.Surface {
            Column(Modifier.padding(top = 30.dp)) { Fake.posts.forEach { com.porch.app.ui.components.PostCard(it, {}, {}, {}) } }
            androidx.compose.runtime.key(open.value) { com.porch.app.ui.home.CommentsSheet(Fake.posts.first { it.id == open.value }, {}, {}) }
        } } }
        rule.waitForIdle(); com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/sheet-open-dark.png")
        rule.onNodeWithText("Comments").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, -height * 1.5f)) }; up() }
        rule.waitForIdle(); com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/sheet-full-dark.png")
        rule.mainClock.autoAdvance = false; androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { open.value = 1L }
        repeat(90) { rule.mainClock.advanceTimeByFrame() }; com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/sheet-loads-dark.png")
    }

    @Test fun loading() = shot("comments-load", true) { com.porch.app.ui.components.CommentSkeletons() }
}
