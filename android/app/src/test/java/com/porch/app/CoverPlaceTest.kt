package com.porch.app

import com.porch.app.data.CoverPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moving a GIF cover (26 Dec 2026). The same examples are in tests/cover-place.test.mjs. */
class CoverPlaceTest {
    private val gif = "https://a.supabase.co/storage/v1/object/public/photos/me/1.gif"

    @Test fun writtenBehindTheAddress() {
        assertEquals("", CoverPlace().words)
        assertEquals("?at=50,20,1.5", CoverPlace(50f, 20f, 1.5f).words)
        assertEquals("?at=33.33,0,1", CoverPlace(33.33f, 0f, 1f).words)
        assertEquals(CoverPlace(50f, 20f, 1.5f), CoverPlace.of("$gif?at=50,20,1.5"))
        listOf(null, gif, "$gif?at=", "$gif?at=1,2", "$gif?at=1.1.1,2,3").forEach { assertEquals(CoverPlace(), CoverPlace.of(it)) }
        assertEquals("never outside", CoverPlace(100f, 0f, 4f), CoverPlace.of("$gif?at=900,0,99"))
        assertEquals(gif, CoverPlace.plain("$gif?at=50,20,1.5"))
        assertTrue(CoverPlace.moves("$gif?at=50,20,1.5"))
    }

    @Test fun fromTheScreenAndBack() {
        // 540 x 540 in a frame of 270 x 100: it fills the width, 170 px stand out above and below together
        assertEquals(CoverPlace(50f, 50f, 1f), CoverPlace.from(540, 540, 1f, 0f, 0f, 270f, 100f))
        assertEquals("pulled all the way down: its top shows", CoverPlace(50f, 0f, 1f), CoverPlace.from(540, 540, 1f, 0f, 85f, 270f, 100f))
        assertEquals(CoverPlace(0f, 100f, 2f), CoverPlace.from(540, 540, 2f, 135f, -220f, 270f, 100f))
        assertEquals(135f to -220f, CoverPlace(0f, 100f, 2f).pan(540, 540, 270f, 100f))
    }
}
