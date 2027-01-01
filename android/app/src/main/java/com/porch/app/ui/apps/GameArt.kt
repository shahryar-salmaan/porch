package com.porch.app.ui.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter

/** The two colours a game stands on, everywhere it is shown. */
internal fun gameColors(kind: String): List<Color> = when (kind) {
    "ludo" -> listOf(Color(0xFF2FB574), Color(0xFF127A55))
    "chess" -> listOf(Color(0xFFC08A5A), Color(0xFF7A4A2C))
    "snakes" -> listOf(Color(0xFFFFB545), Color(0xFFD9701E))
    "cards" -> listOf(Color(0xFF7A62E0), Color(0xFF3C2A8C))
    "tictactoe" -> listOf(Color(0xFFFF8A78), Color(0xFFD9425A))
    else -> listOf(Color(0xFF5B80F5), Color(0xFF2C45B5))
}

/** A game's picture, made of its own pieces on its own colours. Fills the place it is given; the lower part is left for its name. */
@Composable
internal fun GameArt(kind: String, modifier: Modifier = Modifier) {
    val knight = if (kind == "chess") rememberVectorPainter(ChessPieces.picture('N')) else null
    val pawn = if (kind == "chess") rememberVectorPainter(ChessPieces.picture('p')) else null
    Box(modifier.clipToBounds().background(Brush.linearGradient(gameColors(kind)))) {
        Canvas(Modifier.fillMaxSize()) {
            val h = size.height * 0.74f; val o = Offset(center.x, h * 0.5f)
            // a soft light behind the pieces
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.24f), Color.Transparent), o - Offset(0f, h * 0.05f), h * 0.62f), h * 0.62f, o - Offset(0f, h * 0.05f))
            when (kind) {
                "ludo" -> { pawn(o + Offset(-h * 0.36f, h * 0.21f), h * 0.54f, 0); pawn(o + Offset(h * 0.38f, h * 0.19f), h * 0.49f, 2); dice(o + Offset(h * 0.02f, h * 0.05f), h * 0.165f, 0f, 90f, LudoColors[0]) }
                "chess" -> {
                    floor(h)
                    fun piece(p: androidx.compose.ui.graphics.vector.VectorPainter, at: Offset, s: Float) { drawOval(Color.Black.copy(alpha = 0.25f), at + Offset(s * 0.16f, s * 0.8f), Size(s * 0.68f, s * 0.16f)); translate(at.x, at.y) { with(p) { draw(Size(s, s)) } } }
                    piece(pawn!!, o + Offset(h * 0.06f, -h * 0.16f), h * 0.5f); piece(knight!!, o + Offset(-h * 0.5f, -h * 0.4f), h * 0.76f)
                }
                "snakes" -> snakesArt(o, h)
                "cards" -> cardsArt(o, h)
                "tictactoe" -> { mark(true, o + Offset(-h * 0.25f, h * 0.02f), h * 0.22f, 1f, plain = Color.White); rotate(8f) { mark(false, o + Offset(h * 0.28f, -h * 0.02f), h * 0.22f, 1f, plain = Color(0xFFFFE0D6)) } }
                else -> { val r = h * 0.128f
                    for ((i, x) in listOf(true, true, false, true).withIndex()) disc(x, o + Offset((i - 1.5f) * r * 2.12f, if (i == 2) h * 0.02f else h * 0.02f), r)
                    disc(false, o + Offset(-0.5f * r * 2.12f, h * 0.02f - r * 2.1f), r, 0.9f); disc(true, o + Offset(1.5f * r * 2.12f, h * 0.02f + r * 2.1f), r, 0.35f); disc(false, o + Offset(-1.5f * r * 2.12f, h * 0.02f + r * 2.1f), r, 0.35f) }
            }
        }
    }
}

private fun DrawScope.floor(h: Float) { val s = h * 0.24f; val top = size.height * 0.62f
    for (row in 0..1) for (col in 0..(size.width / s).toInt() + 1) if ((row + col) % 2 == 0) drawRect(Color.White.copy(alpha = 0.12f), Offset(col * s, top + row * s), Size(s, s)) }
