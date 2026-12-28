package com.porch.app.data

import com.porch.app.BuildConfig
import io.github.jan.supabase.auth.auth
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SignupPolicy(val required: Boolean, val branded: Boolean) {
    companion object {
        suspend fun googleAvailable(): Boolean = try {
            request("/auth/v1/settings").getJSONObject("external").optBoolean("google")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false // Email sign-in is always available.
        }

        suspend fun runAction(action: String): SignupPolicy {
            check(!ViewAs.on && Backend.ensureSession())
            val token = Backend.client.auth.currentSessionOrNull()?.accessToken ?: error("account_expired")
            val result = request("/functions/v1/signup-policy", action, token)
            return SignupPolicy(result.getBoolean("required"), result.getBoolean("branded"))
        }

        private suspend fun request(path: String, action: String? = null, token: String? = null) = withContext(Dispatchers.IO) {
            val conn = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 8000
                conn.readTimeout = if (action == null) 8000 else 35000
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                if (action != null && token != null) {
                    conn.requestMethod = "POST"
                    conn.setRequestProperty("Authorization", "Bearer $token")
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.doOutput = true
                    conn.outputStream.use { it.write(JSONObject().put("action", action).toString().toByteArray()) }
                }
                check(conn.responseCode == 200)
                JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            } finally {
                conn.disconnect()
            }
        }
    }
}
