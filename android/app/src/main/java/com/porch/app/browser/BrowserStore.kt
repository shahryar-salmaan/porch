package com.porch.app.browser

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SavedPage(val url: String, val title: String = "", val at: Long = 0)

@Serializable
data class BrowserData(
    /** Links in posts and chats open in Porch's browser; off: in the phone's own. */
    val openInPorch: Boolean = true,
    val blockAds: Boolean = true,
    val engine: String = "google",
    /** Sites where the ad blocker is off because it broke something. */
    val adsAllowed: Set<String> = emptySet(),
    val favourites: List<SavedPage> = emptyList(),
    val history: List<SavedPage> = emptyList(),
) {
    fun visited(url: String, title: String, now: Long): BrowserData {
        val old = history.firstOrNull { it.url == url }
        return copy(history = (listOf(SavedPage(url, title.ifBlank { old?.title.orEmpty() }.take(200), now)) + history.filter { it.url != url }).take(300))
    }
    fun toggleFavourite(url: String, title: String, now: Long): BrowserData =
        if (favourites.any { it.url == url }) copy(favourites = favourites.filter { it.url != url })
        else copy(favourites = (listOf(SavedPage(url, title.take(200), now)) + favourites).take(100))

    /** Favourites first, then pages visited, whose address or title has what was typed. */
    fun matching(typed: String): List<SavedPage> {
        val q = typed.trim()
        if (q.isEmpty()) return emptyList()
        return (favourites + history).distinctBy { it.url }.filter { it.url.contains(q, true) || it.title.contains(q, true) }.take(8)
    }
}

/**
 * The browser's favourites, history and choices. They stay on this phone: nothing here is sent to
 * Porch, and phone backups leave it out (see res/xml/backup_rules.xml).
 */
object BrowserStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(BrowserData())
    val data: StateFlow<BrowserData> = state
    private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("browser", Context.MODE_PRIVATE)

    @Synchronized fun load(c: Context): BrowserData {
        if (!loaded) {
            loaded = true
            prefs(c).getString("data", null)?.let { saved -> runCatching { json.decodeFromString<BrowserData>(saved) }.onSuccess { state.value = it } }
        }
        return state.value
    }

    @Synchronized fun change(c: Context, f: (BrowserData) -> BrowserData) {
        val next = f(load(c))
        if (next == state.value) return
        state.value = next
        prefs(c).edit().putString("data", json.encodeToString(next)).apply()
    }
}
