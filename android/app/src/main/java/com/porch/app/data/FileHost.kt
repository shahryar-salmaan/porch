package com.porch.app.data

import com.porch.app.BuildConfig
import io.github.jan.supabase.auth.auth
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Duration.Companion.minutes
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The helper said no; its message is one that [Errors] knows. Trying again wouldn't change it. */
class FileRefused(why: String) : Exception(why)

/** The helper's answer about a call. `urls` is one address or a list, as in browsers. */
internal fun iceHosts(said: JsonObject): List<com.porch.app.calls.IceHost> {
    val all = when (val s = said["iceServers"]) { is kotlinx.serialization.json.JsonArray -> s; is JsonObject -> listOf(s); else -> emptyList() }
    return all.mapNotNull { one ->
        val o = one as? JsonObject ?: return@mapNotNull null
        fun word(e: kotlinx.serialization.json.JsonElement?) = (e as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        val urls = when (val u = o["urls"]) { is kotlinx.serialization.json.JsonArray -> u.mapNotNull(::word); else -> listOfNotNull(word(u)) }
        if (urls.isEmpty()) null else com.porch.app.calls.IceHost(urls, word(o["username"]), word(o["credential"]))
    }
}

/** What the helper's answer means. */
internal sealed interface HelperSaid {
    data class Yes(val body: JsonObject) : HelperSaid
    data class No(val why: String) : HelperSaid
    /** It couldn't answer, or isn't updated yet: Supabase does it. [rest]: leave the helper alone for a minute. */
    data class Nothing(val rest: Boolean) : HelperSaid
}

private val REFUSED = mapOf("no" to "file_not_allowed", "type" to "file_bad_type", "big" to "file_too_big", "limit" to "file_day_limit",
    "full" to "file_no_room", "exists" to "file_exists", "gone" to "file_gone",
    "video_limit" to "file_video_limit", "video_room" to "file_video_room", "video_off" to "file_video_off")

internal fun helperSaid(status: Int, text: String): HelperSaid {
    val body = runCatching { Backend.json.parseToJsonElement(text).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    if (status in 200..299) return HelperSaid.Yes(body)
    val error = runCatching { body["error"]?.jsonPrimitive?.contentOrNull }.getOrNull()
    return REFUSED[error]?.let { HelperSaid.No(it) } ?: HelperSaid.Nothing(rest = error != "sign_in")
}

/**
 * Saving and opening files at Porch's helper at Cloudflare (cloudflare/photos.js), which asks the database what this
 * person may do. If the helper can't be reached, or isn't updated yet, Supabase does it as before.
 * The website does the same in src/lib/fileHost.js. ID pictures never use this.
 */
object FileHost {
    private val host = BuildConfig.PHOTOS_URL.trimEnd('/')
    private val storage get() = Backend.client.storage
    @Volatile private var restUntil = 0L

    /** Asks the helper; null when it couldn't answer. */
    private suspend fun ask(path: String, body: ByteArray, type: String, quick: Boolean): JsonObject? {
        if (host.isBlank() || System.currentTimeMillis() < restUntil) return null
        Backend.ensureSession()
        val token = Backend.client.auth.currentSessionOrNull()?.accessToken ?: return null
        val said = withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = URL("$host/$path").openConnection() as HttpURLConnection
                conn.connectTimeout = 8_000; conn.readTimeout = if (quick) 10_000 else 45_000
                conn.requestMethod = "POST"; conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                conn.setRequestProperty("Content-Type", type)
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
                val status = conn.responseCode
                val text = (if (status < 400) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
                helperSaid(status, text)
            } catch (_: IOException) {
                HelperSaid.Nothing(rest = true)
            } finally { conn?.disconnect() }
        }
        return when (said) {
            is HelperSaid.Yes -> said.body
            is HelperSaid.No -> throw FileRefused(said.why)
            is HelperSaid.Nothing -> { if (said.rest) restUntil = System.currentTimeMillis() + 60_000; null }
        }
    }

    private suspend fun ask(path: String, body: JsonObject, quick: Boolean = true) = ask(path, body.toString().toByteArray(), "application/json", quick)

    // During the read-only view only opening goes to the helper; Supabase's part refuses the rest (ViewAs.kt).

    /** Saves a file. [mayExist]: a name that is taken is fine, it's the same picture. */
    suspend fun upload(bucket: String, name: String, bytes: ByteArray, type: String, mayExist: Boolean = false) {
        try {
            if (!ViewAs.on && ask("file/$bucket/$name", bytes, type, quick = false) != null) return
        } catch (e: FileRefused) { if (mayExist && e.message == "file_exists") return else throw e }
        try {
            storage.from(bucket).upload(name, bytes) { upsert = false; contentType = ContentType.parse(type) }
        } catch (e: Exception) {
            // names are new each time, so a taken one means the first try did arrive
            val raw = (e.message ?: "").lowercase()
            if ("exists" !in raw && "duplicate" !in raw && "409" !in raw) throw e
        }
    }

    /** Saves a video, only at the helper: Supabase has no room for them. [progress] runs from 0 to 1. Stops when the coroutine is cancelled. */
    suspend fun uploadVideo(bucket: String, name: String, file: java.io.File, progress: (Float) -> Unit) {
        if (ViewAs.on) throw IllegalStateException("read_only_view")
        Backend.ensureSession()
        val token = Backend.client.auth.currentSessionOrNull()?.accessToken
        if (host.isBlank() || token == null) throw IOException("file_helper_away")
        val said = kotlinx.coroutines.coroutineScope {
            val conn = URL("$host/file/$bucket/$name").openConnection() as HttpURLConnection
            // a stopped upload doesn't wait for a slow connection
            val stop = launch(Dispatchers.Default) { try { kotlinx.coroutines.awaitCancellation() } finally { runCatching { conn.disconnect() } } }
            try {
                withContext(Dispatchers.IO) {
                    conn.connectTimeout = 15_000; conn.readTimeout = 60_000
                    conn.requestMethod = "POST"; conn.doOutput = true
                    conn.setRequestProperty("Authorization", "Bearer $token")
                    conn.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                    conn.setRequestProperty("Content-Type", "video/mp4")
                    val size = file.length()
                    conn.setFixedLengthStreamingMode(size)
                    conn.outputStream.use { out -> file.inputStream().use { from ->
                        val some = ByteArray(32 * 1024); var sent = 0L
                        while (true) {
                            ensureActive()
                            val n = from.read(some); if (n < 0) break
                            out.write(some, 0, n); sent += n; progress(sent.toFloat() / size)
                        }
                    } }
                    val status = conn.responseCode
                    helperSaid(status, (if (status < 400) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty())
                }
            } catch (e: IOException) { ensureActive(); throw e }
            finally { stop.cancel() }
        }
        when (said) {
            is HelperSaid.Yes -> {}
            is HelperSaid.No -> throw FileRefused(said.why)
            is HelperSaid.Nothing -> throw IOException("file_helper_away")
        }
    }

    /** Tells the helper that these videos ended, so their files go at once and not only in the hourly round. */
    suspend fun videosEnded(names: List<String>) {
        for (some in names.chunked(1000)) attempt { ask("clean", buildJsonObject { putJsonArray("names") { some.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } } }) }
    }

    /** A call's way through Cloudflare (update 140): where to connect, with a password for this call only. */
    suspend fun callWay(call: String): List<com.porch.app.calls.IceHost> {
        restUntil = 0   // someone is waiting: try, even if it was slow a moment ago
        val said = ask("call", buildJsonObject { put("call", call) }) ?: throw IOException("call_way")
        return iceHosts(said).ifEmpty { throw IOException("call_way") }
    }

    fun publicVideo(name: String) = "$host/videos/$name"

    /** A link to a chat's file that works for ten minutes. */
    suspend fun link(name: String): String =
        ask("sign", buildJsonObject { put("name", name) })?.get("url")?.jsonPrimitive?.contentOrNull
            ?: storage.from("chat-media").createSignedUrl(name, 10.minutes)

    suspend fun download(name: String): ByteArray {
        val link = link(name)
        val bytes = if (host.isBlank() || !link.startsWith("$host/")) null else withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL(link).openConnection() as HttpURLConnection
                conn.connectTimeout = 8_000; conn.readTimeout = 45_000
                try { if (conn.responseCode == 200) conn.inputStream.use { it.readBytes() } else null } finally { conn.disconnect() }
            }.getOrNull()
        }
        return bytes ?: storage.from("chat-media").downloadAuthenticated(name)
    }

    /** A chat's file into another chat, without downloading it. False when that didn't work. */
    suspend fun copy(from: String, to: String): Boolean {
        if (!ViewAs.on && ask("copy", buildJsonObject { put("from", from); put("to", to) }, quick = false) != null) return true
        return attempt { storage.from("chat-media").copy(from, to) }.isSuccess
    }

    /** Deletes your own public pictures, at both places. */
    suspend fun remove(names: List<String>) {
        for (some in names.chunked(500)) {
            val gone = !ViewAs.on && attempt {
                ask("remove", buildJsonObject { put("bucket", "photos"); putJsonArray("names") { some.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } } }, quick = false)
            }.getOrNull() != null
            if (gone) continue
            storage.from("photos").delete(some)
            PhotoHost.forget(some.map { "photos/$it" })
        }
    }
}
