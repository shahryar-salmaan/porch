package com.porch.app.data

import android.content.Context
import com.porch.app.BuildConfig
import com.porch.app.PorchApp
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Database update 151. What the owner may know about people, as totals: gender if they say it, the app they use, and
 * roughly where they are (country and city, guessed from the internet connection by the file helper's `/where`: never
 * the phone's position, and the internet address isn't kept).
 */
object PersonFacts {
    private const val WEEK = 7 * 86_400_000L
    private val db get() = Backend.client.postgrest
    private fun kept() = PorchApp.instance.getSharedPreferences("person_facts", Context.MODE_PRIVATE)

    /** What they said, here or in the About of the profile in use: "female", "male", "private", "" = not said, null = not known yet. */
    suspend fun gender(): String? {
        val id = Repo.accountId() ?: return null
        kept().getString("gender/$id", null)?.let { return it }
        val about = AppState.me?.id?.let { me -> db.from("profile_details").select(Columns.raw("gender")) { filter { eq("profile_id", me) } }.decodeList<JsonObject>().firstOrNull() }
        about?.get("gender")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let { return it }
        val row = db.from("person_facts").select(Columns.raw("gender")).decodeList<JsonObject>().firstOrNull()
        return (row?.get("gender")?.jsonPrimitive?.contentOrNull ?: "").also { kept().edit().putString("gender/$id", it).apply() }
    }

    /** Home's question: into the About of the profile in use (154). */
    suspend fun setGender(value: String) {
        val id = Repo.accountId() ?: return
        db.rpc("tell_gender", buildJsonObject { put("p_gender", value) })
        kept().edit().putString("gender/$id", value).apply()
    }

    fun askedBefore(accountId: String) = kept().getBoolean("asked/$accountId", false)
    fun dontAsk(accountId: String) = kept().edit().putBoolean("asked/$accountId", true).apply()

    /** Once a week, or after an update of the app. Never while looking at Porch as someone else. */
    suspend fun tell() {
        val id = Repo.accountId() ?: return
        if (ViewAs.on) return
        val mark = "${BuildConfig.VERSION_NAME}/$id"
        val now = System.currentTimeMillis()
        if (kept().getString("told", "") == mark && now - kept().getLong("told_at", 0) in 0 until WEEK) return
        val place = where()
        if (ViewAs.on || Repo.accountId() != id) return
        db.rpc("set_my_facts", buildJsonObject {
            put("p_country", place["country"]); put("p_region", place["region"]); put("p_city", place["city"])
            put("p_app", "Android ${BuildConfig.VERSION_NAME}"); put("p_system", "Android ${android.os.Build.VERSION.RELEASE}")
            put("p_language", java.util.Locale.getDefault().language)
        })
        kept().edit().putString("told", mark).putLong("told_at", now).apply()
    }

    private suspend fun where(): Map<String, String?> = withContext(Dispatchers.IO) {
        val host = BuildConfig.PHOTOS_URL.trimEnd('/')
        if (host.isBlank()) return@withContext emptyMap()
        runCatching {
            val conn = URL("$host/where").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 8_000; conn.readTimeout = 8_000
                if (conn.responseCode != 200) return@runCatching emptyMap()
                kotlinx.serialization.json.Json.parseToJsonElement(conn.inputStream.use { it.readBytes().decodeToString() }).jsonObject.mapValues { it.value.jsonPrimitive.contentOrNull }
            } finally { conn.disconnect() }
        }.getOrDefault(emptyMap())
    }
}

// ------------------------------------------------------------------ for the owner

@Serializable data class Counted(val name: String, val n: Int)
@Serializable data class WeekCount(val week: String, val n: Int)
@Serializable data class ActiveCounts(val day: Int = 0, val week: Int = 0, val month: Int = 0, val away: Int = 0)
@Serializable data class StayCounts(val joined: Int = 0, val here: Int = 0)

@Serializable
data class Insights(
    val people: Int = 0, val gender: List<Counted> = emptyList(), val ages: List<Counted> = emptyList(),
    val countries: List<Counted> = emptyList(), val regions: List<Counted> = emptyList(), val cities: List<Counted> = emptyList(),
    val apps: List<Counted> = emptyList(), val systems: List<Counted> = emptyList(), val languages: List<Counted> = emptyList(),
    val active: ActiveCounts = ActiveCounts(), val stay: StayCounts = StayCounts(),
    val uses: List<Counted> = emptyList(), val weeks: List<WeekCount> = emptyList(), val hours: List<Int> = emptyList(),
)

/** What one staff member did in the days chosen. */
@Serializable
data class StaffWork(
    @SerialName("actor_id") val actorId: String, @SerialName("profile_id") val profileId: String, val username: String, val name: String,
    val avatar: String? = null, val role: String? = null, val total: Int = 0, val undone: Int = 0, val days: Int = 0,
    @SerialName("last_at") val lastAt: String? = null, val actions: List<Counted> = emptyList(), val seconds: Int = 0,
)

/** Something a person told us about: a problem or an idea. */
@Serializable
data class Problem(
    val id: Long, val kind: String, val body: String, val device: String = "", val files: List<String> = emptyList(), val status: String = "new",
    val answer: String = "", @SerialName("created_at") val createdAt: String,
    @SerialName("profile_id") val profileId: String? = null, val username: String? = null, val name: String? = null, val avatar: String? = null,
    @SerialName("handled_by") val handledBy: String? = null,
)

object OwnerTools {
    private val db get() = Backend.client.postgrest
    suspend fun insights(): Insights = db.rpc("owner_insights").decodeAs()
    suspend fun staffWork(days: Int): List<StaffWork> = db.rpc("owner_staff_work", buildJsonObject { put("p_days", days) }).decodeAs()
    suspend fun undo(line: Long) { db.rpc("owner_undo", buildJsonObject { put("p_id", line) }) }
    suspend fun noticeText(notice: Long): String = db.rpc("owner_notice_text", buildJsonObject { put("p_notice", notice) }).decodeAs<String?>().orEmpty()
}

object Problems {
    private val db get() = Backend.client.postgrest
    private val photos get() = Backend.client.storage.from("problem-photos")
    const val PHOTOS = 4

    fun device() = "Porch ${BuildConfig.VERSION_NAME}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}"

    suspend fun send(profileId: String, kind: String, words: String, pictures: List<ByteArray>) {
        val sent = mutableListOf<String>()
        try {
            for (bytes in pictures) {
                val path = "$profileId/${java.util.UUID.randomUUID()}.jpg"
                photos.upload(path, bytes) { upsert = false; contentType = ContentType("image", "jpeg") }
                sent += path
            }
            db.rpc("send_problem", buildJsonObject {
                put("p_kind", kind); put("p_body", words.trim()); put("p_device", device()); put("p_files", JsonArray(sent.map { JsonPrimitive(it) }))
            })
        } catch (e: Exception) {
            withContext(NonCancellable) { runCatching { if (sent.isNotEmpty()) photos.delete(sent) } }
            throw e
        }
    }

    suspend fun mine(): List<Problem> = db.rpc("my_problems").decodeAs()
    suspend fun forStaff(done: Boolean, before: Long? = null): List<Problem> = db.rpc("staff_problems", buildJsonObject { put("p_done", done); put("p_before", before) }).decodeAs()
    suspend fun handle(id: Long, status: String, answer: String) { db.rpc("handle_problem", buildJsonObject { put("p_id", id); put("p_status", status); put("p_answer", answer) }) }
    suspend fun picture(path: String): ByteArray = photos.downloadAuthenticated(path)
    suspend fun delete(p: Problem) { if (p.files.isNotEmpty()) photos.delete(p.files); db.rpc("delete_problem", buildJsonObject { put("p_id", p.id) }) }
    /** Before an account or profile is deleted. */
    suspend fun deleteMine(profileId: String) { val all = photos.list(profileId).map { "$profileId/${it.name}" }; if (all.isNotEmpty()) photos.delete(all) }
}
