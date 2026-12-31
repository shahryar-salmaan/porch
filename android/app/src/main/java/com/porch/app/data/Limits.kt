package com.porch.app.data

import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What someone wrote to have a decision looked at again, and what came of it. [status]: open, accepted or declined. */
@Serializable
data class Appeal(val body: String = "", val status: String = "open", val answer: String = "", @SerialName("created_at") val createdAt: String? = null)

/** Something that holds for your account now (178): a "ban", a "suspension", or a "limit" on some things. [profile]: the limited one. */
@Serializable
data class Limit(
    val kind: String, val profile: String? = null, val messages: Boolean = false, val comments: Boolean = false, val posts: Boolean = false,
    val until: String? = null, val why: String = "", val appeal: Appeal? = null,
) {
    val title get() = when (kind) { "ban" -> "Your account is banned"; "suspension" -> "Your account is suspended"; else -> "You can't ${things(messages, comments, posts)}" }
    fun asBan() = if (kind == "limit") null else BanInfo(why, until)
}

/** One appeal as staff see it. */
@Serializable
data class StaffAppeal(
    val id: Long, val kind: String, val about: About = About(), val body: String, val status: String = "open", val answer: String = "",
    @SerialName("created_at") val createdAt: String, @SerialName("profile_id") val profileId: String, val username: String, val name: String, val avatar: String? = null,
    @SerialName("answered_by") val answeredBy: String? = null, @SerialName("can_answer") val canAnswer: Boolean = false,
) {
    @Serializable data class About(val messages: Boolean = false, val comments: Boolean = false, val posts: Boolean = false, val until: String? = null, val why: String = "")
    val what get() = when (kind) { "ban" -> "Banned"; "suspension" -> "Suspended"; else -> "Can't ${things(about.messages, about.comments, about.posts)}" }
}

/** The limits staff set on one person now. */
@Serializable
data class Restriction(@SerialName("no_messages") val messages: Boolean = false, @SerialName("no_comments") val comments: Boolean = false, @SerialName("no_posts") val posts: Boolean = false,
    val until: String? = null, val told: String = "") {
    val on get() = (messages || comments || posts) && (until == null || (parseInstant(until)?.isAfter(java.time.Instant.now()) ?: true))
}

/** "send messages, comment or post"; src/lib/limits.js says the same. */
fun things(messages: Boolean, comments: Boolean, posts: Boolean): String {
    val w = listOfNotNull("send messages".takeIf { messages }, "comment".takeIf { comments }, "post".takeIf { posts })
    return if (w.size < 2) w.joinToString() else w.dropLast(1).joinToString(", ") + " or " + w.last()
}

/** The database says which rule stopped it: 'policy "restricted: no messages"'. Null when it was something else. */
fun limitStopped(message: String): String? {
    val what = Regex("restricted: no (messages|comments|posts|reposts|stories)").find(message)?.groupValues?.get(1) ?: return null
    return "You can't ${when (what) { "messages" -> "send messages"; "comments" -> "comment"; else -> "post" }} for now. See why at the top of Home."
}

object Limits {
    private val db get() = Backend.client.postgrest
    /** Account id, and what holds for it. */
    val now = MutableStateFlow<Pair<String, List<Limit>>?>(null)

    suspend fun mine(): List<Limit> = db.rpc("my_limits").decodeAs()
    suspend fun appeal(l: Limit, body: String) { db.rpc("send_appeal", buildJsonObject { put("p_profile", l.profile); put("p_body", body) }) }
    suspend fun of(profile: String): Restriction? = db.from("restrictions").select { filter { eq("profile_id", profile) } }.decodeList<Restriction>().firstOrNull()?.takeIf { it.on }
    /** [days]: null for "until lifted". Nothing limited lifts it. */
    suspend fun set(profile: String, r: Restriction, days: Int?) {
        db.rpc("limit_person", buildJsonObject {
            put("p_profile", profile); put("p_messages", r.messages); put("p_comments", r.comments); put("p_posts", r.posts); put("p_days", days); put("p_reason", r.told)
        })
    }
    suspend fun forStaff(done: Boolean, before: Long? = null): List<StaffAppeal> = db.rpc("staff_appeals", buildJsonObject { put("p_done", done); put("p_before", before) }).decodeAs()
    suspend fun answer(id: Long, accept: Boolean, words: String) { db.rpc("answer_appeal", buildJsonObject { put("p_id", id); put("p_accept", accept); put("p_answer", words) }) }
}
