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

    /** Tapped: the heads set off at once on the layer, however long Android takes to move their own windows (31 Dec 2026). */
    @Test fun `a tap makes the heads fly up at once`() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Fake.signIn()
        ShadowSettings.setCanDrawOverlays(true)
        val service = Robolectric.buildService(ChatHeadService::class.java).create()
        listOf("a", "b", "c", "d").forEach { service.get().onStartCommand(Intent(context, ChatHeadService::class.java).putExtra("chat_id", it).putExtra("title", "Test $it")
            .putExtra("profile_id", com.porch.app.data.AppState.me!!.id), 0, 1) }
        pass(600)
        val windows = { (Shadow.extract<ShadowWindowManagerImpl>(service.get().getSystemService(WindowManager::class.java)).views).toList() }
        val heads = windows().filter { it is ViewGroup && at(it).width == WindowManager.LayoutParams.WRAP_CONTENT && it.contentDescription != null }
        assertEquals(5, heads.size)
        val front = heads.last()
        fun layer() = windows().firstOrNull { at(it).width == WindowManager.LayoutParams.MATCH_PARENT } as ViewGroup?
        val down = SystemClock.uptimeMillis()
        fun touch(what: Int) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), what, 1000f, 600f, 0).let { front.dispatchTouchEvent(it); it.recycle() }
        val fromX = at(front).x; val fromY = at(front).y

        // touched and taken away by the system: all as before
        touch(MotionEvent.ACTION_DOWN); pass(60); touch(MotionEvent.ACTION_CANCEL); pass(300)
        assertNull(layer()); assertEquals(fromX to fromY, at(front).x to at(front).y); assertEquals(1f, (front as ViewGroup).getChildAt(0).alpha, 0f)

        touch(MotionEvent.ACTION_DOWN); pass(48)
        val l = layer()!!
        assertEquals("no bin for a tap", 0f, l.getChildAt(1).alpha, 0f)
        touch(MotionEvent.ACTION_UP); pass(64)
        val drawn = (0 until l.childCount).map { l.getChildAt(it) }.dropWhile { it !is BinCircle }.drop(1)   // back to front
        val sheet = l.getChildAt(0) as OpeningSheet
        assertTrue("the window opens with the tap, before Android has brought it: ${sheet.grown}", sheet.grown > 0.2f)
        assertEquals("the chat itself grows with it", sheet.grown, ChatHeadService.grown.floatValue, 0f)
        assertEquals(5, drawn.size)
        assertTrue("on its way up: ${drawn.last().translationY} of $fromY", drawn.last().translationY < fromY * 0.8f)
        assertEquals("the real one can't be seen meanwhile", 0f, front.getChildAt(0).alpha, 0f)
        // the chat's window came up and asks for the same row: they fly on, not from the start again
        val before = drawn.last().translationY
        service.get().chatShown("d"); pass(16)
        assertTrue(drawn.last().translationY <= before)
        pass(250)
        val row = drawn.map { it.translationX }
        assertTrue("one beside the other: $row", row.zipWithNext().all { (a, b) -> b - a > 150 }); assertTrue(drawn.all { it.alpha == 1f })
        pass(500)
        assertEquals("the sheet stays until the chat is drawn", 1f, sheet.grown, 0f); assertTrue(ChatHeadService.sheetUp.value)
        service.get().windowReady(); pass(300)
        assertTrue(!ChatHeadService.sheetUp.value); assertEquals(1f, ChatHeadService.grown.floatValue, 0f)
        assertNull("the real ones took over", layer())
        heads.forEachIndexed { i, h -> assertEquals(row[i], at(h).x.toFloat(), 1f); assertEquals(1f, (h as ViewGroup).getChildAt(0).alpha, 0f) }

        // another one touched in the row: none of them moves (they bunched up and spread out again, 1 Jan 2027)
        touch(MotionEvent.ACTION_DOWN); pass(120)
        layer()!!.let { up ->
            assertEquals(row, (0 until up.childCount).map { up.getChildAt(it) }.dropWhile { it !is BinCircle }.drop(1).map { it.translationX })
            assertEquals("drawn at full strength", 0, at(up).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        }
        touch(MotionEvent.ACTION_CANCEL); pass(300); assertNull(layer())

        // closed, tapped again and closed at once: they go home, nothing is left behind
        // (the next chat with something new may stand in front then)
        fun home() { assertTrue(heads.all { at(it).x == fromX && at(it).y in fromY..fromY + 42 }); assertEquals(fromY, heads.minOf { at(it).y }) }
        service.get().chatClosed(now = true); pass(130)
        assertTrue("home on the layer too", (0 until layer()!!.childCount).map { layer()!!.getChildAt(it) }.last().translationY > 100)
        assertTrue(heads.all { (it as ViewGroup).getChildAt(0).alpha == 0f })
        pass(500)
        assertNull(layer()); home()
        touch(MotionEvent.ACTION_DOWN); pass(48); touch(MotionEvent.ACTION_UP); pass(80); service.get().chatClosed(now = true); pass(700)
        assertEquals("never left half open", 1f, ChatHeadService.grown.floatValue, 0f)
        assertNull(layer()); home(); assertEquals(1f, front.getChildAt(0).alpha, 0f)
        service.destroy(); pass(100)
    }

    /** Taken while the chat's window closes: the Porch head comes along too (it stayed behind sometimes, 31 Dec 2026). */
    @Test fun `none stays behind when they are taken while the window closes`() {
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        Fake.signIn()
        ShadowSettings.setCanDrawOverlays(true)
        for (chats in listOf(listOf("a"), listOf("a", "b", "c", "d"))) for (early in listOf(true, false)) {
            val service = Robolectric.buildService(ChatHeadService::class.java).create()
            chats.forEach { service.get().onStartCommand(Intent(context, ChatHeadService::class.java).putExtra("chat_id", it).putExtra("title", "Test $it")
                .putExtra("profile_id", com.porch.app.data.AppState.me!!.id), 0, 1) }
            pass(600)
            val windows = { (Shadow.extract<ShadowWindowManagerImpl>(service.get().getSystemService(WindowManager::class.java)).views).toList() }
            val heads = windows().filter { it is ViewGroup && at(it).width == WindowManager.LayoutParams.WRAP_CONTENT && it.contentDescription != null }
            fun layer() = windows().lastOrNull { at(it).width == WindowManager.LayoutParams.MATCH_PARENT } as ViewGroup?
            service.get().chatShown(chats.last()); pass(900)
            assertNull(layer())
            val one = heads.last(); val down = SystemClock.uptimeMillis(); val x = at(one).x + 90f; val y = at(one).y + 90f
            fun touch(what: Int, dx: Float, dy: Float) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), what, x + dx, y + dy, 0).let { one.dispatchTouchEvent(it); it.recycle() }
            touch(MotionEvent.ACTION_DOWN, 0f, 0f); pass(48)
            // the window closes before the finger has moved, or while it is already pulling one out of the row
            if (early) { service.get().chatClosed(now = true); pass(32) }
            touch(MotionEvent.ACTION_MOVE, -100f, 300f); pass(32)
            if (!early) { service.get().chatClosed(now = true); pass(32) }
            touch(MotionEvent.ACTION_MOVE, -300f, 900f); pass(900)
            val l = layer()!!
            val drawn = (0 until l.childCount).map { l.getChildAt(it) }.dropWhile { it !is BinCircle }.drop(1)
            assertEquals("$chats early=$early: all of them are on the layer", chats.size + 1, drawn.size)
            val front = drawn.last()
            assertEquals(at(one).x.let { x - 90f } - 300f, front.translationX, 1f)
            drawn.forEach { assertEquals("$chats early=$early", front.translationX, it.translationX, 3f); assertTrue(it.translationY - front.translationY in -1f..45f) }
            assertTrue("no real one can be seen", heads.all { (it as ViewGroup).getChildAt(0).alpha == 0f })
            touch(MotionEvent.ACTION_UP, -300f, 900f); pass(700)
            assertNull(layer()); assertTrue(heads.all { (it as ViewGroup).getChildAt(0).alpha == 1f }); assertEquals(1, heads.map { at(it).x }.toSet().size)
            service.destroy(); pass(200)
        }
    }

    /** Dropped in the bin: it takes hold, lets go again further off, and what was dropped is gone afterwards. */
    @Test fun `the bin takes hold of the heads and closes them`() {
        assertTrue(overTheBin(80f, false)); assertTrue(!overTheBin(100f, false)); assertTrue(overTheBin(100f, true)); assertTrue(!overTheBin(130f, true))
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
        val bin = l.getChildAt(1) as BinCircle; val head = l.getChildAt(l.childCount - 1)
        assertEquals("the bin is up", 1f, bin.alpha, 0.05f)
        assertEquals(1f, bin.scaleX, 0.01f)
        // a little beside it: the head is held just above it, and the lid is open
        val wantX = bin.left + bin.width / 2f - 102 + 120; val wantY = bin.top + bin.height / 2f - 102 - 190
        touch(MotionEvent.ACTION_MOVE, 1000f + wantX - fromX, 600f + wantY - fromY)
        pass(400)
        assertEquals(bin.left + bin.width / 2f + bin.translationX, head.translationX + 102, 2f)
        assertEquals(bin.top + bin.height / 2f + bin.translationY - 54 * 3, head.translationY + 102, 2f)
        assertEquals(1f, bin.open, 0.02f)
        assertTrue(bin.scaleX > 1.25f)
        val frames = ArrayList<android.graphics.Bitmap>()
        fun picture() { frames += android.graphics.Bitmap.createBitmap(l.width, 900, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
            android.graphics.Canvas(b).apply { drawColor(android.graphics.Color.rgb(60, 90, 140)); translate(0f, 900f - l.height); l.draw(this) } } }
        picture()
        // pulled away: back at the finger
        touch(MotionEvent.ACTION_MOVE, 700f, 900f); pass(500)
        assertEquals(fromX - 300f, head.translationX, 2f)
        assertEquals(1f, bin.scaleX, 0.01f)
        // and dropped on it
        touch(MotionEvent.ACTION_MOVE, 1000f + wantX - fromX, 600f + wantY - fromY); pass(300)
        touch(MotionEvent.ACTION_UP, 1000f + wantX - fromX, 600f + wantY - fromY)
        assertTrue("it drops in first", !shadowOf(service.get()).isStoppedBySelf)
        repeat(9) { pass(50); picture() }
        assertEquals("the lid is shut", 0f, bin.open, 0.01f)
        android.graphics.Bitmap.createBitmap(500 * frames.size, 900, android.graphics.Bitmap.Config.ARGB_8888).let { b ->
            android.graphics.Canvas(b).apply { frames.forEachIndexed { i, f -> drawBitmap(f, android.graphics.Rect(367, 0, 867, 900), android.graphics.Rect(i * 500, 0, i * 500 + 495, 900), null) } }
            java.io.File("build/shots").mkdirs(); java.io.File("build/shots/head-in-bin.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        }
        pass(400)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
        assertEquals(0f, head.alpha, 0.01f)
        assertEquals("nothing flashes back", 0f, (front as ViewGroup).getChildAt(0).alpha, 0f)
        service.destroy(); pass(100)
        assertTrue(windows().none { it === front } && layer() == null)
        // (they were shown again just before they were taken away, and flashed at their old place: 26 Dec 2026)
        assertEquals("nothing flashes back at the end", 0f, (front as ViewGroup).getChildAt(0).alpha, 0f)
    }
}
