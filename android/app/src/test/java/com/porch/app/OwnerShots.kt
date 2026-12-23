package com.porch.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.InvestigatedMessage
import com.porch.app.data.InvestigatedReaction
import com.porch.app.data.Note
import com.porch.app.data.TopChatter
import com.porch.app.ui.chats.FriendNoteBody
import com.porch.app.ui.chats.MyNoteBody
import com.porch.app.ui.profile.MessagesFound
import com.porch.app.ui.profile.ReasonStep
import com.porch.app.ui.settings.TopChattersBody
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the note windows and the owner's tools. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h800dp-xxhdpi")
class OwnerShots {
    @Before fun signIn() = Fake.signIn()
    private val nadia get() = Fake.me.copy(id = "9", username = "nadia", displayName = "Nadia Rahman")

    @Test fun notes() = listOf(false, true).forEach { dark ->
        shot("note-friend", dark) { FriendNoteBody(nadia, Note("9", "exam finally over, who's up for tea? ☕", createdAt = "2026-12-20T10:00:00Z"), "", {}, false, {}, {}, {}) }
        shot("note-mine", dark) { MyNoteBody(Fake.me, null, "", {}, "friends", {}, false, {}, {}) }
    }

    @Test fun owner() {
        shot("owner-reason", true) { ReasonStep(nadia) {} }
        shot("owner-messages", true) {
            MessagesFound(listOf(InvestigatedMessage(2, "nadia", "Nadia Rahman", "Send me the code you got", createdAt = "2026-12-20T10:05:00Z"),
                InvestigatedMessage(1, "rafi", "Rafi Ahmed", "", createdAt = "2026-12-20T10:00:00Z", deletedAt = "x")), true, listOf(InvestigatedReaction(2, "3", "rafi", "haha")), {}, {}, {}, {})
        }
        shot("owner-top", true) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TopChattersBody(7, {}, listOf(TopChatter("1", "nadia", "Nadia Rahman", null, "person", 412, 9), TopChatter("2", "rafi", "Rafi Ahmed", null, null, 230, 1), TopChatter("3", "mim", "Mim", null, null, 12, 3)), null) {}
            }
        }
    }

    @Test fun bangla() = shot("bangla", true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.Text("শুভ সকাল বন্ধুরা। মাকে ভালোবাসলে লাইক দিন।", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
            androidx.compose.material3.Text("তুমি অন্যদের \"না\" বলতে পারো না। Porch আর ২০২৬: প্রবৃত্তি গোষ্ঠীর পরামর্শ আর ভয়ংকর আদেশের মধ্যে পার্থক্য করতে পারে, মস্তিষ্ক।", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
        }
    }

    @Test fun coins() {
        val rows = listOf(com.porch.app.data.CoinRow(3, -30, "sent", "for tea ☕", "2026-12-22T10:00:00Z", "rafi", "Rafi Ahmed"), com.porch.app.data.CoinRow(2, 12, "received", "", "2026-12-21T10:00:00Z", "nadia", "Nadia Rahman"),
            com.porch.app.data.CoinRow(1, 500, "given", "Welcome", "2026-12-20T10:00:00Z"))
        shot("coins", true) { com.porch.app.ui.apps.CoinsBody(com.porch.app.data.Coins(482, rows), null, 12500L to 25L, {}, {}) }
        shot("coins-send", true) { com.porch.app.ui.apps.CoinAmount(com.porch.app.ui.chats.PickedPerson("9", "Nadia Rahman", null, "nadia", "person"), 482, false) { _, _ -> } }
    }
}
