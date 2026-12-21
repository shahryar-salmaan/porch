package com.porch.app.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSendLanesTest {
    @Test fun unrelatedTextCanFinishWhileAnUploadWaits() = runBlocking {
        withTimeout(3000) {
            val lanes = ChatSendLanes(2)
            val uploadStarted = CompletableDeferred<Unit>()
            val releaseUpload = CompletableDeferred<Unit>()
            val upload = launch { lanes.inChat("photos") { lanes.sendOne { uploadStarted.complete(Unit); releaseUpload.await() } } }
            uploadStarted.await()
            val sent = CompletableDeferred<Unit>()
            launch { lanes.inChat("text") { lanes.sendOne { sent.complete(Unit) } } }
            sent.await()
            assertFalse(upload.isCompleted)
            releaseUpload.complete(Unit)
            upload.join()
        }
    }

    @Test fun sameChatWaitsAndThirdSendRespectsLimit() = runBlocking {
        withTimeout(3000) {
            val lanes = ChatSendLanes(2)
            val release = CompletableDeferred<Unit>()
            val first = CompletableDeferred<Unit>()
            val second = CompletableDeferred<Unit>()
            launch { lanes.inChat("a") { lanes.sendOne { first.complete(Unit); release.await() } } }
            launch { lanes.inChat("b") { lanes.sendOne { second.complete(Unit); release.await() } } }
            first.await()
            second.await()
            val same = CompletableDeferred<Unit>()
            val other = CompletableDeferred<Unit>()
            launch { lanes.inChat("a") { lanes.sendOne { same.complete(Unit) } } }
            launch { lanes.inChat("c") { lanes.sendOne { other.complete(Unit) } } }
            yield()
            assertFalse(same.isCompleted)
            assertFalse(other.isCompleted)
            release.complete(Unit)
            same.await()
            other.await()
            assertTrue(same.isCompleted && other.isCompleted)
        }
    }
}
