package com.porch.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.porch.app.data.AppState

/**
 * What each part of a screen showed last (memory only). Coming back to a tab then shows it at once
 * and updates it quietly, instead of building the page piece by piece and pushing things around.
 */
object LastSeen {
    private val values = object : LinkedHashMap<String, Any>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > 200
    }
    @Synchronized fun get(key: String): Any? = values[key]
    @Synchronized fun put(key: String, value: Any?) { if (value == null) values.remove(key) else values[key] = value }
    /** Signing out or changing profile: nothing one person saw is kept for another. */
    @Synchronized fun clear() { values.clear() }
}

/** A state that remembers itself in [LastSeen]. */
internal class LastState<T>(private val key: String, initial: T) : MutableState<T> {
    @Suppress("UNCHECKED_CAST")
    private val state = mutableStateOf((LastSeen.get(key) as T?) ?: initial)
    override var value: T
        get() = state.value
        set(v) { state.value = v; LastSeen.put(key, v) }
    override fun component1() = value
    override fun component2(): (T) -> Unit = { value = it }
}

/** Like remember { mutableStateOf(initial) }, but starts with what it was last time, for the profile in use. */
@Composable
fun <T> rememberLast(what: String, initial: T): MutableState<T> {
    val key = "${AppState.me?.id}/$what"
    return remember(key) { LastState(key, initial) }
}
