package com.porch.app

import androidx.compose.ui.geometry.Offset
import com.porch.app.ui.components.cropRect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The square cut out for a profile picture is exactly what the circle showed. */
@RunWith(RobolectricTestRunner::class)
class PhotoCropTest {
    @Test fun tallPhotoCentred() {
        val r = cropRect(300, 600, 1f, Offset.Zero, 300f)
        assertEquals(listOf(0, 150, 300, 450), listOf(r.left, r.top, r.right, r.bottom))
    }

    @Test fun draggedDownShowsTheTop() {
        val r = cropRect(300, 600, 1f, Offset(0f, 150f), 300f)
        assertEquals(0, r.top)
        assertEquals(300, r.bottom)
    }

    @Test fun zoomedInIsSmaller() {
        val r = cropRect(1000, 1000, 2f, Offset.Zero, 250f)
        assertEquals(listOf(250, 250, 750, 750), listOf(r.left, r.top, r.right, r.bottom))
    }

    @Test fun neverOutsideThePhoto() {
        val r = cropRect(400, 800, 1f, Offset(0f, -9999f), 200f)
        assertEquals(800, r.bottom)
        assertEquals(400, r.top)
    }

    @Test
    fun coverKeepsItsWideShape() {
        // a tall photo: its whole width, the middle of its height
        val r = cropRect(1080, 1920, 1f, Offset.Zero, 1080f, 400f)
        assertEquals(android.graphics.Rect(0, 760, 1080, 1160), r)
        // pulled down as far as it goes: the top
        assertEquals(0, cropRect(1080, 1920, 1f, Offset(0f, 9999f), 1080f, 400f).top)
        // a very wide photo: its whole height
        val w = cropRect(4000, 500, 1f, Offset.Zero, 1080f, 400f)
        assertEquals(500, w.height()); assertEquals(1350, w.width())
        // zoomed in twice: half of each
        assertEquals(540, cropRect(1080, 1920, 2f, Offset.Zero, 1080f, 400f).width())
    }
}
