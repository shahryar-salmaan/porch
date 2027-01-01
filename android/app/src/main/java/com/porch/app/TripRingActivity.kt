package com.porch.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.porch.app.notify.TripAlarm
import com.porch.app.ui.apps.TripRing
import com.porch.app.ui.apps.TripRingBody
import com.porch.app.ui.theme.PorchTheme

/** The full screen that wakes you, over the lock screen. It shows nothing private and works signed out. */
class TripRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val now by TripAlarm.now.collectAsState()
            val n = now
            // stopped from the notification, or put off for two minutes
            LaunchedEffect(n?.ringing, n?.again) { if (n?.ringing == null || n.again) finish() }
            BackHandler { }   // a sleepy thumb shouldn't close it
            PorchTheme(theme = "dark") {
                if (n?.ringing != null) TripRingBody(n,
                    onAwake = { if (n.ringing == TripRing.Lost || n.ringing == TripRing.Time) TripAlarm.keepGoing(this) else TripAlarm.stop(this) },
                    onLater = { TripAlarm.later(this) })
            }
        }
    }
}
