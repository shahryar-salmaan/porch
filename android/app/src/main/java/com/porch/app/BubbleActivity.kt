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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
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
    companion object {
        /** The "chat" id that means the chat list. */
        const val LIST = "list"
    }

    /** The chat on screen, or [LIST] for the chat list (floating window only). */
    protected var screen by androidx.compose.runtime.mutableStateOf<String?>(null)

    private var recipient by androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setUpWindow()
        recipient = intent?.data?.getQueryParameter("recipient")
        screen = intent?.data?.lastPathSegment
        if (screen == null) { finish(); return }
        setContent {
            val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
            val status by AppState.status.collectAsState()
            PorchTheme(settings.theme, settings.dynamicColor) {
                Frame {
                    when (status) {
                        is AppStatus.SignedIn -> {
                            if (recipient == null || recipient != AppState.me?.id) {
                                finish()
                                return@Frame
                            }
                            val current = screen
                            androidx.compose.animation.AnimatedContent(
                                targetState = current,
                                transitionSpec = {
                                    if (initialState != LIST && targetState != LIST) {
                                        // one chat head to another: a quick crossfade, like Messenger
                                        // (the new chat is ready from the phone's copy, so no sliding is needed)
                                        // (the old chat stays solid underneath while the new one fades in on top: no see-through dip)
                                        fadeIn(tween(150, easing = EaseOutCubic)) togetherWith androidx.compose.animation.ExitTransition.KeepUntilTransitionsFinished
                                    } else {
                                        // into a chat: slides in from the right; back to the list: the reverse
                                        val forward = targetState != LIST
                                        (androidx.compose.animation.slideInHorizontally(tween(260, easing = EaseOutCubic)) { w -> if (forward) w / 4 else -w / 4 } + fadeIn(tween(200))) togetherWith
                                            (androidx.compose.animation.slideOutHorizontally(tween(200)) { w -> if (forward) -w / 8 else w / 8 } + fadeOut(tween(140)))
                                    }
                                },
                                label = "floating",
                            ) { target ->
                                if (target == LIST) com.porch.app.ui.chats.ChatsScreen(
                                    onOpenChat = { openChat(it) },
                                    onNewChat = { openApp("porch://chats") },
                                ) else if (target != null) ChatScreen(
                                    chatId = target,
                                    onBack = { back() },
                                    onOpenProfile = { u -> openApp("porch://u/$u") },
                                    inBubble = inAndroidBubble,
                                    onOpenApp = { openApp("porch://chats"); finish() },
                                    onOpenPost = { id -> openApp("porch://p/$id") },
                                )
                            }
                        }
                        AppStatus.SignedOut, AppStatus.NotConfigured -> finish()
                        else -> Loading()
                    }
                }
            }
        }
    }

    private fun openApp(link: String) {
        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link), this, MainActivity::class.java))
    }

    /** Shows another chat in this window. */
    protected open fun openChat(chatId: String) { screen = chatId }

    /** Back from a chat. */
    protected open fun back() = close()

    // Another chat (or the list) opened while this window is up: show that instead.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recipient = intent.data?.getQueryParameter("recipient")
        intent.data?.lastPathSegment?.let { openChat(it) }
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
    companion object {
        /** The window, kept (hidden) between uses so a chat head opens at once. */
        @Volatile private var current: java.lang.ref.WeakReference<FloatingChatActivity>? = null
        /** All chat heads were closed: close the window for good too. */
        fun closeForGood() { current?.get()?.let { a -> a.runOnUiThread { a.finish() } } }
        /** Shows [chatId] at once if the window is on screen now; false if it has to be opened. */
        fun showIfOpen(chatId: String): Boolean {
            val a = current?.get() ?: return false
            if (a.isFinishing || !a.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || !a.shown.targetState) return false
            a.openChat(chatId)
            return true
        }
    }
    override val inAndroidBubble = false

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        current = java.lang.ref.WeakReference(this)
    }

    /**
     * After the close animation: hide the window (kept ready for the next tap, like Messenger)
     * while chat heads are up; otherwise close it.
     */
    private fun putAway() {
        if (com.porch.app.notify.ChatHeadService.current != null && !isFinishing) {
            if (!moveTaskToBack(true)) finish()
        } else finish()
    }
    internal val shown = MutableTransitionState(false).apply { targetState = true }

    override fun setUpWindow() {
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })
    }

    // Like Messenger: back from a chat shows your chats; back from there closes the window.
    override fun back() { if (screen != LIST) openChat(LIST) else close() }

    public override fun openChat(chatId: String) {
        if (!shown.targetState) shown.targetState = true
        screen = chatId
        com.porch.app.notify.ChatHeadService.current?.chatShown(chatId)
        if (chatId != LIST) com.porch.app.notify.Notifier.clearChat(this, chatId)
    }

    override fun close() {
        if (!shown.targetState) return
        // The keyboard goes down at once, together with the window (not after it).
        currentFocus?.clearFocus()
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        shown.targetState = false
        com.porch.app.notify.ChatHeadService.current?.chatClosed()
    }

    // While this window is on screen the heads sit in a row above it; when it
    // leaves (closed, home button, another app) they go back where they were.
    override fun onStart() {
        super.onStart()
        AppState.recheck()
        com.porch.app.notify.ChatHeads.windowVisible = true
        screen?.let { com.porch.app.notify.ChatHeadService.current?.chatShown(it) }
        // Tapping this chat's head again puts the chat away.
        com.porch.app.notify.ChatHeadService.minimize = { runOnUiThread { close() } }
    }

    override fun onStop() {
        com.porch.app.notify.ChatHeads.windowVisible = false
        com.porch.app.notify.ChatHeadService.current?.chatClosed()
        super.onStop()
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        if (isFinishing) com.porch.app.notify.ChatHeadService.minimize = null
        super.onDestroy()
    }

    @Composable
    override fun Frame(content: @Composable () -> Unit) {
        // Put the window away once the closing animation has played.
        LaunchedEffect(shown.currentState, shown.isIdle) { if (shown.isIdle && !shown.currentState) putAway() }
        // Leave room at the top for the row of chat heads.
        val gap = if (com.porch.app.notify.ChatHeadService.current != null) 76.dp else 8.dp
        // The window grows out of the chat's head at the top and shrinks back into it, like Messenger.
        val origin = com.porch.app.notify.ChatHeadService.current?.openHeadX()
        FloatingChatFrame(shown, ::close, gap, origin, content)
    }
}

/** The dimmed backdrop and the rounded, full-width window of a floating chat. */
@Composable
fun FloatingChatFrame(
    shown: MutableTransitionState<Boolean>, onClose: () -> Unit, topGap: androidx.compose.ui.unit.Dp = 8.dp,
    /** Across the top (0..1) where the chat's head is: the window opens from there. Null: slide up from the bottom. */
    headX: Float? = null,
    content: @Composable () -> Unit,
) {
    val scrim by animateFloatAsState(if (shown.targetState) 0.45f else 0f, tween(250), label = "scrim")
    // While the window closes the keyboard slides away too. The chat keeps the room the keyboard
    // had until the window is gone, so it doesn't re-arrange itself on every frame of the closing
    // animation (that made closing after typing slow and jumpy).
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeNow = WindowInsets.ime.getBottom(density)
    val lastIme = remember { IntArray(1) }
    androidx.compose.runtime.SideEffect { if (shown.targetState) lastIme[0] = imeNow }
    val frozenIme = if (!shown.targetState) lastIme[0] else null
    var drag by remember { mutableFloatStateOf(0f) }
    val dragged by animateFloatAsState(drag, label = "drag")
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = scrim))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        AnimatedVisibility(
            visibleState = shown,
            enter = if (headX != null) {
                val from = androidx.compose.ui.graphics.TransformOrigin(headX, 0f)
                androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 420f), 0.12f, from) +
                    fadeIn(tween(140))
            } else slideInVertically(tween(320, easing = EaseOutCubic)) { it } + fadeIn(tween(150)),
            exit = if (headX != null) {
                val to = androidx.compose.ui.graphics.TransformOrigin(headX, 0f)
                androidx.compose.animation.scaleOut(tween(210, easing = EaseInCubic), 0.12f, to) + fadeOut(tween(190, delayMillis = 30))
            } else slideOutVertically(tween(220, easing = EaseInCubic)) { it } + fadeOut(tween(220)),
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
                Box(
                    Modifier.weight(1f).then(
                        if (frozenIme != null) Modifier.consumeWindowInsets(WindowInsets.ime).padding(bottom = with(density) { frozenIme.toDp() })
                        else Modifier,
                    ),
                ) { content() }
            }
        }
    }
}
