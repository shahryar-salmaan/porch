package com.porch.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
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
                Frame {
                    when (status) {
                        is AppStatus.SignedIn -> ChatScreen(
                            chatId = chatId,
                            onBack = { close() },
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
    }

    // Another chat opened while this window is up: show that one instead.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.data != this.intent?.data) { setIntent(intent); recreate() }
    }

    /** True for Android's own bubble window (there the chat's notification must stay). */
    protected open val inAndroidBubble = true

    protected open fun setUpWindow() = enableEdgeToEdge()

    /** What surrounds the chat: nothing in Android's bubble (it draws its own window). */
    @Composable
    protected open fun Frame(content: @Composable () -> Unit) = content()

    protected open fun close() = finish()
}

/**
 * The chat window a Porch floating head opens, like Messenger: it fills the
 * phone's screen below the status bar, with rounded top corners, over a dimmed
 * view of the app you were in. Tap the dim area, swipe it down or press back to close.
 */
class FloatingChatActivity : BubbleActivity() {
    override val inAndroidBubble = false
    private val shown = MutableTransitionState(false).apply { targetState = true }

    override fun setUpWindow() {
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = close()
        })
    }

    override fun close() {
        if (!shown.targetState) return
        shown.targetState = false
        com.porch.app.notify.ChatHeadService.current?.chatClosed()
    }

    // While this window is on screen the heads sit in a row above it; when it
    // leaves (closed, home button, another app) they go back where they were.
    override fun onStart() {
        super.onStart()
        intent?.data?.lastPathSegment?.let { com.porch.app.notify.ChatHeadService.current?.chatShown(it) }
        // Tapping this chat's head again puts the chat away.
        com.porch.app.notify.ChatHeadService.minimize = { runOnUiThread { close() } }
    }

    override fun onStop() {
        com.porch.app.notify.ChatHeadService.current?.chatClosed()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) com.porch.app.notify.ChatHeadService.minimize = null
        super.onDestroy()
    }

    @Composable
    override fun Frame(content: @Composable () -> Unit) {
        // Finish once the slide-down has played.
        LaunchedEffect(shown.currentState, shown.isIdle) { if (shown.isIdle && !shown.currentState) finish() }
        // Leave room at the top for the row of chat heads.
        val gap = if (com.porch.app.notify.ChatHeadService.current != null) 76.dp else 8.dp
        FloatingChatFrame(shown, ::close, gap, content)
    }
}

/** The dimmed backdrop and the rounded, full-width window of a floating chat. */
@Composable
fun FloatingChatFrame(shown: MutableTransitionState<Boolean>, onClose: () -> Unit, topGap: androidx.compose.ui.unit.Dp = 8.dp, content: @Composable () -> Unit) {
    val scrim by animateFloatAsState(if (shown.targetState) 0.45f else 0f, tween(250), label = "scrim")
    var drag by remember { mutableFloatStateOf(0f) }
    val dragged by animateFloatAsState(drag, label = "drag")
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = scrim))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        AnimatedVisibility(
            visibleState = shown,
            enter = slideInVertically(tween(320, easing = EaseOutCubic)) { it } + fadeIn(tween(150)),
            exit = slideOutVertically(tween(220, easing = EaseInCubic)) { it } + fadeOut(tween(220)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = topGap)
                    .consumeWindowInsets(WindowInsets.statusBars)
                    .graphicsLayer { translationY = dragged }
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    // taps inside the window must not reach the dim area behind it
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                // A handle: drag it down to close.
                Box(
                    Modifier.fillMaxWidth().height(20.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = { if (drag > 140.dp.toPx()) onClose() else drag = 0f },
                                onDragCancel = { drag = 0f },
                            ) { _, dy -> drag = (drag + dy).coerceAtLeast(0f) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant))
                }
                Box(Modifier.weight(1f)) { content() }
            }
        }
    }
}
