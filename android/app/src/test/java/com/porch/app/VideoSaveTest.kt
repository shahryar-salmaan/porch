package com.porch.app

import android.content.Intent
import com.porch.app.data.VideoRef
import com.porch.app.notify.overOthers
import com.porch.app.ui.components.VideoSave
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VideoSaveTest {
    private val film = ByteArray(300_000) { (it % 251).toByte() }

    @Test fun `all of it is copied, and it says how far it is`() {
        val out = ByteArrayOutputStream(); val said = mutableListOf<Float>()
        assertEquals(300_000L, VideoSave.copy(ByteArrayInputStream(film), out, 300_000) { said += it })
        assertArrayEquals(film, out.toByteArray())
        assertEquals(said.sorted(), said); assertEquals(1f, said.last())
    }

    @Test fun `half a video is never a saved one`() {
        assertThrows(IOException::class.java) { VideoSave.copy(ByteArrayInputStream(film), ByteArrayOutputStream(), 400_000) {} }
        assertThrows(IOException::class.java) { VideoSave.copy(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), -1) {} }
    }

    @Test fun `a video that has ended can't be saved`() {
        assertTrue(VideoSave.can(VideoRef("a/b/c.mp4", 9, until = "2099-01-01T00:00:00Z")))
        assertFalse(VideoSave.can(VideoRef("a/b/c.mp4", 9, until = "2020-01-01T00:00:00Z")))
    }

    @Test fun `opening a chat head doesn't tell the app below that its person left`() =
        assertTrue(overOthers(Intent()).flags and Intent.FLAG_ACTIVITY_NO_USER_ACTION != 0)
}
