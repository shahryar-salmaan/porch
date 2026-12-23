package com.porch.app.ui.chats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatPhotoCacheTest {
    private val link = "https://x.supabase.co/storage/v1/object/sign/chat-media/chat/a.jpg?token="

    @Test fun aNewLinkFindsTheSamePhoto() {
        assertEquals(ChatPhotoCache.key(link + "one", "me"), ChatPhotoCache.key(link + "two", "me"))
        assertEquals(ChatPhotoCache.key(link + "one", "me"), ChatPhotoCache.key(ChatPhotoCache.SAVED_ONLY + "chat-media/chat/a.jpg", "me"))
    }

    @Test fun profilesAndPhotosStaySeparate() {
        assertNotEquals(ChatPhotoCache.key(link, "me"), ChatPhotoCache.key(link, "other"))
        assertNotEquals(ChatPhotoCache.key(link, "me"), ChatPhotoCache.key(link.replace("a.jpg", "b.jpg"), "me"))
        assertNull(ChatPhotoCache.key(link, null))
    }

    @Test fun publicPicturesAreLeftAlone() {
        assertNull(ChatPhotoCache.key("https://x.supabase.co/storage/v1/object/public/photos/a.jpg", "me"))
    }
}
