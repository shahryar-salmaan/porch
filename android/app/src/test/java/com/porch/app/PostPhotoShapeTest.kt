package com.porch.app

import com.porch.app.ui.components.postPhotoShape
import org.junit.Assert.assertEquals
import org.junit.Test

class PostPhotoShapeTest {
    @Test fun oneUprightPhotoIsNotCut() {
        for (r in listOf(3f / 4, 4f / 5, 2f / 3, 1f, 4f / 3, 16f / 9)) assertEquals(r, postPhotoShape(r, several = false), 0f)
        assertEquals(0.66f, postPhotoShape(9f / 20, several = false), 0f)   // a long screenshot doesn't fill the whole feed
        assertEquals(2.4f, postPhotoShape(5f, several = false), 0f)
    }

    @Test fun severalStandInTheShapeOfTheFirst() {
        assertEquals(0.75f, postPhotoShape(3f / 4, several = true), 0f)
        assertEquals(0.75f, postPhotoShape(9f / 20, several = true), 0f)
        assertEquals(1.5f, postPhotoShape(3f, several = true), 0f)
        assertEquals(1f, postPhotoShape(null, several = true), 0f)
    }
}
