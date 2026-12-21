package com.porch.app.ui.chats

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatPhotoDownloadUrlTest {
    @Test
    fun signsThePrivateReferenceAtSaveTime() = runBlocking {
        val ref = "chat-media/profile/chat/photo.png"
        var sent: String? = null
        val signed = chatPhotoDownloadUrl(ref) { sent = it; "https://example.test/signed/photo.png" }
        assertEquals(ref, sent)
        assertEquals("https://example.test/signed/photo.png", signed)
    }

    @Test
    fun legacyHttpsPhotoDoesNotRequestSigning() = runBlocking {
        val url = "https://example.test/legacy/photo.png"
        var sent: String? = null
        assertEquals(url, chatPhotoDownloadUrl(url) { sent = it; "not used" })
        assertNull(sent)
    }

    @Test(expected = IllegalStateException::class)
    fun deniedSigningDoesNotFallBackToTheRawReference() {
        runBlocking { chatPhotoDownloadUrl("chat-media/profile/chat/photo.png") { error("denied") } }
    }
}
