package com.porch.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.CropBox
import com.porch.app.ui.components.PhotoEditPage
import com.porch.app.ui.components.PhotoEdits
import com.porch.app.ui.components.changed
import com.porch.app.ui.components.savePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode

/** Crop and rotate before sending. The first tests use the same examples as supabase/tests/photo-edit.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoEditTest {
    @get:Rule val rule = createComposeRule()

    private fun same(a: CropBox, l: Double, t: Double, r: Double, b: Double) {
        listOf(a.l to l, a.t to t, a.r to r, a.b to b).forEach { (x, y) -> assertEquals(y, x.toDouble(), 0.001) }
    }

    @Test fun sidesAndCorners() {
        same(CropBox().moved(CropBox.LEFT, 0.25f, 0.5f), 0.25, 0.0, 1.0, 1.0)
        same(CropBox().moved(CropBox.RIGHT or CropBox.BOTTOM, -0.25f, -0.5f), 0.0, 0.0, 0.75, 0.5)
        same(CropBox().moved(CropBox.TOP, 0f, -3f), 0.0, 0.0, 1.0, 1.0)          // never out of the photo
        same(CropBox().moved(CropBox.LEFT, 3f, 0f), 0.9, 0.0, 1.0, 1.0)          // never to nothing
        same(CropBox(0.25f, 0.25f, 0.75f, 0.75f).moved(CropBox.WHOLE, 0.5f, -0.125f), 0.5, 0.125, 1.0, 0.625)
    }

    @Test fun turning() {
        same(CropBox(0.125f, 0.25f, 0.5f, 1f).turned(), 0.0, 0.125, 0.75, 0.5)
        val b = CropBox(0.125f, 0.25f, 0.5f, 1f)
        assertEquals(b, b.turned().turned().turned().turned())
    }

    @Test fun pixelsAndFingers() {
        assertEquals(listOf(100, 50, 300, 150), CropBox(0.25f, 0.25f, 1f, 1f).pixels(400, 200))
        assertEquals(CropBox.LEFT or CropBox.TOP, CropBox().partAt(5f, 5f, 400f, 200f, 28f))
        assertEquals(CropBox.RIGHT, CropBox().partAt(390f, 100f, 400f, 200f, 28f))
        assertEquals(CropBox.WHOLE, CropBox().partAt(200f, 100f, 400f, 200f, 28f))
    }

    private fun photo() = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply {
        android.graphics.Canvas(this).apply {
            val p = android.graphics.Paint()
            drawColor(0xFF2E5C4E.toInt()); p.color = 0xFFF0D78C.toInt(); drawCircle(290f, 60f, 34f, p); p.color = 0xFFC03030.toInt(); drawRect(0f, 150f, 200f, 200f, p)
        }
    }

    @Test fun theFileIsWhatWasLeft() {
        val context = RuntimeEnvironment.getApplication()
        val out = savePart(context, photo(), CropBox(0f, 0f, 0.5f, 1f), 1)   // turned right: 200 x 400, its left half
        val b = android.graphics.BitmapFactory.decodeFile(out.path)
        assertEquals(100 to 400, b.width to b.height)
        assertTrue("the red bottom is on the left now", android.graphics.Color.red(b.getPixel(20, 100)) > 150)
    }

    @Test fun waitingPhotosKeepTheirPlace() {
        val (a, b, c) = listOf("a", "b", "c").map { Uri.parse("file:///$it") }
        assertEquals(listOf(a, c), listOf(a, b).changed(b, c))
        PhotoEdits.keep(c, PhotoEdits.Edit(b, CropBox(), 1))
        assertEquals(b, PhotoEdits.from(c)); assertEquals(a, PhotoEdits.from(a))
    }

    @Test fun pullRotateDone() {
        var got: Pair<CropBox, Int>? = null
        val p = photo()
        rule.setContent { Box(Modifier.size(360.dp, 700.dp)) { PhotoEditPage(p, CropBox(), 0, false, {}) { b, t -> got = b to t } } }
        rule.onNodeWithContentDescription("Photo. Pull the corners to crop it.").performTouchInput {
            val edge = 24.dp.toPx(); swipe(androidx.compose.ui.geometry.Offset(edge, centerY), center)
        }
        rule.onNodeWithText("Rotate", substring = true).performClick()
        rule.onNodeWithText("Done").performClick()
        rule.runOnIdle {
            val (box, turns) = got!!
            assertEquals(1, turns); assertTrue("the left side came in: $box", box.t in 0.4f..0.55f); assertEquals(1f, box.r, 0.001f)
        }
    }

    @Test fun pictures() {
        val p = photo()
        shot("photo-edit", dark = true) { Box(Modifier.height(700.dp)) { PhotoEditPage(p, CropBox(0.12f, 0.08f, 0.86f, 0.9f), 0, false, {}) { _, _ -> } } }
    }
}
