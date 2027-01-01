package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.data.MiniProfile
import com.porch.app.data.NotificationRow
import com.porch.app.data.PostSnippet
import com.porch.app.data.Repo
import com.porch.app.data.Said
import com.porch.app.ui.people.CommentToShow
import com.porch.app.ui.people.NotificationItem
import com.porch.app.ui.people.saidLine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A comment's words on its notification. The same examples as tests/comment-notes.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h500dp-420dpi")
class SaidItTest {
    @get:Rule val rule = createComposeRule()
    private val at = "2027-01-01T10:00:00.123456+00:00"
    private fun who(id: String, name: String) = MiniProfile(id = id, username = id, displayName = name)
    private fun note(kind: String, id: Long = 1, post: Long = 7, time: String = at, by: String = "rafi", name: String = "Rafi Khan", said: Said? = null) =
        NotificationRow(id, kind, true, time, postId = post, actor = who(by, name), post = PostSnippet(body = "Evening by the river"), said = said)
    private val comment = Json.parseToJsonElement(
        """{"id":5,"post_id":7,"author_id":"rafi","created_at":"$at","body":"Nice light!","image_url":null,"comment_reactions":[{"emoji":"love"}]}""").jsonObject

    @Test fun theVerySameMomentPostAndPerson() {
        fun said(n: NotificationRow) = Repo.joinComments(listOf(n), listOf(comment)).single().said
        assertEquals(Said(5, "Nice light!", false, "love"), said(note("comment")))
        assertEquals(5L, said(note("comment_reply"))?.id)
        assertNull(said(note("like")))
        assertNull(said(note("comment", time = "2027-01-01T10:00:00.123457+00:00")))
        assertNull(said(note("comment", by = "mim")))
        assertNull(said(note("comment", post = 8)))
    }

    @Test fun itsWordsAPhotoOrNothingForAMutedWord() {
        assertEquals("Nice light!", saidLine(Said(1, " Nice light! "), emptyList()))
        assertEquals("📷 Photo", saidLine(Said(1, "", photo = true), emptyList()))
        assertNull(saidLine(Said(1, "Nice light!"), listOf("light")))
    }

    @Test fun aReactionToYourCommentShowsYourCommentNotThePost() {
        val heart = Json.parseToJsonElement("""{"profile_id":"rafi","created_at":"$at","comments":{"id":9,"post_id":7,"body":"Here you go","image_url":"x"}}""").jsonObject
        fun said(n: NotificationRow) = Repo.joinComments(listOf(n), listOf(comment), listOf(heart)).single().said
        assertEquals(Said(9, "Here you go", photo = true, yours = true), said(note("comment_reaction")))
        assertNull(said(note("comment_reaction", by = "mim")))
        assertEquals(5L, said(note("comment"))?.id)
        // not found (taken back since): no words at all rather than the post's
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Column {
            NotificationItem(note("comment_reaction", said = Said(9, "Here you go", yours = true)), Modifier, {}, {}, {}, onHeart = {}, onReply = {})
            NotificationItem(note("comment_reaction", 2), Modifier, {}, {}, {})
        } } }
        rule.onNodeWithText("Here you go").assertExists()
        rule.onNodeWithText("Reply").assertDoesNotExist()
        rule.onNodeWithText("Evening by the river").assertDoesNotExist()
    }

    @Test fun whichCommentToShowIsToldOnceForItsOwnPost() {
        fun take(post: Long) = CommentToShow.take(post)
        CommentToShow.ask(7, 5, write = true); assertEquals(listOf(CommentToShow.Asked(5, true), null), listOf(take(7), take(7)))
        CommentToShow.ask(7, 5); assertEquals(listOf<Any?>(null, null), listOf(take(8), take(7)))
        CommentToShow.ask(7, 5); assertEquals(CommentToShow.Asked(5, false), take(7))
    }

    @Test fun heartAndReplyAreTheirOwnButtons() {
        val heard = mutableListOf<String>()
        rule.setContent { com.porch.app.ui.theme.PorchTheme { NotificationItem(note("comment", said = Said(5, "Nice light!")), Modifier, { heard += "row" }, {}, {}, onHeart = { heard += "heart" }, onReply = { heard += "reply" }) } }
        rule.onNodeWithContentDescription("Love this comment").performClick()
        rule.onNodeWithText("Reply").performClick()
        rule.onNodeWithText("Nice light!").performClick()
        rule.onNodeWithText("Evening by the river").assertDoesNotExist()
        assertEquals(listOf("heart", "reply", "row"), heard)
    }

    @Test fun picture() = listOf(false, true).forEach { dark ->
        shot("said-it", dark) {
            Column {
                NotificationItem(note("comment", said = Said(5, "The light in this one! Where is it?")), Modifier, {}, {}, {}, onHeart = {}, onReply = {})
                NotificationItem(note("comment_reply", name = "Mim Akter", said = Said(6, "Haha yes, every Friday 😄", mine = "love")), Modifier, {}, {}, {}, onHeart = {}, onReply = {})
                NotificationItem(note("comment", said = Said(7, "So beautiful")), Modifier, {}, {}, {}, others = listOf(note("comment", 2, by = "sam", name = "Sam Roy")), onHeart = {}, onReply = {})
            }
        }
    }
}
