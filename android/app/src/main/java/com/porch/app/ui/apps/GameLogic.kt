package com.porch.app.ui.apps

/**
 * The rules of the two games, the same as the database's (migration 065), so a game against the
 * phone plays exactly like one with a friend. Boards are strings: '.' empty, 'x' first, 'o' second.
 *   tictactoe: 9 squares, row by row.   four: 7 columns x 6 rows, row by row from the top.
 */
object GameLogic {
    fun size(kind: String) = if (kind == "tictactoe") 3 to 3 else 7 to 6
    fun empty(kind: String) = ".".repeat(if (kind == "tictactoe") 9 else 42)

    /** "x", "o", "draw", or null while the game goes on. */
    fun result(kind: String, b: String): String? = winLine(kind, b)?.let { b[it.first()].toString() }
        ?: if ('.' !in b) "draw" else null

    /** The squares of a winning line, to light them up. */
    fun winLine(kind: String, b: String): List<Int>? {
        val (w, h) = size(kind)
        val need = if (kind == "tictactoe") 3 else 4
        val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
        for (r in 0 until h) for (c in 0 until w) {
            val ch = b[r * w + c]
            if (ch == '.') continue
            for ((dr, dc) in dirs) {
                val cells = (0 until need).map { k -> r + dr * k to c + dc * k }
                if (cells.all { (rr, cc) -> rr in 0 until h && cc in 0 until w && b[rr * w + cc] == ch }) return cells.map { (rr, cc) -> rr * w + cc }
            }
        }
        return null
    }

    /** Where a move lands: the square itself, or for four in a row the lowest free square of the column. Null if it can't be played. */
    fun landing(kind: String, b: String, move: Int): Int? {
        if (kind == "tictactoe") return move.takeIf { it in 0..8 && b[it] == '.' }
        if (move !in 0..6) return null
        for (r in 5 downTo 0) if (b[r * 7 + move] == '.') return r * 7 + move
        return null
    }

    fun play(kind: String, b: String, move: Int, piece: Char): String? =
        landing(kind, b, move)?.let { b.substring(0, it) + piece + b.substring(it + 1) }

    fun moves(kind: String, b: String): List<Int> =
        (if (kind == "tictactoe") (0..8) else listOf(3, 2, 4, 1, 5, 0, 6)).filter { landing(kind, b, it) != null }

    /** The phone's move. It plays well but not perfectly, so it can be beaten. */
    fun computerMove(kind: String, b: String, me: Char, random: kotlin.random.Random = kotlin.random.Random): Int {
        val them = if (me == 'x') 'o' else 'x'
        val options = moves(kind, b)
        // win now, else stop them winning
        options.firstOrNull { result(kind, play(kind, b, it, me)!!) == me.toString() }?.let { return it }
        options.firstOrNull { result(kind, play(kind, b, it, them)!!) == them.toString() }?.let { return it }
        if (random.nextInt(100) < 15) return options.random(random)          // sometimes it slips
        return if (kind == "tictactoe") bestTicTacToe(b, me) ?: options.random(random)
        else {
            // don't hand them a win on top of our piece; prefer the middle
            val safe = options.filter { m ->
                val after = play(kind, b, m, me)!!
                moves(kind, after).none { result(kind, play(kind, after, it, them)!!) == them.toString() }
            }
            (safe.ifEmpty { options }).let { list -> if (random.nextInt(100) < 70) list.first() else list.take(3).random(random) }
        }
    }

    private fun bestTicTacToe(b: String, me: Char): Int? {
        val them = if (me == 'x') 'o' else 'x'
        fun score(board: String, turn: Char): Int {
            when (result("tictactoe", board)) { me.toString() -> return 1; them.toString() -> return -1; "draw" -> return 0 }
            val scores = moves("tictactoe", board).map { score(play("tictactoe", board, it, turn)!!, if (turn == 'x') 'o' else 'x') }
            return if (turn == me) scores.max() else scores.min()
        }
        return moves("tictactoe", b).maxByOrNull { score(play("tictactoe", b, it, me)!!, them) }
    }
}
