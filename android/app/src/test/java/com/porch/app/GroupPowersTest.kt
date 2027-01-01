package com.porch.app

import com.porch.app.data.ChatMember
import com.porch.app.data.MiniProfile
import com.porch.app.ui.chats.GroupPower.*
import com.porch.app.ui.chats.groupPowers
import com.porch.app.ui.chats.leaveWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same examples as group-powers.test.mjs. */
class GroupPowersTest {
    private fun m(id: String, role: String, creator: Boolean = false, bot: Boolean = false) =
        ChatMember(profileId = id, role = role, creator = creator, profile = MiniProfile(id = id, username = id, displayName = id, isBot = bot))
    private val nadia = m("nadia", "admin", true); private val rafi = m("rafi", "admin"); private val mitu = m("mitu", "admin")
    private val tania = m("tania", "member"); private val helper = m("helper", "admin", bot = true)
    private val all = listOf(nadia, rafi, mitu, tania, helper)

    @Test fun theCreator() {
        assertEquals(listOf(TakeAdmin, MakeCreator, Remove), groupPowers("nadia", rafi, all))
        assertEquals(listOf(MakeAdmin, MakeCreator, Remove), groupPowers("nadia", tania, all))
        assertEquals(listOf(TakeAdmin, Remove), groupPowers("nadia", helper, all))
        assertTrue(groupPowers("nadia", nadia, all).isEmpty())
    }

    @Test fun anAdmin() {
        assertTrue(groupPowers("rafi", nadia, all).isEmpty())
        assertTrue(groupPowers("rafi", mitu, all).isEmpty())
        assertEquals(listOf(MakeAdmin, Remove), groupPowers("rafi", tania, all))
        assertEquals(listOf(TakeAdmin, Remove), groupPowers("rafi", helper, all))
        assertEquals(listOf(StepDown), groupPowers("rafi", rafi, all))
        assertTrue(groupPowers("rafi", rafi, listOf(rafi, tania, helper)).isEmpty())
    }

    @Test fun aMemberAndBeforeTheUpdate() {
        assertTrue(groupPowers("tania", rafi, all).isEmpty())
        assertEquals(listOf(TakeAdmin, Remove), groupPowers("rafi", mitu, listOf(rafi, mitu, tania)))
    }

    @Test fun leaving() {
        assertTrue("The admin who" in leaveWords("nadia", all))
        assertTrue("The person who" in leaveWords("nadia", listOf(nadia, tania, helper)))
        assertEquals("You won't get its messages any more.", leaveWords("nadia", listOf(nadia, helper)))
        assertEquals("You won't get its messages any more.", leaveWords("rafi", all))
    }
}
