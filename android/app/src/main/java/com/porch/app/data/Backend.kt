package com.porch.app.data

import com.porch.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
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
            install(Auth) {
                // Implicit flow: an email link works whether it is opened in the app or
                // on the website, which is what people expect.
                flowType = FlowType.IMPLICIT
                scheme = AUTH_SCHEME
                host = AUTH_HOST
                // Renew the sign-in only while Porch is open on screen. A notification that
                // wakes the app in the background must not renew it: Android may stop the app
                // halfway, and a half-finished renewal signs the phone out.
                alwaysAutoRefresh = false
                enableLifecycleCallbacks = true
                autoLoadFromStorage = true
                sessionManager = DurableSessionManager(com.porch.app.PorchApp.instance)
            }
            install(Postgrest)
            install(Storage)
            install(Realtime)
        }
    }
}
