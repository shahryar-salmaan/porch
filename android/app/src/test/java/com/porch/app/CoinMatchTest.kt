package com.porch.app

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.CoinMatchInfo
import com.porch.app.ui.apps.CoinMatchCard
import com.porch.app.ui.apps.CoinMatchChoices
import com.porch.app.ui.apps.CoinStep
import com.porch.app.ui.apps.CoinMatchBody
import com.porch.app.ui.apps.coinsOpen
import com.porch.app.ui.apps.coinGames
import com.porch.app.ui.apps.findId
import com.porch.app.ui.apps.matchAmount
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

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun titles() = shot("game-titles", dark = true) {
        Column {
            for ((w, s) in listOf(360 to 1f, 320 to 1f, 360 to 1.3f)) for (n in listOf("Tic-tac-toe", "Four in a row")) {
                val d = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, s)) {
                    androidx.compose.material3.TopAppBar(modifier = Modifier.width(w.dp), title = { com.porch.app.ui.apps.GameTitle(n) },
                        navigationIcon = { androidx.compose.material3.IconButton({}) { androidx.compose.material3.Icon(com.porch.app.ui.components.PorchIcons.Back, null) } },
                        actions = {
                            repeat(2) { androidx.compose.material3.IconButton({}) { androidx.compose.material3.Icon(com.porch.app.ui.components.PorchIcons.Bell, null) } }
                            androidx.compose.material3.TextButton({}) { com.porch.app.ui.components.Text("Give up", maxLines = 1, softWrap = false) }
                        })
                }
            }
        }
    }

    @Test fun leavingTables() {
        fun g(moves: Int, coins: String?, seen: Boolean = false, n: Int = 2) = com.porch.app.data.TableGame("g", "cards", List(n) { "p$it" }, moves = moves, coinsState = coins, seen = seen)
        fun is_(want: com.porch.app.ui.apps.LudoOut, g: com.porch.app.data.TableGame, me: Int = 0) = assertEquals(want, com.porch.app.ui.apps.tableOut(g, me))
        is_(com.porch.app.ui.apps.LudoOut.Cancel, g(0, "on")); is_(com.porch.app.ui.apps.LudoOut.GiveUp, g(0, "on", seen = true)); is_(com.porch.app.ui.apps.LudoOut.Cancel, g(0, "on", seen = true), 1)
        is_(com.porch.app.ui.apps.LudoOut.GiveUp, g(1, "on"), 1); is_(com.porch.app.ui.apps.LudoOut.Cancel, g(0, null)); is_(com.porch.app.ui.apps.LudoOut.Lose, g(1, null)); is_(com.porch.app.ui.apps.LudoOut.Leave, g(1, null, n = 3))
        assertEquals("table:a", com.porch.app.ui.apps.gameAddress("cards", "a")); assertEquals("ludo:a", com.porch.app.ui.apps.gameAddress("ludo", "a")); assertEquals("a", com.porch.app.ui.apps.gameAddress("chess", "a"))
        val first = g(0, "on").copy(turn = 1, counts = listOf(7, 7)); assertEquals("Nadia begins, then you get your cards", com.porch.app.ui.apps.tableLine(first, 0, { "Nadia" }, false))
        assertEquals("First agree on the coins", com.porch.app.ui.apps.tableLine(g(0, "asked").copy(coins = 5), 0, { "Nadia" }, false))
    }

    @Test fun leavingLudo() {
        fun g(moves: Int, roll: Int?, coins: String?, n: Int = 2) = com.porch.app.data.LudoGame("g", List(n) { "p$it" }, List(n) { it }, emptyList(), moves = moves, lastRoll = roll, coinsState = coins)
        fun is_(want: com.porch.app.ui.apps.LudoOut, g: com.porch.app.data.LudoGame) = org.junit.Assert.assertEquals(want, com.porch.app.ui.apps.ludoOut(g))
        is_(com.porch.app.ui.apps.LudoOut.Cancel, g(0, null, "on"))
        is_(com.porch.app.ui.apps.LudoOut.GiveUp, g(0, 6, "on"))
        is_(com.porch.app.ui.apps.LudoOut.GiveUp, g(5, 2, "on"))
        is_(com.porch.app.ui.apps.LudoOut.Cancel, g(0, 6, "asked"))
        is_(com.porch.app.ui.apps.LudoOut.Lose, g(3, 6, null))
        is_(com.porch.app.ui.apps.LudoOut.Leave, g(3, 6, null, 4))
    }

    @Test fun `each step of a match`() {
        fun s(coins: Int, state: String?, by: String?, winner: String? = null, can: Boolean = true) = coinStep(coins, state, by, "me", winner, can)
        assertEquals(CoinStep.Offer, s(0, null, null)); assertEquals(CoinStep.None, s(0, null, null, can = false))
        assertEquals(CoinStep.Waiting, s(10, "asked", "me")); assertEquals(CoinStep.Question, s(10, "asked", "nadia"))
        assertEquals("a question nobody answered ends with the first move", CoinStep.None, s(10, "asked", "nadia", can = false))
        assertEquals(CoinStep.On, s(10, "on", "me", can = false))
        assertEquals(CoinStep.Won, s(10, "won", "me", "me", false)); assertEquals(CoinStep.Lost, s(10, "won", "me", "nadia", false))
        assertEquals(CoinStep.Back, s(10, "back", "me", null, false))
    }
    @Test fun `the first move waits for an answer`() {
        assertEquals(true, coinsOpen(10, "asked", false)); assertEquals(false, coinsOpen(10, "asked", true))
        assertEquals(false, coinsOpen(10, "on", false)); assertEquals(false, coinsOpen(0, null, false))
    }
    @Test fun `any amount you have`() {
        val info = CoinMatchInfo(1_000_000_000, 5, 250_000)
        assertEquals(123_456, matchAmount(info, "123456")); assertEquals(250_000, matchAmount(info, "250000"))
        assertEquals("", com.porch.app.ui.apps.leftToday(1_000_000)); assertEquals("1 Coin match left today", com.porch.app.ui.apps.leftToday(1))
        assertEquals(null, matchAmount(info, "250001")); assertEquals(null, matchAmount(info, "")); assertEquals(null, matchAmount(CoinMatchInfo(50, 5, 1000), "51"))
        assertEquals("find:ludo:500", findId("ludo", 500)); assertEquals("find:ludo", findId("ludo"))
    }
    @Test fun page() {
        val nadia = com.porch.app.data.Profile("n", "nadia", "Nadia Rahman"); val me = com.porch.app.data.Profile("me", "me", "Me")
        fun g(id: String, status: String, state: String, turn: String = "x", winner: String? = null) = com.porch.app.data.GameMatch(id, "four", "me", "n", "", turn, status, winner, coins = 10_000, coinsState = state, x = me, o = nadia)
        fun t(id: String, kind: String, status: String, state: String, winner: String? = null, n: Int = 2) = com.porch.app.data.TableGame(id, kind, listOf("me", "n", "x").take(n), status = status, winner = winner, coins = 500, coinsState = state, coinsBy = "n")
        val list = coinGames("me", emptyList(), emptyList(), mapOf("n" to nadia), listOf(t("5", "cards", "playing", "asked"), t("6", "snakes", "won", "won", "me"), t("7", "snakes", "playing", "on", n = 3)))
        assertEquals("only between two, the one that waits for you first", listOf("table:5", "table:6"), list.map { it.id }); assertEquals(true, list[0].mine); assertEquals(500L, list[1].change)
        for (dark in listOf(false, true)) shot("coin-page", dark) {
            CoinMatchBody(CoinMatchInfo(1_000_000_000, 1_000_000, 124_500), null, "snakes", {},
                coinGames("me", listOf(g("1", "playing", "on"), g("2", "won", "won", winner = "me"), g("3", "won", "won", winner = "n"), g("4", "draw", "back")), emptyList(), mapOf("n" to nadia), listOf(t("5", "cards", "playing", "asked"), t("6", "snakes", "won", "won", "me"), t("7", "snakes", "playing", "on", n = 3))), {}, {}, {})
        }
    }
    @Test fun amounts() = shot("coin-amount", dark = true) {
        Column {
            CoinMatchChoices(CoinMatchInfo(1_000_000_000, 4, 124_500), null, "How many coins?", "You and Nadia each put in the same coins. Nadia can say yes or name another amount.", "Ask Nadia") {}
            CoinMatchChoices(CoinMatchInfo(1_000_000_000, 4, 124_500), null, "What is the most you'd put in?", "The other player says theirs too, and the smaller one counts for both. You never put in more than this.", "Find a player", "At most") {}
        }
    }
    @Test fun cards() = shot("coin-match", dark = true) {
        Column(Modifier.padding(16.dp)) {
            for (s in CoinStep.entries - CoinStep.None) CoinMatchCard(s, 500, "Nadia", false, 340, {}, {}, {}, {}, null)
            CoinMatchCard(CoinStep.Question, 200, "Nadia", false, 340, {}, {}, {}, {}, null)
        }
    }
}
