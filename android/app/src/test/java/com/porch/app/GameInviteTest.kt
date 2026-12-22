package com.porch.app

import com.porch.app.ui.chats.GameInvite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameInviteTest {
    @Test fun newInvitationCarriesTheGame() {
        val g = GameInvite.parse("🎮 Let's play Tic-tac-toe! [game:0b6f2d3c-1a2b-4c5d-8e9f-001122334455]")!!
        assertEquals("🎮 Let's play Tic-tac-toe!", g.text)
        assertEquals("0b6f2d3c-1a2b-4c5d-8e9f-001122334455", g.id)
    }

    @Test fun ludoInvitation() {
        val g = GameInvite.parse("🎲 Let's play Ludo! [game:0b6f2d3c-1a2b-4c5d-8e9f-001122334455]")!!
        assertEquals("🎲 Let's play Ludo!", g.text)
        assertEquals("0b6f2d3c-1a2b-4c5d-8e9f-001122334455", g.id)
    }

    @Test fun olderInvitationOpensTheGamesList() {
        val g = GameInvite.parse("🎮 Let's play Four in a row! Open Apps → Games to make your move.")!!
        assertEquals("🎮 Let's play Four in a row!", g.text)
        assertNull(g.id)
    }

    @Test fun ordinaryMessagesAreNotInvitations() {
        assertNull(GameInvite.parse("🎮 anyone up for a game?"))
        assertNull(GameInvite.parse("hello [game:0b6f2d3c-1a2b-4c5d-8e9f-001122334455]"))
    }
}
