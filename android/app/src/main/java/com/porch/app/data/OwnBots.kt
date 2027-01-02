package com.porch.app.data

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class BotFace(
    val id: String = "", val username: String = "", @SerialName("display_name") val name: String = "",
    @SerialName("avatar_url") val avatar: String? = null, @SerialName("cover_url") val cover: String? = null, val bio: String? = null,
)

/** A bot of yours. The key itself is never here: the server keeps only a print of it. */
@Serializable
data class OwnBot(
    @SerialName("profile_id") val id: String,
    @SerialName("can_post") val canPost: String = "no", @SerialName("can_read") val canRead: String = "no",
    @SerialName("paused_at") val pausedAt: String? = null, @SerialName("paused_until") val pausedUntil: String? = null, @SerialName("pause_reason") val pauseReason: String = "",
    val profile: BotFace? = null,
) {
    fun paused(now: java.time.Instant = java.time.Instant.now()) = pausedAt != null && (pausedUntil == null || parseInstant(pausedUntil)?.isAfter(now) == true)
}

@Serializable
data class BotKey(val username: String = "", val key: String)

/** Your own bots; the website does the same in SettingsMore.jsx. */
object OwnBots {
    private val db get() = Backend.client.postgrest
    private val NAME = Regex("([a-z0-9][a-z0-9._-]{0,16})?bot")
    fun goodName(u: String) = NAME.matches(u) && !Regex("[._-]{2}").containsMatchIn(u)

    suspend fun mine(account: String): List<OwnBot> =
        db.from("bots").select(Columns.raw("profile_id, can_post, can_read, paused_at, paused_until, pause_reason, profile:profiles(id, username, display_name, avatar_url, cover_url, bio)")) {
            filter { eq("owner_id", account) }
            order("created_at", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
        }.decodeList<OwnBot>().filter { it.profile != null }

    /** How many more you may make; null when it can't be known, then the server decides. */
    suspend fun room(): Int? = attempt { db.rpc("my_bot_room").decodeAs<Int>() }.getOrNull()

    suspend fun create(username: String, name: String): BotKey =
        db.rpc("create_bot", buildJsonObject { put("p_username", username); put("p_display_name", name) }).decodeAs<BotKey>().copy(username = username)
    suspend fun newKey(b: OwnBot): BotKey = BotKey(b.profile?.username.orEmpty(), db.rpc("new_bot_secret", buildJsonObject { put("p_bot", b.id) }).decodeAs<String>())
    /** [what]: "post" on its profile, or "read" the public feed. */
    suspend fun askFor(id: String, what: String, note: String) { db.rpc("request_bot_access", buildJsonObject { put("p_bot", id); put("p_what", what); put("p_note", note) }) }
    /** Which of your own apps this bot may use (update 206): notes, tasks, calendar, wallet. Null when Porch can't say. */
    suspend fun apps(id: String): Set<String>? = attempt { db.rpc("my_bot_apps", buildJsonObject { put("p_bot", id) }).decodeAs<List<String>>().toSet() }.getOrNull()
    suspend fun letUse(id: String, app: String, on: Boolean) { db.rpc("set_bot_app", buildJsonObject { put("p_bot", id); put("p_app", app); put("p_on", on) }) }
    suspend fun delete(id: String) { db.rpc("delete_bot", buildJsonObject { put("p_bot", id) }) }

    suspend fun upload(id: String, picture: ByteArray): String {
        val path = "$id/${java.util.UUID.randomUUID()}.jpg"
        FileHost.upload("bot-avatars", path, picture, "image/jpeg")
        return Backend.client.storage.from("bot-avatars").publicUrl(path)
    }

    /** A picture that is null stays as it is. */
    suspend fun save(id: String, name: String, bio: String, avatar: String?, cover: String?) {
        db.rpc("save_bot_profile_media", buildJsonObject { put("p_bot", id); put("p_display_name", name); put("p_bio", bio); put("p_avatar_url", avatar); put("p_cover_url", cover) })
    }

    fun problem(e: Throwable): String = e.message.orEmpty().let { m ->
        when {
            "limit" in m && "bad_username" !in m -> "You already have as many bots as you can have."
            "bad_username" in m -> "The username must end in \"bot\", like weather_bot."
            Errors.usernameLength(m) != null -> Errors.usernameLength(m).orEmpty()
            "username_reserved" in m -> "That username isn't available. Please pick another."
            "taken" in m -> "That username is taken."
            else -> Errors.message(e)
        }
    }
}
