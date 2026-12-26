package com.porch.app.data

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Which part of a moving (GIF) cover shows. Cutting a GIF would stop it, so the whole one is kept and its place is
 * written behind the cover's address: `….gif?at=50,20,1.5` is how far across and down (0–100) and how much closer.
 * Older apps don't read it and show the middle, as before. The website does the same in src/lib/coverPlace.js.
 */
data class CoverPlace(val x: Float = 50f, val y: Float = 50f, val zoom: Float = 1f) {
    /** What goes behind the address; nothing for the middle. */
    val words: String get() = if (this == CoverPlace()) "" else "?at=" + listOf(x, y, zoom).joinToString(",") { short(it) }

    companion object {
        private val AT = Regex("[?&]at=([0-9.]{1,6}),([0-9.]{1,6}),([0-9.]{1,6})$")
        private fun short(n: Float) = String.format(Locale.ROOT, "%.2f", n).trimEnd('0').trimEnd('.')

        fun of(url: String?): CoverPlace {
            val n = AT.find(url.orEmpty())?.groupValues?.drop(1)?.map { it.toFloatOrNull() ?: return CoverPlace() } ?: return CoverPlace()
            return CoverPlace(n[0].coerceIn(0f, 100f), n[1].coerceIn(0f, 100f), n[2].coerceIn(1f, 4f))
        }
        fun plain(url: String) = url.substringBefore('?')
        fun moves(url: String?) = url != null && plain(url).endsWith(".gif", ignoreCase = true)

        /** From the "Position your cover" screen: a [w] x [h] picture that fills the frame at zoom 1, moved by [panX], [panY] px. */
        fun from(w: Int, h: Int, zoom: Float, panX: Float, panY: Float, frameW: Float, frameH: Float): CoverPlace {
            val s = maxOf(frameW / w, frameH / h) * zoom
            fun part(frame: Float, picture: Float, pan: Float) = if (picture - frame < 0.5f) 50f else (((0.5f - pan / (picture - frame)) * 100).coerceIn(0f, 100f) * 100).roundToInt() / 100f
            return CoverPlace(part(frameW, w * s, panX), part(frameH, h * s, panY), (zoom * 100).roundToInt() / 100f)
        }
    }

    /** The other way round: how far the picture is moved, to start that screen where it was. */
    fun pan(w: Int, h: Int, frameW: Float, frameH: Float): Pair<Float, Float> {
        val s = maxOf(frameW / w, frameH / h) * zoom
        return (0.5f - x / 100) * (w * s - frameW) to (0.5f - y / 100) * (h * s - frameH)
    }
}
