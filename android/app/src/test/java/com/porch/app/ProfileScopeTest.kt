package com.porch.app

import com.porch.app.data.ProfileScope
import org.junit.Assert.*
import org.junit.Test

class ProfileScopeTest {
    @Test fun rejectMissingAndMisdirectedPushAcrossRestarts() {
        val scope = ProfileScope()
        assertNull(scope.capture("personal"))
        scope.activate("page")
        assertNull(scope.capture(null))
        assertNull(scope.capture(""))
        assertNull(scope.capture("personal"))
        val page = checkNotNull(scope.capture("page"))
        val restarted = ProfileScope()
        restarted.activate("page")
        assertFalse(restarted.current(page))
        assertNotEquals(page.activationId, restarted.capture("page")?.activationId)
        assertNull(restarted.capture("personal"))
    }

    @Test fun delayedPreviewFromEitherDirectionIsDiscardedEvenAfterSwitchingBack() {
        val scope = ProfileScope()
        val displayed = mutableListOf<String>()
        scope.activate("personal")
        val old = checkNotNull(scope.capture("personal"))
        scope.activate(null)
        assertNull(scope.capture("personal"))
        assertNull(scope.capture("page"))
        scope.publish(old) { displayed.add("during switch") }
        scope.activate("page")
        val page = checkNotNull(scope.capture("page"))
        scope.publish(old) { displayed.add("stale personal") }
        scope.publish(page) { displayed.add("page") }
        scope.activate("personal")
        scope.publish(page) { displayed.add("stale page") }
        scope.publish(old) { displayed.add("stale personal after return") }
        val new = checkNotNull(scope.capture("personal"))
        scope.publish(new) { displayed.add("personal") }
        assertEquals(listOf("page", "personal"), displayed)
    }

    @Test fun sameProfileReloadRetainsPendingActionsButSignOutRevokesThem() {
        val scope = ProfileScope()
        scope.activate("page")
        val reply = checkNotNull(scope.capture("page"))
        scope.activate("page")
        assertTrue(scope.current(reply))
        scope.activate(null)
        assertFalse(scope.current(reply))
        scope.publish(reply) { fail("Reply ran after sign out") }
    }
}
