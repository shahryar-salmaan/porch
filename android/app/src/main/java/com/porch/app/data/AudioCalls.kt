package com.porch.app.data

import com.porch.app.BuildConfig
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID

object AudioCalls {
    private val db get() = Backend.client.postgrest

    suspend fun start(chatId: String, people: List<String>): String =
        db.rpc("start_audio_call", buildJsonObject {
            put("p_chat", chatId)
            putJsonArray("p_people") { people.forEach { add(it) } }
        }).data.trim('"')

    suspend fun incoming(): String? =
        db.rpc("incoming_audio_call").data.trim('"').takeIf(::validId)

    suspend fun state(callId: String, descriptions: Boolean = false): JsonElement =
        Backend.json.parseToJsonElement(db.rpc("audio_call_state", buildJsonObject {
            put("p_call", callId)
            put("p_descriptions", descriptions)
        }).data)

    suspend fun action(callId: String, action: String, peer: String? = null, description: String? = null) {
        db.rpc("audio_call_action", buildJsonObject {
            put("p_call", callId)
            put("p_action", action)
            peer?.let { put("p_peer", it) }
            description?.let { put("p_description", it) }
        })
    }

    suspend fun invite(callId: String, friend: String) {
        db.rpc("invite_audio_friend", buildJsonObject { put("p_call", callId); put("p_friend", friend) })
    }

    /** Keep the Supabase token in Kotlin. Only the short-lived ICE config enters the local WebView. */
    suspend fun ice(callId: String): JsonElement = withContext(Dispatchers.IO) {
        val token = Backend.client.auth.currentSessionOrNull()?.accessToken ?: error("relay-unavailable")
        val endpoint = URI.create("${BuildConfig.SUPABASE_URL.trimEnd('/')}/functions/v1/call-ice")
        check(endpoint.scheme == "https")
        val connection = endpoint.toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 6000
            connection.readTimeout = 6000
            connection.requestMethod = "POST"
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
            connection.setRequestProperty("Content-Type", "application/json")
            connection.doOutput = true
            connection.outputStream.use { it.write(buildJsonObject { put("callId", callId) }.toString().toByteArray()) }
            when (connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { Backend.json.parseToJsonElement(it.readText()) }
                404 -> buildJsonObject {} // A direct connection is still possible on reachable networks.
                else -> error("relay-unavailable")
            }
        } finally {
            connection.disconnect()
        }
    }

    fun validId(value: String) = runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)
}
