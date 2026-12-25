package com.porch.app

import android.graphics.Bitmap
import android.net.Uri
import com.porch.app.ui.components.isMovingWebp
import com.porch.app.ui.components.keepKeyboardImage
import com.porch.app.ui.components.readCommentPhoto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Photos, GIFs and stickers put in a comment from the keyboard or the clipboard. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class CommentPhotoTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun file(bytes: ByteArray) = File.createTempFile("lent", "").apply { writeBytes(bytes) }
    private fun webp(moves: Boolean) = "RIFF____WEBPVP8X____".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(if (moves) 2 else 0) + ByteArray(40)

    @Test fun aGifOutlivesTheKeyboard() {
        val gif = "GIF89a".toByteArray() + ByteArray(200) { it.toByte() }
        val lent = file(gif)
        val kept = keepKeyboardImage(context, Uri.fromFile(lent))
        lent.delete()   // the keyboard takes it back
        val (bytes, kind) = readCommentPhoto(context, kept)
        assertEquals("gif", kind); assertArrayEquals(gif, bytes)
    }

    @Test fun aMovingStickerKeepsMoving() {
        val (bytes, kind) = readCommentPhoto(context, Uri.fromFile(file(webp(true))))
        assertEquals("webp", kind); assertArrayEquals(webp(true), bytes)
        assertTrue(isMovingWebp(webp(true))); assertFalse(isMovingWebp(webp(false))); assertFalse(isMovingWebp(ByteArray(5)))
    }

    @Test fun aPhotoIsMadeSmaller() {
        val png = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val (bytes, kind) = readCommentPhoto(context, Uri.fromFile(file(png)))
        assertEquals("jpg", kind)
        assertEquals(1400, android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size).width)
    }
}
