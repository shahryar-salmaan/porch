package com.porch.app.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import com.porch.app.CallActivity
import com.porch.app.R
import com.porch.app.calls.Call
import com.porch.app.calls.CallPhase
import com.porch.app.calls.Calls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs while a call rings or goes on, with its notification, so Android keeps the microphone and the connection alive. */
class CallService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var awake: PowerManager.WakeLock? = null
    private var following = false

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val c = Calls.now.value
        // it must always say what it is, even when the call was over in the meantime
        if (!front(c, talking = c != null && c.phase != CallPhase.Ringing && c.on) && c?.on == true) plain(c)
        if (c?.on != true) { end(); return START_NOT_STICKY }
        if (awake == null) awake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "porch:call")?.apply { setReferenceCounted(false) }
        runCatching { awake?.acquire(6 * 3600_000L) }
        if (!following) {
            following = true
            Calls.now.map { it?.let { n -> Triple(n.id ?: n.chat, n.phase, n.since) } }.distinctUntilChanged().onEach {
                val n = Calls.now.value
                if (n?.on != true) { end(); return@onEach }
                if (n.phase == CallPhase.Ringing) front(n, talking = false)
                else scope.launch {
                    // the microphone may only be used once Porch is on screen: just after "Answer" that takes a moment
                    for (wait in listOf(0L, 400L, 900L, 2_000L)) { delay(wait); val now = Calls.now.value; if (now?.on != true || front(now, talking = true)) break }
                }
            }.launchIn(scope)
            scope.launch {
                if (face?.first == c.person.id) return@launch   // it was there from the start
                val picture = load(this@CallService, c.person)
                Calls.now.value?.takeIf { it.on && picture != null }?.let { runCatching { NotificationManagerCompat.from(this@CallService).notify(NOTE, note(this@CallService, it, picture)) } }
            }
        }
        return START_NOT_STICKY
    }

    private fun front(c: Call?, talking: Boolean): Boolean = runCatching {
        val kind = when {
            Build.VERSION.SDK_INT < 29 -> 0
            talking && Build.VERSION.SDK_INT >= 30 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        }
        ServiceCompat.startForeground(this, NOTE, note(this, c, face?.takeIf { it.first == c?.person?.id }?.second), kind)
    }.isSuccess
    private fun plain(c: Call) { runCatching { NotificationManagerCompat.from(this).notify(NOTE, note(this, c, null)) } }

    private fun end() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        NotificationManagerCompat.from(this).cancel(NOTE)
        stopSelf()
    }
    override fun onDestroy() {
        scope.cancel()
        runCatching { if (awake?.isHeld == true) awake?.release() }
        super.onDestroy()
    }

    companion object {
        private const val NOTE = 7101
        private const val RINGS = "calls"
        private const val GOING = "calls_going"

        /** Their picture, by profile, while a call is on. */
        @Volatile private var face: Pair<String, Bitmap>? = null
        private suspend fun load(c: Context, who: com.porch.app.data.CallPerson): Bitmap? = withContext(Dispatchers.IO) {
            runCatching { Notifier.loadBitmap(c, who.avatarUrl, 192)?.let(::round) }.getOrNull()?.also { face = who.id to it }
        }

        /**
         * Gets their picture before the notification goes up, for a second at most: some phones keep showing the first version,
         * and that one had only a letter (26 Dec 2026).
         */
        suspend fun prepare(c: Context, scope: CoroutineScope, who: com.porch.app.data.CallPerson) {
            if (who.avatarUrl == null || face?.first == who.id) return
            val job = scope.launch { load(c, who) }
            kotlinx.coroutines.withTimeoutOrNull(1_000) { job.join() }
        }

        fun start(c: Context) {
            channels(c)
            runCatching { c.startForegroundService(Intent(c, CallService::class.java)) }.onFailure {
                // the phone didn't allow it from here: the notification alone can still ring
                Calls.now.value?.let { call -> runCatching { NotificationManagerCompat.from(c).notify(NOTE, note(c, call, face?.takeIf { it.first == call.person.id }?.second)) } }
            }
        }

        private fun channels(c: Context) {
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            // the ringtone and the shaking come from the call itself
            nm.createNotificationChannel(NotificationChannel(RINGS, "Calls", NotificationManager.IMPORTANCE_HIGH).apply { description = "When someone calls you"; setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
            nm.createNotificationChannel(NotificationChannel(GOING, "Calls going on", NotificationManager.IMPORTANCE_LOW).apply { description = "While you are in a call"; setShowBadge(false) })
        }

        private fun screen(c: Context, code: Int, what: String?) = PendingIntent.getActivity(c, code, Intent(c, CallActivity::class.java).setAction(what ?: "show").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        internal fun note(c: Context, call: Call?, face: Bitmap?): Notification {
            val name = call?.person?.displayName?.ifBlank { null } ?: "Porch"
            val who = Person.Builder().setName(name).setImportant(true).apply { face?.let { setIcon(IconCompat.createWithBitmap(it)) } }.build()
            val ringing = call?.phase == CallPhase.Ringing
            val end = PendingIntent.getBroadcast(c, 7102, Intent(c, CallReceiver::class.java).setAction("end"), PendingIntent.FLAG_IMMUTABLE)
            val b = NotificationCompat.Builder(c, if (ringing) RINGS else GOING).setSmallIcon(R.drawable.ic_stat_porch).setContentTitle(name)
                .setContentText(when (call?.phase) { CallPhase.Ringing -> "Voice call on Porch"; CallPhase.Calling -> "Calling…"; CallPhase.Connecting -> "Connecting…"; CallPhase.Talking -> "Voice call"; else -> "Call ended" })
                .setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true).setSilent(!ringing).setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(screen(c, 7103, null))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            face?.let(b::setLargeIcon)
            if (ringing) b.setPriority(NotificationCompat.PRIORITY_MAX).setFullScreenIntent(screen(c, 7104, null), true)
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(who, end, screen(c, 7105, "answer")))
            else if (call?.on == true) {
                b.setStyle(NotificationCompat.CallStyle.forOngoingCall(who, end))
                call.since?.let { b.setUsesChronometer(true).setWhen(System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - it)).setShowWhen(true) }
            }
            return b.build()
        }
    }
}

private fun round(b: Bitmap): Bitmap {
    val side = minOf(b.width, b.height)
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.shader = android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
        setLocalMatrix(android.graphics.Matrix().apply { setTranslate((side - b.width) / 2f, (side - b.height) / 2f) })
    }
    android.graphics.Canvas(out).drawCircle(side / 2f, side / 2f, side / 2f, paint)
    return out
}

/** "Decline" and "Hang up" on the notification. */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { if (intent.action == "end") Calls.finish() }
}
