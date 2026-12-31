package com.porch.app

import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.flow.first
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
        /** "New chat", opened from the list (floating window only). */
        const val NEW = "new"
    }

    /** The chat on screen, or [LIST] for the chat list (floating window only). */
    protected var screen by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set

    /**
     * The screens used last, newest at the end. They stay built (not drawn, and asleep) so that going
     * back to one, as you do when talking to two people, doesn't build the whole chat again.
     */
    protected val kept = androidx.compose.runtime.mutableStateListOf<String>()

    /** A chat not built yet waits until the heads have arrived: building it holds up everything that moves. */
    protected open fun waits(id: String) = false

    /** False while the window is closing or put away. */
    protected open val windowOpen: Boolean get() = true

    /** Fully open, not still growing out of its chat head. */
    protected open val windowSettled: Boolean get() = true

    protected fun show(id: String) {
        val before = screen
        if (before != null && before != id) {
            currentFocus?.clearFocus()   // the keyboard belongs to the chat you leave
            com.porch.app.ui.chats.VoicePlayback.stop()
            // A dialog or sheet of the old chat is open (it has the focus): don't keep that chat, or it would stay on top.
            if (!hasWindowFocus() || before == NEW) kept.remove(before)
        }
        val next = keepScreen(kept, id)
        if (kept.toList() != next) { kept.clear(); kept.addAll(next) }
        screen = id
    }

    /** Memory is short: only the screen in front stays. */
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) kept.removeAll { it != screen }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setUpWindow()
        show(intent?.data?.lastPathSegment ?: run { finish(); return })
        setContent {
            val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
            val status by AppState.status.collectAsState()
            PorchTheme(settings.theme, settings.dynamicColor) {
                Frame {
                    when (status) {
                        is AppStatus.SignedIn -> {
                            KeptScreens(kept, screen, windowOpen, windowSettled) { target, onScreen ->
                                if (waits(target)) return@KeptScreens
                                if (target == LIST) com.porch.app.ui.chats.ChatBell.Looked(here = onScreen)
                                if (target == LIST) com.porch.app.ui.chats.ChatsScreen(
                                    onOpenChat = { openChat(it) },
                                    onNewChat = { openChat(NEW) },
                                    onOpenApp = { openApp("porch://chats") },
                                    onOpenProfile = { u -> openApp("porch://u/$u") },
                                ) else if (target == NEW) com.porch.app.ui.chats.NewChatScreen(onBack = { back() }, onOpened = { openChat(it) })
                                else ChatScreen(
                                    chatId = target,
                                    onBack = { back() },
                                    onOpenProfile = { u -> openApp("porch://u/$u") },
                                    inBubble = inAndroidBubble,
                                    onOpenPost = { id -> openApp("porch://p/$id") },
                                    onOpenApp = { openApp("porch://c/$target") },
                                    onScreen = onScreen,
                                    onOpenChat = { openChat(it) },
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
    protected open fun openChat(chatId: String) = show(chatId)

    /** Back from a chat. */
    protected open fun back() = close()

    // Another chat (or the list) opened while this window is up: show that instead.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
            if (a.isFinishing || a.puttingAway || a.left || !a.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return false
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
        if (shown.targetState || puttingAway) return   // tapped again meanwhile: it's opening
        android.os.Handler(mainLooper).postDelayed(stillHere, 1500)
        puttingAway = true
        if (dropOnClose) { kept.clear(); dropOnClose = false }
        if (com.porch.app.notify.ChatHeadService.current != null && !isFinishing) {
            if (!moveTaskToBack(true)) finish()
        } else finish()
    }
    /** Android left the window on screen after all: unseen, it would swallow every tap meant for the app below. */
    private val stillHere = Runnable {
        if (!shown.targetState && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) finish()
    }
    /** Goes up each time the window is asked to close or comes up, see [Frame]. */
    private var checks by androidx.compose.runtime.mutableIntStateOf(0)
    /** On its way to the back: from now on only Android can bring the window up again. */
    private var puttingAway = false
    /** The chat was closed with a dialog of its own still open: build it anew next time. */
    private var dropOnClose = false
    override val windowOpen get() = shown.targetState
    override val windowSettled get() = shown.targetState && shown.currentState
    internal val shown = MutableTransitionState(false).apply { targetState = true }

    private var later by androidx.compose.runtime.mutableStateOf<String?>(null)
    override fun waits(id: String) = later == id
    /** [id] opens from a chat head: build it only once the heads have arrived. */
    private fun buildLater(id: String?) {
        val left = com.porch.app.notify.ChatHeadService.flyingUntil - android.os.SystemClock.uptimeMillis()
        if (id == null || id in kept || left <= 0 || !com.porch.app.notify.ChatHeadService.sheetUp.value) return
        later = id
        android.os.Handler(mainLooper).postDelayed({ if (later == id) later = null }, left)
    }

    override fun setUpWindow() {
        buildLater(intent?.data?.lastPathSegment)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })
    }

    // Like Messenger: back from a chat shows your chats; back from there closes the window.
    override fun back() { if (screen != LIST) openChat(LIST) else close() }

    public override fun openChat(chatId: String) {
        puttingAway = false
        dropOnClose = false
        buildLater(chatId)
        if (!shown.targetState) shown.targetState = true
        show(chatId)
        com.porch.app.notify.ChatHeadService.current?.chatShown(if (chatId == NEW) LIST else chatId)
        if (chatId != LIST && chatId != NEW) com.porch.app.notify.Notifier.clearChat(this, chatId)
    }

    override fun close() {
        if (!shown.targetState) return
        dropOnClose = !hasWindowFocus()
        com.porch.app.ui.chats.VoicePlayback.stop()
        // The keyboard goes down at once, together with the window (not after it).
        currentFocus?.clearFocus()
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        shown.targetState = false
        checks++
        com.porch.app.notify.ChatHeadService.current?.chatClosed(now = true)
    }

    // While this window is on screen the heads sit in a row above it; when it
    // leaves (closed, home button, another app) they go back where they were.
    override fun onStart() {
        super.onStart()
        puttingAway = false
        checks++
        com.porch.app.notify.ChatHeads.windowVisible = true
        screen?.let { com.porch.app.notify.ChatHeadService.current?.chatShown(if (it == NEW) LIST else it) }
        // Tapping this chat's head again puts the chat away.
        com.porch.app.notify.ChatHeadService.minimize = { runOnUiThread { close() } }
    }

    /**
     * You went to the home screen or another app, and the heads already went back to their place. Android says "stopped"
     * only when its own animation is over, up to a second later: until then the heads hung at the top with no chat below.
     */
    @Volatile private var left = false
    private fun leave(now: Boolean) {
        if (left || !shown.targetState) return
        left = true
        com.porch.app.notify.ChatHeadService.current?.chatClosed(now)
    }

    override fun onUserLeaveHint() { super.onUserLeaveHint(); leave(now = true) }

    override fun onPause() { super.onPause(); leave(now = false) }

    override fun onResume() {
        super.onResume()
        // Back without having been away (a permission was asked, or the swipe was taken back): line up again.
        if (left && shown.targetState) screen?.let { com.porch.app.notify.ChatHeadService.current?.chatShown(if (it == NEW) LIST else it) }
        left = false
    }

    override fun onStop() {
        com.porch.app.notify.ChatHeads.windowVisible = false
        // (put away by you: the heads went back with it. Saying it again now, late, would pull them
        // back down while you are already opening the next chat.)
        if (shown.targetState && !left) com.porch.app.notify.ChatHeadService.current?.chatClosed()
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
        WhenClosed(shown, checks, ::putAway)
        // The chat is on the screen: the sheet that opened in its place can go.
        LaunchedEffect(checks, later, shown.targetState) {
            if (later == null && shown.targetState) { repeat(3) { androidx.compose.runtime.withFrameNanos { } }; com.porch.app.notify.ChatHeadService.current?.windowReady() }
        }
        // Leave room at the top for the row of chat heads.
        val gap = if (com.porch.app.notify.ChatHeadService.current != null) 76.dp else 8.dp
        // The window grows out of the stack of heads and shrinks back into it, like Messenger.
        val heads = com.porch.app.notify.ChatHeadService.current
        FloatingChatFrame(shown, ::close, gap, heads?.let { { it.stackMiddle() } }, com.porch.app.notify.ChatHeadService.sheetUp.value, ::putAway, { com.porch.app.notify.ChatHeadService.grown.floatValue }) {
            content()
            com.porch.app.ui.components.MessagesHere(windowOpen, above = com.porch.app.ui.components.ABOVE_BOX)
        }
    }
}

/**
 * Calls [then] once the window has finished closing. If it was closed before it was ever drawn, nothing about [shown]
 * changes and the window stayed: clear, over the whole screen, taking every tap ("the button is stuck"). So each
 * closing (each new [checks]) is looked at again a little later.
 */
@Composable
internal fun WhenClosed(shown: MutableTransitionState<Boolean>, checks: Int, then: () -> Unit) {
    LaunchedEffect(shown.currentState, shown.isIdle) { if (shown.isIdle && !shown.currentState) then() }
    LaunchedEffect(checks) { kotlinx.coroutines.delay(400); if (shown.isIdle && !shown.currentState) then() }
}

/** The dimmed backdrop and the rounded, full-width window of a floating chat. */
@Composable
fun FloatingChatFrame(
    shown: MutableTransitionState<Boolean>, onClose: () -> Unit, topGap: androidx.compose.ui.unit.Dp = 8.dp,
    /** Where the stack of heads is on the screen, in pixels: the window opens from there. Null: slide up from the bottom. */
    headAt: (() -> androidx.compose.ui.geometry.Offset)? = null,
    /** A sheet grows in the window's place already (see OpeningSheet): the window goes along behind it, see [grown]. */
    sheetUp: Boolean = false,
    /** Closing, and as good as gone: no need to hold up the app below until the very end of the movement. */
    onAlmostGone: () -> Unit = {},
    /** How far the sheet has grown: the window grows with it. Read while drawing only. */
    grown: () -> Float = { 1f },
    content: @Composable () -> Unit,
) {
    val scrim by animateFloatAsState(if (shown.targetState && !sheetUp) 0.45f else 0f, tween(110), label = "scrim")
    val color = MaterialTheme.colorScheme.surface
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(color) { com.porch.app.notify.ChatHeads.keepColor(context, color.toArgb()) }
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
    LaunchedEffect(shown.currentState) { if (!shown.currentState) drag = 0f }   // in its place again for next time
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = scrim))
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        // Only drawn smaller and lighter, never taken apart: the chat inside stays built while the window is away.
        val move = androidx.compose.animation.core.rememberTransition(shown, label = "window")
        // Exactly the heads' own movement and time (Messenger's way): window and heads leave as one thing and arrive together.
        // Fast at first, so it is out of the way at once.
        val size = move.animateFloat({
            if (targetState && sheetUp) androidx.compose.animation.core.snap()
            else if (headAt != null) tween(com.porch.app.notify.HEADS_MS.toInt(), easing = { com.porch.app.notify.Spring.getInterpolation(it) })
            else if (targetState) tween(240, easing = EaseOutCubic) else tween(160, easing = EaseInCubic)
        }, label = "size") { if (it) 1f else 0f }
        LaunchedEffect(shown.targetState) {
            if (!shown.targetState) { androidx.compose.runtime.snapshotFlow { size.value < 0.04f }.first { it }; onAlmostGone() }
        }
        Box(Modifier.fillMaxSize().align(Alignment.BottomCenter).graphicsLayer {
            val s = if (shown.targetState) minOf(size.value, grown()) else size.value
            alpha = (s * 1.7f).coerceIn(0f, 1f)
            if (headAt != null) {
                val p = headAt()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(p.x / this.size.width, p.y / this.size.height)
                scaleX = s.coerceIn(0.02f, 1f); scaleY = scaleX   // (no swinging past its place: that would show the edges)
            } else translationY = this.size.height * (1f - s)
        }) {
            Box(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = topGap)
                    .consumeWindowInsets(WindowInsets.statusBars)
                    // Drag the top of the window (the chat's name and all) down to close.
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.position.y > 56.dp.toPx()) return@awaitEachGesture
                            val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over -> if (over > 0f) { change.consume(); drag = over } } ?: return@awaitEachGesture
                            val ended = verticalDrag(start.id) { drag = (drag + it.positionChange().y).coerceAtLeast(0f); it.consume() }
                            if (ended && drag > 140.dp.toPx()) onClose() else drag = 0f
                        }
                    }
                    .graphicsLayer { translationY = dragged }
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    // taps inside the window must not reach the dim area behind it
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                Box(
                    Modifier.fillMaxSize().then(
                        if (frozenIme != null) Modifier.consumeWindowInsets(WindowInsets.ime).padding(bottom = with(density) { frozenIme.toDp() })
                        else Modifier,
                    ),
                ) { content() }
                // The handle lies on the chat's top bar instead of pushing it down (as high as Messenger's).
                Box(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant))
            }
        }
    }
}

/** How many screens the window keeps built: the chat list and the chats used last. */
internal const val KEPT_SCREENS = 4

/** The screens to keep once [id] is shown, newest at the end; the one used longest ago goes. */
internal fun keepScreen(kept: List<String>, id: String, most: Int = KEPT_SCREENS): List<String> =
    (kept.filter { it != id } + id).takeLast(most)

/**
 * The window's screens, with [current] in front. The others stay built but aren't measured or
 * drawn, and their lifecycle is stopped, exactly as if the app were in the background: no live
 * updates, no "back" button, nothing marked as read.
 */
@Composable
internal fun KeptScreens(
    kept: List<String>, current: String?, windowOpen: Boolean, windowSettled: Boolean,
    content: @Composable (id: String, onScreen: Boolean) -> Unit,
) {
    // The screen you leave stays underneath, solid, until the new one is in place.
    val last = remember { arrayOf(current) }
    val from = remember(current) { last[0].also { last[0] = current } }
    // Only between two screens of an open window. While the window itself opens, one movement is enough.
    val enter = remember(current) {
        androidx.compose.animation.core.Animatable(if (from != null && from != current && windowSettled && from in kept && !leaves(from, current)) 0f else 1f)
    }
    LaunchedEffect(current) { enter.animateTo(1f, tween(70, easing = EaseOutCubic)) }   // a short fade, no sliding: longer, and the words of two chats are read through each other
    val moving by remember(current) { androidx.compose.runtime.derivedStateOf { enter.value < 1f } }
    Box(Modifier.fillMaxSize()) {
        kept.forEach { id ->
            androidx.compose.runtime.key(id) {
                val front = id == current
                val drawn = front || (moving && id == from)
                val owner = androidx.lifecycle.compose.rememberLifecycleOwner(
                    if (front) androidx.lifecycle.Lifecycle.State.RESUMED else androidx.lifecycle.Lifecycle.State.CREATED)
                Box(
                    Modifier.fillMaxSize()
                        .zIndex(if (front) 1f else 0f)
                        .layout { measurable, limits ->
                            if (!drawn) layout(limits.maxWidth, limits.maxHeight) {}
                            else measurable.measure(limits).let { p -> layout(p.width, p.height) { p.place(0, 0) } }
                        }
                        .graphicsLayer {
                            if (front) alpha = enter.value
                        }
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) {
                        content(id, front && windowOpen)
                    }
                }
            }
        }
    }
}

/** Out of a chat to the list, or back from "New message": simply there, like in Messenger (the owner's wish). */
internal fun leaves(from: String?, to: String?) = to == BubbleActivity.LIST && from != to
