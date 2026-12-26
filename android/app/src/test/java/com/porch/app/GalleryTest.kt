package com.porch.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Animatable
import com.porch.app.ui.chats.GalleryPage
import com.porch.app.ui.chats.OnPhone
import com.porch.app.ui.chats.Pull
import com.porch.app.ui.chats.albumsOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The gallery inside a chat. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h800dp-xhdpi")
class GalleryTest {
    private val all = (1..23).map { n -> OnPhone(Uri.parse("content://media/external/images/media/$n"), n % 5 == 0, n * 7, if (n % 3 == 0) "b" else "a", if (n % 3 == 0) "Screenshots" else "Camera") }

    @Test fun albums() {
        val l = albumsOf(all)
        assertEquals(listOf("Camera" to 16, "Screenshots" to 7), l.map { it.name to it.count })
        assertSame(all[0], l[0].cover); assertSame(all[2], l[1].cover)
        assertTrue(albumsOf(emptyList()).isEmpty())
    }

    @Test fun pullingUpAndDown() = runBlocking {
        val tall = Animatable(0f); val part = Animatable(1f); val p = Pull(tall, part, intArrayOf(1000), 600)
        p.by(-300f); assertEquals(0.3f, tall.value, 0.001f); assertTrue(p.between)          // higher
        p.by(-2000f); assertEquals(1f, tall.value, 0f); assertFalse(p.between)              // not past the top
        p.by(400f); assertEquals(0.6f, tall.value, 0.001f)
        p.by(700f); assertEquals(0f, tall.value, 0f); assertTrue(p.between)                 // through the usual height: on its way out
        p.by(300f); assertEquals(true, part.value < 0.7f); assertFalse(p.settle(0f))        // far enough down: put away
    }

    @Test fun shots() { fakeApp(); Fake.signIn(); listOf(false, true).forEach { dark -> shot("gallery", dark) { Column {
        Box(Modifier.fillMaxWidth().height(380.dp)) { GalleryPage(all, listOf(all[3].uri, all[0].uri), {}, {}, {}, null, null, {}) }
        Box(Modifier.fillMaxWidth().height(400.dp)) { GalleryPage(all, emptyList(), {}, {}, {}, {}, null, {}, startAlbums = true) }
    } } } }
}
