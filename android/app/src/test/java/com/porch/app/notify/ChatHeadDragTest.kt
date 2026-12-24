package com.porch.app.notify

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.porch.app.Fake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl
import java.time.Duration

/** Dragging the floating heads: under the finger at once, one layer moving, and the real heads back afterwards. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class ChatHeadDragTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun at(v: View) = v.layoutParams as WindowManager.LayoutParams
    private fun pass(ms: Long) { repeat((ms / 16).toInt() + 1) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) } }

    @Test fun `heads follow the finger and settle at the side`() {
        // frames 16 ms apart, as on a phone
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Fake.signIn()
        ShadowSettings.setCanDrawOverlays(true)
        val me = com.porch.app.data.AppState.me!!.id
        val service = Robolectric.buildService(ChatHeadService::class.java).create()
        listOf("a", "b").forEach {
            service.get().onStartCommand(Intent(context, ChatHeadService::class.java).putExtra("chat_id", it).putExtra("title", "Test $it")
                .putExtra("profile_id", me), 0, 1)
        }
        pass(600)
        @Suppress("UNCHECKED_CAST")
        val windows = { (Shadow.extract<ShadowWindowManagerImpl>(service.get().getSystemService(WindowManager::class.java)).views).toList() }
        val heads = windows().filter { it is ViewGroup && at(it).width == WindowManager.LayoutParams.WRAP_CONTENT && it.contentDescription != null }
        assertEquals(3, heads.size)
        val front = heads.last()
        val fromX = at(front).x; val fromY = at(front).y
        fun layer() = windows().firstOrNull { at(it).width == WindowManager.LayoutParams.MATCH_PARENT } as ViewGroup?
        assertNull(layer())

        val down = SystemClock.uptimeMillis()
        fun touch(what: Int, x: Float, y: Float) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), what, x, y, 0).let { front.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, 1000f, 600f)
        for (i in 1..10) {
            touch(MotionEvent.ACTION_MOVE, 1000f - i * 70, 600f + i * 40)
            // no waiting for a frame: the front head is exactly as far as the finger went
            val head = layer()!!.getChildAt(layer()!!.childCount - 1)
            assertEquals(fromX - i * 70f, head.translationX, 0.5f)
            assertEquals(fromY + i * 40f, head.translationY, 0.5f)
            pass(16)
        }
        assertEquals("the head's own window stays put meanwhile", fromX, at(front).x)
        assertEquals(0f, (front as ViewGroup).getChildAt(0).alpha, 0f)
        pass(200)   // slow finger, no flick
        touch(MotionEvent.ACTION_MOVE, 300f, 1000f)
        touch(MotionEvent.ACTION_UP, 300f, 1000f)
        pass(600)

        assertNull("the layer is gone", layer())
        assertTrue("settled on the left", at(front).x < 0)
        heads.forEach { h -> assertEquals(1f, (h as ViewGroup).getChildAt(0).alpha, 0f); assertEquals(at(front).x, at(h).x) }

        // caught again while it settles, and closed in the middle of a drag: nothing is left behind
        touch(MotionEvent.ACTION_DOWN, 20f, 1000f); touch(MotionEvent.ACTION_MOVE, 500f, 900f); touch(MotionEvent.ACTION_UP, 500f, 900f)
        touch(MotionEvent.ACTION_DOWN, 20f, 1000f); touch(MotionEvent.ACTION_MOVE, 400f, 900f)
        assertTrue(layer() != null)
        service.destroy()
        pass(300)
        assertTrue(windows().none { it in heads } && layer() == null)
    }
}
