package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.CoinMatchInfo
import com.porch.app.ui.apps.CoinMatchCard
import com.porch.app.ui.apps.CoinMatchChoices
import com.porch.app.ui.apps.CoinStep
import com.porch.app.ui.apps.coinChoices
import com.porch.app.ui.apps.coinStep
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class CoinMatchTest {
    @Before fun ready() { fakeApp(); Fake.signIn() }

    @Test fun `each step of a match`() {
        fun s(coins: Int, state: String?, by: String?, winner: String? = null, can: Boolean = true) = coinStep(coins, state, by, "me", winner, can)
        assertEquals(CoinStep.Offer, s(0, null, null)); assertEquals(CoinStep.None, s(0, null, null, can = false))
        assertEquals(CoinStep.Waiting, s(10, "asked", "me")); assertEquals(CoinStep.Question, s(10, "asked", "nadia"))
        assertEquals("a question nobody answered ends with the first move", CoinStep.None, s(10, "asked", "nadia", can = false))
        assertEquals(CoinStep.On, s(10, "on", "me", can = false))
        assertEquals(CoinStep.Won, s(10, "won", "me", "me", false)); assertEquals(CoinStep.Lost, s(10, "won", "me", "nadia", false))
        assertEquals(CoinStep.Back, s(10, "back", "me", null, false))
    }
    @Test fun `never more than the rule or what you have`() {
        assertEquals(listOf(5, 10, 20, 50), coinChoices(50, 1000)); assertEquals(listOf(5, 10), coinChoices(50, 12))
        assertEquals(listOf(3), coinChoices(3, 1000)); assertEquals(emptyList<Int>(), coinChoices(50, 2)); assertEquals(emptyList<Int>(), coinChoices(0, 1000))
    }
    @Test fun cards() = shot("coin-match", dark = true) {
        Column(Modifier.padding(16.dp)) {
            for (s in CoinStep.entries - CoinStep.None) CoinMatchCard(s, 10, "Nadia", false, {}, {}, {}, {}, null)
            CoinMatchChoices(CoinMatchInfo(50, 4, 340), null, "Nadia") {}
        }
    }
}
