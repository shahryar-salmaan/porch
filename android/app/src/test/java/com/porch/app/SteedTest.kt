package com.porch.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.data.ArtLayer
import com.porch.app.data.FollowCounts
import com.porch.app.data.ProfileLook
import com.porch.app.data.ShopItem
import com.porch.app.ui.components.Looks
import com.porch.app.ui.profile.ProfileHeader
import com.porch.app.ui.theme.PorchTheme
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Vermilion Steed (198) runs past a profile and then stays away, so the name and bio can be read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class SteedTest {
    @get:Rule val rule = createComposeRule()

    private fun items(): List<ShopItem> {
        val sql = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "supabase/migrations/198_scarlet_rush.sql") }.first { it.exists() }.readText()
        val json = Json { ignoreUnknownKeys = true }
        return Regex("""\('(\w+)', '(\w+)', '([^']+)', (\d+), '(\w+)', '\{([^}]+)\}', -?\d+, '([^']+)', '(\[.*?\n\])'::jsonb\)""", RegexOption.DOT_MATCHES_ALL).findAll(sql).map { it.groupValues }
            .map { ShopItem(it[1], it[2], it[3], it[4].toLong(), it[5], it[6].split(','), art = json.decodeFromString<List<ArtLayer>>(it[8]), pack = it[7]) }.toList()
    }

    @Test fun runsPastAndRests() {
        fakeApp(); Fake.signIn()
        android.provider.Settings.Global.putFloat(org.robolectric.RuntimeEnvironment.getApplication().contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        Looks.learn(items()); Looks.set(Fake.me.id, ProfileLook(Fake.me.id, mapOf("frame" to "shortfuse", "effect" to "vermilionsteed")))
        try {
            rule.mainClock.autoAdvance = false
            rule.setContent { PorchTheme(theme = "dark") { Surface(color = MaterialTheme.colorScheme.background) { ProfileHeader(Fake.me, FollowCounts(10, 11), null, onOpenProfile = {}, mine = true, corner = {}, actions = {}) } } }
            var at = 0L
            fun red(ms: Long): Int {
                rule.mainClock.advanceTimeBy(ms - at); at = ms; rule.waitForIdle()
                rule.onRoot().captureRoboImage("build/shots/steed-$ms.png")
                val b = rule.onRoot().captureToImage().asAndroidBitmap(); var n = 0
                for (x in b.width / 2 until b.width step 8) for (y in b.height / 4 until b.height * 3 / 4 step 8) { val c = b.getPixel(x, y); if (android.graphics.Color.red(c) > 120 && android.graphics.Color.green(c) < 90 && android.graphics.Color.blue(c) < 90) n++ }
                return n
            }
            val running = red(1_700); red(700 + 1_700); red(2_900)
            val resting = red(9_000); val again = red(18_000 + 1_700)
            assertTrue("$running $resting $again", running > 100 && resting < running / 10 && again > 100)
        } finally { Looks.set(Fake.me.id, ProfileLook(Fake.me.id, emptyMap())) }
    }
}
