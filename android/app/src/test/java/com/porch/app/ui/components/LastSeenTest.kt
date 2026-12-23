package com.porch.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastSeenTest {
    @Test fun comingBackShowsWhatWasThereAndSigningOutForgetsIt() {
        LastState<List<String>?>("me/stories", null).value = listOf("a")
        assertEquals(listOf("a"), LastState<List<String>?>("me/stories", null).value)
        assertNull(LastState<List<String>?>("other/stories", null).value)
        LastSeen.clear()
        assertNull(LastState<List<String>?>("me/stories", null).value)
    }

    @Test fun somethingRemovedStaysRemoved() {
        LastState<String?>("me/banner", null).value = "hello"
        LastState<String?>("me/banner", null).value = null
        assertNull(LastState<String?>("me/banner", null).value)
    }
}
