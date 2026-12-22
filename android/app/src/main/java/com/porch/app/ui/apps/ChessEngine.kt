package com.porch.app.ui.apps

/**
 * Chess rules: legal moves (castling, en passant, promotion), check, checkmate, stalemate and
 * the usual draws, positions as FEN text, and a small computer player for "vs phone".
 * Squares are 0..63 in FEN order: 0 = a8, 7 = h8, 56 = a1, 63 = h1. White pieces are capitals.
 */
object Chess {
    const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    data class Move(val from: Int, val to: Int, val promo: Char? = null) {
        /** "e2e4", "e7e8q". */
        fun uci() = name(from) + name(to) + (promo?.lowercaseChar()?.toString() ?: "")
    }

    data class Pos(
        val board: CharArray,           // '.' = empty
        val white: Boolean,             // white to move
        val castling: String,           // "KQkq" or "-"
        val ep: Int,                    // en passant square, -1 if none
        val half: Int,                  // moves since a capture or pawn move (50-move rule)
        val full: Int,
    ) {
        fun at(i: Int) = board[i]
        fun fen(): String {
            val sb = StringBuilder()
            for (r in 0 until 8) {
                var empty = 0
                for (f in 0 until 8) {
                    val c = board[r * 8 + f]
                    if (c == '.') empty++ else { if (empty > 0) { sb.append(empty); empty = 0 }; sb.append(c) }
                }
                if (empty > 0) sb.append(empty)
                if (r < 7) sb.append('/')
            }
            return "$sb ${if (white) "w" else "b"} ${castling.ifEmpty { "-" }} ${if (ep >= 0) name(ep) else "-"} $half $full"
        }
    }

    fun name(i: Int) = "${'a' + i % 8}${8 - i / 8}"
    fun square(n: String): Int = if (n.length == 2 && n[0] in 'a'..'h' && n[1] in '1'..'8') (8 - (n[1] - '0')) * 8 + (n[0] - 'a') else -1
    fun isWhite(c: Char) = c in 'A'..'Z'
    private fun mine(c: Char, white: Boolean) = c != '.' && isWhite(c) == white
    private fun theirs(c: Char, white: Boolean) = c != '.' && isWhite(c) != white

    fun parse(fen: String): Pos {
        val parts = fen.trim().split(Regex("\\s+"))
        val board = CharArray(64) { '.' }
        var i = 0
        for (ch in parts[0]) {
            when {
                ch == '/' -> {}
                ch.isDigit() -> i += ch - '0'
                else -> { board[i] = ch; i++ }
            }
        }
        return Pos(
            board, parts.getOrElse(1) { "w" } == "w", parts.getOrElse(2) { "-" }.let { if (it == "-") "" else it },
            parts.getOrElse(3) { "-" }.let { if (it == "-") -1 else square(it) },
            parts.getOrElse(4) { "0" }.toIntOrNull() ?: 0, parts.getOrElse(5) { "1" }.toIntOrNull() ?: 1,
        )
    }

    private val knight = listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
    private val king = listOf(-1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1)
    private val rookDirs = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
    private val bishopDirs = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)

    /** Is square [sq] attacked by the side [byWhite]? */
    fun attacked(p: Pos, sq: Int, byWhite: Boolean): Boolean {
        val r = sq / 8; val f = sq % 8
        fun piece(rr: Int, ff: Int) = if (rr in 0..7 && ff in 0..7) p.board[rr * 8 + ff] else '#'
        // pawns: a white pawn attacks upward (towards rank 8 = lower index)
        val pr = if (byWhite) r + 1 else r - 1
        val pawn = if (byWhite) 'P' else 'p'
        if (piece(pr, f - 1) == pawn || piece(pr, f + 1) == pawn) return true
        val n = if (byWhite) 'N' else 'n'
        if (knight.any { (dr, df) -> piece(r + dr, f + df) == n }) return true
        val k = if (byWhite) 'K' else 'k'
        if (king.any { (dr, df) -> piece(r + dr, f + df) == k }) return true
        fun slide(dirs: List<Pair<Int, Int>>, a: Char, b: Char): Boolean {
            for ((dr, df) in dirs) {
                var rr = r + dr; var ff = f + df
                while (rr in 0..7 && ff in 0..7) {
                    val c = p.board[rr * 8 + ff]
                    if (c != '.') { if (c == a || c == b) return true; break }
                    rr += dr; ff += df
                }
            }
            return false
        }
        return slide(rookDirs, if (byWhite) 'R' else 'r', if (byWhite) 'Q' else 'q') ||
            slide(bishopDirs, if (byWhite) 'B' else 'b', if (byWhite) 'Q' else 'q')
    }

    fun inCheck(p: Pos, white: Boolean = p.white): Boolean {
        val k = p.board.indexOf(if (white) 'K' else 'k')
        return k >= 0 && attacked(p, k, !white)
    }

    private fun pseudo(p: Pos): List<Move> {
        val out = ArrayList<Move>(48)
        val w = p.white
        for (sq in 0 until 64) {
            val c = p.board[sq]
            if (!mine(c, w)) continue
            val r = sq / 8; val f = sq % 8
            fun add(to: Int) {
                val pawn = c.lowercaseChar() == 'p'
                if (pawn && (to / 8 == 0 || to / 8 == 7)) "qrbn".forEach { out += Move(sq, to, if (w) it.uppercaseChar() else it) }
                else out += Move(sq, to)
            }
            when (c.lowercaseChar()) {
                'p' -> {
                    val dir = if (w) -1 else 1
                    val one = (r + dir) * 8 + f
                    if (r + dir in 0..7 && p.board[one] == '.') {
                        add(one)
                        val startRank = if (w) 6 else 1
                        val two = (r + 2 * dir) * 8 + f
                        if (r == startRank && p.board[two] == '.') out += Move(sq, two)
                    }
                    for (df in listOf(-1, 1)) {
                        val ff = f + df; val rr = r + dir
                        if (ff !in 0..7 || rr !in 0..7) continue
                        val to = rr * 8 + ff
                        if (theirs(p.board[to], w) || to == p.ep) add(to)
                    }
                }
                'n' -> knight.forEach { (dr, df) ->
                    val rr = r + dr; val ff = f + df
                    if (rr in 0..7 && ff in 0..7 && !mine(p.board[rr * 8 + ff], w)) out += Move(sq, rr * 8 + ff)
                }
                'k' -> {
                    king.forEach { (dr, df) ->
                        val rr = r + dr; val ff = f + df
                        if (rr in 0..7 && ff in 0..7 && !mine(p.board[rr * 8 + ff], w)) out += Move(sq, rr * 8 + ff)
                    }
                    // castling: rights kept, squares between empty, king not in or through check
                    val home = if (w) 60 else 4
                    if (sq == home && !attacked(p, home, !w)) {
                        val (ks, qs) = if (w) 'K' to 'Q' else 'k' to 'q'
                        val rook = if (w) 'R' else 'r'
                        if (ks in p.castling && p.board[home + 1] == '.' && p.board[home + 2] == '.' && p.board[home + 3] == rook &&
                            !attacked(p, home + 1, !w) && !attacked(p, home + 2, !w)) out += Move(home, home + 2)
                        if (qs in p.castling && p.board[home - 1] == '.' && p.board[home - 2] == '.' && p.board[home - 3] == '.' && p.board[home - 4] == rook &&
                            !attacked(p, home - 1, !w) && !attacked(p, home - 2, !w)) out += Move(home, home - 2)
                    }
                }
                else -> {
                    val dirs = when (c.lowercaseChar()) { 'r' -> rookDirs; 'b' -> bishopDirs; else -> rookDirs + bishopDirs }
                    for ((dr, df) in dirs) {
                        var rr = r + dr; var ff = f + df
                        while (rr in 0..7 && ff in 0..7) {
                            val t = p.board[rr * 8 + ff]
                            if (mine(t, w)) break
                            out += Move(sq, rr * 8 + ff)
                            if (t != '.') break
                            rr += dr; ff += df
                        }
                    }
                }
            }
        }
        return out
    }

    /** The position after [m] (assumed legal or pseudo-legal). */
    fun play(p: Pos, m: Move): Pos {
        val b = p.board.copyOf()
        val c = b[m.from]
        val captured = b[m.to]
        var ep = -1
        b[m.to] = m.promo ?: c
        b[m.from] = '.'
        val lower = c.lowercaseChar()
        if (lower == 'p' && m.to == p.ep) b[m.to + if (p.white) 8 else -8] = '.'          // en passant takes the pawn behind
        if (lower == 'p' && kotlin.math.abs(m.to - m.from) == 16) ep = (m.from + m.to) / 2
        if (lower == 'k' && kotlin.math.abs(m.to - m.from) == 2) {                         // castling moves the rook too
            if (m.to > m.from) { b[m.to - 1] = b[m.to + 1]; b[m.to + 1] = '.' } else { b[m.to + 1] = b[m.to - 2]; b[m.to - 2] = '.' }
        }
        var rights = p.castling
        fun drop(vararg x: Char) { rights = rights.filterNot { it in x } }
        if (c == 'K') drop('K', 'Q'); if (c == 'k') drop('k', 'q')
        if (m.from == 63 || m.to == 63) drop('K'); if (m.from == 56 || m.to == 56) drop('Q')
        if (m.from == 7 || m.to == 7) drop('k'); if (m.from == 0 || m.to == 0) drop('q')
        val half = if (lower == 'p' || captured != '.') 0 else p.half + 1
        return Pos(b, !p.white, rights, ep, half, p.full + if (p.white) 0 else 1)
    }

    fun legal(p: Pos): List<Move> = pseudo(p).filter { m -> !inCheck(play(p, m), p.white) }

    fun legalFrom(p: Pos, from: Int): List<Move> = legal(p).filter { it.from == from }

    /** Plays "e2e4"-style text if it's legal; null if not. */
    fun playUci(p: Pos, uci: String): Pos? {
        val from = square(uci.take(2)); val to = square(uci.drop(2).take(2))
        val promo = uci.getOrNull(4)
        val m = legal(p).firstOrNull { it.from == from && it.to == to && (it.promo == null || it.promo.lowercaseChar() == promo) } ?: return null
        return play(p, m)
    }

    /** "checkmate", "stalemate", "draw" (50 moves or not enough pieces to mate), or null while the game goes on. */
    fun result(p: Pos): String? {
        if (legal(p).isEmpty()) return if (inCheck(p)) "checkmate" else "stalemate"
        if (p.half >= 100) return "draw"
        val pieces = p.board.filter { it != '.' && it.lowercaseChar() != 'k' }
        if (pieces.isEmpty() || (pieces.size == 1 && pieces[0].lowercaseChar() in "bn")) return "draw"
        return null
    }

    // ---------------------------------------------------------------- the phone's moves

    private val value = mapOf('p' to 100, 'n' to 320, 'b' to 330, 'r' to 500, 'q' to 900, 'k' to 0)

    /** Material and a little for the centre and for pawns moving up, from white's side. */
    private fun score(p: Pos): Int {
        var s = 0
        for (i in 0 until 64) {
            val c = p.board[i]
            if (c == '.') continue
            val r = i / 8; val f = i % 8
            val centre = 6 - (kotlin.math.abs(3.5 - r) + kotlin.math.abs(3.5 - f)).toInt()
            var v = value[c.lowercaseChar()]!! + when (c.lowercaseChar()) {
                'n', 'b' -> centre * 4
                'p' -> (if (isWhite(c)) 6 - r else r - 1) * 8 + (if (f in 2..5) centre * 2 else 0)
                'q' -> centre
                else -> 0
            }
            if (!isWhite(c)) v = -v
            s += v
        }
        return s
    }

    private fun search(p: Pos, depth: Int, alphaIn: Int, beta: Int): Int {
        val moves = legal(p)
        if (moves.isEmpty()) return if (inCheck(p)) -100_000 - depth else 0
        if (depth == 0) return if (p.white) score(p) else -score(p)
        var alpha = alphaIn
        // captures first, so good moves are found sooner
        for (m in moves.sortedByDescending { value[p.board[it.to].lowercaseChar()] ?: 0 }) {
            val v = -search(play(p, m), depth - 1, -beta, -alpha)
            if (v > alpha) alpha = v
            if (alpha >= beta) break
        }
        return alpha
    }

    /** A good move for the side to play ([level] 1 = easy, 2 = normal, 3 = harder). Null when there is none. */
    fun bestMove(p: Pos, level: Int = 2, random: kotlin.random.Random = kotlin.random.Random.Default): Move? {
        val moves = legal(p).shuffled(random)
        if (moves.isEmpty()) return null
        if (level <= 1 && random.nextInt(3) == 0) return moves.first()
        val depth = level.coerceIn(1, 3)
        var best = moves.first(); var bestV = Int.MIN_VALUE
        for (m in moves) {
            val v = -search(play(p, m), depth - 1, -1_000_000, 1_000_000)
            if (v > bestV) { bestV = v; best = m }
        }
        return best
    }
}
