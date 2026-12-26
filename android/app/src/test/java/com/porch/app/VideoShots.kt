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
            VideoEditorPage(PickedVideo(95_000, 1080, 1920, true), Cut(12_000, 57_000, 20_000), picking, strip, null, null, VideoRoom(postsLeft = 2, chatsLeft = 9), chat = picking,
                onCut = {}, onPicking = {}, onCancel = {}, onUse = {}) { Box(Modifier.fillMaxSize().background(sky)) }
        }
        shot("video-working") {
            VideoEditorPage(PickedVideo(20_000, 1920, 1080, false), Cut(0, 20_000, 0), false, strip, null, "Making it small…" to 0.62f, VideoRoom(postsLeft = 2), false, {}, {}, {}, {}) { Box(Modifier.fillMaxSize().background(sky)) }
        }
        shot("video-problem") {
            VideoEditorPage(PickedVideo(20_000, 1920, 1080, false), Cut(0, 20_000, 0), false, strip, "Your phone couldn't make this video small. Try a shorter part, or another video.", null, VideoRoom(postsLeft = 2), false, {}, {}, {}, {}) { Box(Modifier.fillMaxSize().background(sky)) }
        }
    }

    @Test fun cards() = shot("video-card") {
        Column {
            VideoCard(VideoRef("a/b.mp4", 42, 1280, 720, "2030-03-26T00:00:00Z"), null, until = true) { Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(sky)) }
            Row(Modifier.padding(top = 12.dp)) { VideoCard(VideoRef("a/b/c.mp4", 9, 720, 1280, "2020-03-26T00:00:00Z"), null) { Box(Modifier.width(200.dp).aspectRatio(0.7f).background(sky)) } }
        }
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
