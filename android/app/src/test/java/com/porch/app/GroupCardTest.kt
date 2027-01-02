package com.porch.app

import com.porch.app.ui.PorchWebLink
import com.porch.app.ui.components.GroupCardFacts
import com.porch.app.ui.components.firstGroupLink
import com.porch.app.ui.components.groupCardWords
import com.porch.app.ui.components.sharedGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A link to a group shown as a card. The website has the same examples (group-card.test.mjs). */
class GroupCardTest {
    private val secret = "ab12ab12ab12ab12ab12"

    @Test fun onlyALinkOrALinkAmongWords() {
        assertEquals(PorchWebLink("j", secret), sharedGroup(" https://porch.bd/j/$secret "))
        assertEquals(PorchWebLink("g", "old-dhaka-walks"), sharedGroup("https://porch.bd/g/Old-Dhaka-walks"))
        assertNull(sharedGroup("come https://porch.bd/j/$secret"))
        assertNull(sharedGroup("https://porch.bd/@nadia"))
        assertNull(sharedGroup("https://example.com/j/$secret"))
        assertEquals(PorchWebLink("j", secret), firstGroupLink("Come and join us: https://porch.bd/j/$secret."))
        assertNull(firstGroupLink("see https://example.com and https://porch.bd/@nadia"))
        assertNull(firstGroupLink(""))
    }

    @Test fun underAPhoto() {
        val link = "https://porch.bd/j/$secret"; val g = GroupCardFacts("Weekend trips", null, 12, page = false)
        assertEquals("We are open.\n\nCome in.", com.porch.app.ui.components.wordsBesideCard("We are open.\n\nCome in.\n\n$link\n"))
        assertEquals("", com.porch.app.ui.components.wordsBesideCard(link))
        assertEquals("Join $link today", com.porch.app.ui.components.wordsBesideCard("Join $link today"))
        assertEquals("https://porch.bd/g/walks\n$link", com.porch.app.ui.components.wordsBesideCard("https://porch.bd/g/walks\n$link"))
        assertEquals(listOf("Open", "Join", "Ask to join", "Open", "Open"), listOf(null, g, g.copy(approval = true), g.copy(chat = "c1"), g.copy(page = true)).map { com.porch.app.ui.components.shortGroupWord(it) })
    }

    @Test fun whatItSays() {
        val g = GroupCardFacts("Weekend trips", null, 12, page = false)
        assertEquals("Group chat · 12 members" to "Join the group", groupCardWords(g))
        assertEquals("Group chat · 12 members" to "Ask to join", groupCardWords(g.copy(approval = true)))
        assertEquals("Group chat · 12 members" to "Open the chat", groupCardWords(g.copy(approval = true, chat = "c1")))
        assertEquals("This group · 12 members" to null, groupCardWords(g.copy(chat = "c1"), "c1"))
        assertEquals("Group · 1 member" to "View group", groupCardWords(g.copy(members = 1, page = true)))
    }
}
