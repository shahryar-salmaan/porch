package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.ui.apps.Ludo
import com.porch.app.ui.apps.LudoSeatInfo
import com.porch.app.ui.apps.LudoTable
import com.porch.app.ui.apps.diceFront
import com.porch.app.ui.apps.diceTurn
import com.porch.app.ui.apps.nearestPiece
import com.porch.app.ui.apps.standing
import com.porch.app.ui.apps.walkTime
import com.porch.app.ui.theme.PorchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ludo's new look (2 Jan 2027): the dice shows the right side, a walking piece is waited for, and a tap finds the piece you meant. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class LudoFilmTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theDiceShowsItsNumber() { for (n in 1..6) diceTurn(n).let { (x, y) -> assertEquals(n, diceFront(x, y)); assertEquals(n, diceFront(x + 720f, y - 360f)) } }

    @Test fun whatIsHitWaits() {
        assertNull(walkTime(null, listOf(1))); assertNull(walkTime(listOf(3), listOf(3)))
        assertNull(walkTime(listOf(30, 2), listOf(-1, -1)))                     // a new game: nobody walked
        assertEquals(4 * 145, walkTime(listOf(3, 20), listOf(7, -1))); assertEquals(320, walkTime(listOf(-1), listOf(0)))
    }

    @Test fun aTapFindsThePiece() {
        val pieces = listOf(1, 3, -1, -1, 30, -1, -1, -1); val can = setOf(0, 1)
        val (x, y) = Ludo.spot(Ludo.placeOf(0, 0), 0, 1)
        assertEquals(0, nearestPiece(listOf(0, 2), pieces, can, 0, x + 0.4f, y - 0.9f))
        assertEquals(1, nearestPiece(listOf(0, 2), pieces, can, 0, x, y - 1.8f))
        assertNull(nearestPiece(listOf(0, 2), pieces, can, 0, x + 4f, y))
        for (n in 1..6) for (i in 0 until n) standing(i, n).let { (a, b, s) -> assertTrue(kotlin.math.abs(a) < 0.3f && kotlin.math.abs(b) < 0.45f && s > 0.6f) }
    }

    /** A roll, a walk that hits somebody, and the flight home, as pictures: build/shots/film-…png. */
    @Test fun film() {
        fakeApp(); Fake.signIn()
        android.provider.Settings.Global.putFloat(org.robolectric.RuntimeEnvironment.getApplication().contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val seats = listOf(0, 2)
        var pieces by mutableStateOf(listOf(2, 10, -1, 56, 33, 4, -1, 53)); var turn by mutableStateOf(0); var dice by mutableStateOf<Int?>(3); var rolling by mutableStateOf(false); var can by mutableStateOf(setOf<Int>())
        rule.mainClock.autoAdvance = false
        rule.setContent { PorchTheme(theme = "dark") { Surface(color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxWidth().padding(10.dp)) {
            LudoTable(seats, pieces, listOf(LudoSeatInfo("You", fullName = "Shahryar Salmaan", isMe = true), LudoSeatInfo("Nadia", fullName = "Nadia Rahman")), turn, if (rolling) "Rolling…" else if (turn == 0) "Your turn, tap the dice" else "Nadia's turn",
                dice, rolling, turn == 0 && can.isEmpty(), can, 0, {}) { _, k -> val r = Ludo.move(pieces, seats, 0, k, dice!!); pieces = r.pieces; can = emptySet() } } } } }
        val every = System.getenv("LUDO_FILM")?.toLongOrNull()
        var n = 0
        fun run(ms: Long) {
            if (every == null) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle(); rule.onRoot().captureRoboImage("build/shots/film-${n++}.png"); return }
            repeat((ms / every).toInt()) { rule.mainClock.advanceTimeBy(every, ignoreFrameDuration = true); rule.waitForIdle(); rule.onRoot().captureRoboImage("build/shots/film-%04d.png".format(n++)) }
        }
        run(600)
        rule.runOnIdle { rolling = true }; run(450)
        rule.runOnIdle { rolling = false; dice = 5 }; run(900)
        rule.runOnIdle { can = setOf(0, 1) }; run(500)
        // 2 + 5 = 7 is Yellow's 33rd square: hit
        rule.onNodeWithContentDescription("Red piece 1, can move").performClick(); rule.waitForIdle()
        assertEquals(7, pieces[0]); assertEquals(-1, pieces[4])
        run(360); run(400); run(330); run(700)
        rule.runOnIdle { turn = 1; rolling = true }; run(450); rule.runOnIdle { rolling = false; dice = 6 }; run(900)
        rule.runOnIdle { pieces = pieces.toMutableList().also { it[6] = 0 } }; run(700)
    }
}
