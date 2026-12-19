package com.porch.app.data

import com.porch.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import kotlinx.serialization.json.Json

/**
 * The one connection to Porch's Supabase backend (the same database as the website).
 * Only the public "anon" key is built into the app; every rule about who may
 * see or change what is enforced by the database itself.
 */
object Backend {
    val isConfigured: Boolean = BuildConfig.SUPABASE_URL.startsWith("https://") && BuildConfig.SUPABASE_ANON_KEY.isNotBlank()

    /** Links in sign-up and password emails open the app through this address. */
    const val AUTH_SCHEME = "porch"
    const val AUTH_HOST = "login"
    const val AUTH_REDIRECT = "$AUTH_SCHEME://$AUTH_HOST"

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
    }

    val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL.ifBlank { "https://not-configured.supabase.co" },
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY.ifBlank { "missing" },
        ) {
            defaultSerializer = io.github.jan.supabase.serializer.KotlinXSerializer(json)
            // The library gives up after 10 seconds by default: too short for a photo upload on
            // mobile data, which then failed as "No internet connection" (Edit profile, Dec 2026).
            requestTimeout = kotlin.time.Duration.parse("45s")
            install(Auth) {
                // Implicit flow: an email link works whether it is opened in the app or
                // on the website, which is what people expect.
                flowType = FlowType.IMPLICIT
                scheme = AUTH_SCHEME
                host = AUTH_HOST
                // Load and renew the sign-in while Porch is on screen (the library's normal setup).
                // Do NOT turn alwaysAutoRefresh off: with lifecycle callbacks on, the library
                // only finishes starting when it is on, and the app then waits on the splash
                // screen forever (build 40 to 43). Sign-outs are prevented by DurableSessionManager,
                // which saves each renewed sign-in straight away.
                alwaysAutoRefresh = true
                enableLifecycleCallbacks = true
                autoLoadFromStorage = true
                sessionManager = DurableSessionManager(com.porch.app.PorchApp.instance)
            }
            install(Postgrest)
            install(Storage)
            install(Realtime)
        }
    }

    /**
     * Makes sure the saved sign-in is loaded, without waiting forever. The library loads it
     * when Porch comes on screen; a notification reply or a background job may run while
     * Porch is not on screen, so after a short wait load it from storage directly.
     * Returns true when someone is signed in.
     */
    suspend fun ensureSession(waitMillis: Long = 3000): Boolean {
        val auth = client.auth
        kotlinx.coroutines.withTimeoutOrNull(waitMillis) { auth.awaitInitialization() }
        if (auth.currentSessionOrNull() == null) runCatching { auth.loadFromStorage(autoRefresh = false) }
        val s = auth.currentSessionOrNull() ?: return false
        if (s.expiresAt.toEpochMilliseconds() < System.currentTimeMillis() + 60_000) runCatching { auth.refreshCurrentSession() }
        return auth.currentSessionOrNull() != null
    }
}
