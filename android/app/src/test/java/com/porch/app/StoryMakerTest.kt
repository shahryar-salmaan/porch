package com.porch.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.porch.app.data.Story
import com.porch.app.data.VideoRef
import com.porch.app.data.VideoRoom
import com.porch.app.ui.components.PickedVideo
import com.porch.app.ui.components.noVideo
import com.porch.app.ui.components.sortPicked
import com.porch.app.ui.home.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** What the story maker counts, and what one button for photos and videos does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoryMakerTest {
    private fun pick(vararg all: String, photos: Boolean = false, video: Boolean = false) = sortPicked(all.toList(), { it.startsWith("v") }, photos, video)

    @Test fun oneButtonForPhotosAndVideos() {
        pick("a", "b").let { assertEquals(listOf("a", "b"), it.photos); assertNull(it.video); assertNull(it.say) }
        pick("v1").let { assertEquals("v1", it.video); assertNull(it.say) }
        pick("a", "v1").let { assertEquals(listOf("a"), it.photos); assertNull(it.video); assertNotNull(it.say) }
        pick("v1", "v2").let { assertEquals("v1", it.video); assertNotNull(it.say) }
        pick("v1", photos = true).let { assertNull(it.video); assertNotNull(it.say) }
        pick("a", video = true).let { assertTrue(it.photos.isEmpty()); assertNotNull(it.say) }
        pick().let { assertTrue(it.photos.isEmpty()); assertNull(it.video); assertNull(it.say) }   // closed without choosing
        val room = VideoRoom(storiesLeft = 2)
        assertNull(noVideo(room, room.storiesLeft)); assertNotNull(noVideo(room, 0)); assertNotNull(noVideo(VideoRoom(), null)); assertNotNull(noVideo(VideoRoom(allowed = false), 3))
    }

    @Test fun pinchingKeepsTheSpotBetweenTheFingers() {
        // the spot under the fingers was 100 right of the middle; twice as big, the middle goes 100 further left
        val m = pinched(Offset(500f, 900f), Offset(600f, 900f), Offset.Zero, 2f, 0f)
        assertEquals(400f, m.x, 0.01f); assertEquals(900f, m.y, 0.01f)
        val t = pinched(Offset(500f, 900f), Offset(600f, 900f), Offset(5f, 0f), 1f, 90f)
        assertEquals(605f, t.x, 0.01f); assertEquals(800f, t.y, 0.01f)
    }

    @Test fun thingsStopStraightAndInTheMiddle() {
        assertEquals(0f, snapTurn(3f)); assertEquals(90f, snapTurn(87f)); assertEquals(0f, snapTurn(-359f)); assertEquals(20f, snapTurn(20f), 0.01f)
        assertEquals(500f, snap(505f, 500f, 7f)); assertEquals(510f, snap(510f, 500f, 7f))
        assertEquals(1f, fillZoom(1080, 1920), 0.01f); assertEquals(3.16f, fillZoom(1600, 900), 0.01f); assertEquals(1f, fillZoom(0, 0))
    }

    @Test fun theTopPieceUnderTheFinger() {
        val canvas = Size(1000f, 1800f)
        val a = StoryPiece(1, "a").apply { x = 0.5f; y = 0.5f; box = IntSize(400, 100) }
        val b = StoryPiece(2, "b").apply { x = 0.5f; y = 0.5f; box = IntSize(20, 20) }
        assertSame(b, pieceAt(listOf(a, b), Offset(520f, 900f), canvas, 100f))      // a tiny one is still easy to catch
        assertSame(a, pieceAt(listOf(a, b), Offset(650f, 900f), canvas, 100f))
        assertNull(pieceAt(listOf(a, b), Offset(500f, 1100f), canvas, 100f))
        a.turn = 90f                                                                // now it stands upright
        assertSame(a, pieceAt(listOf(a), Offset(500f, 1090f), canvas, 100f)); assertNull(pieceAt(listOf(a), Offset(690f, 900f), canvas, 100f))
    }

    @Test fun namesOnThePictureGoIntoTheCaption() {
        val p = listOf(StoryPiece(1, "@nadia", pill = Pill.Mention), StoryPiece(2, "Dhaka", pill = Pill.Place), StoryPiece(3, "@rafi", pill = Pill.Mention))
        assertEquals("Friday @nadia @rafi", withMentions("Friday ", p))
        assertEquals("with @Nadia @rafi", withMentions("with @Nadia", p))
        assertEquals("@nadia_r @nadia @rafi", withMentions("@nadia_r", p))
        assertEquals("x".repeat(200), withMentions("x".repeat(200), p))
    }

    @Test fun theSpaceAroundThePhotoTakesItsColours() {
        val b = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        for (y in 0 until 10) for (x in 0 until 10) b.setPixel(x, y, if (y < 5) 0xFF3060C0.toInt() else 0xFF902020.toInt())
        val (top, bottom) = photoColors(b)
        assertTrue(top.blue > top.red); assertTrue(bottom.red > bottom.blue)
    }

    @Test fun aVideoStoryIsSeenThroughAHole() {
        // a wide video, half as big and moved up: the background around it, nothing over it, the words on top
        val things = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply { setPixel(45, 40, 0xFFFF0000.toInt()) }
        val c = filmCover(PickedVideo(5000, 1920, 1080, true), 0.5f, 0f, Offset(0f, -0.25f), listOf(Color.Blue, Color.Blue), things)
        assertEquals(720, c.width); assertEquals(1280, c.height)
        assertEquals(0, c.getPixel(300, 320) ushr 24)                          // the video shows here
        assertEquals(Color.Blue.toArgb(), c.getPixel(300, 640)); assertEquals(Color.Blue.toArgb(), c.getPixel(100, 320))
        assertTrue(c.getPixel(364, 324) ushr 24 > 100)                         // the word lies over the video
        // the phone's video part gets the same place in its own way of counting: up is plus
        val at = FloatArray(2).also { placingForVideo(0.5f, 0f, Offset(0f, -0.25f)).mapPoints(it, floatArrayOf(1f, 0f)) }
        assertEquals(0.5f, at[0], 0.001f); assertEquals(0.5f, at[1], 0.001f)
        val turned = FloatArray(2).also { placingForVideo(1f, 90f, Offset.Zero).mapPoints(it, floatArrayOf(0f, 1f)) }
        assertEquals(1280f / 720f, turned[0], 0.001f); assertEquals(0f, turned[1], 0.001f)   // its top now points right
    }

    @Test fun aVideoStoryStaysAsLongAsItIs() {
        val v = VideoRef("a/story-1.mp4", 12, 720, 1280, "2099-01-01T00:00:00Z")
        assertEquals(12000, storyTime(Story(1, "a", video = v)))
        assertEquals(5000, storyTime(Story(1, "a"))); assertEquals(5000, storyTime(Story(1, "a", video = v.copy(until = "2020-01-01T00:00:00Z"))))
    }
}
