package com.porch.app.ui.apps

import com.porch.app.data.TableGame
import com.porch.app.data.TableLast
import kotlin.random.Random

/** Snakes and ladders: the board, and a game against the phone. The same rules as in the database (update 200): change both together. */
internal object Snakes {
    val ladders = mapOf(4 to 25, 9 to 31, 20 to 42, 28 to 76, 40 to 59, 51 to 67, 63 to 81, 71 to 91)
    val snakes = mapOf(27 to 6, 36 to 14, 48 to 30, 57 to 38, 69 to 33, 88 to 54, 94 to 72, 98 to 65)
    fun to(p: Int) = ladders[p] ?: snakes[p] ?: p

    /** The middle of a square, in squares from the top left. 1 is at the bottom left and every other row runs back. */
    fun spot(p: Int): Pair<Float, Float> { val row = (p - 1) / 10; val col = (p - 1) % 10; return (if (row % 2 == 0) col else 9 - col) + 0.5f to 9.5f - row }

    fun start(players: Int) = TableGame(id = "solo", kind = "snakes", players = List(players) { "$it" }, places = List(players) { 0 })

    fun roll(g: TableGame, d: Int): TableGame {
        val from = g.places!![g.turn]; val step = if (from + d > 100) from else from + d; val to = to(step)
        val again = d == 6 && g.sixes < 2 && to < 100
        return g.copy(places = g.places.toMutableList().also { it[g.turn] = to }, moves = g.moves + 1, sixes = if (again) g.sixes + 1 else 0,
            last = TableLast(by = g.turn, what = "roll", n = d, from = from, step = step, to = to),
            status = if (to == 100) "won" else "playing", winner = if (to == 100) g.players[g.turn] else null,
            turn = if (again || to == 100) g.turn else (g.turn + 1) % g.players.size)
    }
}

/** Last card, against the phone: the cards nobody else may see stay in here. */
internal class CardDeal(val game: TableGame, val hands: List<List<String>>, val deck: List<String>, val pile: List<String>, val drawn: String? = null) {
    /** What you see: the table and your own cards. */
    fun look(me: Int = 0) = game.copy(hand = hands[me], drawn = drawn.takeIf { game.turn == me }, left = deck.size, counts = hands.map { it.size })
}

internal object Cards {
    const val COLORS = "rygb"
    fun all() = COLORS.flatMap { c -> listOf("0", "1", "1", "2", "2", "3", "3", "4", "4", "5", "5", "6", "6", "7", "7", "8", "8", "9", "9", "S", "S", "R", "R", "D", "D").map { "$c$it" } } + List(4) { "w" } + List(4) { "wF" }

    fun fits(card: String, top: String, color: String) = card[0] == 'w' || card.take(1) == color || (top[0] != 'w' && card.drop(1) == top.drop(1))

    /** Which of your cards may be played now. After drawing only the drawn one. */
    fun playable(g: TableGame): Set<String> = if (g.top == null || g.color == null) emptySet()
        else if (g.drew) setOfNotNull(g.drawn) else g.hand.filter { fits(it, g.top, g.color) }.toSet()

    fun next(g: TableGame, from: Int, dir: Int = g.dir): Int { val n = g.players.size; return ((from + dir) % n + n) % n }

    fun start(players: Int, r: Random = Random): CardDeal {
        val cards = all().shuffled(r); val hands = List(players) { cards.subList(it * 7, it * 7 + 7) }; val rest = cards.drop(players * 7)
        val first = rest.indexOfFirst { it[0] != 'w' && it[1].isDigit() }
        return CardDeal(TableGame(id = "solo", kind = "cards", players = List(players) { "$it" }, top = rest[first], color = rest[first].take(1), counts = List(players) { 7 }), hands, rest.filterIndexed { i, _ -> i != first }, emptyList())
    }

    private fun take(d: CardDeal, who: Int, n: Int, r: Random): Pair<CardDeal, List<String>> {
        var deck = d.deck; var pile = d.pile; val got = mutableListOf<String>()
        repeat(n) { if (deck.isEmpty()) { deck = pile.shuffled(r); pile = emptyList() }; deck.firstOrNull()?.let { got += it; deck = deck.drop(1) } }
        return CardDeal(d.game, d.hands.mapIndexed { i, h -> if (i == who) h + got else h }, deck, pile, d.drawn) to got
    }

    fun play(d: CardDeal, card: String, color: String?, said: Boolean, r: Random = Random): CardDeal {
        val g = d.game; val me = g.turn; val left = d.hands[me] - card; val sign = card.drop(1)
        val dir = if (sign == "R") -g.dir else g.dir; val next = next(g, me, dir)
        val take = if (card == "wF") 4 else if (sign == "D") 2 else 0; val stops = take > 0 || sign == "S"
        val forgot = left.size == 1 && !said; val now = if (card[0] == 'w') color!! else card.take(1); val over = left.isEmpty()
        var out = CardDeal(g, d.hands.mapIndexed { i, h -> if (i == me) left else h }, d.deck, d.pile + g.top!!)
        if (!over) { if (forgot) out = take(out, me, 2, r).first; if (take > 0) out = take(out, next, take, r).first }
        return CardDeal(g.copy(top = card, color = now, dir = dir, drew = false, moves = g.moves + 1, counts = out.hands.map { it.size },
            status = if (over) "won" else "playing", winner = if (over) g.players[me] else null,
            last = TableLast(by = me, what = "play", card = card, color = now, forgot = forgot, said = left.size == 1 && !forgot, hit = next.takeIf { stops }, take = take),
            turn = when { over -> me; stops -> next(g, next, dir); sign == "R" && g.players.size == 2 -> me; else -> next }), out.hands, out.deck, out.pile)
    }

    fun draw(d: CardDeal, r: Random = Random): CardDeal {
        val g = d.game; val (o, got) = take(d, g.turn, 1, r); val can = got.firstOrNull()?.takeIf { fits(it, g.top!!, g.color!!) }
        return CardDeal(g.copy(drew = can != null, moves = g.moves + 1, counts = o.hands.map { it.size }, last = TableLast(by = g.turn, what = "draw"), turn = if (can != null) g.turn else next(g, g.turn)), o.hands, o.deck, o.pile, can)
    }

    fun pass(d: CardDeal): CardDeal = CardDeal(d.game.copy(drew = false, last = TableLast(by = d.game.turn, what = "pass"), turn = next(d.game, d.game.turn)), d.hands, d.deck, d.pile)

    /** The colour somebody has most of. */
    fun best(hand: List<String>) = COLORS.maxBy { c -> hand.count { it[0] == c } }.toString()

    /** What the phone plays: a card that stops the next one when they are almost done, else its own colour, and a card for every colour last. */
    fun pick(d: CardDeal): String? {
        val g = d.game; val hand = d.hands[g.turn]; val can = if (g.drew) listOfNotNull(d.drawn) else hand.filter { fits(it, g.top!!, g.color!!) }
        val danger = d.hands[next(g, g.turn)].size <= 2
        return can.maxByOrNull { c -> (if (c == "w") 0 else if (c == "wF") (if (danger) 90 else 1) else 20 + hand.count { it[0] == c[0] }) + (if (c[0] != 'w' && !c[1].isDigit()) (if (danger) 60 else 4) else 0) }
    }
}
