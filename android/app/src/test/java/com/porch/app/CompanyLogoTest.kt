package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.porch.app.data.Company
import com.porch.app.data.Profile
import com.porch.app.data.ProfileLook
import com.porch.app.ui.components.Looks
import com.porch.app.ui.components.NameBadges
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.POST_PICTURE
import com.porch.app.ui.components.hasTeam
import com.porch.app.ui.components.topHeight
import com.porch.app.ui.profile.TeamAsk
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A company's logo beside the names of its team (update 211). */
@RunWith(RobolectricTestRunner::class)
class CompanyLogoTest {
    @get:Rule val rule = createComposeRule()
    private val tea = Company("t", "tea_works", "Tea Works")

    @Test fun onlyPagesWithATickHaveATeam() {
        assertTrue(hasTeam(true, "business")); assertTrue(hasTeam(true, "official"))
        assertFalse(hasTeam(true, null)); assertFalse(hasTeam(false, "business")); assertFalse(hasTeam(true, "creator"))
    }

    @Test fun whatTheServerSends() {
        val json = Json { ignoreUnknownKeys = true }
        assertNull(json.decodeFromString<ProfileLook>("""{"profile_id":"a","wears":{},"company":null}""").company)
        assertEquals(tea, json.decodeFromString<ProfileLook>("""{"profile_id":"a","wears":{},"company":{"id":"t","username":"tea_works","name":"Tea Works","logo":null}}""").company)
    }

    @Test fun staysWhenSomebodyWearsSomethingElse() {
        Looks.set("co1", ProfileLook("co1", company = tea)); Looks.set("co1", ProfileLook("co1", mapOf("frame" to "x")))
        assertEquals(tea, Looks.worn.value["co1"]?.company)
    }

    @Test fun besideTheNameAndOpensThePageOnAProfile() {
        Looks.set("co2", ProfileLook("co2", company = tea)); var opened = ""
        rule.setContent { Column { NameBadges("person", of = "co2") { opened = it }; NameLine("Somebody", null, of = null) } }
        rule.onNodeWithContentDescription("Works at Tea Works").assertIsDisplayed().performClick()
        assertEquals("tea_works", opened)
    }

    @Test fun theInvitation() {
        val said = mutableListOf<Boolean>()
        rule.setContent { Column(Modifier.width(360.dp)) { TeamAsk(Profile(id = "t", username = "tea_works", displayName = "Tea Works"), Fake.me, false) { said += it } } }
        rule.onNodeWithText("Yes, show it").performClick(); rule.onNodeWithText("No thanks").performClick()
        assertEquals(listOf(true, false), said)
    }

    /** With no words the photo must not cover the picture beside the name (2 Jan 2027). */
    @Test fun roomForThePictureWhenThereAreNoWords() {
        val post = Fake.posts[0].copy(poll = null)
        assertEquals(POST_PICTURE, topHeight(post.copy(imageUrl = "x", body = "")))
        assertEquals(0.dp, topHeight(post.copy(imageUrl = "x", body = "Hello")))
        assertEquals(0.dp, topHeight(post.copy(imageUrl = null, body = "Hello")))
    }
}
