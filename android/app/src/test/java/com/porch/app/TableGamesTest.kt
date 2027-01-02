package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.TableGame
import com.porch.app.data.TableLast
import com.porch.app.ui.apps.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** Snakes and ladders and Last card: the same rules as the database (update 200), and how they look. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class TableGamesTest {
    @Test fun theBoardIsTheSameAsInTheDatabase() {
        val sql = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }.map { java.io.File(it, "supabase/migrations/200_table_games.sql") }.first { it.exists() }.readText()
        val there = Regex("""'(\d+)', (\d+)""").findAll(sql.substringAfter("jsonb_build_object(").substringBefore("->>")).associate { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        assertEquals(there, Snakes.ladders + Snakes.snakes)
        assertTrue(Snakes.ladders.all { (a, b) -> b > a }); assertTrue(Snakes.snakes.all { (a, b) -> b < a })
        // no end of one is the start of another, so a piece moves once
        assertTrue((Snakes.ladders.values + Snakes.snakes.values).none { it in Snakes.ladders || it in Snakes.snakes })
        assertEquals(0.5f to 9.5f, Snakes.spot(1)); assertEquals(9.5f to 8.5f, Snakes.spot(11)); assertEquals(0.5f to 0.5f, Snakes.spot(100))
    }

    @Test fun rolling() {
        val g = Snakes.start(2)
        Snakes.roll(g, 4).let { assertEquals(listOf(25, 0), it.places); assertEquals(1, it.turn) }
        assertEquals(0, Snakes.roll(g, 6).turn); assertEquals(1, Snakes.roll(g.copy(sixes = 2), 6).turn)
        Snakes.roll(g.copy(places = listOf(97, 0)), 5).let { assertEquals(97, it.places!![0]); assertEquals("playing", it.status) }
        Snakes.roll(g.copy(places = listOf(97, 0)), 3).let { assertEquals("won", it.status); assertEquals("0", it.winner) }
        assertEquals(135 * 4 + 720, snakesTravel(Snakes.roll(g, 4).last))
    }

    @Test fun cards() {
        assertEquals(108, Cards.all().size)
        assertTrue(Cards.fits("r5", "r7", "r")); assertTrue(Cards.fits("y5", "r5", "r")); assertFalse(Cards.fits("y5", "r7", "r")); assertTrue(Cards.fits("wF", "r7", "r"))
        assertFalse(Cards.fits("r5", "w", "g")); assertTrue(Cards.fits("g5", "w", "g"))
        fun deal(hands: List<List<String>>, top: String, deck: List<String> = List(9) { "b9" }) = CardDeal(TableGame("solo", "cards", hands.indices.map { "$it" }, top = top, color = top.take(1), counts = hands.map { it.size }), hands, deck, emptyList())
        val two = listOf(listOf("rD", "r1", "r2"), listOf("g1", "g2"))
        Cards.play(deal(two, "r5"), "rD", null, false).let { assertEquals(4, it.hands[1].size); assertEquals(0, it.game.turn) }
        Cards.play(deal(listOf(listOf("rR", "r1", "r2"), listOf("g1")), "r5"), "rR", null, false).let { assertEquals(0, it.game.turn) }
        Cards.play(deal(listOf(listOf("rR", "r1", "r2"), listOf("g1"), listOf("g2")), "r5"), "rR", null, false).let { assertEquals(2, it.game.turn); assertEquals(-1, it.game.dir) }
        // forgetting to say it costs two
        assertEquals(3, Cards.play(deal(listOf(listOf("r1", "r2"), listOf("g1")), "r5"), "r1", null, false).hands[0].size)
        assertEquals(1, Cards.play(deal(listOf(listOf("r1", "r2"), listOf("g1")), "r5"), "r1", null, true).hands[0].size)
        assertEquals("won", Cards.play(deal(listOf(listOf("r1"), listOf("g1")), "r5"), "r1", null, false).game.status)
        Cards.draw(deal(two, "r5", listOf("r9"))).let { assertEquals("r9", it.drawn); assertEquals(0, it.game.turn); assertEquals(1, Cards.pass(it).game.turn) }
        assertEquals(1, Cards.draw(deal(two, "r5", listOf("b9"))).game.turn)
    }

    /** Whole games played by the phone end, and no card is ever lost or made twice. */
    @Test fun wholeGames() = repeat(60) { n ->
        val r = Random(n); var d = Cards.start(2 + n % 3, r); var steps = 0; val all = Cards.all().sorted()
        while (d.game.status == "playing") {
            assertTrue("never ends", steps++ < 3000)
            assertEquals(all, (d.hands.flatten() + d.deck + d.pile + d.game.top!!).sorted())
            val c = Cards.pick(d); d = if (c != null) Cards.play(d, c, Cards.best(d.hands[d.game.turn] - c), r.nextInt(8) > 0, r) else if (d.game.drew) Cards.pass(d) else Cards.draw(d, r)
        }
        assertTrue(d.hands[d.game.winner!!.toInt()].isEmpty())
    }

    @Test fun words() {
        val g = Snakes.start(2); fun line(x: TableGame) = tableLine(x, 0, { "Nadia" }, false)
        assertEquals("Your turn, tap the dice", line(g)); assertEquals("Nadia's turn", line(g.copy(turn = 1)))
        assertEquals("Nadia slid down to 6", line(g.copy(turn = 1, last = TableLast(1, "roll", 3, 24, 27, 6))))
        assertEquals("You draw 2 and wait", line(TableGame("x", "cards", listOf("a", "b"), turn = 1, top = "rD", color = "r", last = TableLast(1, "play", hit = 0, take = 2))))
    }

    private val infos = listOf(LudoSeatInfo("You", isMe = true, fullName = "Shahryar Salmaan"), LudoSeatInfo("Nadia", fullName = "Nadia Rahman"), LudoSeatInfo("Sam", fullName = "Sam Hasan"), LudoSeatInfo("Dip", fullName = "Dip Roy"))
    @Test fun looks() { fakeApp(); Fake.signIn()
        listOf(true, false).forEach { dark -> shot("table-snakes", dark) { Box(Modifier.padding(12.dp)) { SnakesTable(Snakes.start(2).copy(places = listOf(25, 33), turn = 0), infos.take(2), 0, "Your turn, tap the dice", 5, false, true) {} } }
            shot("table-cards", dark) { Box(Modifier.padding(12.dp)) { CardsTable(TableGame("a", "cards", listOf("a", "b", "c", "d"), top = "g7", color = "g", counts = listOf(7, 4, 1, 9), last = TableLast(2, "play", said = true), left = 40,
                hand = listOf("r5", "gS", "y7", "bR", "w", "wF", "b2")), infos, 0, "Your turn", true, false, {}, {}, {}, {}) } } }
        shot("table-cards-many", true) { Box(Modifier.padding(12.dp)) { CardsTable(TableGame("a", "cards", listOf("a", "b"), top = "w", color = "r", dir = -1, counts = listOf(13, 2), left = 40,
            hand = listOf("y5", "gS", "y7", "bR", "bD", "gD", "b2", "b3", "b4", "g1", "g2", "y1", "y8")), infos.take(2), 0, "Nothing fits, draw a card", true, false, {}, {}, {}, {}) } }
        shot("table-four", true) { Box(Modifier.padding(12.dp)) { SnakesTable(Snakes.start(4).copy(places = listOf(25, 33, 0, 25), turn = 1), infos, 0, "Nadia's turn", 2, false, false) {} } }
        shot("table-cards-wait", true) { Box(Modifier.padding(12.dp)) { CardsTable(TableGame("a", "cards", listOf("a", "b"), turn = 1, top = "g7", color = "g", counts = listOf(7, 7), left = 93, coins = 50, coinsState = "on"), infos.take(2), 0, "Nadia begins, then you get your cards", false, false, {}, {}, {}, {}) } }
        shot("table-solo", true) { SoloTable("cards") {} }
    }
}
