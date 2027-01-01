package com.porch.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.porch.app.data.OwnerVideos
import com.porch.app.ui.chats.asMessage
import com.porch.app.data.VideoRef
import com.porch.app.data.VideoRoom
import com.porch.app.ui.components.Cut
import com.porch.app.ui.components.PickedVideo
import com.porch.app.ui.components.VideoCard
import com.porch.app.ui.components.VideoEditorPage
import com.porch.app.ui.settings.VideosBody
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xxhdpi")
class VideoShots {
    @Before fun start() { fakeApp(); Fake.signIn() }
    private val sky = Brush.linearGradient(listOf(Color(0xFF243B55), Color(0xFFE96443)))
    private val strip = List(8) { n -> Bitmap.createBitmap(60, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(36 + n * 24, 59 + n * 6, 85)) } }

    @Test fun editor() {
        for ((name, picking) in listOf("trim" to false, "cover" to true)) shot("video-$name") {
            VideoEditorPage(PickedVideo(95_000, 1080, 1920, true), Cut(12_000, 57_000, 20_000), picking, strip, null, VideoRoom(postsLeft = 2, chatsLeft = 9), chat = picking,
                onCut = {}, onPicking = {}, onCancel = {}, onUse = {}) { Box(Modifier.fillMaxSize().background(sky)) }
        }
        shot("video-problem") {
            VideoEditorPage(PickedVideo(20_000, 1920, 1080, false), Cut(0, 20_000, 0), false, strip, "Your phone couldn't make this video small. Try a shorter part, or another video.", VideoRoom(postsLeft = 2), false, {}, {}, {}, {}) { Box(Modifier.fillMaxSize().background(sky)) }
        }
    }

    @Test fun cards() = shot("video-card") {
        Column {
            VideoCard(VideoRef("a/b.mp4", 42, 1280, 720, "2030-03-26T00:00:00Z"), null, until = true) { Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(sky)) }
            Row(Modifier.padding(top = 12.dp)) { VideoCard(VideoRef("a/b/c.mp4", 9, 720, 1280, "2020-03-26T00:00:00Z"), null) { Box(Modifier.width(200.dp).aspectRatio(0.7f).background(sky)) } }
        }
    }

    @Test fun controls() {
        for ((name, held) in listOf("video-controls" to false, "video-controls-held" to true)) shot(name) {
            Box(Modifier.fillMaxSize().background(sky)) {
                com.porch.app.ui.components.RoundButton(com.porch.app.ui.components.PorchIcons.Close, "Close", Modifier.padding(8.dp)) {}
                com.porch.app.ui.components.RoundButton(com.porch.app.ui.components.PorchIcons.Download, "Save video", Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(8.dp), far = if (held) 0.6f else null) {}
                com.porch.app.ui.components.VideoControls({ 0.37f }, 14, held, quiet = held, Modifier.align(androidx.compose.ui.Alignment.BottomCenter), {}, {}, {})
            }
        }
    }

    @Test fun onItsWay() {
        val cover = java.io.File.createTempFile("cover", ".jpg").apply { outputStream().use { Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(60, 80, 110)) }.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
        val p = com.porch.app.data.Pending(-5, "c", "me", photoPath = cover.path, createdAt = "2026-12-26T10:00:00Z", video = com.porch.app.data.PendingVideo("content://x", 40_000, 720, 1280, true, 0, 24_000, 0, true, seconds = 24))
        val m = with(p) { asMessage() }
        org.junit.Assert.assertEquals("🎥 Video", m.body); org.junit.Assert.assertEquals("", com.porch.app.data.Videos.words(m)); org.junit.Assert.assertTrue(m.sending)
        com.porch.app.data.Outbox.far[-5] = 0.42f
        for (dark in listOf(false, true)) shot("video-on-its-way", dark) { Column(Modifier.padding(20.dp)) {
            com.porch.app.ui.chats.SendingVideo(m, m.video!!, {}) { Box(Modifier.width(200.dp).aspectRatio(0.6f).background(sky)) }
            com.porch.app.ui.components.PostOnItsWayRow(0.63f, null, {}, {})
            com.porch.app.ui.components.PostOnItsWayRow(0f, "You're offline. Check your internet and try again.", {}, {})
            com.porch.app.ui.components.ChosenVideo(strip[4], 0.6f, 24, 0.3f) {}
        } }
    }

    @Test fun ownerPage() {
        val d = OwnerVideos(room = 6L shl 30, allBytes = 3_400_000_000, allRoom = 9L shl 30,
            places = mapOf("posts" to OwnerVideos.Place(214, 1_460_000_000, 12), "chats" to OwnerVideos.Place(390, 1_120_000_000, 41)),
            people = listOf(OwnerVideos.Person("a", "nadia", "Nadia Rahman", null, 31, 201_000_000), OwnerVideos.Person("b", "tanvir", "Tanvir Ahmed", null, 1, 8_000_000)),
            biggest = listOf(OwnerVideos.Big("a/b.mp4", 9_900_000, 4, "2027-03-02T00:00:00Z", "nadia", "Nadia Rahman", 60)))
        shot("videos-owner") { VideosBody(d, {}, { _, _, _ -> }, {}, {}) }
        shot("videos-owner", dark = true) { VideosBody(d, {}, { _, _, _ -> }, {}, {}) }
    }
}
