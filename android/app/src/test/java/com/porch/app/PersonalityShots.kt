package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.porch.app.data.Personality
import com.porch.app.data.ProfileDetails
import com.porch.app.ui.profile.AboutBox
import com.porch.app.ui.profile.TestStage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class PersonalityShots {
    @Before fun signIn() = Fake.signIn()
    private fun stage(name: String, at: Int, given: List<Int>, dark: Boolean = false) {
        val all = Personality.get(ApplicationProvider.getApplicationContext())
        shot(name, dark) { TestStage(all, given, at, "friends", false, {}, {}, {}, {}, {}, {}, {}) }
    }

    @Test fun start() = stage("personality-start", -1, emptyList())
    @Test fun ask() { listOf(false, true).forEach { stage("personality-ask", 5, listOf(1, 2, 3, 4, 3, 3), it) } }
    @Test fun result() { listOf(false, true).forEach { stage("personality-result", 32, List(32) { i -> (i * 7) % 5 }, it) } }
    @Test fun onProfile() { listOf(false, true).forEach { dark -> shot("personality-about", dark) {
        Column(Modifier.padding(16.dp)) {
            AboutBox(ProfileDetails("a", currentCity = "Dhaka", personality = "INFP-62-75-81-56"), null, {}, name = "Nadia")
            AboutBox(ProfileDetails("b", hometown = "Feni"), null, {}, {}, "Salma", mine = true)
            AboutBox(ProfileDetails("c"), null, {}, {}, "Salma", mine = true)
        }
    } } }
}
