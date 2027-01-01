package com.porch.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jan.supabase.postgrest.postgrest

/**
 * How much waits for this staff member (database update 181): on the Admin button of their own profile, on its tiles and its
 * tabs. Totals only, asked when their profile or Admin opens and after they dealt with something, never on a timer.
 */
internal object StaffWaiting {
    private var counts by mutableStateOf<Map<String, Int>>(emptyMap())
    private var whose by mutableStateOf<String?>(null)

    private val now get() = if (whose == AppState.me?.id && AppState.me?.staffRole != null && !ViewAs.on) counts else emptyMap()
    /** For a tab of Admin by its name: "Problems" is "problems" in the answer. */
    fun of(tab: String) = now[tab.lowercase()] ?: 0
    val all get() = now.values.sum()

    suspend fun refresh() {
        val me = AppState.me?.takeIf { it.staffRole != null && !ViewAs.on } ?: return
        attempt { Backend.client.postgrest.rpc("staff_waiting").decodeAs<Map<String, Int>>() }.onSuccess { counts = it; whose = me.id }
    }
}
