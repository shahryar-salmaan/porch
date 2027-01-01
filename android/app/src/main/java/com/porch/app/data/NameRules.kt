package com.porch.app.data

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How often a name and a username can be changed, and from when again (database update 155). The database decides; this only says so before. */
@Serializable
data class NameRules(
    @SerialName("username_days") val usernameDays: Int = 0, @SerialName("name_times") val nameTimes: Int = 0, @SerialName("name_days") val nameDays: Int = 0,
    @SerialName("username_from") val usernameFrom: String? = null, @SerialName("name_from") val nameFrom: String? = null,
) {
    fun usernameWait(today: LocalDate = LocalDate.now()): String? = usernameFrom?.let { "You can change your username again ${on(it, today)}." }
    fun nameWait(today: LocalDate = LocalDate.now()): String? = nameFrom?.let { "You can change your name again ${on(it, today)}." }
    /** Said before the change, so nobody is surprised after it. */
    val usernameNote: String get() = if (usernameDays > 0) "After a change, you can change it again in ${days(usernameDays)}." else ""
    val nameNote: String get() = if (nameTimes > 0) "You can change it ${if (nameTimes == 1) "once" else "$nameTimes times"} in ${days(nameDays)}." else ""

    companion object {
        private fun days(n: Int) = if (n == 1) "1 day" else "$n days"
        /** The day after, when it is free only later that day. */
        internal fun on(at: String, today: LocalDate): String {
            val d = parseInstant(at)?.atZone(ZoneId.systemDefault())?.toLocalDate() ?: return "later"
            if (d <= today) return "later today"
            return "on " + d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
        }
        suspend fun mine(): NameRules = Backend.client.postgrest.rpc("my_name_rules").decodeAs()
    }
}

/** A username nobody can take. [anywhere]: also in the middle of a longer one. */
@Serializable
data class ReservedWord(val word: String, val anywhere: Boolean = false, @SerialName("used_by") val usedBy: List<String> = emptyList())

object ReservedWords {
    /** As the database keeps them: small letters and numbers only. */
    fun clean(s: String) = s.lowercase(Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' }.take(20)
    suspend fun all(): List<ReservedWord> = Backend.client.postgrest.rpc("reserved_words").decodeList()
    suspend fun set(word: String, on: Boolean, anywhere: Boolean = false) {
        Backend.client.postgrest.rpc("set_reserved_word", buildJsonObject { put("p_word", word); put("p_on", on); put("p_anywhere", anywhere) })
    }
}
