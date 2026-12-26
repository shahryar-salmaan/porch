package com.porch.app

import android.app.Notification
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.calls.Call
import com.porch.app.calls.CallEnd
import com.porch.app.calls.CallLine
import com.porch.app.calls.CallPhase
import com.porch.app.calls.CallRoute
import com.porch.app.calls.CallScreen
import com.porch.app.calls.Calls
import com.porch.app.calls.LocalCaller
import com.porch.app.calls.WithCallBar
import com.porch.app.data.CallPerson
import com.porch.app.data.ChatCall
import com.porch.app.notify.CallService
import com.porch.app.ui.components.Text
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class CallShots {
    private val nadia = CallPerson("n", "Nadia Rahman")
    private val ring = Call("1", "c", nadia, mine = false, phase = CallPhase.Ringing)
    private val talk = ring.copy(phase = CallPhase.Talking, since = android.os.SystemClock.elapsedRealtime() - 127_000, routes = listOf(CallRoute.Phone, CallRoute.Speaker))
    @Before fun ready() { fakeApp(); Fake.signIn() }
    @After fun after() = Calls.pretend(null)

    private fun screen(name: String, c: Call) = shot(name, dark = true) { CallScreen(c, {}, {}, {}, {}, {}) }
    @Test fun ringing() = screen("call-ringing", ring)
    @Test fun calling() = screen("call-calling", ring.copy(mine = true, phase = CallPhase.Calling))
    @Test fun talking() = screen("call-talking", talk.copy(theyMuted = true, route = CallRoute.Speaker))
    @Test fun headphones() = screen("call-headphones", talk.copy(muted = true, route = CallRoute.Bluetooth, routes = talk.routes + CallRoute.Bluetooth))
    @Test fun over() = screen("call-over", talk.copy(phase = CallPhase.Over, lasted = 127))
    @Test @Config(qualifiers = "w320dp-h480dp-xhdpi", fontScale = 1.5f) fun smallPhone() = screen("call-small", ring.copy(phase = CallPhase.Over, end = CallEnd.Elsewhere, person = CallPerson("n", "Mehedi Hasan Chowdhury Bin Abdur Rahman")))
    @Test fun lines() = shot("call-lines") {
        CompositionLocalProvider(LocalCaller provides {}) { Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CallLine(ChatCall("answered", 192), false, "8:12 PM", Modifier); CallLine(ChatCall("missed"), false, "8:41 PM", Modifier)
            Column(Modifier.align(Alignment.End)) { CallLine(ChatCall("missed"), true, "8:43 PM", Modifier) }
        } }
    }
    @Test fun bar() { Calls.pretend(talk); shot("call-bar") { WithCallBar { Text("The rest of Porch", Modifier.padding(20.dp)) } } }

    /** The service always says what it is, on old and new Android, and leaves nothing behind. */
    @Test @Config(sdk = [26, 35]) fun theNotification() {
        val app = RuntimeEnvironment.getApplication()
        Calls.pretend(ring)
        CallService.start(app)
        val s = Robolectric.buildService(CallService::class.java).create().startCommand(0, 1)
        val n = shadowOf(s.get()).lastForegroundNotification
        assertEquals("Nadia Rahman", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString()); assertNotNull(n.fullScreenIntent)
        Calls.pretend(talk); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("calls_going", shadowOf(s.get()).lastForegroundNotification.channelId)
        Calls.pretend(null); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(true, shadowOf(s.get()).isStoppedBySelf)
        s.destroy()
    }
}
