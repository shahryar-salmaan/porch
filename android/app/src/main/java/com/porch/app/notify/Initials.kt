package com.porch.app.notify

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface

/**
 * Coloured initials, drawn the same way as the avatar inside the app, for places
 * outside it (notifications, bubbles, chat heads) when someone has no picture.
 */
object Initials {
    // Same colours, in the same order, as the app's Avatar (ui/components/Components.kt).
    private val colors = intArrayOf(
        0xFFD9692B.toInt(), 0xFF7B5CD6.toInt(), 0xFF2E9E5B.toInt(), 0xFF2B7BD9.toInt(),
        0xFFC8412F.toInt(), 0xFFB08A1E.toInt(), 0xFF1E9AA8.toInt(), 0xFF9C4A8B.toInt(),
    )

    fun text(name: String): String = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

    fun color(name: String): Int = colors[(name.hashCode() and 0x7fffffff) % colors.size]

    /** A round picture of [size] pixels. */
    fun circle(name: String, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(name) })
        drawText(c, name, size / 2f, size * 0.38f)
        return out
    }

    /**
     * A full square for an adaptive icon: Android shows the middle two thirds as a circle,
     * so the letters sit there, at the same size as inside the app.
     */
    fun adaptive(name: String, size: Int = 432): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(color(name))
        drawText(c, name, size / 2f, size * (2f / 3f) * 0.38f)
        return out
    }

    private fun drawText(c: Canvas, name: String, centre: Float, textSize: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(text(name), centre, centre - (p.descent() + p.ascent()) / 2, p)
    }
}
