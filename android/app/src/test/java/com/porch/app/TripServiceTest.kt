package com.porch.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import com.porch.app.notify.*
import com.porch.app.ui.apps.TripRing
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** A whole trip: start, on the way, ringing, two minutes more, awake. On old and new Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 30, 35], application = android.app.Application::class)
class TripServiceTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val trip = SavedTrip("Sylhet", "", 24.90, 91.87, 2_000)
    private val lm get() = app.getSystemService(LocationManager::class.java)
    private val nm get() = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Before fun ready() { shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION); shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true) }
    @After fun after() { TripAlarm.now.value = null }

    private fun go(lat: Double) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(70))
        shadowOf(lm).simulateLocation(Location(LocationManager.GPS_PROVIDER).apply { latitude = lat; longitude = 91.87; accuracy = 12f; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() })
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun service(action: String?) = Robolectric.buildService(TripService::class.java, Intent().setAction(action)).create()

    @Test fun aWholeTrip() {
        assertTrue(TripAlarm.start(app, trip)); assertEquals(listOf(trip), TripAlarm.recent(app))
        val s = service("start"); s.startCommand(0, 1)
        go(24.5); assertEquals(44_000.0, TripAlarm.now.value!!.metres!!, 1_000.0); assertNull(TripAlarm.now.value!!.ringing)
        assertNotNull(nm.getNotification(7002)); assertNull(nm.getNotification(7003))
        go(24.89); assertEquals(TripRing.Near, TripAlarm.now.value!!.ringing); assertNotNull(nm.getNotification(7003))
        assertEquals(TripRingActivity::class.java.name, generateSequence { shadowOf(app).nextStartedActivity }.last().component!!.className)
        s.get().onStartCommand(Intent().setAction("later"), 0, 2); assertTrue(TripAlarm.now.value!!.again); assertNull(nm.getNotification(7003))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(121)); assertFalse(TripAlarm.now.value!!.again); assertNotNull(nm.getNotification(7003))
        TripAlarm.stop(app); s.destroy()
        assertNull(TripAlarm.now.value); assertNull(nm.getNotification(7003)); assertNull(TripAlarm.going(app))
    }

    @Test fun lostOnTheWay() {
        TripAlarm.start(app, trip); val s = service("start"); s.startCommand(0, 1)
        go(24.5); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(30)); assertEquals(TripRing.Lost, TripAlarm.now.value!!.ringing)
        s.get().onStartCommand(Intent().setAction("keep"), 0, 2); assertNull(TripAlarm.now.value!!.ringing)
        go(24.89); assertEquals(TripRing.Near, TripAlarm.now.value!!.ringing)
        TripAlarm.stop(app); s.destroy()
    }

    @Test fun thePhoneEndedIt() {
        TripAlarm.start(app, trip); TripAlarm.now.value = null
        val s = Robolectric.buildService(TripService::class.java).create(); s.get().onStartCommand(null, 0, 1)
        if (android.os.Build.VERSION.SDK_INT < 29) { assertNotNull(TripAlarm.now.value); TripAlarm.stop(app); s.destroy(); return }   // goes on by itself there
        assertNotNull(nm.getNotification("trip", 7004)); assertNotNull(TripAlarm.going(app)); s.destroy()
        // opening Porch goes on with it
        assertTrue(TripAlarm.goOn(app, "open")); assertEquals("open", generateSequence { shadowOf(app).nextStartedService }.last().action)
        TripAlarm.stop(app)
        // after a restart with no trip on: nothing
        nm.setNotificationsEnabled(true); app.getSystemService(NotificationManager::class.java).cancelAll()
        TripReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED)); assertNull(nm.getNotification("trip", 7004))
    }

    @Test fun itGoesOnWhereItWas() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        TripAlarm.start(app, trip); val s = service("start"); s.startCommand(0, 1); go(24.5); s.destroy(); TripAlarm.now.value = null   // the phone closed Porch
        TripReceiver().onReceive(app, Intent("guard"))
        assertEquals("back", generateSequence { shadowOf(app).nextStartedService }.last().action)
        val b = service("back"); b.startCommand(0, 1)
        assertEquals(44_000.0, TripAlarm.now.value!!.metres!!, 1_000.0); assertNull(nm.getNotification("trip", 7004))
        go(24.89); assertEquals(TripRing.Near, TripAlarm.now.value!!.ringing)
        TripAlarm.stop(app); b.destroy()
    }

    @Test fun ringsAtTheSetTime() {
        TripAlarm.start(app, trip, System.currentTimeMillis() + 60_000); val s = service("start"); s.startCommand(0, 1); go(24.5)
        assertNotNull(shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.firstOrNull { it.alarmClockInfo != null })
        TripAlarm.now.value = TripAlarm.now.value!!.copy(latest = System.currentTimeMillis())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(21)); assertEquals(TripRing.Time, TripAlarm.now.value!!.ringing)
        s.get().onStartCommand(Intent().setAction("keep"), 0, 2); go(24.89); assertEquals(TripRing.Near, TripAlarm.now.value!!.ringing)
        TripAlarm.stop(app); s.destroy()
    }

    @Test fun hearingItFirst() {
        TripAlarm.test(app, trip); assertTrue(TripAlarm.now.value!!.test)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31)); assertNull(TripAlarm.now.value)
    }
}
