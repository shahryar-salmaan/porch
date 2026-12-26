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
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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

    /** Dropped on the X: it takes hold, lets go again further off, and what was dropped is gone afterwards. */
    @Test fun `the X takes hold of the heads and closes them`() {
        assertTrue(onTheX(80f, false)); assertTrue(!onTheX(100f, false)); assertTrue(onTheX(100f, true)); assertTrue(!onTheX(130f, true))
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Fake.signIn()
        ShadowSettings.setCanDrawOverlays(true)
        val service = Robolectric.buildService(ChatHeadService::class.java).create()
        service.get().onStartCommand(Intent(context, ChatHeadService::class.java).putExtra("chat_id", "a").putExtra("title", "Test a")
            .putExtra("profile_id", com.porch.app.data.AppState.me!!.id), 0, 1)
        pass(600)
        val windows = { (Shadow.extract<ShadowWindowManagerImpl>(service.get().getSystemService(WindowManager::class.java)).views).toList() }
        val front = windows().last { it is ViewGroup && at(it).width == WindowManager.LayoutParams.WRAP_CONTENT && it.contentDescription != null }
        fun layer() = windows().firstOrNull { at(it).width == WindowManager.LayoutParams.MATCH_PARENT } as ViewGroup?
        val down = SystemClock.uptimeMillis()
        fun touch(what: Int, x: Float, y: Float) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), what, x, y, 0).let { front.dispatchTouchEvent(it); it.recycle() }
        val fromX = at(front).x; val fromY = at(front).y
        touch(MotionEvent.ACTION_DOWN, 1000f, 600f); touch(MotionEvent.ACTION_MOVE, 900f, 900f)
        pass(500)
        val l = layer()!!
        val cross = l.getChildAt(1); val head = l.getChildAt(l.childCount - 1)
        assertEquals("the X is up", 1f, cross.alpha, 0.05f)
        assertEquals(1f, cross.scaleX, 0.01f)
        // a little beside the X: the head is drawn onto it
        val wantX = cross.left + cross.width / 2f - 102 + 120; val wantY = cross.top + cross.height / 2f - 102 - 90
        touch(MotionEvent.ACTION_MOVE, 1000f + wantX - fromX, 600f + wantY - fromY)
        pass(400)
        assertEquals(cross.left + cross.width / 2f + cross.translationX, head.translationX + 102, 2f)
        assertEquals(cross.top + cross.height / 2f + cross.translationY, head.translationY + 102, 2f)
        assertTrue(cross.scaleX > 1.25f)
        android.graphics.Bitmap.createBitmap(l.width, l.height, android.graphics.Bitmap.Config.ARGB_8888).let { b ->
            android.graphics.Canvas(b).apply { drawColor(android.graphics.Color.rgb(60, 90, 140)); l.draw(this) }
            java.io.File("build/shots").mkdirs(); java.io.File("build/shots/head-on-x.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
        // pulled away: back at the finger
        touch(MotionEvent.ACTION_MOVE, 700f, 900f); pass(500)
        assertEquals(fromX - 300f, head.translationX, 2f)
        assertEquals(1f, cross.scaleX, 0.01f)
        // and dropped on it
        touch(MotionEvent.ACTION_MOVE, 1000f + wantX - fromX, 600f + wantY - fromY); pass(300)
        touch(MotionEvent.ACTION_UP, 1000f + wantX - fromX, 600f + wantY - fromY)
        assertTrue("it shrinks away first", !shadowOf(service.get()).isStoppedBySelf)
        pass(400)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertEquals(0f, head.alpha, 0.01f)
        assertEquals("nothing flashes back", 0f, (front as ViewGroup).getChildAt(0).alpha, 0f)
        service.destroy(); pass(100)
        assertTrue(windows().none { it === front } && layer() == null)
    }
}
