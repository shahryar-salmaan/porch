package com.porch.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.BanInfo
import com.porch.app.data.MentionNames
import com.porch.app.ui.components.RichText
import com.porch.app.ui.components.SuspendedDetails
import com.porch.app.ui.components.SuspendedLine
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.title
import com.porch.app.ui.components.whenOver
import com.porch.app.ui.home.RingKind
import com.porch.app.ui.home.StoryCircle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class NamesAndSuspendedTest {
    @Test fun namesInsteadOfUsernames() {
        fakeApp(); Fake.signIn()
        MentionNames.forTests("me", mapOf("nadia" to "Nadia Rahman", "gone" to ""))
        assertEquals("Hi @Nadia Rahman, @gone", MentionNames.plain("Hi @nadia, @gone", chat = true))
        assertEquals("Hi Nadia Rahman, @gone and @everyone, a@nadia.com", MentionNames.plain("Hi @Nadia, @gone and @everyone, a@nadia.com"))
        for (dark in listOf(false, true)) shot("names-in-text", dark) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            RichText("Rain on the roof with @nadia and @gone, cha on the stove. #cha", {})
            RichText("@nadia did you see this? @everyone come here", {})
        } }
    }

    @Test fun suspendedIsNotBanned() {
        fakeApp(); Fake.signIn()
        val ban = BanInfo("Posting the same thing many times.", "2027-01-02T12:00:00+00:00")
        assertEquals("Your account is suspended", ban.title())
        assertEquals("Your account is banned", BanInfo("x").title()); assertNull(BanInfo("x").whenOver())
        for (dark in listOf(false, true)) shot("suspended", dark) { Column {
            val l = com.porch.app.data.Limit("suspension", until = ban.until, why = ban.reason)
            SuspendedLine(l); SuspendedLine(com.porch.app.data.Limit("ban")); SuspendedLine(com.porch.app.data.Limit("limit", messages = true, posts = true, until = ban.until)); Text("The sheet:", Modifier.padding(20.dp)); SuspendedDetails(l)
            Row(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
                StoryCircle("Sharing…", null, "Me", RingKind.Seen, showAdd = true, going = 0.4f, onClick = {})
                StoryCircle("Not shared", null, "Me", RingKind.None, showAdd = true, going = 0.4f, wrong = true, onClick = {})
            }
        } }
    }

    @Test fun messageAsPorch() {
        fakeApp(); Fake.signIn()
        val words = com.porch.app.ui.settings.proofWords("cha.ghor")
        for (dark in listOf(false, true)) shot("message-as-porch", dark) { Column {
            com.porch.app.ui.settings.RequestCard(com.porch.app.data.VerifyQueueItem(1, "creator", "We share old photos of Dhaka.", "https://example.com/page", "2026-12-26T10:00:00Z", "cha.ghor", "Cha Ghor", isPage = true), false, false, {}, {}, {}, {}, onAsPorch = {})
            com.porch.app.ui.settings.MessageAsPorchForm("cha.ghor", true, false, words) { _, _ -> }
        } }
    }
}
