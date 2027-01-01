package com.porch.app.ui.apps.browser

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Region
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.porch.app.FloatingChatFrame
import com.porch.app.PorchApp
import com.porch.app.WhenClosed
import com.porch.app.data.AppState
import com.porch.app.data.DeviceSettings
import com.porch.app.data.ViewAs
import com.porch.app.notify.BinCircle
import com.porch.app.notify.ChatHeads
import com.porch.app.notify.asItIs
import com.porch.app.notify.movesAtOnce
import com.porch.app.notify.overTheBin
import com.porch.app.ui.apps.restAt
import com.porch.app.ui.apps.sideFor
import com.porch.app.ui.components.MessagesHere
import com.porch.app.ui.theme.PorchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * The Browser's bubble outside Porch: when Porch is left with a page made small, it stays over the other apps, and a tap
 * opens that page in a window over them (like a chat head's). Needs Android's permission to show over other apps, the
 * same one chat heads need. Nothing runs in the page while it is small.
 */
internal object BrowserOutside {
    private const val PREFS = "browser_outside"
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val check = Runnable { look() }
    private var bubble: OutsideBubble? = null
    /** The window over other apps, while there is one. */
    var window: FloatingBrowserActivity? = null
    /** The middle of the bubble on the screen: the window grows out of it. */
    var middle = Offset.Zero

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun wanted(c: Context) = prefs(c).getBoolean("on", true)
    /** Switched on and allowed by Android. */
    fun works(c: Context) = wanted(c) && ChatHeads.canDraw(c)
    fun want(c: Context, yes: Boolean) { prefs(c).edit().putBoolean("on", yes).apply(); if (yes && !ChatHeads.canDraw(c)) allow(c) }
    fun allow(c: Context) { runCatching { c.startActivity(ChatHeads.permissionIntent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    /** The first time a page is made small, and only then: may it stay outside Porch too? */
    fun offer(c: Context) {
        if (!wanted(c) || ChatHeads.canDraw(c) || prefs(c).getBoolean("asked", false)) return
        prefs(c).edit().putBoolean("asked", true).apply()
        AppState.toast("Keep this bubble outside Porch too?", "Allow") { allow(c) }
    }

    fun watch(context: Context) {
        app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch { ChatHeads.inUse.collect { inUse -> if (inUse) look() else soon() } }
    }
    /** A moment later: going from one of Porch's screens to another isn't leaving it. */
    fun soon() { main.removeCallbacks(check); main.postDelayed(check, 250) }

    fun look() {
        main.removeCallbacks(check)
        if (!::app.isInitialized) return
        // back in Porch: the bubble in Porch itself takes over
        if (ChatHeads.appVisible) { down(); window?.leave(); return }
        val b = BrowserMini.now
        if (b != null && shows(ChatHeads.inUse.value, window?.up == true, mine(b)) && works(app)) up(b) else down()
    }
    /** Outside Porch, not over a chat head's chat, not while the page's own window is there, and only for whoever uses Porch now. */
    fun shows(porchInUse: Boolean, windowUp: Boolean, mine: Boolean) = !porchInUse && !windowUp && mine
    private fun mine(b: BrowserTabs) = !b.store.closed && b.profile == AppState.me?.id && !ViewAs.on

    private fun up(b: BrowserTabs) { if (bubble == null) bubble = OutsideBubble(app, b, ::open, ::close).takeIf { it.show() } }
    private fun down() { bubble?.gone(); bubble = null }
    private fun close() { BrowserMini.gone(); window?.leave(); down() }
    private fun open() {
        val b = BrowserMini.now
        if (b == null || !mine(b)) { close(); return }
        runCatching { app.startActivity(com.porch.app.notify.overOthers(Intent(app, FloatingBrowserActivity::class.java)), asItIs(app)) }
    }
}

/** What a piece of Compose needs to live in a window of its own, without a screen around it. */
private class Alone : SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry get() = saved.savedStateRegistry
    init { saved.performRestore(null); life.currentState = Lifecycle.State.RESUMED }
    fun end() { life.currentState = Lifecycle.State.DESTROYED }
}

/**
 * The bubble in its own small window. Under a finger it is drawn on one clear layer over the whole screen instead, like the
 * chat heads: some phones move a window half a second behind the finger.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class OutsideBubble(private val app: Context, b: BrowserTabs, private val onOpen: () -> Unit, private val onClose: () -> Unit) : FrameLayout(app) {
    private val wm = app.getSystemService(WindowManager::class.java)
    private val alone = Alone()
    private val one = resources.displayMetrics.density
    private val size = (64 * one).toInt()
    private val edge = (48 * one).toInt()          // the status bar and the phone's own buttons stay free
    private val p = params(size, size, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    private var layer: FrameLayout? = null
    private var copy: ImageView? = null
    private var bin: BinCircle? = null
    private var held = false
    private var downX = 0f; private var downY = 0f; private var moving = false
    private val slop = ViewConfiguration.get(app).scaledTouchSlop

    init {
        setViewTreeLifecycleOwner(alone); setViewTreeSavedStateRegistryOwner(alone)
        addView(ComposeView(app).apply {
            setContent {
                val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
                PorchTheme(settings.theme, settings.dynamicColor) {
                    Box(Modifier, androidx.compose.ui.Alignment.Center) { CompositionLocalProvider(LocalSiteIcons provides b.store.icons) { MiniPill(b.now, wide = false, onOpen, onClose) } }
                }
            }
        }, LayoutParams(size, size))
    }

    private fun params(w: Int, h: Int, how: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        how or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.START; movesAtOnce()
        if (Build.VERSION.SDK_INT >= 30) { setFitInsetsTypes(0); layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    private fun screen() = Point().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(it) }
    private fun room() = screen().let { IntSize(it.x, (it.y - 2 * edge).coerceAtLeast(size)) }
    private fun rest() = restAt(BrowserMini.side, room(), IntSize(size, size)).let { Offset(it.x, it.y + edge) }
    private fun place() { val at = rest(); p.x = at.x.toInt(); p.y = at.y.toInt(); BrowserOutside.middle = at + Offset(size / 2f, size / 2f) }

    fun show(): Boolean { place(); return runCatching { wm.addView(this, p) }.isSuccess }
    fun gone() { endLayer(); runCatching { wm.removeViewImmediate(this) }; alone.end() }

    /** Turned on its side: the other edge is somewhere else now. */
    override fun onConfigurationChanged(c: Configuration?) { super.onConfigurationChanged(c); place(); if (isAttachedToWindow) runCatching { wm.updateViewLayout(this, p) } }

    override fun onInterceptTouchEvent(e: MotionEvent) = true
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; moving = false; held = false }
            MotionEvent.ACTION_MOVE -> {
                if (!moving && hypot(e.rawX - downX, e.rawY - downY) > slop) moving = startLayer()
                if (moving) follow(e.rawX, e.rawY)
            }
            MotionEvent.ACTION_UP -> if (!moving) onOpen() else if (held) onClose() else letGo(e.rawX, e.rawY)
            MotionEvent.ACTION_CANCEL -> endLayer()
        }
        return true
    }

    private fun startLayer(): Boolean {
        endLayer()
        val picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
        val whole = FrameLayout(app)
        val circle = BinCircle(app)
        val moved = ImageView(app).apply { setImageBitmap(picture) }
        whole.addView(circle, LayoutParams((64 * one).toInt(), (64 * one).toInt(), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (72 * one).toInt() })
        whole.addView(moved, LayoutParams(size, size))
        // not "not touchable" from Android 13 on: since 12 that is drawn at 80% only. It takes touches, but nowhere.
        val q = params(-1, -1, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or if (Build.VERSION.SDK_INT >= 33) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        if (Build.VERSION.SDK_INT >= 33) whole.addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (runCatching { checkNotNull(v.rootSurfaceControl).setTouchableRegion(Region()) }.isSuccess) return
                q.flags = q.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                v.post { runCatching { wm.updateViewLayout(v, q) } }
            }
            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        if (runCatching { wm.addView(whole, q) }.isFailure) return false
        layer = whole; copy = moved; bin = circle
        // the real one goes once its picture is on the screen, or there is an empty moment
        moved.postDelayed({ if (copy === moved) alpha = 0f }, 32)
        return true
    }

    private fun follow(x: Float, y: Float) {
        val b = bin ?: return
        copy?.run { translationX = x - size / 2f; translationY = y - size / 2f }
        val now = b.width > 0 && overTheBin(hypot(x - b.left - b.width / 2f, y - b.top - b.height / 2f) / one, held)
        if (now != held) { held = now; b.red = if (now) 1f else 0f; b.open = b.red; if (now) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    }

    /** Back to the nearer side. */
    private fun letGo(x: Float, y: Float) {
        val moved = copy ?: return
        BrowserMini.side = sideFor(Offset(x, y - edge), room(), IntSize(size, size))
        bin?.visibility = View.GONE
        place(); runCatching { wm.updateViewLayout(this, p) }
        val fromX = moved.translationX; val fromY = moved.translationY
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 180; interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { val t = it.animatedValue as Float; moved.translationX = fromX + (p.x - fromX) * t; moved.translationY = fromY + (p.y - fromY) * t
                if (t >= 1f && copy === moved) { alpha = 1f; moved.postDelayed({ if (copy === moved) endLayer() }, 32) } }
        }.start()
    }
    private fun endLayer() { alpha = 1f; layer?.let { runCatching { wm.removeViewImmediate(it) } }; layer = null; copy = null; bin = null }
}

/**
 * The Browser in a window over another app. Minimize, a tap beside it or the phone's Home button make it the bubble again;
 * it is the same Browser with the same tabs, so Porch itself goes on with them when it is opened.
 */
class FloatingBrowserActivity : ComponentActivity() {
    private val shown = MutableTransitionState(false).apply { targetState = true }
    private var checks by mutableIntStateOf(0)
    private var there by mutableStateOf(true)
    /** On the screen, or another app was asked for a file and comes back in a moment. */
    var up = false; private set
    private var asking = false

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (AppState.me == null || ViewAs.on) { finish(); return }
        BrowserOutside.window = this
        setContent {
            val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
            PorchTheme(settings.theme, settings.dynamicColor) {
                WhenClosed(shown, checks, ::leave)
                FloatingChatFrame(shown, ::shrink, 44.dp, { BrowserOutside.middle }) {
                    if (there) {
                        DisposableEffect(Unit) { onDispose { BrowserOutside.soon() } }   // before the Browser, so told after it has gone
                        Column { Spacer(Modifier.height(16.dp)); Box(Modifier.weight(1f)) {
                            // this window has no page of Porch's around it, and signs without a colour of their own were black on dark
                            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onBackground) { BrowserScreen(::shrink) }
                        } }
                    }
                    MessagesHere()
                }
            }
        }
    }

    private fun shrink() { if (shown.targetState) { shown.targetState = false; checks++ } }
    /** Closed, or Porch itself was opened. */
    fun leave() { up = false; there = false; if (BrowserOutside.window === this) BrowserOutside.window = null; finish() }

    override fun onStart() { super.onStart(); up = true; BrowserMini.gone(); BrowserOutside.look() }
    override fun onResume() { super.onResume(); asking = false }
    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: android.os.Bundle?) { asking = true; @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options) }
    override fun onStop() {
        super.onStop()
        if (isFinishing || isChangingConfigurations || asking) return
        up = false
        val b = AppState.me?.let { BrowserTabs.of(this, it.id) }
        if (b == null || !BrowserMini.waits(b.now, byBack = false)) { leave(); return }   // nothing to come back to
        BrowserMini.left(b, byBack = false); BrowserMini.wide = false
        BrowserOutside.soon()
    }
    override fun onDestroy() { if (BrowserOutside.window === this) BrowserOutside.window = null; super.onDestroy() }
}
