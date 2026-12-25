package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoHostTest {
    private val host = "https://photos.example"
    private val home = "https://x.supabase.co/storage/v1/object/public/"
    private fun fast(url: String, host: String = this.host) = PhotoHost.fast(url, host, home)

    @Test fun publicPhotosComeFromTheHelper() {
        assertEquals("$host/photos/me/a.jpg", fast(home + "photos/me/a.jpg"))
        assertEquals("$host/bot-avatars/b/a.jpg", fast(home + "bot-avatars/b/a.jpg?v=1"))
    }

    @Test fun nothingElseDoes() {
        assertNull(fast(home + "voice/me/a.m4a"))
        assertNull(fast("https://x.supabase.co/storage/v1/object/sign/chat-media/me/a.jpg?token=1"))
        assertNull(fast("https://elsewhere.example/photos/a.jpg"))
        assertNull(fast(home + "photos/me/a.jpg", host = ""))
    }
}
