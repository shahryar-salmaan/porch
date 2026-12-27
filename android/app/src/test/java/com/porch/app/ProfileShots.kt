package com.porch.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.FollowCounts
import com.porch.app.data.ProfileDetails
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.SheetBody
import com.porch.app.ui.profile.AboutBox
import com.porch.app.ui.profile.AboutEditor
import com.porch.app.ui.profile.PartnerList
import com.porch.app.ui.profile.AboutFields
import com.porch.app.ui.profile.AboutForm
import com.porch.app.ui.profile.AboutPart
import com.porch.app.ui.profile.AudienceLine
import com.porch.app.ui.profile.CompletionCard
import com.porch.app.ui.profile.OwnProfileButtons
import com.porch.app.ui.profile.ProfileHeader
import com.porch.app.ui.profile.profileSteps
import com.porch.app.ui.profile.summary
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1100dp-xxhdpi")
class ProfileShots {
    @Before fun signIn() = Fake.signIn()

    private fun form() = AboutForm("me").apply {
        loaded = true; visibility = "everyone"; gender = "female"; status = "single"; city = "Dhaka"
        birthday = java.time.LocalDate.of(2003, 12, 18); hobbies.addAll(listOf("Anime", "Coding", "Excel")); fieldVisibility["birthday"] = "friends"
    }

    @Test fun own() { listOf(false, true).forEach { dark -> shot("profile-own", dark) {
        ProfileHeader(Fake.me.copy(verified = null, bio = "", isPrivate = true, createdAt = "2026-12-17T10:00:00Z"), FollowCounts(10, 11), null, onOpenProfile = {}, mine = true,
            corner = { OwnProfileButtons({}, {}) {} }, actions = {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileButton("Groups", {}, Modifier.weight(1f), icon = PorchIcons.People)
                    ProfileButton("Get verified", {}, Modifier.weight(1f), icon = PorchIcons.Verified)
                }
                AboutBox(ProfileDetails("me", gender = "female", pronouns = "she/her", relationshipStatus = "single", currentCity = "Dhaka", hometown = "Feni", work = "Designer", education = "Dhaka University",
                    birthday = "2003-12-18", languages = listOf("Bangla", "English"), links = listOf("https://www.instagram.com/porch.friend/?igsh=1", "https://instagram.com/porch_friend_art", "https://facebook.com/share/1Aa/", "https://facebook.com/share/1Bb/"), hobbies = listOf("Anime", "Coding", "Excel")), null, {}, {})
            })
    } } }

    @Test fun editing() { listOf(false, true).forEach { dark -> shot("profile-edit", dark) {
        Column {
            CompletionCard(profileSteps(true, true, "", form())) {}
            AboutEditor(form())
        }
    } } }

    @Test fun opening() {
        val nadia = com.porch.app.data.MiniProfile("p7", "nadia", "Nadia Rahman", null, "creator", false)
        com.porch.app.ui.profile.ProfileMemory.put("me", "nadia", com.porch.app.ui.profile.ProfileMemory.Seen(Fake.me.copy(id = "p7", username = "nadia"), null, "friends", true, true, false, null,
            listOf(com.porch.app.data.MutualRow("a", "rafi", "Rafi Islam"), com.porch.app.data.MutualRow("b", "mim", "Mim"), com.porch.app.data.MutualRow("c", "oni", "Oni"))))
        listOf(false, true).forEach { dark ->
            shot("profile-loading", dark) { com.porch.app.ui.profile.ProfileLoadingHeader(nadia) }
            shot("chat-intro", dark) { com.porch.app.ui.chats.ChatIntro("me", "Nadia Rahman", null, "nadia", "creator", false, {}, {}) }
        }
    }

    @Test fun relationship() {
        fun f(n: String) = com.porch.app.data.FriendRow("friends", id = n, username = n.lowercase(), displayName = n)
        listOf(false, true).forEach { dark -> shot("profile-relationship", dark) {
            val form = form().apply { status = "complicated"; pick = f("Nadia"); friends = listOf("Rafi", "Nadia", "Tanvir", "Mim", "Oni", "Sadia", "Zara").map(::f) }
            Column {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { AboutFields(AboutPart.Relationship, form); AudienceLine(AboutPart.Relationship, form) }
                PartnerList(form.friends, "Nadia") {}
            }
        } }
    }

    @Test fun screen() { fakeApp(); shot("profile-edit-screen", true) { com.porch.app.ui.profile.EditProfileScreen({}, {}) } }

    /** Edit profile opens with what the profile page already loaded: complete at once, nothing pushed down. */
    @Test fun aboutOpensWithWhatWasSeen() {
        val d = com.porch.app.data.ProfileDetails("p9", currentCity = "Dhaka", hobbies = listOf("Tea"))
        val key = "${com.porch.app.data.AppState.me?.id}/about/p9"
        com.porch.app.ui.components.LastSeen.put(key, d)
        val f = AboutForm("p9")
        assertEquals(listOf(true, false), listOf(f.loaded, f.changed))
        assertEquals("Lives in Dhaka", f.summary(AboutPart.Places))
        com.porch.app.ui.components.LastSeen.put(key, null)
        assertEquals(false, AboutForm("p9").loaded)
    }

    @Test fun parts() = shot("profile-parts", true) {
        Column { listOf(AboutPart.Birthday, AboutPart.Hobbies, AboutPart.Links).forEach { part -> SheetBody(part.title, null, scroll = false) {
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { AboutFields(part, form()); AudienceLine(part, form()) }
        } } }
    }

    @Test fun saysWhatIsFilledIn() {
        val f = form().apply { hometown = "Feni"; website = "https://www.porch.app/"; links.add("instagram.com/ann") }
        assertEquals("Single", f.summary(AboutPart.Relationship))
        assertEquals("Lives in Dhaka · From Feni", f.summary(AboutPart.Places))
        assertEquals("18 December", f.summary(AboutPart.Birthday))   // the year stays off unless it's shown
        assertEquals("porch.app, Instagram", f.summary(AboutPart.Links))
        assertEquals("", f.summary(AboutPart.Work))
        assertEquals(listOf("bio", "Work", "Languages"), profileSteps(true, true, "", f).filter { !it.done }.map { it.key })
    }
}
