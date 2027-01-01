package com.porch.app

import androidx.compose.foundation.background
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.porch.app.ui.home.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pictures of the story maker, to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h800dp-xhdpi")
class StoryMakerShots {
    /** A made-up photo: hills at sunset. */
    private fun photo(): Uri {
        val b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun ink(x: Long) = p.apply { color = x.toInt() }
        c.drawColor(0xFF7C3B2E.toInt()); c.drawCircle(850f, 280f, 130f, ink(0xFFF6E3B8)); c.drawOval(-200f, 480f, 900f, 1200f, ink(0xFFD9A066)); c.drawOval(500f, 560f, 1600f, 1300f, ink(0xFF1B1420))
        val f = File(RuntimeEnvironment.getApplication().cacheDir, "hills.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }
    private fun draft() = StoryDraft(photo()).apply {
        own = listOf(Color(0xFF8A3F30), Color(0xFF3A2320))
        add { StoryPiece(it, "Friday at the lake") }.apply { y = 0.18f; turn = -5f; font = 3; effect = Effect.Outline; size = 1.2f }
        add { StoryPiece(it, "best day", color = Color(0xFFFFD60A), label = true) }.apply { y = 0.72f; x = 0.36f }
        add { StoryPiece(it, "neon nights", color = Color(0xFFFF3BD4)) }.apply { y = 0.85f; font = 5; effect = Effect.Neon }
        add { StoryPiece(it, "@nadia", pill = Pill.Mention) }.apply { y = 0.29f; x = 0.3f }
        add { StoryPiece(it, "Cox's Bazar", pill = Pill.Place) }.apply { y = 0.64f; x = 0.68f; plate = 1 }
        inks += Ink(Pen.Neon, Color(0xFF00C7BE), 0.022f).apply { for (n in 0..40) points += Offset(0.15f + n * 0.017f, 0.5f + 0.03f * kotlin.math.sin(n / 3f)) }
        place(0.9f)
    }
    private fun page(d: StoryDraft?, writing: StoryPiece? = null, name: String) { fakeApp(); Fake.signIn(); shot(name, true) { StoryMakerPage({}, start = d, startWriting = writing) } }

    @Test fun picture() = page(draft(), name = "story-maker")
    @Test fun writing() { val d = draft(); page(d, d.pieces[0], "story-writing") }
    @Test fun `a post on a story`() {
        val post = com.porch.app.data.FeedPost(1, "Evening tea at the lake. Dhaka finally feels cool, and nobody wants to go home yet.", createdAt = "2026-12-17T10:00:00Z", authorId = "a",
            authorUsername = "nadia", authorName = "Nadia Rahman", imageUrl = photo().toString())
        val d = draftWith(post)
        org.junit.Assert.assertEquals(1L, d.postId)
        page(d, name = "story-post")
        assertLooks(post)
        // nothing added yet: leaving asks nothing; with words of your own it does
        val same = draftWith(post); nextLook(same.pieces[0]); org.junit.Assert.assertTrue(same.onlyPost)
        same.caption = "So true"; org.junit.Assert.assertFalse(same.onlyPost)
        // the card thrown away: the story has nothing to do with the post any more
        d.pieces.clear(); org.junit.Assert.assertNull(d.postId)
    }
    private fun assertLooks(post: com.porch.app.data.FeedPost) {
        org.junit.Assert.assertEquals(PostLook.entries.toList(), looksOf(post))
        org.junit.Assert.assertEquals(listOf(PostLook.Light, PostLook.Dark, PostLook.Glass, PostLook.Words), looksOf(post.copy(imageUrl = null)))
        org.junit.Assert.assertFalse(PostLook.Words in looksOf(post.copy(body = " ")))
        val s = StoryPiece(1, post = post); repeat(5) { nextLook(s) }; org.junit.Assert.assertEquals(PostLook.Light, lookOf(s))
    }
    @Test fun `a post on a story, every look`() { fakeApp(); Fake.signIn(); shot("story-post-looks", true) {
        val post = com.porch.app.data.FeedPost(1, "Evening tea at the lake. Dhaka finally feels cool.", createdAt = "2026-12-17T10:00:00Z", authorId = "a", authorUsername = "nadia", authorName = "Nadia Rahman", imageUrl = photo().toString())
        androidx.compose.foundation.layout.FlowRow(androidx.compose.ui.Modifier.background(Color(0xFF7B4DFF))) { PostLook.entries.forEach { StoryPostCard(post, it) } }
    } }
    @Test fun tools() { fakeApp(); Fake.signIn(); shot("story-tools", true) {
        val d = draft()
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier) {
            GroundPanel(d, {}) {}; DrawPanel(Pen.Neon, Color(0xFFFF3B30), true, {}, {}, {}) {}
            TrimPanel(com.porch.app.ui.components.Cut(4000, 30000, 4000), 90000, {}) {}
            ToolColumn(listOf(StoryTool(com.porch.app.ui.components.PorchIcons.Text, "Text") {}, StoryTool(com.porch.app.ui.components.PorchIcons.Draw, "Draw") {}, StoryTool(com.porch.app.ui.components.PorchIcons.Cut, "Trim") {}, StoryTool(com.porch.app.ui.components.PorchIcons.Dropper, "Colour", more = true) {}, StoryTool(com.porch.app.ui.components.PorchIcons.Eraser, "Eraser", more = true) {}), open = true)
        }
    } }
}
