package com.porch.app.data

import com.porch.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * A song on a note, a post or a story (database update 212): which one it is, never the sound. [clip] is Apple's 30-second
 * preview. Apple's rules for it: played straight from Apple and never kept, never under a video, with a link to the song.
 * The website does the same (src/lib/songs.js, same examples in both tests).
 */
@Serializable
data class Song(val id: String, val title: String, val artist: String, val cover: String, val clip: String, val link: String) {
    fun toJson(): JsonObject = buildJsonObject {
        put("id", id); put("title", title); put("artist", artist); put("cover", cover); put("clip", clip); put("link", link)
    }
}

object Songs {
    /** The words a song alone gets from the database, so older apps show something (public.song_words). */
    fun words(s: Song, most: Int): String = ("🎵 " + s.title + " · " + s.artist).let { w -> w.substring(0, w.offsetByCodePoints(0, minOf(most, w.codePointCount(0, w.length)))) }

    /** [text] is nothing but those words: the song's card says it better. */
    fun only(text: String, s: Song?): Boolean = s != null && text.isNotBlank() && text.trim().let { t -> t == words(s, 60).trim() || t == words(s, 220).trim() }

    fun address(typed: String): String = "https://itunes.apple.com/search?media=music&entity=song&limit=30&country=us&term=" + URLEncoder.encode(typed.trim().take(80), "UTF-8")

    /** Apple's answer as songs: only those with a preview, each once. */
    fun read(json: String): List<Song> {
        val rows = runCatching { Json.parseToJsonElement(json).jsonObject["results"]!!.jsonArray }.getOrNull() ?: return emptyList()
        return rows.mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            Song(s("trackId") ?: return@mapNotNull null, s("trackName")?.take(100) ?: return@mapNotNull null, s("artistName")?.take(100) ?: return@mapNotNull null,
                s("artworkUrl100")?.replace("100x100bb", "300x300bb") ?: return@mapNotNull null, s("previewUrl") ?: return@mapNotNull null, s("trackViewUrl") ?: return@mapNotNull null)
        }.distinctBy { (it.title + "\n" + it.artist).lowercase() }
    }

    class Busy : Exception("busy")

    /** Apple is asked straight from the phone; it allows about 20 questions a minute. */
    suspend fun find(typed: String): List<Song> = withContext(Dispatchers.IO) {
        val c = URL(address(typed)).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "Porch/${BuildConfig.VERSION_NAME}")
            if (c.responseCode == 403 || c.responseCode == 429) throw Busy()
            if (c.responseCode != 200) throw java.io.IOException("songs ${c.responseCode}")
            read(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }
}
