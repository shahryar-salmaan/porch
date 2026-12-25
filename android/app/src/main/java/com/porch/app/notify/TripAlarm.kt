package com.porch.app.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.porch.app.MainActivity
import com.porch.app.R
import com.porch.app.TripRingActivity
import com.porch.app.ui.apps.TripPlace
import com.porch.app.ui.apps.TripRing
import com.porch.app.ui.apps.TripWatch
import com.porch.app.ui.apps.kmText
import com.porch.app.ui.apps.leftText
import com.porch.app.ui.apps.metresBetween
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class SavedTrip(val name: String, val area: String, val lat: Double, val lng: Double, val radius: Int)

/** The trip going on: where to, how far it still is, and whether it is ringing. */
data class TripNow(val trip: SavedTrip, val metres: Double? = null, val seenAt: Long = 0, val alreadyThere: Boolean = false, val ringing: TripRing? = null, val test: Boolean = false, val again: Boolean = false,
    /** The longest way it has been, and about how many minutes are left. */ val longest: Double = 0.0, val minutes: Int? = null)

/**
 * "Wake me when I'm there": the phone watches its own GPS and rings near the chosen place. Everything stays on this
 * phone; the server is never asked or told, and it works without internet.
 */
object TripAlarm {
    private const val PREFS = "trip"
    private val json = Json { ignoreUnknownKeys = true }
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val now = MutableStateFlow<TripNow?>(null)

    fun mayLocate(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun locationOn(c: Context) = c.getSystemService(LocationManager::class.java)?.let { it.isProviderEnabled(LocationManager.GPS_PROVIDER) } ?: false
    /** Android's battery saver stops GPS when the screen goes off, on some phones. */
    fun saverStopsGps(c: Context): Boolean {
        val p = c.getSystemService(PowerManager::class.java) ?: return false
        if (!p.isPowerSaveMode) return false
        return Build.VERSION.SDK_INT < 28 || p.locationPowerSaveMode in setOf(PowerManager.LOCATION_MODE_ALL_DISABLED_WHEN_SCREEN_OFF, PowerManager.LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF, PowerManager.LOCATION_MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF)
    }

    fun recent(c: Context): List<SavedTrip> = prefs(c).getString("recent", null)?.let { runCatching { json.decodeFromString(ListSerializer(SavedTrip.serializer()), it) }.getOrNull() } ?: emptyList()
    fun remember(c: Context, t: SavedTrip) = keep(c, (listOf(t) + recent(c).filter { metresBetween(it.lat, it.lng, t.lat, t.lng) > 300 }).take(8))
    fun forget(c: Context, t: SavedTrip) = keep(c, recent(c) - t)
    private fun keep(c: Context, l: List<SavedTrip>) = prefs(c).edit().putString("recent", json.encodeToString(ListSerializer(SavedTrip.serializer()), l)).apply()

    internal fun going(c: Context): SavedTrip? = prefs(c).getString("going", null)?.let { runCatching { json.decodeFromString(SavedTrip.serializer(), it) }.getOrNull() }
    internal fun setGoing(c: Context, t: SavedTrip?) = prefs(c).edit().apply { if (t == null) remove("going") else putString("going", json.encodeToString(SavedTrip.serializer(), t)) }.apply()

    /** False when Android wouldn't let it start. */
    fun start(c: Context, t: SavedTrip): Boolean {
        remember(c, t); setGoing(c, t)
        cancelStopped(c)
        now.value = TripNow(t)
        val ok = send(c, "start")
        if (!ok) { setGoing(c, null); now.value = null }
        return ok
    }

    /** Rings now, so you know how it sounds. */
    fun test(c: Context, t: SavedTrip) {
        if (now.value != null) return
        now.value = TripNow(t, ringing = TripRing.Near, test = true)
        tester = Ringer(c.applicationContext).also { it.start() }
        hand.postDelayed(endTest, 30_000)
        runCatching { c.startActivity(Intent(c, TripRingActivity::class.java)) }
    }
    private var tester: Ringer? = null
    private val hand by lazy { Handler(Looper.getMainLooper()) }
    private val endTest = Runnable { if (now.value?.test == true) now.value = null; tester?.stop(); tester = null }

    fun stop(c: Context) {
        if (now.value?.test == true) { hand.removeCallbacks(endTest); return endTest.run() }
        setGoing(c, null); now.value = null; c.stopService(Intent(c, TripService::class.java))
    }
    /** It rang because the location was lost, and you know where you are: go on watching. */
    fun keepGoing(c: Context) { runCatching { c.startService(Intent(c, TripService::class.java).setAction("keep")) } }
    /** Quiet for two minutes, then again. */
    fun later(c: Context) { runCatching { c.startService(Intent(c, TripService::class.java).setAction("later")) } }

    /** Signing out: nothing of where you went stays for the next person. */
    fun clear(c: Context) { stop(c); prefs(c).edit().clear().apply() }

    private fun send(c: Context, what: String) = runCatching { c.startForegroundService(Intent(c, TripService::class.java).setAction(what)) }.isSuccess

    internal const val WATCH = "trip"
    internal const val RING = "trip_ring"
    private const val STOPPED = "trip_stopped"
    internal fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(WATCH, "Trip alarm, on the way", NotificationManager.IMPORTANCE_LOW).apply { description = "Shows how far your stop is"; setShowBadge(false) })
        // the sound and the shaking come from the alarm itself
        nm.createNotificationChannel(NotificationChannel(RING, "Trip alarm, ringing", NotificationManager.IMPORTANCE_HIGH).apply { description = "When you are near your stop"; setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        nm.createNotificationChannel(NotificationChannel(STOPPED, "Trip alarm, stopped by the phone", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Rings when the phone switched the alarm off"
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), alarmSound); enableVibration(true)
        })
    }
    internal val alarmSound: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    internal fun openIntent(c: Context): PendingIntent = PendingIntent.getActivity(c, 4301, Intent(Intent.ACTION_VIEW, Notifier.deepLink("apps/trip"), c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** The phone restarted, or ended the alarm to save memory: say so loudly, because someone may be asleep and counting on it. */
    internal fun wasStopped(c: Context) {
        val t = going(c) ?: return
        setGoing(c, null); now.value = null
        channels(c)
        val n = NotificationCompat.Builder(c, STOPPED).setSmallIcon(R.drawable.ic_stat_porch).setContentTitle("Your trip alarm has stopped")
            .setContentText("Your phone switched it off. Tap to start it again for ${t.name}.").setContentIntent(openIntent(c)).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).build()
        n.flags = n.flags or Notification.FLAG_INSISTENT   // until it is seen
        runCatching { NotificationManagerCompat.from(c).notify("trip", 7004, n) }
    }
    private fun cancelStopped(c: Context) = NotificationManagerCompat.from(c).cancel("trip", 7004)

    /** A pin put by hand is called "Near Kuakata", which reads badly in a sentence. */
    private fun stopName(name: String) = if (name.startsWith("Near ") || name == "Pinned place") "your stop" else name
    fun ringTitle(r: TripRing, name: String) = when (r) {
        TripRing.Near -> "Wake up! ${stopName(name).replaceFirstChar { it.uppercase() }} is near"
        TripRing.Passed -> "Wake up! You may have passed ${stopName(name)}"
        TripRing.Lost -> "Wake up and check where you are"
    }
    fun ringText(n: TripNow): String = when {
        n.test -> "This is only a test. It will sound like this."
        n.ringing == TripRing.Lost -> "Your phone lost its location, so ${stopName(n.trip.name)} could be close."
        n.metres != null -> "${kmText(n.metres)} to go"
        else -> "Get ready to get off."
    }
}

/** Runs while a trip is on, with a quiet notification, so Android lets the phone look where it is with the screen off. */
class TripService : Service() {
    private val hand = Handler(Looper.getMainLooper())
    private var watch: TripWatch? = null
    private var trip: SavedTrip? = null
    private var every = 0L
    private var awake: PowerManager.WakeLock? = null
    private var ringer: Ringer? = null
    private var rounds = 0
    private var shown = ""

    // every method written out: phones older than Android 11 call the ones newer Androids fill in themselves
    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = found(l)
        override fun onProviderEnabled(provider: String) { every = 0; look() }
        override fun onProviderDisabled(provider: String) { show() }
        @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }
    private val tick = object : Runnable {
        override fun run() {
            if (watch != null && TripAlarm.now.value?.ringing == null) watch?.waited(SystemClock.elapsedRealtime())?.let(::ring)
            show()
            hand.postDelayed(this, 20_000)
        }
    }
    private val ringAgain = Runnable { TripAlarm.now.value?.ringing?.let(::ring) }
    private val quiet = Runnable { if (rounds < 3) later() else giveUp() }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        TripAlarm.channels(this)
        val what = intent?.action
        val t = TripAlarm.now.value?.trip ?: TripAlarm.going(this)
        if (what == "later") { later(); return START_STICKY }
        if (what == "keep") { keep(); return START_STICKY }
        trip = t
        if (what == null) {
            // Android ended Porch and brought this back: it may not look for the location from here (Android 12+)
            TripAlarm.wasStopped(this)
            stopSelf(); return START_NOT_STICKY
        }
        val ok = runCatching { ServiceCompat.startForeground(this, 7002, watching(), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) }.isSuccess
        if (!ok || t == null) {
            if (!ok) com.porch.app.data.AppState.toast("Your phone didn't let the alarm start. Check that Porch may use your location.")
            TripAlarm.stop(this); stopSelf(); return START_NOT_STICKY
        }
        hand.removeCallbacksAndMessages(null)
        ringer?.stop(); ringer = null; rounds = 0
        NotificationManagerCompat.from(this).cancel(7003)
        if (awake == null) awake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "porch:trip")?.apply { setReferenceCounted(false) }
        runCatching { awake?.acquire(24 * 3600_000L) }
        watch = TripWatch(t.lat, t.lng, t.radius, SystemClock.elapsedRealtime())
        every = 0; look()
        hand.post(tick)
        return START_STICKY
    }

    /** Asks for the location as often as the distance needs. */
    private fun look() {
        val want = watch?.nextLook() ?: return
        if (every != 0L && want in (every / 2)..(every * 2)) return
        every = want
        val lm = getSystemService(LocationManager::class.java) ?: return
        val from = listOfNotNull(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null)
        for (p in from) if (p in lm.allProviders) try { lm.requestLocationUpdates(p, want, 0f, listener, Looper.getMainLooper()) } catch (_: SecurityException) { } catch (_: IllegalArgumentException) { }
    }

    private fun found(l: Location) {
        val w = watch ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - l.elapsedRealtimeNanos / 1_000_000 > 60_000) return   // where the phone was some time ago
        val r = w.found(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 100f, now)
        val n = TripAlarm.now.value ?: return
        TripAlarm.now.value = n.copy(metres = w.metres, seenAt = System.currentTimeMillis(), alreadyThere = w.alreadyThere, longest = w.longest, minutes = w.minutes)
        if (r != null && n.ringing == null) ring(r) else { look(); show() }
    }

    private fun watching(): Notification {
        val n = TripAlarm.now.value
        val t = trip
        val text = when {
            n?.metres == null && !TripAlarm.locationOn(this) -> "Location is off. Turn it on, or the alarm can't work."
            n?.metres == null -> "Finding where you are. Stay near a window or outside."
            n.alreadyThere -> "You're already within ${kmText(t!!.radius.toDouble())}. It rings when you come back."
            !TripAlarm.locationOn(this) -> "Location is off. Turn it on, or the alarm can't work."
            else -> "${kmText(n.metres)} away${n.minutes?.let { ", " + leftText(it) } ?: ""}. Rings ${kmText(t!!.radius.toDouble())} before."
        }
        shown = text
        return NotificationCompat.Builder(this, TripAlarm.WATCH).setSmallIcon(R.drawable.ic_stat_porch).setContentTitle("Trip alarm: ${t?.name ?: ""}").setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(TripAlarm.openIntent(this)).setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Stop the alarm", tap("stop")).build()
    }
    private fun show() { val was = shown; val n = watching(); if (shown != was) runCatching { NotificationManagerCompat.from(this).notify(7002, n) } }

    private fun tap(what: String): PendingIntent = PendingIntent.getBroadcast(this, what.hashCode(), Intent(this, TripReceiver::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)

    private fun ring(why: TripRing) {
        rounds++
        val n = (TripAlarm.now.value ?: return).copy(ringing = why, again = false)
        TripAlarm.now.value = n
        val screen = Intent(this, TripRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        val note = NotificationCompat.Builder(this, TripAlarm.RING).setSmallIcon(R.drawable.ic_stat_porch).setContentTitle(TripAlarm.ringTitle(why, n.trip.name)).setContentText(TripAlarm.ringText(n))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true)
            .setFullScreenIntent(PendingIntent.getActivity(this, 4302, screen, PendingIntent.FLAG_IMMUTABLE), true)
            .setContentIntent(PendingIntent.getActivity(this, 4302, screen, PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "I'm awake", tap(if (why == TripRing.Lost) "keep" else "stop")).addAction(0, "Again in 2 minutes", tap("later")).build()
        runCatching { NotificationManagerCompat.from(this).notify(7003, note) }
        // Allowed when Porch is open or may draw over other apps; otherwise the notification opens it.
        runCatching { startActivity(screen) }
        ringer?.stop()
        ringer = Ringer(this).also { it.start() }
        hand.removeCallbacks(quiet); hand.postDelayed(quiet, 4 * 60_000L)
    }

    private fun later() {
        val n = TripAlarm.now.value ?: return
        if (n.ringing == null) return
        ringer?.stop(); ringer = null
        hand.removeCallbacks(quiet); hand.removeCallbacks(ringAgain)
        NotificationManagerCompat.from(this).cancel(7003)
        TripAlarm.now.value = n.copy(again = true)
        hand.postDelayed(ringAgain, 2 * 60_000L)
    }

    private fun keep() {
        val n = TripAlarm.now.value ?: return
        ringer?.stop(); ringer = null; rounds = 0
        hand.removeCallbacks(quiet); hand.removeCallbacks(ringAgain)
        NotificationManagerCompat.from(this).cancel(7003)
        watch?.trust(SystemClock.elapsedRealtime())
        TripAlarm.now.value = n.copy(ringing = null, again = false)
    }

    /** Nobody stopped it after ringing three times: leave a note and save the battery. */
    private fun giveUp() {
        val n = TripAlarm.now.value
        TripAlarm.stop(this)
        if (n != null) runCatching { NotificationManagerCompat.from(this).notify("trip", 7005, NotificationCompat.Builder(this, TripAlarm.WATCH).setSmallIcon(R.drawable.ic_stat_porch)
            .setContentTitle("Your trip alarm rang for ${n.trip.name}").setContentText("Nobody stopped it, so it went quiet.").setContentIntent(TripAlarm.openIntent(this)).setAutoCancel(true).build()) }
    }

    override fun onDestroy() {
        hand.removeCallbacksAndMessages(null)
        ringer?.stop(); ringer = null
        watch = null
        runCatching { getSystemService(LocationManager::class.java)?.removeUpdates(listener) }
        runCatching { if (awake?.isHeld == true) awake?.release() }
        NotificationManagerCompat.from(this).cancel(7003)
        super.onDestroy()
    }
}

/** The sound, getting louder, and the shaking. Plays as an alarm, so silent mode doesn't hush it. */
private class Ringer(private val c: Context) {
    private var player: MediaPlayer? = null
    private val audio = c.getSystemService(AudioManager::class.java)
    private var volumeBefore: Int? = null
    private val hand = Handler(Looper.getMainLooper())
    @Suppress("DEPRECATION") private val shaker = c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    fun start() {
        // alarms turned right down would let someone sleep on; it is put back afterwards
        audio?.let { a ->
            val was = a.getStreamVolume(AudioManager.STREAM_ALARM); val want = (a.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 0.8).toInt()
            if (was < want && runCatching { a.setStreamVolume(AudioManager.STREAM_ALARM, want, 0) }.isSuccess) volumeBefore = was
        }
        val sounds = listOfNotNull(RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM), Settings.System.DEFAULT_ALARM_ALERT_URI, Settings.System.DEFAULT_RINGTONE_URI, Settings.System.DEFAULT_NOTIFICATION_URI)
        for (s in sounds) {
            val p = MediaPlayer()
            if (runCatching { p.setAudioAttributes(TripAlarm.alarmSound); p.setDataSource(c, s); p.isLooping = true; p.setVolume(0.3f, 0.3f); p.prepare(); p.start() }.isSuccess) { player = p; break }
            p.release()
        }
        for (i in 1..7) hand.postDelayed({ runCatching { player?.setVolume(0.3f + i * 0.1f, 0.3f + i * 0.1f) } }, i * 1_500L)
        @Suppress("DEPRECATION") runCatching { shaker?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 400, 700, 900), 0), TripAlarm.alarmSound) }
    }

    fun stop() {
        hand.removeCallbacksAndMessages(null)
        runCatching { player?.stop() }; runCatching { player?.release() }; player = null
        runCatching { shaker?.cancel() }
        volumeBefore?.let { v -> runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, v, 0) } }; volumeBefore = null
    }
}

/** The buttons on the notifications, and a phone that restarted in the middle of a trip. */
class TripReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            "stop" -> TripAlarm.stop(context)
            "later" -> TripAlarm.later(context)
            "keep" -> TripAlarm.keepGoing(context)
            Intent.ACTION_BOOT_COMPLETED -> TripAlarm.wasStopped(context)
        }
    }
}
