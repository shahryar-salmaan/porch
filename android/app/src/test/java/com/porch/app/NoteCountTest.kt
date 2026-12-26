package com.porch.app

import com.porch.app.data.CheckItem
import com.porch.app.data.MiniNote
import com.porch.app.ui.apps.inNotes
import org.junit.Assert.assertEquals
import org.junit.Test

/** "2 notes" outside and one inside: a note left empty is hidden in Notes, so it isn't counted (Dec 2026). */
class NoteCountTest {
    @Test fun emptyAndArchivedAreNotCounted() {
        val all = listOf(MiniNote("a", "p", body = "My first note."), MiniNote("b", "p"), MiniNote("c", "p", title = " ", body = "\n"),
            MiniNote("d", "p", title = "Old", archived = true), MiniNote("e", "p", checklist = listOf(CheckItem("Milk"))), MiniNote("f", "p", checklist = listOf(CheckItem(""))))
        assertEquals(listOf("a", "e"), all.filter(::inNotes).map { it.id })
    }
}
