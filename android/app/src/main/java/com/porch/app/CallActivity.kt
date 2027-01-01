package com.porch.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.porch.app.calls.CallScreen
import com.porch.app.calls.Calls
import com.porch.app.data.AppState
import com.porch.app.data.CallPerson
import com.porch.app.ui.theme.PorchTheme

/** The call's own screen: over the lock screen when it rings, and the one place that asks for the microphone. */
class CallActivity : ComponentActivity() {
    private var asking by mutableStateOf(false)
    private var next: (() -> Unit)? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        val job = next; next = null; asking = false
        if (yes) job?.invoke()
        else AppState.toast("Porch needs your microphone for a call. You can allow it in the phone's settings, under Apps.")
    }
    private fun withMicrophone(job: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { job(); return }
        next = job; asking = true
        permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        if (savedInstanceState == null) act(intent)
        setContent {
            val call by Calls.now.collectAsState()
            LaunchedEffect(call == null, asking) { if (call == null && !asking) { finish(); if (Build.VERSION.SDK_INT < 34) @Suppress("DEPRECATION") overridePendingTransition(0, 0) } }
            PorchTheme(theme = "dark") {
                call?.let { CallScreen(it, onAnswer = { withMicrophone(Calls::answer) }, onEnd = { Calls.finish() }, onMute = Calls::mute, onRoute = Calls::route, onSmaller = ::finish) }
            }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); act(intent) }

    private fun act(i: Intent) {
        if (i.action == "answer") withMicrophone(Calls::answer)
        if (i.action == "dial") {
            val chat = i.getStringExtra("chat") ?: return
            val person = CallPerson(i.getStringExtra("id") ?: return, i.getStringExtra("name").orEmpty(), i.getStringExtra("avatar"))
            withMicrophone { Calls.start(chat, person) }
        }
        i.action = "show"   // once only, also when the phone brings this screen back
    }

    companion object {
        fun dial(c: Context, chat: String, person: CallPerson) = c.startActivity(Intent(c, CallActivity::class.java).setAction("dial").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("chat", chat).putExtra("id", person.id).putExtra("name", person.displayName).putExtra("avatar", person.avatarUrl))
        fun show(c: Context) = c.startActivity(Intent(c, CallActivity::class.java).setAction("show").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
