package com.porch.app.ui.apps

/**
 * Ludo rules, the same as the database's (migration 075), for playing the phone and for showing
 * which pieces can move. A piece is at -1 (yard), 0..50 (track, from its own start square),
 * 51..55 (its home column) or 56 (home). Seat s starts on track square 13 * s.
 */
object Ludo {
    const val HOME = 56
    private val SAFE = setOf(0, 8, 13, 21, 26, 34, 39, 47)

    fun seatsFor(players: Int) = when (players) { 2 -> listOf(0, 2); 3 -> listOf(0, 1, 2); else -> listOf(0, 1, 2, 3) }

    /** Track square 0..51 of a piece on the shared track, or null. */
    fun global(seat: Int, pos: Int): Int? = if (pos in 0..50) (seat * 13 + pos) % 52 else null
    fun safe(global: Int) = global in SAFE

    /** Which of the player's pieces (0..3) can move with [dice]. */
    fun movable(pieces: List<Int>, player: Int, dice: Int): List<Int> = (0..3).filter { k ->
        val p = pieces[player * 4 + k]
        (p == -1 && dice == 6) || (p >= 0 && p + dice <= HOME)
    }

    data class Result(val pieces: List<Int>, val captured: Boolean, val again: Boolean, val won: Boolean, val from: Int, val to: Int)

    fun move(pieces: List<Int>, seats: List<Int>, player: Int, piece: Int, dice: Int): Result {
        val out = pieces.toMutableList()
        val from = out[player * 4 + piece]
        val to = if (from == -1) 0 else from + dice
        out[player * 4 + piece] = to
        var captured = false
        val g = global(seats[player], to)
        if (g != null && !safe(g)) {
            for (i in seats.indices) {
                if (i == player) continue
                for (k in 0..3) {
                    if (global(seats[i], out[i * 4 + k]) == g) { out[i * 4 + k] = -1; captured = true }
                }
            }
        }
        val won = (0..3).all { out[player * 4 + it] == HOME }
        return Result(out, captured, dice == 6 || captured || to == HOME, won, from, to)
    }

    /** The phone's pick: win, capture, get out, get safe, run from danger, else the piece furthest on. */
    fun pick(pieces: List<Int>, seats: List<Int>, player: Int, dice: Int): Int? {
        val can = movable(pieces, player, dice)
        if (can.size <= 1) return can.firstOrNull()
        fun danger(ps: List<Int>, k: Int): Boolean {
            val g = global(seats[player], ps[player * 4 + k]) ?: return false
            if (safe(g)) return false
            return seats.indices.any { i -> i != player && (0..3).any { q ->
                val og = global(seats[i], ps[i * 4 + q]) ?: return@any false
                val behind = (g - og + 52) % 52
                behind in 1..6
            } }
        }
        return can.maxByOrNull { k ->
            val r = move(pieces, seats, player, k, dice)
            var score = 0
            if (r.to == HOME) score += 60
            if (r.captured) score += 100
            if (r.from == -1) score += 40
            if (global(seats[player], r.to)?.let(::safe) == true) score += 15
            if (danger(pieces, k)) score += 25
            if (danger(r.pieces, k)) score -= 30
            if (r.to in 51..55) score += 20
            score * 100 + r.to
        }
    }

    // ------------------------------------------------------------ where things are on the 15 x 15 board

    /** The 52 track squares as (column, row), starting at red's start square and going clockwise. */
    val track: List<Pair<Int, Int>> = buildList {
        for (c in 1..5) add(c to 6)
        for (r in 5 downTo 0) add(6 to r)
        add(7 to 0); add(8 to 0)
        for (r in 1..5) add(8 to r)
        for (c in 9..14) add(c to 6)
        add(14 to 7); add(14 to 8)
        for (c in 13 downTo 9) add(c to 8)
        for (r in 9..14) add(8 to r)
        add(7 to 14); add(6 to 14)
        for (r in 13 downTo 9) add(6 to r)
        for (c in 5 downTo 0) add(c to 8)
        add(0 to 7); add(0 to 6)
    }

    /** A seat's home column, 5 squares towards the centre. */
    fun homeColumn(seat: Int): List<Pair<Int, Int>> = when (seat) {
        0 -> (1..5).map { it to 7 }
        1 -> (1..5).map { 7 to it }
        2 -> (13 downTo 9).map { it to 7 }
        else -> (13 downTo 9).map { 7 to it }
    }

    /** Where colour [seat] sits when [mine] is yours: 0 top left, 1 top right, 2 bottom right, 3 bottom left (yours). Everything drawn uses the place, the rules use the seat. */
    fun placeOf(seat: Int, mine: Int?): Int = if (mine == null) seat else (seat - mine + 7) % 4
    /** The colour sitting at [place]. */
    fun seatAt(place: Int, mine: Int?): Int = if (mine == null) place else (place + mine + 1) % 4

    /** Top-left corner of a seat's yard (6 x 6 squares). */
    fun yard(seat: Int): Pair<Int, Int> = when (seat) { 0 -> 0 to 0; 1 -> 9 to 0; 2 -> 9 to 9; else -> 0 to 9 }

    /** Centre of a piece on the board, in squares (0..15), for seat [seat], piece [k] at [pos]. */
    fun spot(seat: Int, k: Int, pos: Int): Pair<Float, Float> = when {
        pos == -1 -> yard(seat).let { (x, y) -> (x + 2f + (k % 2) * 2f) to (y + 2f + (k / 2) * 2f) }
        // side by side along the edge of their own triangle, so all that are home can be counted
        pos == HOME -> ((k - 1.5f) * 0.44f).let { a -> when (seat) { 0 -> 6.45f to 7.5f + a; 1 -> 7.5f + a to 6.5f; 2 -> 8.55f to 7.5f + a; else -> 7.5f + a to 8.6f } }
        pos >= 51 -> homeColumn(seat)[pos - 51].let { (c, r) -> c + 0.5f to r + 0.5f }
        else -> track[(seat * 13 + pos) % 52].let { (c, r) -> c + 0.5f to r + 0.5f }
    }
}
