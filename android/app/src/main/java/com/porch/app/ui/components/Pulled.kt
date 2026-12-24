package com.porch.app.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * How far a finger has pulled something. The finger sets the place directly; after letting go it glides.
 * Use this, not a job with `snapTo` for every movement: one of those can arrive after letting go, cancel the
 * glide and leave the thing stuck half way (Wallet's swipe did that).
 */
class Pulled {
    var value by mutableFloatStateOf(0f)
        private set
    private var gliding: Job? = null

    fun put(to: Float) { gliding?.cancel(); value = to }

    fun glide(scope: CoroutineScope, to: Float, spec: AnimationSpec<Float> = spring(), then: suspend () -> Unit = {}) {
        gliding?.cancel()
        gliding = scope.launch { animate(value, to, animationSpec = spec) { at, _ -> value = at }; then() }
    }
}
