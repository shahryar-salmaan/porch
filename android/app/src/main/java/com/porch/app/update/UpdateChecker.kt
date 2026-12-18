package com.porch.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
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

    /** Opens the download in the browser (used only if the in-app download fails). */
    fun openDownload(context: Context, info: UpdateInfo) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Downloads the new APK into the app's own cache, reporting progress from 0 to 1.
     * If the update file gives a fingerprint (sha256), the download must match it.
     */
    suspend fun download(context: Context, info: UpdateInfo, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only ever keep one
        val label = info.versionName.filter { it.isLetterOrDigit() || it == '.' || it == '-' }.ifBlank { "${info.versionCode}" }
        val file = File(dir, "Porch-$label.apk")
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode != 200) error("download returned ${conn.responseCode}")
            // Redirects must stay on https.
            if (conn.url.protocol != "https") error("insecure download")
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (info.sha256.isNotBlank() && !sha.equals(info.sha256, ignoreCase = true)) {
                file.delete()
                error("download did not match its fingerprint")
            }
            file
        } finally {
            conn.disconnect()
        }
    }

    /** Android asks once whether Porch may install updates. */
    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Hands the downloaded file to Android's installer, which asks the person to confirm. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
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
