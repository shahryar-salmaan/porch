package com.porch.app

import androidx.compose.foundation.layout.Column
import com.porch.app.data.Appeal
import com.porch.app.data.Limit
import com.porch.app.data.Restriction
import com.porch.app.data.StaffAppeal
import com.porch.app.data.limitStopped
import com.porch.app.ui.components.SheetBody
import com.porch.app.ui.components.SuspendedDetails
import com.porch.app.ui.settings.AppealCard
import com.porch.app.ui.settings.LimitForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The same examples as the website's test (tests/limits.test.mjs), and how it looks. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class LimitsTest {
    @Test fun whatIsLimited() {
        assertEquals("You can't send messages", Limit("limit", messages = true).title)
        assertEquals("You can't send messages or post", Limit("limit", messages = true, posts = true).title)
        assertEquals("You can't send messages, comment or post", Limit("limit", messages = true, comments = true, posts = true).title)
        assertEquals("Your account is suspended", Limit("suspension").title)
        assertEquals("Your account is banned", Limit("ban").title)
    }

    @Test fun whichRuleStoppedIt() {
        assertEquals("You can't comment for now. See why at the top of Home.", limitStopped("new row violates row-level security policy \"restricted: no comments\" for table \"comments\""))
        assertEquals("You can't post for now. See why at the top of Home.", limitStopped("new row violates row-level security policy \"restricted: no stories\" for table \"stories\""))
        assertNull(limitStopped("new row violates row-level security policy for table \"comments\""))
    }

    private val limit = Limit("limit", "p", messages = true, posts = true, until = "2027-01-05T12:00:00+00:00", why = "Adverts sent to people you don't know.")

    @Test fun shots() { listOf(false, true).forEach { dark ->
        fakeApp(); Fake.signIn()
        shot("limit-person", dark) { SheetBody("Limit Nadia", "Only what you choose stops. They are told, with your reason, and can appeal.", scroll = false) { LimitForm(Restriction(messages = true), false, false) { _, _ -> } } }
        shot("limit-told", dark) { SheetBody(limit.title, null, scroll = false) { SuspendedDetails(limit) } }
        shot("limit-answered", dark) { SheetBody(limit.title, null, scroll = false) { SuspendedDetails(limit.copy(appeal = Appeal("It was my own shop.", "declined", "Please write to people who know you first."))) } }
        val a = StaffAppeal(1, "limit", StaffAppeal.About(messages = true, posts = true, until = limit.until, why = limit.why), "It was my own shop, please look again.", createdAt = "2026-12-31T08:00:00Z", profileId = "p", username = "nadia", name = "Nadia Rahman", canAnswer = true)
        shot("appeals", dark) { Column { AppealCard(a, false, {}) { _, _ -> }; AppealCard(a.copy(id = 2, canAnswer = false), false, {}) { _, _ -> }; AppealCard(a.copy(id = 3, status = "accepted", answer = "Sorry about that.", answeredBy = "rafi"), false, {}) { _, _ -> } } }
    } }
}
