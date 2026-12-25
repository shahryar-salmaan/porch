package com.porch.app.ui.chats

import kotlin.math.pow
import kotlin.math.roundToInt

// The shape of a voice message: how loud each part is, as small numbers from 0 to f (update 130).
// The website makes and reads it the same way (src/lib/voiceWave.js); both have the same tests.

internal const val WAVE_PARTS = 48

/** [levels]: how loud it was, 0 to 1, measured many times a second. Null when nothing was measured. */
internal fun waveOf(levels: List<Float>): String? {
    if (levels.isEmpty()) return null
    val parts = List(WAVE_PARTS) { i ->
        val from = i * levels.size / WAVE_PARTS
        val to = maxOf(from + 1, (i + 1) * levels.size / WAVE_PARTS)
        levels.subList(from, to).average().toFloat()
    }
    val loudest = maxOf(0.04f, parts.max())   // so a silent clip stays flat instead of showing its noise
    return parts.joinToString("") { ((it / loudest).coerceIn(0f, 1f).pow(0.6f) * 15).roundToInt().toString(16) }
}

// Voice messages from before the update have no shape: a calm, even one.
private const val PLAIN = "4685796847586974"

/** The heights of [count] bars, 0 to 1. */
internal fun waveBars(wave: String?, count: Int): List<Float> {
    val known = wave?.takeIf { it.length >= 8 }
    val from = known ?: PLAIN
    return List(count) { i ->
        if (known == null) Character.digit(from[i % from.length], 16) / 15f
        else {
            val a = i * from.length / count
            val b = maxOf(a + 1, (i + 1) * from.length / count)
            (a until b).maxOf { Character.digit(from[it], 16).coerceAtLeast(0) } / 15f
        }
    }
}
