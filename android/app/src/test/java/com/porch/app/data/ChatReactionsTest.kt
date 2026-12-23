package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ChatReactionsTest {
    private fun row(p: String, e: String) = MessageReaction(7, p, e)

    @Test fun aLateReloadDoesNotHideYourNewReaction() {
        val late = mapOf(7L to listOf(row("friend", "like")))
        assertEquals(mapOf(7L to listOf(row("friend", "like"), row("me", "love"))), late.withPending(mapOf(7L to ReactionTap("love")), "me"))
    }

    @Test fun aLateReloadDoesNotBringBackOneYouTookAway() {
        assertEquals(mapOf(7L to emptyList<MessageReaction>()), mapOf(7L to listOf(row("me", "love"))).withPending(mapOf(7L to ReactionTap(null)), "me"))
    }

    @Test fun nothingChangesWhenTheServerAgrees() {
        val map = mapOf(7L to listOf(row("me", "love"), row("friend", "like")))
        assertSame(map, map.withMine(7, "me", "love"))
    }

    @Test fun anOlderTapFinishingKeepsTheNewerOne() {
        val first = ReactionTap("like"); val second = ReactionTap("love")
        assertEquals(mapOf(7L to second), mapOf(7L to second).settle(7, first))
        assertEquals(emptyMap<Long, ReactionTap>(), mapOf(7L to second).settle(7, second))
    }
}
