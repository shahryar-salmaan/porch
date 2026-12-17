package com.porch.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.porch.app.BuildConfig
import com.porch.app.PorchApp
import com.porch.app.notify.Notifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * The public file that describes the newest APK, e.g.
 * {"versionCode": 1234567, "versionName": "2.0.0", "notes": "…", "apkUrl": "https://…/porch.apk"}
 * Its address is UPDATE_MANIFEST_URL (set when the app is built).
 */
@Serializable
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String = "",
    val notes: String = "",
    val apkUrl: String = "",
    val publishedAt: String = "",
    @SerialName("sha256") val sha256: String = "",
)

object UpdateChecker {
    private val json = Json { ignoreUnknownKeys = true }

    val configured get() = BuildConfig.UPDATE_MANIFEST_URL.startsWith("https://")

    /**
     * Returns the newer version if there is one, null if this is the newest.
     * Throws if the update file can't be read (the app keeps working normally).
     */
    suspend fun check(): UpdateInfo? = withContext(Dispatchers.IO) {
        if (!configured) return@withContext null
        val conn = URL(BuildConfig.UPDATE_MANIFEST_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (conn.responseCode != 200) error("update check returned ${conn.responseCode}")
            val info = json.decodeFromString<UpdateInfo>(conn.inputStream.bufferedReader().use { it.readText() }.take(100_000))
            // Only ever send people to a secure (https) download.
            if (!info.apkUrl.startsWith("https://")) error("update file has no secure download link")
            PorchApp.settings.setLastUpdateCheck(System.currentTimeMillis())
            if (info.versionCode > BuildConfig.VERSION_CODE) info else null
        } finally {
            conn.disconnect()
        }
    }

    /** Opens the download in the browser. Android then asks the person before installing. */
    fun openDownload(context: Context, info: UpdateInfo) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Checks about once a day in the background and shows a notification if there's a new version. */
    fun schedule(context: Context) {
        if (!configured) return
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("porch-update-check", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            UpdateChecker.check()?.let { Notifier.showUpdate(applicationContext, it.versionName.ifBlank { "${it.versionCode}" }) }
            Result.success()
        } catch (t: Throwable) {
            Log.i("Porch", "update check failed: ${t.message}")
            Result.success() // try again tomorrow; never bother the person about it
        }
    }
}
