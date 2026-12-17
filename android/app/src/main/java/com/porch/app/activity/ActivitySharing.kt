package com.porch.app.activity

import com.porch.app.BuildConfig
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.porch.app.PorchApp
import com.porch.app.data.Backend
import com.porch.app.data.Repo
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * EXPERIMENTAL activity sharing ("Listening to …", "Playing …").
 *
 * Privacy rules this follows:
 *  - Off by default. Nothing is read until the person turns it on AND grants Android's permission.
 *  - Only apps the person ticks are ever shared.
 *  - Only a short line is sent: kind, app name, and for music the song title and artist.
 *    Notification text, messages, screen contents and audio are never read or sent.
 *  - What is shared expires on the server after 15 minutes.
 *  - Usage access tells us which app is open, NOT what is playing in it. Song titles only
 *    come from the music player's media controls (through notification access).
 */
object ActivitySharing {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var lastSent: String? = null

    data class Preview(val kind: String, val app: String, val title: String = "", val artist: String = "")

    fun hasNotificationAccess(context: Context) =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun notificationAccessIntent() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    fun usageAccessIntent() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    fun appLabel(context: Context, pkg: String): String =
        runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    fun isGame(context: Context, pkg: String): Boolean = runCatching {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        if (Build.VERSION.SDK_INT >= 26) info.category == ApplicationInfo.CATEGORY_GAME
        else @Suppress("DEPRECATION") (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
    }.getOrDefault(false)

    /** Apps with a home-screen icon, for the allow list. */
    fun launchableApps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { it to appLabel(context, it) }
            .sortedBy { it.second.lowercase() }
    }

    /** What would be shared right now (shown in Settings before anything is sent). */
    suspend fun preview(context: Context): Preview? {
        val s = PorchApp.settings.current()
        if (s.activityMedia && hasNotificationAccess(context)) nowPlaying(context, s.activityAllowed)?.let { return it }
        if ((s.activityApps || s.activityGames) && hasUsageAccess(context)) currentApp(context, s.activityAllowed, s.activityApps, s.activityGames)?.let { return it }
        return null
    }

    fun nowPlaying(context: Context, allowed: Set<String>): Preview? {
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return null
        val sessions = runCatching { msm.getActiveSessions(ComponentName(context, MediaListener::class.java)) }.getOrDefault(emptyList())
        val playing = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING && it.packageName in allowed } ?: return null
        return previewOf(context, playing)
    }

    fun previewOf(context: Context, c: MediaController): Preview? {
        val md = c.metadata ?: return null
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        if (title.isBlank()) return null
        val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
        return Preview("music", appLabel(context, c.packageName), title, artist)
    }

    /** The allowed app most recently in the foreground during the last 15 minutes. */
    fun currentApp(context: Context, allowed: Set<String>, apps: Boolean, games: Boolean): Preview? {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - 15 * 60_000, end)
        val e = UsageEvents.Event()
        var lastPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) lastPkg = e.packageName
        }
        val pkg = lastPkg?.takeIf { it in allowed } ?: return null
        val game = isGame(context, pkg)
        if (game && !games) return null
        if (!game && !apps) return null
        return Preview(if (game) "game" else "app", appLabel(context, pkg))
    }

    /** Sends a preview (or clears it), only if sharing is fully turned on. */
    fun report(context: Context, p: Preview?) {
        if (!BuildConfig.ACTIVITY_SHARING) return
        scope.launch {
            try {
                val s = PorchApp.settings.current()
                if (!s.activityEnabled || s.activityProfile.isBlank()) return@launch
                Backend.client.auth.awaitInitialization()
                if (Repo.accountId() == null) return@launch
                val key = p?.let { "${it.kind}|${it.app}|${it.title}|${it.artist}" }
                if (key == lastSent) return@launch
                if (p == null) Repo.clearSharedActivity(s.activityProfile)
                else Repo.setSharedActivity(s.activityProfile, p.kind, p.app, p.title, p.artist)
                lastSent = key
            } catch (t: Throwable) {
                Log.i("Porch", "activity sharing skipped: ${t.message}")
            }
        }
    }

    fun forgetLastSent() { lastSent = null }

    /** Starts or stops the background check of the open app (every 15 minutes, Android's minimum). */
    fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (on && BuildConfig.ACTIVITY_SHARING) wm.enqueueUniquePeriodicWork("porch-activity", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<AppUsageWorker>(15, TimeUnit.MINUTES).build())
        else wm.cancelUniqueWork("porch-activity")
    }
}

/**
 * Android only gives media controls to apps with notification access, so this
 * service exists for that. It IGNORES every notification: it never reads their text.
 */
class MediaListener : NotificationListenerService() {
    private var msm: MediaSessionManager? = null
    private val controllers = mutableListOf<MediaController>()
    private val callbacks = mutableMapOf<MediaController, MediaController.Callback>()

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list.orEmpty()) }

    override fun onListenerConnected() {
        msm = getSystemService(MediaSessionManager::class.java)
        runCatching {
            msm?.addOnActiveSessionsChangedListener(sessionsChanged, ComponentName(this, MediaListener::class.java))
            watch(msm?.getActiveSessions(ComponentName(this, MediaListener::class.java)).orEmpty())
        }
    }

    override fun onListenerDisconnected() {
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessionsChanged) }
        unwatch()
    }

    private fun unwatch() {
        callbacks.forEach { (c, cb) -> c.unregisterCallback(cb) }
        callbacks.clear(); controllers.clear()
    }

    private fun watch(list: List<MediaController>) {
        unwatch()
        list.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = update()
                override fun onMetadataChanged(metadata: MediaMetadata?) = update()
            }
            c.registerCallback(cb)
            callbacks[c] = cb; controllers.add(c)
        }
        update()
    }

    private fun update() {
        val ctx = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val s = PorchApp.settings.current()
            if (!s.activityEnabled || !s.activityMedia) return@launch
            val playing = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING && it.packageName in s.activityAllowed }
            ActivitySharing.report(ctx, playing?.let { ActivitySharing.previewOf(ctx, it) })
        }
    }
}

/** Every 15 minutes: which allowed app or game is open (app name only). */
class AppUsageWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!BuildConfig.ACTIVITY_SHARING) return Result.success()
        val s = PorchApp.settings.current()
        if (!s.activityEnabled || !(s.activityApps || s.activityGames)) return Result.success()
        if (!ActivitySharing.hasUsageAccess(applicationContext)) return Result.success()
        // Music wins over apps when both are on.
        if (s.activityMedia && ActivitySharing.hasNotificationAccess(applicationContext) &&
            ActivitySharing.nowPlaying(applicationContext, s.activityAllowed) != null) return Result.success()
        ActivitySharing.report(applicationContext, ActivitySharing.currentApp(applicationContext, s.activityAllowed, s.activityApps, s.activityGames))
        return Result.success()
    }
}
