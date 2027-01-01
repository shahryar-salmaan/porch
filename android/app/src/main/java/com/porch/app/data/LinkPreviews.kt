package com.porch.app.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** A shared link's title, description, picture and site (migration 062). */
@Serializable
data class LinkPreview(
    val url: String = "",
    val ok: Boolean = false,
    val title: String? = null,
    val description: String? = null,
    val image: String? = null,
    val site: String? = null,
)

/**
 * Link previews: the first outside web link in a post or message gets a card. The server keeps one
 * copy per link; the app reads that copy, asks the server only for new links, and remembers answers
 * while it runs.
 */
object LinkPreviews {
    private val link = Regex("""https?://[^\s<>"]+""")
    private val known = ConcurrentHashMap<String, LinkPreview>()
    private val missing = ConcurrentHashMap<String, Long>()   // no card: don't ask again for a while

    /** The first web link that isn't a Porch link, tidied as the server keeps it (no #part). */
    fun firstLink(text: String): String? = link.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'', '"') }
        .firstOrNull { com.porch.app.ui.porchWebLink(it, com.porch.app.BuildConfig.SITE_URL) == null }
        ?.let { tidy(it) }

    /** Like the website's `new URL(...)`: lower-case scheme and host, "/" for an empty path, no #part. */
    internal fun tidy(raw: String): String? = runCatching {
        val u = java.net.URI(raw)
        val scheme = u.scheme?.lowercase() ?: return null
        val host = u.host?.lowercase() ?: return null
        val port = if (u.port == -1 || (scheme == "http" && u.port == 80) || (scheme == "https" && u.port == 443)) "" else ":${u.port}"
        val path = u.rawPath.orEmpty().ifEmpty { "/" }
        val query = u.rawQuery?.let { "?$it" }.orEmpty()
        "$scheme://$host$port$path$query"
    }.getOrNull()

    fun cached(url: String): LinkPreview? = known[url]

    /** Used by the picture tests. */
    internal fun remember(p: LinkPreview) { known[p.url] = p }

    /** True when the message is a link to another site and nothing else. */
    fun isOnlyLink(text: String): Boolean = text.trim().let { link.matchEntire(it) != null } && firstLink(text) != null

    /** "facebook.com": the site, without www. */
    fun siteOf(url: String): String = runCatching { java.net.URI(url).host.orEmpty().lowercase().removePrefix("www.").removePrefix("m.") }.getOrDefault("").ifEmpty { url }

    /** "facebook.com/some.page": the address without https://, www. and tracking bits, cut short when long. A link to Porch says what it is: "@nadia". */
    fun shortLink(url: String, max: Int = 42): String {
        com.porch.app.ui.porchWebLink(url, com.porch.app.BuildConfig.SITE_URL)?.let { return when (it.type) { "u" -> "@${it.id}"; "p" -> "Porch post"; "j" -> "Porch group chat"; else -> "Porch group" } }
        val s = url.replaceFirst(Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE), "").substringBefore('#').let { full ->
            val path = full.substringBefore('?'); val query = full.substringAfter('?', "")
            // ?v=... names the page on some sites; fbclid, utm_... only say where you came from
            val kept = query.split('&').filter { it.isNotEmpty() && !tracking.containsMatchIn(it) }.joinToString("&")
            if (kept.isEmpty()) path else "$path?$kept"
        }.trimEnd('/')
        return if (s.length <= max) s else s.take(max - 1) + "…"
    }
    private val tracking = Regex("^(utm_|fbclid|gclid|igsh|igshid|si=|mibextid|ref=|ref_src)", RegexOption.IGNORE_CASE)

    // Sites that show our server a sign-in or "are you a robot" page: that title says nothing about the link.
    private val wall = Regex("^(log ?in|sign ?(in|up)|login)\\b|\\b(log ?in|sign ?up)$|just a moment|attention required|access denied|are you a robot|captcha|page not found|^(403|404|error)\\b", RegexOption.IGNORE_CASE)

    /** The page's title, or null when it is only a sign-in page's. */
    fun usefulTitle(p: LinkPreview?): String? = p?.title?.trim()?.takeIf { it.isNotEmpty() && !wall.containsMatchIn(it) }

    /** The preview, or null when the page has nothing to show or can't be read right now. */
    suspend fun get(url: String): LinkPreview? {
        known[url]?.let { return it }
        missing[url]?.let { if (System.currentTimeMillis() - it < 10 * 60_000) return null }
        val found = runCatching { kept(url) ?: ask(url) }.getOrNull()
        if (found?.ok == true && !found.title.isNullOrBlank()) { known[url] = found; return found }
        missing[url] = System.currentTimeMillis()
        return null
    }

    private suspend fun kept(url: String): LinkPreview? =
        Backend.client.postgrest.from("link_previews").select(Columns.raw("url, ok, title, description, image, site")) {
            filter { eq("url", url) }
        }.decodeList<LinkPreview>().firstOrNull()

    /** A link nobody shared before: the server reads the page once (60 new pages an hour per person). */
    private suspend fun ask(url: String): LinkPreview? = withContext(Dispatchers.IO) {
        val token = Backend.client.auth.currentAccessTokenOrNull() ?: return@withContext null
        val conn = URL("${com.porch.app.BuildConfig.SUPABASE_URL}/functions/v1/link-preview").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 8000
            conn.readTimeout = 10000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("apikey", com.porch.app.BuildConfig.SUPABASE_ANON_KEY)
            conn.outputStream.use { it.write(buildJsonObject { put("url", url) }.toString().toByteArray()) }
            if (conn.responseCode != 200) return@withContext null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            Backend.json.decodeFromString(LinkPreview.serializer(), body)
        } finally {
            conn.disconnect()
        }
    }
}
