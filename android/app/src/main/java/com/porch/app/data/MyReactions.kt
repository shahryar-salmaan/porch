package com.porch.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.porch.app.PorchApp

/**
 * Your own reactions, like Messenger: the emojis in your picker, in order.
 * The first is your quick reaction in chats (a double-tap gives it). On posts and comments a tap always gives
 * a heart: with another emoji there the heart seemed gone (25 Dec 2026).
 * Saved in the database (reaction_sets, update 016) so the website and the app share it,
 * and kept on the phone too so pickers open at once.
 */
object MyReactions {
    val DEFAULT: List<String> = REACTIONS.map { it.second }
    const val MAX = 7

    var emojis by mutableStateOf(DEFAULT)
        private set
    /** True until you choose your own. A set you made can hold the same five. */
    var usual by mutableStateOf(true)
        private set
    private var owner: String? = null

    /** Your set as (saved kind, emoji) pairs. */
    val set: List<Pair<String, String>> get() = emojis.map { reactionKind(it) to it }
    /** The same for a message: the usual ones have a black tick after them (the owner's wish). Your own set stays as you made it. */
    val messageSet: List<Pair<String, String>> get() = forMessages(emojis, usual).map { reactionKind(it) to it }
    fun forMessages(list: List<String>, usual: Boolean) = if (usual) list + TICK else list
    const val TICK = "✔️"
    val quickKind: String get() = reactionKind(emojis.first())
    val quickEmoji: String get() = emojis.first()

    private val prefs get() = PorchApp.instance.getSharedPreferences("porch_reactions", 0)

    suspend fun load(profileId: String) {
        if (owner != profileId) {
            owner = profileId
            val kept = prefs.getString(profileId, null)?.split('\n')?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            usual = kept == null || kept == DEFAULT && !prefs.getBoolean("own:$profileId", false)   // older versions kept the usual ones too
            emojis = kept ?: DEFAULT
        }
        val saved = runCatching { Repo.reactionSet(profileId) }.getOrElse { return } // before update 016: keep the phone's copy
        if (owner != profileId) return
        remember(profileId, saved)
    }

    /** Saves your set (null: the usual ones again); throws if the database says no. */
    suspend fun save(profileId: String, list: List<String>?) {
        val before = emojis.takeUnless { usual }
        remember(profileId, list)
        try {
            Repo.saveReactionSet(profileId, list)
        } catch (t: Throwable) {
            // before update 016 there is no table: keep it on this phone
            if (t.message.orEmpty().let { "schema cache" in it || "does not exist" in it }) return
            remember(profileId, before)
            throw t
        }
    }

    /** Emojis you picked lately from the full emoji sheet (newest first, kept on this phone). */
    private var recentList by mutableStateOf<List<String>?>(null)
    private val stored by lazy {
        runCatching { prefs.getString("recent", null) }.getOrNull()?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
    }
    val recent: List<String> get() = recentList ?: stored

    fun used(emoji: String) {
        recentList = (listOf(emoji) + recent.filter { it != emoji }).take(16)
        val recent = recentList.orEmpty()
        prefs.edit().putString("recent", recent.joinToString("\n")).apply()
    }

    private fun remember(profileId: String, list: List<String>?) {
        emojis = list ?: DEFAULT; usual = list == null
        prefs.edit().putString(profileId, list?.joinToString("\n")).putBoolean("own:$profileId", list != null).apply()
    }

    private val EMOJI = Regex("^[\\u00A9\\u00AE\\u203C\\u2049\\u2122\\u2139\\u2194-\\u2BFF\\u3030\\u303D\\u3297\\u3299\\uFE0F\\u200D\\u20E3\\x{1F000}-\\x{1FAFF}\\x{E0020}-\\x{E007F}]{1,16}$")
    fun isEmoji(s: String) = s.isNotEmpty() && s.codePointCount(0, s.length) <= 16 && EMOJI.matches(s)

    /** The first emoji in some typed text, or null. */
    fun firstEmoji(text: String): String? {
        val it = java.text.BreakIterator.getCharacterInstance()
        it.setText(text)
        var start = it.first()
        var end = it.next()
        while (end != java.text.BreakIterator.DONE) {
            val g = text.substring(start, end)
            if (isEmoji(g)) return g
            start = end; end = it.next()
        }
        return null
    }
}
