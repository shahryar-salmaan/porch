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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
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

    @OptIn(io.github.jan.supabase.annotations.SupabaseInternal::class)   // httpConfig: the only way to add our own step to every request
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
            httpConfig {
                install(readOnlyView)
                install(serverPace)
                install(signedInRequests(BuildConfig.SUPABASE_ANON_KEY, signedIn = { AppState.me != null }) {
                    ensureSession()
                    client.auth.currentSessionOrNull()?.accessToken
                })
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
        fun soonOver() = auth.currentSessionOrNull().let { it == null || it.expiresAt.toEpochMilliseconds() < System.currentTimeMillis() + 60_000 }
        // One at a time: several screens wake up together, and renewing the same sign-in twice at once is refused.
        if (soonOver()) renewing.withLock {
            if (auth.currentSessionOrNull() == null) runCatching { auth.loadFromStorage(autoRefresh = false) }
            if (auth.currentSessionOrNull() != null && soonOver()) runCatching { auth.refreshCurrentSession() }
        }
        return auth.currentSessionOrNull() != null
    }
    private val renewing = kotlinx.coroutines.sync.Mutex()
}

/**
 * Back in the app after a while, screens refresh before the saved sign-in is ready again. The library
 * then asks as "nobody", which the database refuses (about 1,900 times a day in Dec 2026) and the screen
 * stays old. So a request about to go out like that waits for the sign-in ([token]) first.
 */
internal fun signedInRequests(anonKey: String, signedIn: () -> Boolean, token: suspend () -> String?) =
    io.ktor.client.plugins.api.createClientPlugin("PorchSignedInRequests") {
        onRequest { request, _ ->
            val name = io.ktor.http.HttpHeaders.Authorization
            if (!signedIn() || !asksAsNobody(request.url.build().encodedPath, request.headers[name], anonKey)) return@onRequest
            // still no sign-in (no internet to renew it): the same as being offline, not a refusal
            request.headers[name] = "Bearer " + (token() ?: throw java.io.IOException("The sign-in isn't ready yet"))
        }
    }

/**
 * Whether Porch's server is slow right now, for the small note at the top of the screen: something has waited
 * 8 seconds for an answer. It goes away with the next quick one. (On 23 Dec 2026 the server froze for five
 * minutes, and all the app showed was loading, or "No internet".)
 */
object ServerPace {
    private const val SLOW_MS = 8_000L
    private const val QUICK_MS = 3_000L
    private val _slow = kotlinx.coroutines.flow.MutableStateFlow(false)
    val slow: kotlinx.coroutines.flow.StateFlow<Boolean> = _slow

    internal suspend fun <T> watch(slowAfter: Long = SLOW_MS, quick: Long = QUICK_MS, block: suspend () -> T): T = kotlinx.coroutines.coroutineScope {
        val start = System.nanoTime()
        val late = launch { kotlinx.coroutines.delay(slowAfter); _slow.value = true }
        try { block().also { if (System.nanoTime() - start < quick * 1_000_000) _slow.value = false } } finally { late.cancel() }
    }
}

/** Times database requests only: photos and voice messages may take long on any server. */
internal val serverPace = io.ktor.client.plugins.api.createClientPlugin("PorchServerPace") {
    on(io.ktor.client.plugins.api.Send) { request ->
        if (request.url.build().encodedPath.startsWith("/rest/v1/")) ServerPace.watch { proceed(request) } else proceed(request)
    }
}

/** A database or file request carrying only the app's public key, not a person's sign-in. */
internal fun asksAsNobody(path: String, authorization: String?, anonKey: String): Boolean =
    (path.startsWith("/rest/v1/") || path.startsWith("/storage/v1/")) &&
        (authorization == null || authorization.removePrefix("Bearer ").trim() == anonKey)
