package com.porch.app

import com.porch.app.ui.apps.StyleSaves
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleSavesTest {
    @Test fun lateReadCannotUndoACompletedSave() {
        val queue = StyleSaves()
        val read = queue.beginRead()
        queue.start()
        assertFalse(queue.accepts(read))
        assertFalse(queue.finish(false))
        assertFalse(queue.accepts(read))
    }

    @Test fun oneRefreshAfterAllTapsEvenIfOnlyTheFirstFailed() {
        val queue = StyleSaves()
        queue.start()
        queue.start()
        assertFalse(queue.finish(true))
        assertTrue(queue.finish(false))
        val refresh = queue.beginRead()
        assertTrue(queue.accepts(refresh))
        queue.start()
        assertFalse(queue.accepts(refresh))
        assertFalse(queue.finish(false))
    }
}
