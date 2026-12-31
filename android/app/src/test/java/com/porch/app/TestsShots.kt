package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.Brain
import com.porch.app.data.Feelings
import com.porch.app.data.ProfileDetails
import com.porch.app.ui.components.SheetBody
import com.porch.app.ui.profile.AboutBox
import com.porch.app.ui.profile.BrainPage
import com.porch.app.ui.profile.FeelingsAsk
import com.porch.app.ui.profile.FeelingsPage
import com.porch.app.ui.profile.PuzzlePage
import com.porch.app.ui.profile.TestChoices
import com.porch.app.ui.profile.TestsBody
import com.porch.app.ui.profile.TestFrame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How the brain test and the EQ test look. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class TestsShots {
    @Test fun shots() { listOf(false, true).forEach { dark ->
        fakeApp(); Fake.signIn()
        val brain = Brain.get(RuntimeEnvironment.getApplication()); val eq = Feelings.get(RuntimeEnvironment.getApplication())
        listOf("pattern", "number", "turn", "logic").forEachIndexed { i, k ->
            val q = brain.bank.last { it.kind == k }
            shot("brain-$k", dark) { TestFrame(16 + i, 20, null, {}) { PuzzlePage(q, 16 + i, 20, if (i == 1) 8 else 41, if (i == 2) 1 else null) {} } }
        }
        shot("eq-ask", dark) { TestFrame(6, 20, {}, {}) { FeelingsAsk(eq, 6, null) {} } }
        shot("tests-results", dark) { Column(Modifier.padding(16.dp)) { BrainPage(brain.read("4-5-3-4")!!); FeelingsPage(eq.read("72-88-60-90-75")!!) } }
        shot("tests-about", dark) { Column(Modifier.padding(16.dp)) {
            AboutBox(ProfileDetails("a", currentCity = "Dhaka", personality = "INFP-62-75-81-56", brain = "4-5-3-4", feelings = "72-88-60-90-75"), null, {}, name = "Nadia")
            AboutBox(ProfileDetails("b", hometown = "Feni", brain = "2-3-1-2"), null, {}, {}, "Salma", mine = true)
            SheetBody("Take a test", null, scroll = false) { Column(Modifier.padding(horizontal = 24.dp)) { TestChoices(listOf("personality", "brain", "feelings")) {} } }
        } }
    } }
    @Test fun edit() { shot("tests-edit", true) { Column(Modifier.padding(horizontal = 24.dp)) { TestsBody(com.porch.app.data.ProfileDetails("me", brain = "4-5-3-4"),
        listOf(com.porch.app.data.TestResult(1, "feelings", "72-88-60-90-75", "2026-12-31T10:00:00Z"))) } } }
    @Test fun badges() { listOf(false, true).forEach { dark -> shot("tests-badges", dark) { Column(Modifier.padding(16.dp)) {
        val all = listOf(com.porch.app.data.BadgeInfo("founder", "Founder", "Here from the first day.", "crown")) + com.porch.app.ui.profile.rememberTestHistory().badges(com.porch.app.data.ProfileDetails("me", personality = "INFP-62-75-81-56", brain = "4-5-3-4", feelings = "72-88-60-90-75"))
        com.porch.app.ui.profile.BadgeStrip(all) {}
        com.porch.app.ui.profile.BadgeCollection(all.drop(1) + all.take(1), {})
    } } } }
    @Test fun overTime() { listOf(false, true).forEach { dark -> shot("tests-over-time", dark) { Column(Modifier.padding(24.dp)) {
        fun r(id: Long, t: String, code: String, day: String) = com.porch.app.data.TestResult(id, t, code, "${day}T10:00:00Z")
        com.porch.app.ui.profile.OverTimeBody(com.porch.app.ui.profile.rememberTestHistory(), "personality", listOf(r(3, "personality", "ENFP-55-75-81-60", "2028-12-30"), r(2, "personality", "INFP-58-70-81-56", "2027-12-31"),
            r(1, "personality", "INFP-75-62-81-56", "2026-12-31")), androidx.compose.ui.graphics.Color(0xFF8E4EC6)) {}
        com.porch.app.ui.profile.OverTimeBody(com.porch.app.ui.profile.rememberTestHistory(), "brain", listOf(r(1, "brain", "4-5-3-4", "2026-12-31")), androidx.compose.ui.graphics.Color(0xFF2468C8)) {}
    } } } }
}
