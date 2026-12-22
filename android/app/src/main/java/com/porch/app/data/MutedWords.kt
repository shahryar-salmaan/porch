package com.porch.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns

/**
 * Muted words (database update 060): a private list per profile. Posts and comments that
 * contain one are folded away for you, with "Show anyway". Whole words only, any case, so
 * muting "art" does not hide "party"; "#word" counts too. Same rules as the website.
 */
object MutedWords {
    val words = MutableStateFlow<List<String>>(emptyList())
    private var owner: String? = null

    /** The muted word found in text, or null. */
    fun match(text: String?, list: List<String>): String? {
        if (text.isNullOrEmpty() || list.isEmpty()) return null
        return list.firstOrNull { w ->
            val body = Regex.escape(w).replace(" ", "\\E\\s+\\Q")
            Regex("(?<![\\p{L}\\p{M}\\p{N}_])$body(?![\\p{L}\\p{M}\\p{N}_])", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }
    }

    /** How a typed word is stored: trimmed, lower case, single spaces, no leading #. */
    fun clean(w: String): String = w.trim().trimStart('#').replace(Regex("\\s+"), " ").lowercase()

    suspend fun load(profileId: String, force: Boolean = false) {
        if (!force && owner == profileId) return
        runCatching {   // quietly empty before update 060
            Backend.client.from("muted_words").select(Columns.raw("word")) {
                filter { eq("owner_id", profileId) }
            }.decodeList<kotlinx.serialization.json.JsonObject>().mapNotNull { it["word"]?.jsonPrimitive?.contentOrNull }
        }.onSuccess { owner = profileId; words.value = it }
    }

    suspend fun add(profileId: String, word: String) {
        val w = clean(word).take(40)
        if (w.length < 2) return
        try {
            Backend.client.from("muted_words").insert(buildJsonObject { put("owner_id", profileId); put("word", w) })
        } catch (e: Exception) {
            if (e.message?.contains("23505") != true && e.message?.contains("duplicate") != true) throw e
        }
        load(profileId, force = true)
    }

    suspend fun remove(profileId: String, word: String) {
        Backend.client.from("muted_words").delete { filter { eq("owner_id", profileId); eq("word", word) } }
        load(profileId, force = true)
    }
}
