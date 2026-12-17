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
class BubbleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
                        inBubble = true,
                    )
                    AppStatus.SignedOut, AppStatus.NotConfigured -> finish()
                    else -> Loading()
                }
            }
        }
    }
}
