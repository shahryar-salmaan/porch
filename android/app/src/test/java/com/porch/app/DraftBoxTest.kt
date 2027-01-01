package com.porch.app

import androidx.test.core.app.ApplicationProvider
import com.porch.app.ui.chats.DraftBox
import com.porch.app.ui.chats.Drafts
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The same chat open twice, in Porch and in the chat heads window: the chats list said "Draft" for words that were sent (1 Jan 2027). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DraftBoxTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun sentWordsNeverComeBackAsADraft() {
        Drafts.set(context, "me", "chat", "")
        val app = DraftBox(context, "me", "chat", ""); app.keep("Hello")
        val heads = DraftBox(context, "me", "chat", Drafts.get(context, "me", "chat"))
        heads.keep("")      // sent from the chat heads window
        app.keep("Hello")   // the box in Porch goes away, with its old words
        assertEquals("", Drafts.get(context, "me", "chat"))
        app.keep("New words")
        assertEquals("New words", Drafts.get(context, "me", "chat"))
    }

    @Test fun theOtherBoxIsTold() = runTest(UnconfinedTestDispatcher()) {
        Drafts.set(context, "me", "two", "Hello")
        val box = DraftBox(context, "me", "two", "Hello")
        var told: Pair<String, String>? = null
        val job = launch { box.changedElsewhere { now, before -> told = now to before } }
        Drafts.set(context, "me", "two", "")
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        assertEquals("" to "Hello", told)
        job.cancel()
    }
}
