package com.porch.app

import android.content.Intent
import android.net.Uri
import com.porch.app.ui.components.ShareInto
import com.porch.app.ui.components.fromOutside
import com.porch.app.ui.components.wordsOf
import com.porch.app.ui.profile.QR_COLORS
import com.porch.app.ui.profile.drawQrCard
import com.porch.app.ui.profile.isDot
import com.porch.app.ui.profile.qrLink
import com.porch.app.ui.profile.readQr
import com.porch.app.ui.porchWebLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QrAndShareTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** The finished card, with its logo, dots and colours, must still be readable: every colour, short and longest name. */
    @Test fun `every card can be scanned`() {
        for ((i, c) in QR_COLORS.withIndex()) for (name in listOf("abc", "nadia", "a.very_long-name1234")) {
            val card = drawQrCard(app, "Nadia Rahman", name, null, c)
            assertEquals("colour $i, $name", qrLink(name), readQr(card))
            if (name == "nadia" && i < 2) java.io.File("build/shots").apply { mkdirs() }.resolve("qr-card-$i.png").outputStream().use { card.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals("u" to "nadia", porchWebLink(qrLink("nadia"), "https://porch.bd")?.let { it.type to it.id })
        assertNull(readQr(android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888)))
    }

    // the same examples in tests/qr-card.test.mjs
    @Test fun `corners and the middle stay free`() {
        assertEquals(0xFF3D267F.toInt(), com.porch.app.ui.profile.eyeColor(0xFF7B4DFF))
        assertFalse(isDot(33, 0, 0)); assertFalse(isDot(33, 7, 7)); assertTrue(isDot(33, 8, 8)); assertFalse(isDot(33, 0, 25)); assertFalse(isDot(33, 25, 0)); assertTrue(isDot(33, 25, 25))
        assertFalse(isDot(33, 16, 16)); assertFalse(isDot(33, 12, 20)); assertTrue(isDot(33, 11, 16))
    }

    @Test fun `only things another app lends are taken`() {
        assertTrue(fromOutside("content", "media", "com.porch.app"))
        assertFalse(fromOutside("file", null, "com.porch.app"))
        assertFalse(fromOutside("content", "com.porch.app.updates", "com.porch.app"))
        assertFalse(fromOutside("content", "0@com.porch.app.updates", "com.porch.app"))
        assertFalse(fromOutside("content", "", "com.porch.app"))
        assertEquals("https://a.b", wordsOf(" https://a.b ", "A title")); assertEquals("A title", wordsOf("", "A title")); assertEquals("", wordsOf(null, null))
    }

    @Test fun `what arrives from the share list`() {
        ShareInto.got = null
        assertFalse(ShareInto.read(app, Intent(Intent.ACTION_VIEW)))
        assertTrue(ShareInto.read(app, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hello")))
        assertEquals("hello", ShareInto.got?.text)
        val pictures = arrayListOf(Uri.parse("content://media/1"), Uri.parse("file:///data/data/com.porch.app/x"), Uri.parse("content://media/2"))
        ShareInto.read(app, Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, pictures))
        assertEquals(listOf("content://media/1", "content://media/2"), ShareInto.got?.media?.map { it.toString() }); assertEquals(false, ShareInto.got?.video)
        ShareInto.got = null
    }
}
