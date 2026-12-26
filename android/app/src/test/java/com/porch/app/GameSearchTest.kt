package com.porch.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.notify.ChatHeads
import com.porch.app.ui.apps.FoundCard
import com.porch.app.ui.apps.GameSearch
import com.porch.app.ui.apps.LookingPill
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The search goes on while you do other things, and never leaves someone waiting for you. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class GameSearchTest {
    private val asked = mutableListOf<Boolean>()
    private val left = mutableListOf<String>()
    private var answer: String? = null
    private var stopped = 0
    private var ms = 0L
    private fun later(seconds: Int) = repeat(seconds) { ms += 1000; ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS) }

    @Before fun before() {
        fakeApp(); Fake.signIn()
        GameSearch.clock = { ms }
        GameSearch.find = { _, new, _ -> asked += new; answer }
        GameSearch.stopFinding = { stopped++; null }
        GameSearch.leave = { _, id -> left += id }
        ChatHeads.inUse.value = true; GameSearch.screens.value = 0
    }
    @After fun after() { GameSearch.stop(); ShadowLooper.idleMainLooper(); ChatHeads.inUse.value = false }

    @Test fun aFoundGameIsTaken() {
        GameSearch.look("ludo"); later(7)
        assertEquals(listOf(true, false, false), asked)
        GameSearch.look("ludo"); later(1)   // coming back to the screen doesn't start again
        assertEquals(1, asked.count { it })
        answer = "g1"; later(6)
        assertEquals("g1", GameSearch.now.value?.found)
        assertEquals("g1", GameSearch.take())
        assertEquals(null, GameSearch.now.value); later(60)
        assertEquals(emptyList<String>(), left)
    }

    @Test fun nobodyWaitsForeverForPlay() {
        answer = "g1"; GameSearch.look("chess"); later(3)
        assertEquals("g1", GameSearch.now.value?.found)
        answer = null; later(45)
        assertEquals(listOf("g1"), left)
        assertEquals("chess", GameSearch.now.value?.kind); assertEquals(null, GameSearch.now.value?.found)
        assertEquals(2, asked.count { it })   // the next one is a new search
    }

    @Test fun itRestsWhilePorchIsClosed() {
        GameSearch.look("four"); later(4)
        ChatHeads.inUse.value = false; later(8); val then = asked.size
        later(30); assertEquals(then, asked.size)
        ChatHeads.inUse.value = true; later(4); assertEquals(true, asked.size > then)
    }

    @Test fun stoppingAndGivingUp() {
        GameSearch.look("four"); later(2); GameSearch.stop(); ShadowLooper.idleMainLooper()
        assertEquals(1, stopped); val n = asked.size; later(20); assertEquals(n, asked.size)
        GameSearch.look("four"); later(21 * 60)
        assertEquals(null, GameSearch.now.value); assertEquals(2, stopped)
    }

    @Test fun pictures() = listOf(false, true).forEach { dark -> shot("game-bubble", dark) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { LookingPill("ludo", 84, 0, {}, {}); LookingPill("tictactoe", 5, 500, {}, {}); FoundCard("chess", 32, 0, {}, {}); FoundCard("ludo", 32, 500, {}, {}) }
    } }
}
