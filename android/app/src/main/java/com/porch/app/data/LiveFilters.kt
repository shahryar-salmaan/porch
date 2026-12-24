package com.porch.app.data

/**
 * Helpers for the app's live connection (AppState.startLive). The website does
 * the same in src/lib/feedRefresh.js.
 */
internal object LiveFilters {
    /** Supabase allows at most 100 values in one live-update filter: the newest 100 chats are followed live. */
    const val CHAT_LIMIT = 100

    /** Home looks for new posts with one small request a minute while Porch is on screen. */
    const val NEW_POST_CHECK_MS = 60_000L

    /** How often an open app says "I'm here" (people count as here for 70 to 75 seconds). */
    const val HERE_MS = 30_000L

    /** How long the live connection stays after you leave Porch. */
    const val KEEP_LIVE_MS = 120_000L

    private val uuid = Regex("^[0-9a-fA-F-]{36}$")

    /** "chat_id=in.(a,b,c)" for a live-update filter, or null when there are none. */
    fun inList(column: String, ids: List<String>): String? {
        val clean = ids.filter { uuid.matches(it) }.distinct().take(CHAT_LIMIT)
        return if (clean.isEmpty()) null else "$column=in.(${clean.joinToString(",")})"
    }
}
