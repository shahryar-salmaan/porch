package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.GameSaid
import com.porch.app.data.Profile
import com.porch.app.ui.apps.AfterQuickMatch
import com.porch.app.ui.apps.ChatOverGame
import com.porch.app.ui.apps.Looking
import com.porch.app.ui.apps.PlayNow
import com.porch.app.ui.apps.QUICK_LINES
import com.porch.app.ui.apps.QuickTalk
import com.porch.app.ui.apps.freshLine
import com.porch.app.ui.apps.quickLine
import com.porch.app.ui.apps.walkedAway
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class QuickMatchTest {
    private val now = Instant.parse("2026-12-26T12:00:00Z")
    private val nadia = Profile(id = "nadia", username = "nadia", displayName = "Nadia")
    @Before fun ready() { fakeApp(); Fake.signIn() }

    @Test fun `only the lines the database knows`() {
        val db = java.io.File("../../supabase/migrations/141_quick_match.sql").readText().substringAfter("p_say not in (").substringBefore(")")
        assertEquals(Regex("'(\\w+)'").findAll(db).map { it.groupValues[1] }.toSet(), QUICK_LINES.map { it.first }.toSet())
        assertNull(quickLine("something newer"))
    }
    @Test fun `their line shows for a short while, never my own`() {
        assertTrue(freshLine(GameSaid("nadia", "hi", "2026-12-26T11:59:50+00:00"), "me", now))
        assertFalse(freshLine(GameSaid("nadia", "hi", "2026-12-26T11:50:00+00:00"), "me", now))
        assertFalse(freshLine(GameSaid("me", "hi", "2026-12-26T11:59:50+00:00"), "me", now))
        assertFalse(freshLine(null, "me", now))
    }
    @Test fun `two minutes to move`() {
        assertFalse(walkedAway("2026-12-26T11:58:30+00:00", now)); assertTrue(walkedAway("2026-12-26T11:57:00+00:00", now)); assertFalse(walkedAway(null, now))
    }
    @Test fun playNow() = shot("quick-play-now", dark = true) { PlayNow {} }
    @Test fun looking() = shot("quick-looking", dark = true) { Looking("chess", 5, null, {}, {}, {}) }
    @Test fun lookingLong() = shot("quick-looking-long", dark = false) { Looking("ludo", 25, null, {}, {}, {}) }
    @Test fun talk() = shot("quick-talk", dark = true) {
        Column(Modifier.padding(16.dp)) {
            QuickTalk("g", GameSaid("nadia", "good_move", Instant.now().toString()), "me", nadia, theirTurn = true, playing = true, updatedAt = Instant.now().minusSeconds(200).toString()) {}
            AfterQuickMatch("chess", nadia, {}, {})
        }
    }
}
