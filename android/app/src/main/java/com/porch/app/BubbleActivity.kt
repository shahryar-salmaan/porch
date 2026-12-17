package com.porch.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.porch.app.data.AppState
import com.porch.app.data.AppStatus
import com.porch.app.data.DeviceSettings
import com.porch.app.ui.chats.ChatScreen
import com.porch.app.ui.components.Loading
import com.porch.app.ui.theme.PorchTheme

/**
 * The small window a chat bubble (chat head) opens. It shows one conversation.
 * Opening a profile from here opens the full app.
 */
open class BubbleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setUpWindow()
        val chatId = intent?.data?.lastPathSegment
        if (chatId == null) { finish(); return }
        setContent {
            val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
            val status by AppState.status.collectAsState()
            PorchTheme(settings.theme, settings.dynamicColor) {
                when (status) {
                    is AppStatus.SignedIn -> ChatScreen(
                        chatId = chatId,
                        onBack = { finish() },
                        onOpenProfile = { u ->
                            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("porch://u/$u"), this, MainActivity::class.java))
                        },
                        inBubble = inAndroidBubble,
                    )
                    AppStatus.SignedOut, AppStatus.NotConfigured -> finish()
                    else -> Loading()
                }
            }
        }
    }

    // Another chat opened while this window is up: show that one instead.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.data != this.intent?.data) { setIntent(intent); recreate() }
    }

    /** True for Android's own bubble window (there the chat's notification must stay). */
    protected open val inAndroidBubble = true

    protected open fun setUpWindow() = enableEdgeToEdge()
}

/**
 * The small chat window a Porch floating head opens: it floats over whatever
 * app you're in, like Messenger. Tap outside it or press back to close it.
 */
class FloatingChatActivity : BubbleActivity() {
    override val inAndroidBubble = false
    override fun setUpWindow() {
        setFinishOnTouchOutside(true)
        val h = (resources.displayMetrics.heightPixels * 0.72f).toInt()
        window.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, h)
        window.setGravity(android.view.Gravity.BOTTOM)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.35f)
    }
}
