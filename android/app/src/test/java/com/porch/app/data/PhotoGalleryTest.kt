package com.porch.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoGalleryTest {
    @Test
    fun singlePhotoMessagesAndPendingUploadsStillDecode() {
        val message = Json.decodeFromString<Message>(
            """{"id":1,"chat_id":"room","created_at":"now","image_url":"photo.jpg"}"""
        )
        val pending = Json.decodeFromString<Pending>(
            """{"id":-1,"chatId":"room","profileId":"me","createdAt":"now","photoPath":"/draft/a.jpg"}"""
        )
        assertEquals(listOf("photo.jpg"), message.photoUrls)
        assertEquals(listOf("/draft/a.jpg"), pending.photoPaths)
        assertEquals(emptyMap<String, String>(), pending.uploadedPhotos)
    }

    @Test
    fun pendingGalleryKeepsPhotoOrderAndUploadProgressAcrossRestarts() {
        val pending = Pending(
            id = -1, chatId = "room", profileId = "me", createdAt = "now",
            photoPath = "/draft/a.jpg", additionalPhotoPaths = listOf("/draft/b.gif"),
            uploadedPhotos = mapOf("/draft/a.jpg" to "chat-media/me/room/a.jpg"),
        )
        val restored = Json.decodeFromString<Pending>(Json.encodeToString(Pending.serializer(), pending))
        assertEquals(listOf("/draft/a.jpg", "/draft/b.gif"), restored.photoPaths)
        assertEquals(pending.uploadedPhotos, restored.uploadedPhotos)
    }
}
