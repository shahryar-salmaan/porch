package com.porch.app

import com.porch.app.data.Me
import com.porch.app.data.Profile
import com.porch.app.data.Suggestion
import com.porch.app.ui.components.usernamesFrom
import com.porch.app.ui.home.NotifyStepBody
import com.porch.app.ui.home.PeopleStepBody
import com.porch.app.ui.home.PictureStep
import com.porch.app.ui.home.SayHelloCard
import com.porch.app.ui.home.Welcome
import com.porch.app.ui.home.Welcome.Step
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Somebody's first minutes. The rules have the same examples as tests/welcome.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class WelcomeTest {
    @Before fun signIn() = Fake.signIn()

    private val now = java.time.Instant.parse("2027-01-01T12:00:00Z").toEpochMilli()
    private fun person(made: String?, vararg more: Profile) = Profile("a", "nadia", createdAt = made).let { Me("acc", listOf(it) + more, it, null, null) }

    @Test fun whoIsNew() {
        assertEquals(listOf(true, true, false, false), listOf("2027-01-01T11:59:00+00:00", "2026-12-30T12:00:00+00:00", "2026-12-28T12:00:00+00:00", null).map { Welcome.isNew(person(it), now = now) })
        assertEquals("only the first day", false, Welcome.isNew(person("2026-12-30T12:00:00+00:00"), 1, now))
        assertEquals("a second profile isn't a new person", false, Welcome.isNew(person("2027-01-01T11:00:00+00:00", Profile("b", "shop")), now = now))
        assertEquals("a page beside it changes nothing", true, Welcome.isNew(person("2027-01-01T11:00:00+00:00", Profile("b", "cafe", isPage = true)), now = now))
    }

    @Test fun whatIsShown() {
        assertEquals(listOf(Step.Picture, Step.People, Step.Notify), Welcome.steps(false, 0, false))
        assertEquals(listOf(Step.People), Welcome.steps(true, 2, true))
        assertEquals("all done somewhere else: nothing", emptyList<Step>(), Welcome.steps(true, 3, false))
    }

    @Test fun usernames() {
        assertEquals(listOf("nadia.rahman", "nadiarahman", "nadia.rahman42", "nadia42"), usernamesFrom("Nadia Rahman", 42))
        assertEquals(listOf("zoe", "zoe42"), usernamesFrom("  Zoë ", 42))
        assertEquals(listOf("mehedi.hasan.chow", "mehedihasanchowdh", "mehedi.hasan.chow42", "mehedi42"), usernamesFrom("Mehedi Hasan Chowdhury Bijoy", 42))
        assertEquals("no Latin letters: they choose", emptyList<String>(), usernamesFrom("নাদিয়া", 42))
        assertEquals("never like a bot's", listOf("robot42"), usernamesFrom("Robot", 42))
    }

    private val people = listOf(Suggestion("s1", "riya", "Riya Sen", reason = "follows_you"), Suggestion("s2", "tanvir", "Tanvir Ahmed", reason = "posts"),
        Suggestion("s3", "mehedi", "Mehedi Hasan", verified = "creator", reason = "posts"), Suggestion("s4", "mim", "Mim Akter", reason = "posts"), Suggestion("s5", "arif", "Arif Hossain", reason = "posts"))

    @Test fun pictures() = listOf(false, true).forEach { dark ->
        shot("welcome-1", dark) { PictureStep("Nadia Rahman", null, false, 0, 3, {}, {}) }
        shot("welcome-2", dark) { PeopleStepBody(1, 3, people, false, "", {}, false, mapOf("s2" to "following"), {}, {}, {}, {}) }
        shot("welcome-3", dark) { NotifyStepBody(2, 3, {}, {}) }
        shot("welcome-hello", dark) { SayHelloCard({}, {}) }
        shot("welcome-signin", dark) { com.porch.app.ui.auth.AuthScreen() }
    }
}
