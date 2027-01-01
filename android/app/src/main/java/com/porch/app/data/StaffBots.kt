package com.porch.app.data

import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One bot as staff see it: how much it does, never what it reads or writes in chats. */
@Serializable
data class StaffBot(
    val id: String, val username: String, val name: String = "", val avatar: String? = null, val maker: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("can_post") val canPost: String = "no", @SerialName("can_read") val canRead: String = "no", val note: String = "",
    val running: Boolean = false, val paused: Boolean = false,
    @SerialName("paused_by_itself") val pausedByItself: Boolean = false, @SerialName("paused_until") val pausedUntil: String? = null, @SerialName("pause_reason") val pauseReason: String = "",
    val chats: Int = 0, val reports: Int = 0, val blocks: Int = 0, @SerialName("full_minutes") val fullMinutes: Int = 0,
    val today: Map<String, Int> = emptyMap(), val week: Map<String, Int> = emptyMap(), val look: Boolean = false,
    /** Helps the staff (update 203); only the owner's own bots can. */
    val staff: Boolean = false, @SerialName("may_be_staff") val mayBeStaff: Boolean = false,
)

@Serializable
data class BotsNow(
    val on: Boolean = true, val strikes: Int = 0, val running: Int = 0, val paused: Int = 0,
    @SerialName("messages_today") val messagesToday: Int = 0, val bots: List<StaffBot> = emptyList(),
)

/** Watching over bots (database update 152); the website does the same in BotsAdmin.jsx. */
object StaffBots {
    private val db get() = Backend.client.postgrest

    suspend fun load(): BotsNow = db.rpc("staff_bots").decodeAs()
    /** [hours] null: until staff let it go on. */
    suspend fun pause(id: String, hours: Int?, reason: String) { db.rpc("staff_pause_bot", buildJsonObject { put("p_bot", id); put("p_hours", hours); put("p_reason", reason) }) }
    suspend fun resume(id: String) { db.rpc("staff_resume_bot", buildJsonObject { put("p_bot", id) }) }
    suspend fun staff(id: String, on: Boolean) { db.rpc("set_bot_staff", buildJsonObject { put("p_bot", id); put("p_on", on) }) }
    suspend fun allow(id: String, what: String, yes: Boolean) { db.rpc("review_bot_access", buildJsonObject { put("p_bot", id); put("p_what", what); put("p_approve", yes) }) }
}
