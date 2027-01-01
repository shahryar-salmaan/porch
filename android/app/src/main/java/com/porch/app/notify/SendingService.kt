package com.porch.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.porch.app.MainActivity
import com.porch.app.R
import com.porch.app.data.Sending

/** Keeps Porch going while a video or story is made small and sent, also when you leave Porch. A quiet notification shows how far it is. */
class SendingService : Service() {
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ok = runCatching { ServiceCompat.startForeground(this, ID, notification(), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0) }.isSuccess
        if (!ok || Sending.all.isEmpty()) { stopSelf(); return START_NOT_STICKY }
        current = this
        if (awake == null) awake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "porch:sending")?.apply { setReferenceCounted(false) }
        runCatching { awake?.acquire(15 * 60_000L) }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()   // Android gives it a few hours a day
    override fun onDestroy() { if (current === this) current = null; runCatching { awake?.release() }; super.onDestroy() }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_porch)
        .setContentTitle(Sending.all.singleOrNull()?.what ?: "Sending ${Sending.all.size} things")
        .setProgress(100, (Sending.all.map { it.far }.average().takeIf { !it.isNaN() } ?: 0.0).times(100).toInt(), false)
        .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .setContentIntent(PendingIntent.getActivity(this, ID, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)).build()

    companion object {
        private const val ID = 7010
        private const val CHANNEL = "sending"
        private var current: SendingService? = null
        private var told = 0L

        /** Android only allows it while Porch is on screen; otherwise the sending simply goes on without. */
        fun start(c: Context) {
            runCatching {
                c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(NotificationChannel(CHANNEL, "Sending", NotificationManager.IMPORTANCE_LOW).apply { description = "While a video or story is on its way" })
                c.startService(Intent(c, SendingService::class.java))
            }
        }
        fun changed() {
            val s = current ?: return
            if (Sending.all.isEmpty()) { s.stopSelf(); return }
            val now = SystemClock.elapsedRealtime()
            if (now - told < 700) return
            told = now
            runCatching { s.getSystemService(NotificationManager::class.java)?.notify(ID, s.notification()) }
        }
    }
}
