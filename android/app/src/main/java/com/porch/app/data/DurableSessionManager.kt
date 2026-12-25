package com.porch.app.data

import android.content.Context
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Keeps the sign-in on the phone, and writes it to storage straight away.
 *
 * Each time the sign-in is renewed, the server hands out a new key and retires the old one.
 * The library's default storage saves the new key a moment later; if Android stops the app
 * in that moment (it often does when a notification woke it), the phone keeps only the
 * retired key and is signed out next time. Writing synchronously closes that gap.
 */
class DurableSessionManager(context: Context) : SessionManager {
    private val prefs = context.applicationContext.getSharedPreferences("porch_session", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    // Where earlier versions of the app kept it: read once so nobody is signed out by this change.
    private val previous by lazy { SettingsSessionManager() }

    override suspend fun saveSession(session: UserSession) = withContext(Dispatchers.IO) {
        prefs.edit().putString(KEY, json.encodeToString(UserSession.serializer(), session)).commit()
        Unit
    }

    /** Throws when there is no saved sign-in (the library expects that). */
    override suspend fun loadSession(): UserSession = withContext(Dispatchers.IO) {
        prefs.getString(KEY, null)?.let { text ->
            runCatching { json.decodeFromString(UserSession.serializer(), text) }.getOrNull()?.let { return@withContext it }
        }
        val old = runCatching { previous.loadSessionOrNull() }.getOrNull() ?: throw io.github.jan.supabase.auth.exception.NoSessionFoundException()
        saveSession(old)
        runCatching { previous.deleteSession() }
        old
    }

    /** What is saved now, without waiting for the library to load it. */
    fun saved(): UserSession? = prefs.getString(KEY, null)?.let { text -> runCatching { json.decodeFromString(UserSession.serializer(), text) }.getOrNull() }

    override suspend fun deleteSession() = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY).commit()
        runCatching { previous.deleteSession() }
        Unit
    }

    private companion object { const val KEY = "session" }
}
