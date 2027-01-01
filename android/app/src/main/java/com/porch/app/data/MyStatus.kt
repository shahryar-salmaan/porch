package com.porch.app.data

import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/** Your own status. The server is what keeps "Do not disturb" quiet (database update 175); here is only when it ends. */
object MyStatus {
    /** When "Do not disturb" ends by itself; null: when you turn it off. Only you know this. */
    val until = MutableStateFlow<Instant?>(null)

    @Serializable private data class Row(@SerialName("quiet_until") val until: String? = null)

    suspend fun load(me: String) {
        val row = Backend.client.from("notification_prefs").select(Columns.raw("quiet_until")) { filter { eq("profile_id", me) } }.decodeList<Row>().firstOrNull()
        until.value = row?.until?.let(::parseInstant)
    }

    /** Tells the server; a pretend one in the tests. */
    internal var send: suspend (String, Instant?) -> Unit = { s, e -> Backend.client.postgrest.rpc("set_status", buildJsonObject { put("p_status", s); if (e != null) put("p_until", e.toString()) }) }

    internal var news: () -> Unit = { AppState.reload(); AppState.checkActive() }

    /**
     * Goes on when the screen that asked goes away: the line in the chats goes away with the very tap on "Turn off", which
     * stopped its own request, and "Do not disturb" came back every time (1 Jan 2027).
     */
    suspend fun set(status: String, end: Instant? = null) = withContext(NonCancellable) {
        // shown at once, and put back if the server says no
        val before = AppState.me?.active?.status; val endBefore = until.value
        AppState.showStatus(status); until.value = end.takeIf { status == "dnd" }
        try { send(status, end) }
        catch (t: Throwable) { if (before != null) AppState.showStatus(before); until.value = endBefore; throw t }
        news()
    }

    /** Is it over by now? Then the status goes back to normal. */
    fun over(p: Profile, end: Instant?, now: Instant = Instant.now()) = p.status == "dnd" && end != null && end <= now

    /** The next eight o'clock in the morning. */
    fun morning(now: ZonedDateTime): ZonedDateTime = now.with(LocalTime.of(8, 0)).let { if (it <= now) it.plusDays(1) else it }
}
