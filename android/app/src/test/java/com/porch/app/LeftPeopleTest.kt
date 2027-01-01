package com.porch.app

import com.porch.app.data.ChatMember
import com.porch.app.data.Message
import com.porch.app.ui.chats.leftOnes
import org.junit.Assert.assertEquals
import org.junit.Test

class LeftPeopleTest {
    private fun m(id: Long, who: String?) = Message(id, "c", who, "Hi", createdAt = "2027-01-01T10:00:00Z")
    private val here = listOf(ChatMember(profileId = "me"), ChatMember(profileId = "nadia"))

    @Test fun whoLeft() {
        assertEquals(listOf("dip", "tanvir"), leftOnes(listOf(m(1, "tanvir"), m(2, "me"), m(3, "dip"), m(4, "tanvir"), m(5, "nadia")), here))
        assertEquals(emptyList<String>(), leftOnes(listOf(m(1, "nadia"), m(2, null)), here))   // a deleted account has no name to look up
        assertEquals(emptyList<String>(), leftOnes(listOf(m(1, "nadia")), emptyList()))         // the members aren't known yet
    }
}
