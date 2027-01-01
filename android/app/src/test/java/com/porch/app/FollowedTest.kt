package com.porch.app

import com.porch.app.data.Followed
import com.porch.app.ui.chats.Stickers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FollowedTest {
    @Test fun whomYouFollowedIsNotOfferedAgain() {
        Fake.signIn()
        val me = com.porch.app.data.AppState.me!!.id
        Followed.note(me, "a", "following"); Followed.asked(me, "b", "requested"); Followed.note("another profile", "c", "following")
        assertEquals("following", Followed.of("a")); assertEquals("requested", Followed.of("b")); assertNull(Followed.of("c"))
        assertEquals(listOf("c", "d"), Followed.open(listOf("a", "b", "c", "d")) { it })
        Followed.note(me, "a", null)   // unfollowed: may be offered again
        assertNull(Followed.of("a"))
        Followed.note(me, "b", null)
    }

    @Test fun aSentStickerStaysTheSamePicture() {
        val url = "https://x.supabase.co/storage/v1/object/public/photos/me/stickers/"
        assertEquals(Stickers.picture("mishti-hi"), Stickers.shown(url + "porch2-mishti-hi.webp"))
        assertEquals(url + "porch-mishti-hi.webp", Stickers.shown(url + "porch-mishti-hi.webp"))   // the old drawing
        assertEquals(url + "123-456.webp", Stickers.shown(url + "123-456.webp"))                    // somebody's own
    }
}
