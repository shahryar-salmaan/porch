package com.porch.app.notify

import android.app.Application
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Chat heads stay under the finger: Android must not glide their windows from place to place. */
@RunWith(RobolectricTestRunner::class)
class ChatHeadMoveTest {
    @Config(sdk = [34], application = Application::class)
    @Test fun `a head's window jumps to its place`() {
        assertFalse(WindowManager.LayoutParams().apply { movesAtOnce() }.canPlayMoveAnimation())
    }

    @Config(sdk = [33], application = Application::class)
    @Test fun `on older Androids too`() {
        val p = WindowManager.LayoutParams().apply { movesAtOnce() }
        assertEquals(0x40, WindowManager.LayoutParams::class.java.getField("privateFlags").getInt(p) and 0x40)
    }
}
