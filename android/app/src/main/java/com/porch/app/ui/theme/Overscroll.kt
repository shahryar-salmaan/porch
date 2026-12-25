package com.porch.app.ui.theme

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory

/**
 * The stretch at the end of a list, as Android draws it, but never in the way of a press.
 * On some phones a little of the stretch stays behind, too small to notice. Compose then takes the next press as "stop the
 * movement" and swallows it: buttons did nothing until you scrolled (seen on video, 25 Dec 2026).
 */
internal class PressableOverscroll(private val system: OverscrollFactory) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect {
        val effect = system.createOverscrollEffect()
        return object : OverscrollEffect by effect {
            override val isInProgress get() = false
        }
    }
    override fun equals(other: Any?) = other is PressableOverscroll && other.system == system
    override fun hashCode() = system.hashCode()
}
