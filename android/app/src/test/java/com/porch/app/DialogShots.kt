package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogCard
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.SheetBody
import com.porch.app.ui.chats.MuteChoices
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1200dp-xxhdpi")
class DialogShots {
    @Composable private fun Dim(content: @Composable () -> Unit) = Box(Modifier.width(411.dp).background(Color(0xFF5A5A5A)).padding(28.dp)) { content() }
    @Composable private fun Sheet(content: @Composable () -> Unit) = Box(Modifier.width(411.dp).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(top = 20.dp)) { content() }

    @Test fun dialogs() { listOf(false, true).forEach { dark -> shot("dialogs", dark) {
        Dim { Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp)) {
            DialogCard({ DialogConfirm({}, danger = true) { Text("Delete") } }, { DialogCancel({}) { Text("Cancel") } }, title = { Text("Delete conversation?") },
                text = { Text("It's cleared for you only. The others still have it.") })
            DialogCard({ DialogConfirm({}) { Text("Save") } }, { DialogCancel({}) { Text("Cancel") } }, title = { Text("Nickname for Nadia") },
                text = { OutlinedTextField("Nadu", {}, Modifier.fillMaxWidth()) })
            DialogCard({ DialogConfirm({}, enabled = false) { Text("Agree and ask to join this group") } }, { DialogCancel({}) { Text("Not now, thank you") } }, title = { Text("Long words") },
                text = { Text("Buttons go under each other.") })
            DialogCard({ DialogCancel({}) { Text("Close") } }, title = { Text("One button") }, text = { Text("Nothing to decide here.") })
        } }
    } } }

    @Test fun sheets() { listOf(false, true).forEach { dark -> shot("choice-sheets", dark) {
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            Sheet { SheetBody("Switch profile", null) {
                com.porch.app.ui.profile.ProfileChoices(listOf(Fake.me, Fake.me.copy(id = "2", username = "nadia", displayName = "Nadia Rahman"), Fake.me.copy(id = "3", username = "porch", displayName = "Porch", isPage = true)), "me", {}, {}, {},
                    accounts = { com.porch.app.ui.auth.SavedAccountRows(listOf(keptAccount), null, {}) }, onAddAccount = {})
            } }
            Sheet { SheetBody("Mute notifications", "Messages still arrive. Your phone just stays quiet about this chat.") {
                MuteChoices(java.time.LocalDateTime.of(2026, 12, 23, 20, 18)) {}
            } }
        }
    } } }

    private val keptAccount = Fake.me.copy(id = "9", username = "salma", displayName = "Salma Khatun").let {
        com.porch.app.data.SavedAccount("acc9", com.porch.app.data.Me("acc9", listOf(it), it, null, null),
            io.github.jan.supabase.auth.user.UserSession(accessToken = "", refreshToken = "", expiresIn = 0, tokenType = "bearer", user = null))
    }
    @Test fun addAccount() { listOf(false, true).forEach { dark -> shot("add-account", dark) { com.porch.app.ui.auth.AuthScreen(adding = "Shahryar Salmaan") } } }
    @Test fun chatsMenu() { listOf(false, true).forEach { dark -> shot("chats-menu", dark) { Box(Modifier.width(260.dp)) { Column { com.porch.app.ui.chats.ChatHeadsChoice({}) {} } } } } }

    @Test fun prayerCity() { listOf(false, true).forEach { dark -> shot("prayer-city", dark) {
        val all = java.io.File("src/main/assets/cities.tsv").useLines { com.porch.app.ui.apps.WorldCities.parse(it) }
        com.porch.app.ui.apps.CityChoices(all, all.first { it.code == "MA" }.places[0].city) {}
    } } }

    @Test fun prayerMine() { listOf(false, true).forEach { dark -> shot("prayer-mine", dark) {
        com.porch.app.ui.apps.MineChoices(listOf("05:54", "07:31", "12:32", "15:06", "17:32", "18:49").map(java.time.LocalTime::parse), listOf(-2, 0, 0, 0, 3, 0)) {}
    } } }

    @Test fun mutePage() { listOf(false, true).forEach { dark -> shot("mute-page", dark) {
        com.porch.app.ui.chats.MutePage("Ritz", {}, java.time.LocalDateTime.of(2026, 12, 23, 20, 18)) {}
    } } }
    @Test fun mutedSaysUntilWhen() {
        val now = java.time.LocalDateTime.of(2026, 12, 23, 20, 18); val dhaka = java.time.ZoneId.of("Asia/Dhaka")
        fun says(until: String) = com.porch.app.ui.chats.mutedTill(until, now, dhaka)
        assertEquals("until you turn it back on", says("infinity"))
        assertEquals("until 9:18 PM", says("2026-12-23T15:18:00+00:00"))
        assertEquals("until tomorrow, 4:18 AM", says("2026-12-23T22:18:00.123456+00:00"))
    }
    @Test fun muteEndsReadsWell() {
        val now = java.time.LocalDateTime.of(2026, 12, 23, 20, 18)
        assertEquals("Until 9:18 PM", com.porch.app.ui.chats.muteEnds(now, 1))
        assertEquals("Until tomorrow, 4:18 AM", com.porch.app.ui.chats.muteEnds(now, 8))
        assertEquals("Until Wednesday, 30 December", com.porch.app.ui.chats.muteEnds(now, 168))
    }
}
