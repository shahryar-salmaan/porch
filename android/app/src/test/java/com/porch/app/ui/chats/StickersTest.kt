package com.porch.app.ui.chats

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StickersTest {
    private val folder = "https://a.supabase.co/storage/v1/object/public/photos/22222222-2222-4222-8222-222222222222/stickers/"

    @Test fun sameStickerWhoeverSentIt() {
        assertEquals("mishti-hi", Stickers.nameOf(folder + "porch2-mishti-hi.webp"))
        assertEquals("doel-eid", Stickers.nameOf(folder + "porch-doel-eid.webp"))
        assertEquals(folder + "1766-123456.webp", Stickers.nameOf(folder + "1766-123456.webp"))
        assertTrue(Stickers.isSticker(Stickers.picture("mishti-hi")))
        assertFalse(Stickers.isSticker("https://a.b/stickers/x.webp"))
    }

    @Test fun searchAndRecent() {
        assertEquals(listOf("doel-morning"), Stickers.find("Good mor"))
        assertTrue(Stickers.find("zzz").isEmpty())
        assertEquals(listOf("b", "a"), Stickers.withRecent(listOf("a", "b"), "b"))
        assertEquals(Stickers.RECENT_MAX, Stickers.withRecent((1..40).map { "$it" }, "x").size)
    }

    private fun made(paint: (Bitmap) -> Unit): Bitmap {
        val b = Bitmap.createBitmap(900, 600, Bitmap.Config.ARGB_8888).also(paint)
        val png = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val webp = Stickers.make(png)
        return BitmapFactory.decodeByteArray(webp, 0, webp.size)
    }

    @Test fun aPhotoGetsARoundedWhiteEdge() {
        val s = made { it.eraseColor(Color.BLUE) }
        assertEquals(512, s.width); assertEquals(512, s.height)
        assertTrue("see-through corner", Color.alpha(s.getPixel(2, 2)) < 30)
        assertTrue("white edge", Color.red(s.getPixel(256, 16)) > 220)
        assertTrue("photo in the middle", Color.blue(s.getPixel(256, 256)) > 200 && Color.red(s.getPixel(256, 256)) < 60)
    }

    @Test fun aCutOutPictureIsKeptWhole() {
        val s = made { b -> for (x in 0 until 900) for (y in 250 until 350) b.setPixel(x, y, Color.RED) }
        assertTrue("reaches the side", Color.red(s.getPixel(4, 256)) > 200)
        assertTrue("no white card behind", Color.alpha(s.getPixel(256, 100)) < 30)
    }
}
