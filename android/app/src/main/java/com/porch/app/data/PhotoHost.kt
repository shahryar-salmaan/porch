package com.porch.app.data

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import com.porch.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Public photos come from Porch's helper at Cloudflare (cloudflare/photos.js) instead of Supabase, which has a small
 * monthly limit on traffic. Addresses in the database stay Supabase's; if the helper doesn't answer, the photo comes
 * from Supabase as before. The website does the same in src/lib/photoHost.js.
 */
object PhotoHost : Interceptor {
    private val host = BuildConfig.PHOTOS_URL.trimEnd('/')
    private val home = BuildConfig.SUPABASE_URL.trimEnd('/') + "/storage/v1/object/public/"
    @Volatile private var troubles = 0
    @Volatile private var restUntil = 0L

    /** This photo's address at the helper, or null when it doesn't have it. */
    fun fast(url: String, host: String = this.host, home: String = this.home): String? {
        if (host.isBlank() || !url.startsWith(home)) return null
        val path = url.removePrefix(home).substringBefore('?')
        return if (path.startsWith("photos/") || path.startsWith("bot-avatars/")) "$host/$path" else null
    }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val near = fast(url)?.takeIf { System.currentTimeMillis() >= restUntil } ?: return chain.proceed()
        // kept on the phone under its usual address, so photos it already has aren't downloaded again
        val asked = chain.request.newBuilder().data(near).diskCacheKey(chain.request.diskCacheKey ?: url).build()
        val result = chain.withRequest(asked).proceed()
        if (result !is ErrorResult) { troubles = 0; return result }
        val second = chain.proceed()
        // it works at Supabase but not at the helper: after three of those, leave the helper alone for ten minutes
        if (second !is ErrorResult && ++troubles >= 3) { troubles = 0; restUntil = System.currentTimeMillis() + 600_000 }
        return second
    }

    /** These photos were deleted: the helper looks again and drops its copies. */
    suspend fun forget(paths: List<String>) {
        if (host.isBlank()) return
        withContext(Dispatchers.IO) {
            for (some in paths.chunked(40)) runCatching {
                val conn = URL("$host/forget").openConnection() as HttpURLConnection
                conn.connectTimeout = 5_000; conn.readTimeout = 10_000
                conn.requestMethod = "POST"; conn.doOutput = true
                conn.outputStream.use { it.write(JsonArray(some.map(::JsonPrimitive)).toString().toByteArray()) }
                conn.responseCode
                conn.disconnect()
            }
        }
    }
}
