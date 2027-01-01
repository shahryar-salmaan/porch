package com.porch.app.notify

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.porch.app.MainActivity
import com.porch.app.R
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Floating chat heads, the way Messenger does them: round pictures in one stack
 * that floats over other apps, the newest chat in front. Drag the stack anywhere,
 * tap it to open the chats (the heads then line up along the top), or drag it
 * into the bin at the bottom to close them all.
 *
 * Off until the person turns it on in Settings, which also asks Android for
 * "Display over other apps". Nothing is shown while Porch itself is open.
 */
object ChatHeads {
    internal const val PREFS = "chat_heads"
    const val CHANNEL = "chat_heads"

    /** On unless the person switched them off. They show only once Android's permission is given ([canDraw]), which nobody can give for them. */
    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        if (!on) context.stopService(Intent(context, ChatHeadService::class.java))
    }

    /** The window's colour, for the sheet that opens in its place next time. */
    fun keepColor(context: Context, color: Int) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("sheet", color).apply()

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Porch's own heads are switched on and allowed (then Android bubbles are left out). */
    fun active(context: Context): Boolean = enabled(context) && canDraw(context)

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    // Is any Porch screen on top right now?
    @Volatile var appVisible = false
        private set(v) { field = v; inUse.value = v || windowVisible }

    /** Porch or a chat head's window is on screen: only then does the app keep asking the server for things. */
    val inUse = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Is the chat window a head opens on screen? Chatting there counts as using Porch (green dot). */
    @Volatile var windowVisible = false
        set(v) { field = v; inUse.value = v || appVisible }

    fun watchApp(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            var started = 0
            override fun onActivityStarted(a: Activity) {
                // The chat window a head opens keeps the heads on screen.
                if (a is com.porch.app.FloatingChatActivity || a is com.porch.app.ui.apps.browser.FloatingBrowserActivity) return
                started++; appVisible = true
                // The heads stay while you use Porch; only a chat screen puts them aside (see setInAppChat).
            }
            override fun onActivityStopped(a: Activity) {
                if (a is com.porch.app.FloatingChatActivity || a is com.porch.app.ui.apps.browser.FloatingBrowserActivity) return
                started--; appVisible = started > 0
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    /** The chat open on screen in Porch itself (not a head's window), or null. Heads step aside for it. */
    @Volatile var inAppChat: String? = null
        private set

    /** Called by the chat screen as it shows (id) and leaves (null): the heads fade out while you're in a chat. */
    fun setInAppChat(id: String?) {
        val was = inAppChat != null
        inAppChat = id
        if (was != (id != null)) ChatHeadService.current?.setCovered(id != null)
    }

    /** A new message will show on a chat head (so no pop-up banner is needed): anywhere but a chat screen. */
    fun willShow(context: Context): Boolean = (enabled(context) || up.value) && canDraw(context) && !(appVisible && inAppChat != null)

    /** Called for each new message; shows or updates that chat's head when allowed. */
    fun show(context: Context, chatId: String, title: String, avatarUrl: String?, preview: String?, recipientId: String?): Boolean {
        if (!willShow(context) || recipientId == null || com.porch.app.data.AppState.me?.id != recipientId) return false
        val i = Intent(context, ChatHeadService::class.java)
            .putExtra("chat_id", chatId).putExtra("title", title).putExtra("avatar", avatarUrl).putExtra("preview", preview)
            .putExtra("profile_id", recipientId)
        return runCatching {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }.isSuccess
    }

    /** Are any heads on screen? */
    val up = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * Puts chat heads up because the person asked (even if they don't pop up by themselves):
     * the one for [chatId], or just the one with all chats. False when Android's permission has to be
     * given first; then [finishOpen] carries on once they come back.
     */
    fun open(context: Context, chatId: String = com.porch.app.BubbleActivity.LIST): Boolean {
        if (com.porch.app.data.ViewAs.on) { com.porch.app.data.AppState.toast("Chat heads are off in the read-only view."); return false }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!canDraw(context)) {
            prefs.edit().putString("open_after", chatId).apply()
            com.porch.app.data.AppState.toast("Allow Porch to display over other apps, then come back.")
            runCatching { context.startActivity(permissionIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return false
        }
        val i = Intent(context, ChatHeadService::class.java).putExtra("chat_id", chatId).putExtra("manual", true)
            .putExtra("profile_id", com.porch.app.data.AppState.me?.id ?: return false)
        return runCatching {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }.isSuccess
    }

    fun finishOpen(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val chatId = prefs.getString("open_after", null) ?: return
        prefs.edit().remove("open_after").apply()
        if (canDraw(context)) open(context, chatId)
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val ch = NotificationChannel(CHANNEL, "Chat heads", NotificationManager.IMPORTANCE_MIN).apply {
            description = "A quiet note while chat heads are on screen"
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }
}

/**
 * The window jumps to each new place at once. Otherwise Android glides it there by itself, starting that glide
 * over with every new place: while you drag, the heads then float along far behind your finger.
 */
internal fun WindowManager.LayoutParams.movesAtOnce() {
    if (Build.VERSION.SDK_INT >= 34) { setCanPlayMoveAnimation(false); return }
    // Older Androids have the same switch without a public name (0x40, "no move animation"). Without it they only glide.
    runCatching {
        val flags = WindowManager.LayoutParams::class.java.getField("privateFlags")
        flags.setInt(this, flags.getInt(this) or 0x40)
    }
}

/** How long the heads take between the stack and the row. Messenger's take about this long. */
internal const val HEADS_MS = 230L
/** How long dropping the heads in the bin takes, until the bin is gone too. */
private const val LEAVE_MS = 540L

/**
 * A firm spring, like Messenger's heads: most of the way there at once, hardly any overshoot.
 * (A damped spring worked out over the animation's time, 0..1.)
 */
internal object Spring : android.animation.TimeInterpolator {
    private const val Z = 0.85f          // damping: lower bounces more
    private const val W = 8f             // how fast it swings
    private val wd = W * kotlin.math.sqrt(1 - Z * Z)
    override fun getInterpolation(t: Float): Float {
        if (t >= 1f) return 1f
        val e = kotlin.math.exp(-Z * W * t)
        return 1 - e * (kotlin.math.cos(wd * t) + (Z * W / wd) * kotlin.math.sin(wd * t))
    }
}

/** How far above the middle of the bin the heads are held, in dp: its open lid stays in sight. */
private const val HOLD = 54

/** How many chats can have a head at once, next to the Porch logo that opens the chat list. */
internal const val MOST_HEADS = 4

/** The chat whose head makes room for a new one: the one used longest ago ([used]: when each last was), never the [open] one. */
internal fun headToReplace(used: Map<String, Long>, open: String?, most: Int = MOST_HEADS): String? =
    if (used.size < most) null else used.filterKeys { it != open }.minByOrNull { it.value }?.key

/** Does the bin hold a head whose middle is [away] dp from it? It takes hold close by, and lets go a little further off. */
internal fun overTheBin(away: Float, held: Boolean) = away < if (held) 118f else 88f

/** The bin the heads are dropped in; [red] (0..1) while it holds them, [open] (0..1) is how far its lid is up. */
@SuppressLint("ViewConstructor")
internal class BinCircle(context: Context) : View(context) {
    var red = 0f
        set(v) { if (field != v) { field = v; invalidate() } }
    var open = 0f
        set(v) { if (field != v) { field = v; invalidate() } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val body = android.graphics.Path().apply {
        moveTo(23f, 28.5f); lineTo(41f, 28.5f); lineTo(39.8f, 43.5f); quadTo(39.6f, 46f, 37f, 46f); lineTo(27f, 46f); quadTo(24.4f, 46f, 24.2f, 43.5f); close()
    }
    override fun onDraw(canvas: Canvas) {
        canvas.scale(width / 64f, width / 64f)
        fun mix(a: Int, b: Int) = (a + (b - a) * red).toInt()
        val back = Color.argb(mix(235, 255), mix(44, 255), mix(44, 48), mix(48, 64))
        paint.style = Paint.Style.FILL; paint.color = back
        canvas.drawCircle(32f, 32f, 32f, paint)
        paint.color = Color.WHITE
        canvas.drawPath(body, paint)
        paint.color = back; paint.strokeWidth = 1.8f
        for (x in listOf(29f, 35f)) canvas.drawLine(x, 33f, x, 41f, paint)
        // the lid, hinged at its left end
        canvas.save()
        canvas.translate(0f, -2f * open); canvas.rotate(-32f * open, 21f, 25f)
        paint.color = Color.WHITE; paint.strokeWidth = 2.8f
        canvas.drawLine(22f, 25f, 42f, 25f, paint)
        paint.strokeWidth = 2.4f
        canvas.drawLine(29.5f, 22f, 34.5f, 22f, paint)
        canvas.restore()
    }
}

/**
 * The chat's window comes up as it is: Porch moves it itself. The window's style says so too, but some phones don't
 * listen to that and faded it in over a quarter of a second, with the app below shining through (1 Jan 2027).
 */
internal fun asItIs(context: Context): android.os.Bundle? =
    android.app.ActivityOptions.makeCustomAnimation(context, R.anim.stay_still, R.anim.stay_still).toBundle()

/**
 * For Porch's windows over another app. Without "no user action" Android tells that app its person is leaving, and
 * YouTube then shrinks itself into its small window although it is still there behind the chat (1 Jan 2027).
 */
internal fun overOthers(i: Intent): Intent =
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

/**
 * The chat's window as it is while Android still brings the real one up: a plain sheet that grows out of the heads with
 * the tap. The real window comes up behind it, already in its place, and this one fades away once the chat is drawn.
 */
@SuppressLint("ViewConstructor")
internal class OpeningSheet(context: Context, color: Int, private val top: Float, private val round: Float, private val fromX: Float, private val fromY: Float) : View(context) {
    /** 0: not there, 1: as large as the window. */
    var grown = 0f
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    override fun onDraw(canvas: Canvas) {
        if (grown <= 0f) return
        val seen = (grown * 1.7f).coerceIn(0f, 1f)
        canvas.drawColor(Color.argb((115 * seen).toInt(), 0, 0, 0))
        val s = grown.coerceIn(0.02f, 1f)
        canvas.scale(s, s, fromX, fromY)
        paint.alpha = (255 * seen).toInt()
        canvas.drawRoundRect(0f, top, width.toFloat(), height + round, round, round, paint)
    }
}

class ChatHeadService : Service() {
    private val LIST = com.porch.app.BubbleActivity.LIST
    companion object {
        /** The running service (same process), so the chat window can tell it when it closes. */
        @Volatile var current: ChatHeadService? = null
            private set
        /** Takes every head off the screen (after signing out). */
        fun stopAll() {
            val svc = current ?: return
            android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { svc.stopSelf() } }
        }
        /** Set by the open chat window: tapping its head again puts the chat away. */
        @Volatile var minimize: (() -> Unit)? = null
        /** The [OpeningSheet] is up: the real window stands in its place at once instead of growing too. */
        val sheetUp = androidx.compose.runtime.mutableStateOf(false)
        /** How far the opening has come (0..1): the real window grows with the sheet, so the chat itself comes out of the head. */
        val grown = androidx.compose.runtime.mutableFloatStateOf(1f)
        /** When the heads will have arrived at the row (uptime). Until then nothing heavy should be done. */
        @Volatile var flyingUntil = 0L
            private set
    }

    private lateinit var wm: WindowManager
    /** The chat open in the window, or null when the heads float freely. */
    private var openId: String? = null
    private var profileId: String? = null
    /** Where the stack sits while the heads float (the front head's corner). */
    private var stackX = 0
    private var stackY = 0
    /** Back to front: the chat list head is always at the back, the newest chat in front. */
    private val order = ArrayList<String>()
    /** A finger is on a head: don't reorder windows under it. */
    private var touching = false
    /** The head under it. */
    private var holding: String? = null
    /** The windows as they lie on each other, back to front; see [restack]. */
    private val lying = ArrayList<String>()
    private val main = Handler(Looper.getMainLooper())
    private val heads = LinkedHashMap<String, Head>()

    private inner class Head(val chatId: String, val view: FrameLayout, val image: ImageView, val badge: TextView,
                             val params: WindowManager.LayoutParams) {
        var count = 0
        /** When a message last came in, or you last opened it. */
        var used = android.os.SystemClock.elapsedRealtime()
        var moving: android.animation.ValueAnimator? = null
        /** Where [moving] is taking it. */
        var toX = 0
        var toY = 0
        /** The picture shown (to notice when it changes) and the name. */
        var url: String? = null
        var title: String? = null
    }

    private val work = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob())

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private val overlayType get() = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    /**
     * Places a window by the whole screen, measured from the very top. Otherwise newer Androids
     * start it below the status bar, and adding the status bar's height ourselves counted it twice:
     * the row of heads then sat on top of the chat window.
     */
    private fun WindowManager.LayoutParams.wholeScreen() {
        flags = flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        movesAtOnce()
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        current = this
        ChatHeads.up.value = true
        if (ChatHeads.inAppChat != null) covers = 1   // started while a chat is on screen: stay out of the way
        stackX = resources.displayMetrics.widthPixels - dp(64)
        stackY = dp(160)
        ChatHeads.createChannel(this)
        val open = android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, ChatHeads.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setContentTitle("Chat heads are on")
            .setContentText("Drag the chat heads into the bin to close them.")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(this, 7001, n,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val chatId = intent?.getStringExtra("chat_id")
        if (chatId == null || !Settings.canDrawOverlays(this)) { if (heads.isEmpty()) stopSelf(); return START_NOT_STICKY }
        val recipient = intent.getStringExtra("profile_id")
        if (recipient == null || recipient != com.porch.app.data.AppState.me?.id ||
            (profileId != null && profileId != recipient)) {
            stopSelf()
            return START_NOT_STICKY
        }
        profileId = recipient
        if (LIST !in heads) addListHead()
        if (intent.getBooleanExtra("manual", false)) {
            // Put up by hand from the chat list: no count, sound or preview.
            if (chatId != LIST) { if (chatId in heads) bringToFront(chatId) else addOpenedHead(chatId) }
            if (openId != null) lineUp() else layoutStack()
            return START_NOT_STICKY
        }
        val isNew = chatId !in heads
        val head = heads[chatId] ?: addHead(chatId)
        if (chatId == openId) return START_NOT_STICKY
        // The newest chat comes to the front of the stack (left alone while you read another chat).
        if (isNew || openId == null) bringToFront(chatId)
        head.count++
        head.used = android.os.SystemClock.elapsedRealtime()
        if (openId != null) lineUp() else layoutStack()
        head.view.contentDescription = "Chat head: ${intent.getStringExtra("title") ?: "chat"}"
        // little "pop" so a new message is noticed
        // Messenger style: the message shows in a little bubble by the stack, with a short sound
        // or buzz, instead of a pop-up banner (the notification waits quietly in the shade).
        if (openId == null) intent.getStringExtra("preview")?.takeIf { it.isNotBlank() }?.let { showPreview(chatId, intent.getStringExtra("title"), it) }
        alert()
        val size = if (openId == null) 1f else 0.86f   // heads in the top row are a little smaller
        head.view.scaleX = 0.6f; head.view.scaleY = 0.6f
        head.view.animate().scaleX(size).scaleY(size).alpha(1f).setInterpolator(OvershootInterpolator()).setDuration(260).start()
        val url = intent.getStringExtra("avatar") ?: head.url
        if (!isNew && url != null && url == head.url && head.image.drawable != null) return START_NOT_STICKY
        head.url = url; head.title = intent.getStringExtra("title")
        // never an empty circle: their initials until the picture is here, and a picture stays until the new one is
        if (head.image.drawable == null || url == null) paint(head, letter(head.title ?: "?"))
        if (url != null) thread {
            val bmp = Notifier.loadBitmap(this, url) ?: return@thread
            main.post { if (head.url == url) paint(head, circle(bmp, dp(60))) }
        }
        return START_NOT_STICKY
    }

    /** A head's picture, also on the layer while the heads are drawn there. */
    private fun paint(h: Head, picture: Bitmap) {
        h.image.setImageBitmap(picture)
        drag?.pieces?.firstOrNull { it.id == h.chatId }?.image?.setImageBitmap(picture)
    }

    // What a head is made of: the picture, its count, and the two together.
    private fun picture() = ImageView(this).apply {
        layoutParams = FrameLayout.LayoutParams(dp(60), dp(60))
        elevation = dp(6).toFloat()
        // The picture itself is already a smooth circle (see circle()). No white backing and no
        // outline clipping: both left a jagged, pale ring around the photo. The oval outline is
        // only for the soft shadow.
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        scaleType = ImageView.ScaleType.FIT_XY
    }

    private fun badge() = TextView(this).apply {
        setTextColor(Color.WHITE)
        textSize = 11f
        gravity = Gravity.CENTER
        minWidth = dp(20); minHeight = dp(20)
        setPadding(dp(5), 0, dp(5), 0)
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.rgb(255, 48, 64)); setStroke(dp(2), Color.WHITE) }
        elevation = dp(8).toFloat()
        layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
    }

    private fun holder(image: View, badge: View) = FrameLayout(this).apply {
        setPadding(dp(4), dp(4), dp(4), dp(4))
        addView(image); addView(badge)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addHead(chatId: String): Head {
        if (chatId != LIST) headToReplace(heads.filterKeys { it != LIST && it != holding }.mapValues { it.value.used }, openId)?.let { removeHead(it) }
        val image = picture(); val badge = badge(); val frame = holder(image, badge)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = stackX
            y = stackY
            wholeScreen()
        }
        val head = Head(chatId, frame, image, badge, params)
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        var rowOf: String? = null   // the chat that was open as the finger came down, or null: they lay stacked
        var velocity: android.view.VelocityTracker? = null
        frame.setOnTouchListener { _, e ->
            if (drag?.leaving == true) return@setOnTouchListener true   // on their way out
            velocity?.addMovement(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    velocity?.recycle(); velocity = android.view.VelocityTracker.obtain().also { it.addMovement(e) }
                    touching = true; holding = chatId; rowOf = openId
                    drag?.let { finishDrag() }   // caught while still settling
                    head.moving?.cancel()
                    if (openId == null) heads.values.forEach { it.moving?.cancel() }
                    downX = e.rawX; downY = e.rawY; moved = false
                    if (openId == null) { startX = stackX; startY = stackY } else { startX = params.x; startY = params.y }
                    // ready before the finger lifts: from here the heads can follow it, fly up with the chat, or fly home
                    startDrag(order.asReversed().toList()); drag?.pressed = true
                    (drag?.pieces?.firstOrNull { it.id == chatId }?.view ?: frame).animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > slop) {
                        moved = true; removePreview()
                        if (openId != null) { finishDrag(); startDrag(listOf(chatId)) }   // one chat, out of the row
                        else if (drag?.pressed != true || drag?.goal != null || rowOf != null) {
                            // The chat's window closed under the finger: they all come along. (Only the first three did, or
                            // only this one, and the Porch head stayed behind: 31 Dec 2026.)
                            finishDrag(); heads.values.forEach { it.moving?.cancel() }
                            bringToFront(chatId); startDrag(listOf(chatId) + order.asReversed().filter { it != chatId })
                        }
                        drag?.run { pressed = false; showBin() }
                        buzz(frame, android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    if (moved) {
                        if (openId == null) {
                            stackX = startX + dx.toInt(); stackY = startY + dy.toInt()
                        }
                        drag?.let { d ->
                            val was = d.held
                            d.to(startX + dx, startY + dy)
                            // felt when the bin takes them, and lighter when they are pulled off it again
                            if (d.held != was) buzz(frame, if (d.held) android.view.HapticFeedbackConstants.LONG_PRESS else android.view.HapticFeedbackConstants.CLOCK_TICK)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    touching = false; holding = null
                    main.post { restack() }
                    velocity?.computeCurrentVelocity(1000)
                    val vx = velocity?.xVelocity ?: 0f; val vy = velocity?.yVelocity ?: 0f
                    velocity?.recycle(); velocity = null
                    frame.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    val close = moved && e.actionMasked == MotionEvent.ACTION_UP && drag?.held == true
                    if (!close) drag?.hideBin()
                    val stacked = openId == null
                    when {
                        close -> close(chatId, all = stacked)
                        moved && !stacked -> settle { startX to startY }
                        moved -> snapStack(vx, vy)
                        e.actionMasked == MotionEvent.ACTION_UP -> when {
                            // tapped in the row while the window was closing: that chat, or none when it was the one closing
                            stacked && rowOf != null -> if (chatId != rowOf) openChat(chatId)
                            stacked -> openChat(order.lastOrNull { it != LIST } ?: LIST)   // the front chat
                            chatId == openId -> minimize?.invoke()
                            else -> openChat(chatId)
                        }
                        drag?.pressed == true -> finishDrag()   // the system took the touch away
                    }
                    // a tap that moved nothing: the real heads again
                    main.post { if (!touching && drag?.pressed == true) finishDrag() }
                }
            }
            true
        }
        if (drag != null) { image.alpha = 0f; badge.alpha = 0f }   // the drag layer is showing the heads
        if (covers > 0) { frame.alpha = 0f; params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE }
        // the permission can be taken away at any moment, and some phones refuse although it is given: then no heads, never a crash
        if (runCatching { wm.addView(frame, params) }.isFailure) { stopSelf(); return head }
        heads[chatId] = head; lying.add(chatId)
        if (chatId == LIST) order.add(0, chatId) else order.add(chatId)
        return head
    }

    /** Puts a chat's head in front (newest), keeping the chat list head at the back. */
    private fun bringToFront(chatId: String) {
        if (chatId == LIST) return
        order.remove(chatId); order.add(chatId)
        restack()
    }

    /**
     * The windows lie on each other as in [order]. One added later is drawn on top, so those that lie wrong are added
     * again. Not while a finger is on a head, and not while they fly: then a little later, when nobody sees it.
     */
    private fun restack() {
        if (touching || flying || drag != null && !unseenNow) return
        val from = order.indices.firstOrNull { lying.getOrNull(it) != order[it] } ?: return
        order.drop(from).forEach { id -> heads[id]?.let { h -> runCatching { wm.removeView(h.view); wm.addView(h.view, h.params) } } }
        lying.clear(); lying.addAll(order)
    }
    /** The real heads are hidden behind the layer: their windows may jump. */
    private var unseenNow = false

    /** The chat in front, and if it has nothing new but one behind it does, that one: a count is never on the wrong picture. */
    private fun chooseFront() {
        val top = order.lastOrNull { it != LIST } ?: return
        if ((heads[top]?.count ?: 0) == 0) order.lastOrNull { it != LIST && (heads[it]?.count ?: 0) > 0 }?.let { bringToFront(it) }
    }

    /**
     * The floating stack, like Messenger: the newest chat in front, the next two peeking out
     * just under it, the rest hidden behind. The front head shows its own unread count only;
     * if it has none but a chat behind it does, that chat comes to the front, so a count is
     * never shown on the wrong person's picture.
     */
    private fun layoutStack(animate: Boolean = true) {
        if (openId != null || drag != null) return   // (a drag ends with this)
        chooseFront()
        val front = order.reversed()
        front.forEachIndexed { depth, id ->
            val h = heads[id] ?: return@forEachIndexed
            val shown = depth <= 2
            val x = stackX; val y = stackY + minOf(depth, 2) * dp(7)
            if (animate) moveTo(h, x, y) else { h.moving?.cancel(); h.params.x = x; h.params.y = y; runCatching { wm.updateViewLayout(h.view, h.params) } }
            val scale = 1f - minOf(depth, 2) * 0.07f
            h.view.animate().scaleX(scale).scaleY(scale).alpha(if (shown) 1f else 0f).setDuration(if (animate) 160 else 0).start()
            if (depth == 0 && h.count > 0) {
                h.badge.text = if (h.count > 9) "9+" else "${h.count}"; h.badge.visibility = View.VISIBLE
            } else h.badge.visibility = View.GONE
            badgeInside(h)
        }
    }

    /**
     * Like Messenger, the red count sits on the side facing the middle of the screen: on the
     * left of the head when the stack is against the right edge, on the right when it's on the left.
     */
    private fun badgeInside(h: Head) {
        val onRight = stackX + dp(34) >= resources.displayMetrics.widthPixels / 2
        val g = Gravity.TOP or if (onRight) Gravity.START else Gravity.END
        val lp = h.badge.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.gravity != g) { lp.gravity = g; h.badge.layoutParams = lp }
    }

    private var preview: PreviewBubble? = null
    private val hidePreview = Runnable { dismissPreview() }

    /**
     * The new message in a little speech bubble beside the stack, like Messenger: who it's
     * from, then the message (two lines at most), with a tail pointing at the head. It pops
     * out of the head, stays a few seconds (longer for longer messages), and a newer message
     * replaces the words in place. Tap it to open the chat; swipe it sideways to dismiss it.
     */
    private fun showPreview(chatId: String, title: String?, text: String) {
        if (covers > 0 || drag != null && drag?.goal == null) return   // a photo is open, or a finger drags them: no previews on top of it
        val w = resources.displayMetrics.widthPixels
        val onRight = stackX + dp(34) >= w / 2
        val old = preview
        if (old != null && old.chatId == chatId && old.onRight == onRight) {
            // the same chat again: change the words, keep the bubble (no flicker)
            old.set(title, text)
            old.view.restoreChatPreview()
            old.view.scaleX = 0.96f; old.view.scaleY = 0.96f
            old.view.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(2.5f)).setDuration(220).start()
            place(old)
            holdPreview(text)
            return
        }
        removePreview()
        val bubble = PreviewBubble(chatId, onRight, (w * 0.56f).toInt().coerceAtMost(dp(280)))
        val v = bubble.view
        v.setOnClickListener { removePreview(); openChat(chatId) }
        // swipe sideways to dismiss
        var downX = 0f; var dragging = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; dragging = false; main.removeCallbacks(hidePreview) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    if (!dragging && kotlin.math.abs(dx) > ViewConfiguration.get(this).scaledTouchSlop) dragging = true
                    if (dragging) { v.translationX = dx; v.alpha = (1f - kotlin.math.abs(dx) / dp(160)).coerceIn(0.2f, 1f) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val dx = e.rawX - downX
                        if (kotlin.math.abs(dx) > dp(70)) {
                            v.animate().translationX(if (dx > 0) dp(300).toFloat() else -dp(300).toFloat()).alpha(0f).setDuration(160)
                                .withEndAction { if (preview === bubble) removePreview() }.start()
                        } else {
                            v.animate().translationX(0f).alpha(1f).setDuration(180).start()
                            main.postDelayed(hidePreview, 2500)
                        }
                        return@setOnTouchListener true
                    }
                    main.postDelayed(hidePreview, 2500)
                }
            }
            dragging
        }
        bubble.set(title, text)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or if (onRight) Gravity.END else Gravity.START; wholeScreen() }
        bubble.params = p
        place(bubble)
        if (runCatching { wm.addView(v, p) }.isFailure) return
        preview = bubble
        // pops out of the head
        v.alpha = 0f; v.scaleX = 0.4f; v.scaleY = 0.4f
        v.post {
            if (preview !== bubble || v.alpha == 1f) return@post
            v.pivotX = if (onRight) v.width.toFloat() else 0f
            v.pivotY = v.height / 2f
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(1.6f)).setDuration(260).start()
        }
        holdPreview(text)
    }

    /** Beside the head, its middle level with the head's middle. */
    private fun place(b: PreviewBubble) {
        val w = resources.displayMetrics.widthPixels
        b.view.measure(View.MeasureSpec.makeMeasureSpec(b.maxWidth, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED)
        val p = b.params ?: return
        val gap = dp(4)
        p.x = if (b.onRight) (w - stackX) + gap else stackX + dp(68) + gap
        p.y = (stackY + dp(34) - b.view.measuredHeight / 2).coerceAtLeast(statusBarHeight())
        if (b.view.isAttachedToWindow) runCatching { wm.updateViewLayout(b.view, p) }
    }

    /** How long it stays: a little longer for a longer message. */
    private fun holdPreview(text: String) {
        main.removeCallbacks(hidePreview)
        main.postDelayed(hidePreview, (3500L + text.length * 45L).coerceAtMost(7000L))
    }

    /** Goes back into the head. */
    private fun dismissPreview() {
        val b = preview ?: return
        b.view.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(160)
            .withEndAction { if (preview === b) removePreview() }.start()
    }

    private fun removePreview() {
        main.removeCallbacks(hidePreview)
        preview?.let { it.view.animate().cancel(); runCatching { wm.removeView(it.view) } }
        preview = null
    }

    /**
     * A themed bubble that hugs short text and caps long messages at about half the
     * screen width, with a small tail toward the head.
     */
    private inner class PreviewBubble(val chatId: String, val onRight: Boolean, val maxWidth: Int) {
        var params: WindowManager.LayoutParams? = null
        private val tail = dp(7)
        private val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        private val body = TextView(this@ChatHeadService).apply {
            textSize = 15f
            setTextColor(if (dark) Color.rgb(237, 243, 255) else Color.rgb(27, 41, 64))
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.1f)
            runCatching { androidx.core.content.res.ResourcesCompat.getFont(this@ChatHeadService, R.font.tiktok_regular) }.getOrNull()?.let { typeface = it }
            // the text wraps inside the bubble instead of stretching it across the screen
            this.maxWidth = this@PreviewBubble.maxWidth - dp(28) - tail
        }
        val view = android.widget.LinearLayout(this@ChatHeadService).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(14) + if (onRight) 0 else tail, dp(10), dp(14) + if (onRight) tail else 0, dp(11))
            val fill = if (dark) Color.rgb(31, 44, 66) else Color.rgb(239, 246, 255)
            val outline = if (dark) Color.rgb(86, 111, 147) else Color.rgb(170, 193, 223)
            background = TailBubble(fill, dp(20).toFloat(), tail.toFloat(), onRight, outline)
            elevation = dp(10).toFloat()
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            addView(body, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
        fun set(title: String?, text: String) {
            body.text = text
            view.contentDescription = if (title.isNullOrBlank()) text else "$title: $text"
        }
    }

    /** Rounded rectangle with a little tail on one side, at the middle (pointing at the head). */
    private class TailBubble(color: Int, private val r: Float, private val tail: Float, private val right: Boolean, stroke: Int) :
        android.graphics.drawable.Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = stroke; style = Paint.Style.STROKE; strokeWidth = 1.5f }
        private val path = android.graphics.Path()
        override fun onBoundsChange(b: android.graphics.Rect) {
            path.reset()
            val l = b.left + if (right) 0f else tail
            val rr = b.right - if (right) tail else 0f
            path.addRoundRect(l, b.top.toFloat(), rr, b.bottom.toFloat(), r, r, android.graphics.Path.Direction.CW)
            val cy = b.exactCenterY()
            val t = android.graphics.Path()
            if (right) { t.moveTo(rr - 2, cy - tail); t.lineTo(b.right.toFloat(), cy); t.lineTo(rr - 2, cy + tail) }
            else { t.moveTo(l + 2, cy - tail); t.lineTo(b.left.toFloat(), cy); t.lineTo(l + 2, cy + tail) }
            t.close()
            path.op(t, android.graphics.Path.Op.UNION)
        }
        override fun draw(c: Canvas) { c.drawPath(path, fill); if (edge.color != 0) c.drawPath(path, edge) }
        override fun getOutline(o: android.graphics.Outline) {
            // the shadow follows the rounded part
            val b = bounds
            o.setRoundRect((b.left + if (right) 0f else tail).toInt(), b.top, (b.right - if (right) tail else 0f).toInt(), b.bottom, r)
        }
        override fun setAlpha(a: Int) { fill.alpha = a }
        override fun setColorFilter(f: android.graphics.ColorFilter?) { fill.colorFilter = f }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** A short sound or buzz, as the phone's ring mode says; silent in Do Not Disturb. */
    private fun alert() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
            val audio = getSystemService(android.media.AudioManager::class.java)
            when (audio.ringerMode) {
                android.media.AudioManager.RINGER_MODE_NORMAL -> android.media.RingtoneManager.getRingtone(
                    this, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION))?.play()
                android.media.AudioManager.RINGER_MODE_VIBRATE -> {
                    val vib = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.os.VibratorManager::class.java).defaultVibrator
                        else @Suppress("DEPRECATION") getSystemService(android.os.Vibrator::class.java)
                    if (Build.VERSION.SDK_INT >= 26) vib.vibrate(android.os.VibrationEffect.createOneShot(120, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                }
                else -> Unit
            }
        }
    }

    /** After a drag the stack settles against the nearest side of the screen. */
    private fun snapStack(vx: Float = 0f, vy: Float = 0f) {
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        // A flick decides the side and carries the stack on a little, like Messenger.
        val fling = dp(600)
        val right = when {
            vx > fling -> true
            vx < -fling -> false
            else -> stackX + dp(34) >= w / 2
        }
        stackX = if (right) w - dp(64) else -dp(4)
        stackY = (stackY + (vy * 0.12f).toInt()).coerceIn(statusBarHeight(), h - dp(200))
        settle { depth -> stackX to stackY + minOf(depth, 2) * dp(7) }
    }

    /**
     * While a finger drags heads, they are drawn on one clear layer over the whole screen and move there, like
     * Messenger's. (Before, each head's own window was moved for every step of the finger; on some phones the system
     * falls behind with that, and the heads floated along half a second late.) The real windows stay where they are,
     * unseen, and take the heads' place again once they have settled.
     */
    private inner class Drag(ids: List<String>) : android.view.Choreographer.FrameCallback {
        inner class Piece(val id: String, val view: FrameLayout, val image: ImageView, val badge: TextView, var x: Float, var y: Float) {
            /** 0 for a head hidden behind the others. */
            val seen = view.alpha
            fun put(toX: Float, toY: Float) { x = toX; y = toY; view.translationX = toX; view.translationY = toY }
        }
        val layer = FrameLayout(this@ChatHeadService)
        /** Front head first. */
        val pieces = ids.mapIndexedNotNull { i, id -> piece(id, i) }.toMutableList()
        private fun piece(id: String, depth: Int): Piece? {
            val h = heads[id] ?: return null
            val image = picture().apply { setImageDrawable(h.image.drawable?.let { it.constantState?.newDrawable(resources) ?: it }) }
            val badge = badge().apply { text = h.badge.text; visibility = h.badge.visibility
                (layoutParams as FrameLayout.LayoutParams).gravity = (h.badge.layoutParams as FrameLayout.LayoutParams).gravity }
            val hidden = openId == null && depth > 2
            return Piece(id, holder(image, badge).apply { scaleX = h.view.scaleX; scaleY = h.view.scaleY; alpha = if (hidden) 0f else 1f }, image, badge, 0f, 0f).apply { put(h.params.x.toFloat(), h.params.y.toFloat()) }
        }
        /** Heads that aren't on the layer yet come along too, behind the others. */
        fun join(all: List<String>) = all.forEach { id ->
            if (pieces.none { it.id == id }) piece(id, pieces.size)?.let { pieces += it; layer.addView(it.view, layer.indexOfChild(bin) + 1, FrameLayout.LayoutParams(dp(68), dp(68))) }
        }
        /** The window to come, see [OpeningSheet]. */
        var sheet: OpeningSheet? = null
        /** They have arrived, but the sheet is still up. */
        var landed = false
        val fresh get() = frames < 3
        /** Counted in time too: on a fast screen three frames are over before the layer is seen, and another head shone through for a moment. */
        private val since = android.os.SystemClock.uptimeMillis()
        var settling: android.animation.ValueAnimator? = null
        private var x = pieces.firstOrNull()?.x ?: 0f
        private var y = pieces.firstOrNull()?.y ?: 0f
        private var frames = 0
        private var over = false

        /** Only touched, not dragged: a tap makes the heads fly on this layer, see [fly]. */
        var pressed = false
        /** Where they are flying to. */
        var goal: List<Any?>? = null
        /** Done once the real heads can't be seen any more, so nobody sees them jump. */
        private var unseen: (() -> Unit)? = null
        fun whenUnseen(then: () -> Unit) { if (frames >= 4) { unseen = null; then() } else unseen = then }
        /** Sets off once this layer is surely on the screen. */
        var start: (() -> Unit)? = null

        // The bin (the owner's wish, like deleting a screenshot): it rises from the bottom over a dark shade, leans a
        // little towards the heads, and when they come close its lid opens, it turns red and holds them just above it.
        /** The bin holds the heads: letting go now closes them. */
        var held = false
            private set
        var leaving = false
            private set
        private val shade = View(this@ChatHeadService).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(Color.argb(210, 0, 0, 0), Color.argb(90, 0, 0, 0), Color.TRANSPARENT)); alpha = 0f
        }
        private val bin = BinCircle(this@ChatHeadService).apply { alpha = 0f; contentDescription = "Drop here to close" }
        private var wanted = false     // the bin is up, or going away
        private var risen = 0f
        private var pull = 0f          // 0 at the finger, 1 over the bin
        private val room = dp(68)      // a head with its room around it
        private fun binX() = bin.left + bin.width / 2f
        private fun binY() = bin.top + bin.height / 2f

        fun showBin() { wanted = true }
        fun hideBin() { wanted = false; held = false }

        /** The heads drop into the bin, its lid shuts ([landed]), the bin fades, then [done]. */
        fun leave(landed: () -> Unit, done: () -> Unit) {
            leaving = true
            val sizes = pieces.map { it.view.scaleX }; val places = pieces.map { it.x to it.y }
            val big = bin.scaleX
            var shut = false
            fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
            val anim = android.animation.ValueAnimator.ofFloat(0f, LEAVE_MS.toFloat()).setDuration(LEAVE_MS)
            settling = anim
            anim.interpolator = null   // each part has its own
            anim.addUpdateListener {
                val t = it.animatedValue as Float
                pieces.forEachIndexed { i, p ->
                    val f = part(t, i * 25f, 190f + i * 25f).let { f -> f * f }   // slowly at first, like something let go
                    val (fromX, fromY) = places[i]
                    p.put(fromX + (binX() + bin.translationX - room / 2f - fromX) * f, fromY + (binY() + bin.translationY - room / 2f - fromY) * f)
                    val size = sizes[i] * (1 - 0.85f * f)
                    p.view.scaleX = size; p.view.scaleY = size
                    p.view.alpha = p.seen * (1 - part(f, 0.7f, 1f))
                }
                if (!shut && t >= 215f) { shut = true; landed() }
                val lid = part(t, 215f, 300f)
                bin.open = (1 - lid * lid)
                // a small gulp as the lid shuts
                val gulp = kotlin.math.sin(part(t, 200f, 360f) * Math.PI).toFloat()
                val away = part(t, 380f, LEAVE_MS.toFloat())
                bin.scaleX = big * (1 + 0.07f * gulp) * (1 - 0.25f * away); bin.scaleY = big * (1 - 0.05f * gulp) * (1 - 0.25f * away)
                bin.alpha = 1 - away; shade.alpha = 1 - away
            }
            anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (drag === this@Drag) done() }
            })
            anim.start()
        }

        private fun moveBin() {
            risen += ((if (wanted) 1f else 0f) - risen) * 0.2f
            pull += ((if (held) 1f else 0f) - pull) * 0.35f
            if (held && pull > 0.995f) pull = 1f
            shade.alpha = risen
            bin.alpha = risen
            val near = if (settling == null) 1 - pull else 0f
            bin.translationX = (x + room / 2f - binX()) * 0.05f * near * risen
            bin.translationY = (1 - risen) * dp(110) + (y + room / 2f - binY()).coerceAtMost(0f) * 0.03f * near * risen
            bin.scaleX = 1 + 0.32f * pull; bin.scaleY = bin.scaleX
            bin.red = pull; bin.open = pull
        }

        /** Where the front head shows: at the finger, or held just above the bin. */
        private fun place() {
            val k = pull
            pieces.firstOrNull()?.put(x + (binX() + bin.translationX - room / 2f - x) * k, y + (binY() + bin.translationY - dp(HOLD) - room / 2f - y) * k)
        }

        fun show(): Boolean {
            layer.addView(shade, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(260), Gravity.BOTTOM))
            layer.addView(bin, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(84) })
            // the front head is drawn last, on top
            pieces.asReversed().forEach { layer.addView(it.view, FrameLayout.LayoutParams(dp(68), dp(68))) }
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    if (Build.VERSION.SDK_INT >= 33) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.START; wholeScreen() }
            if (Build.VERSION.SDK_INT >= 33) letTouchesThrough(p)
            if (runCatching { wm.addView(layer, p) }.isFailure) return false
            android.view.Choreographer.getInstance().postFrameCallback(this)
            return true
        }

        /**
         * Since Android 12 a layer over other apps marked "not touchable" is drawn at 80% at most: the heads went dim while
         * they moved, and the app below was seen through the opening chat (1 Jan 2027). So it takes touches, but nowhere.
         */
        @androidx.annotation.RequiresApi(33)
        private fun letTouchesThrough(p: WindowManager.LayoutParams) = layer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (runCatching { checkNotNull(v.rootSurfaceControl).setTouchableRegion(android.graphics.Region()) }.isSuccess) return
                p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                v.post { runCatching { wm.updateViewLayout(v, p) } }
            }
            override fun onViewDetachedFromWindow(v: View) = Unit
        })

        /** Where the finger wants the front head. */
        fun to(toX: Float, toY: Float) {
            if (settling != null || goal != null) return
            x = toX; y = toY
            if (bin.width > 0) held = overTheBin(hypot(x + room / 2f - binX(), y + room / 2f - binY() + dp(HOLD / 2)) / dp(1), held)
            place()
        }

        override fun doFrame(t: Long) {
            if (over) return
            // the real heads go once the layer has surely been drawn
            // (looked at again with every frame: whatever showed one of them meanwhile, it must not lie there while the others move)
            if (frames < 2 || android.os.SystemClock.uptimeMillis() - since >= 45) frames++
            if (frames >= 3) pieces.forEach { p -> heads[p.id]?.let { if (it.image.alpha != 0f) it.image.alpha = 0f; if (it.badge.alpha != 0f) it.badge.alpha = 0f } }
            if (frames >= 3) start?.let { start = null; it() }
            if (frames >= 4) unseen?.let { unseen = null; it() }
            if (!leaving) moveBin()
            if (settling == null && goal == null && (held || pull > 0f)) place()
            // the heads behind trail after the front one instead of moving as one block
            // (only touched, they stay where they are: in the row they bunched up with every tap)
            if (settling == null && goal == null && !pressed) pieces.forEachIndexed { depth, it ->
                if (depth > 0) { val k = 0.42f / depth; val front = pieces[0]; it.put(it.x + (front.x - it.x) * k, it.y + (front.y + minOf(depth, 2) * dp(7) * (1 - pull) - it.y) * k) }
            }
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }

        fun remove(soon: Boolean) {
            over = true
            settling?.cancel()
            android.view.Choreographer.getInstance().removeFrameCallback(this)
            val gone = Runnable { runCatching { wm.removeViewImmediate(layer) } }
            if (soon) main.postDelayed(gone, 50) else gone.run()
        }
    }
    private var drag: Drag? = null

    private fun startDrag(ids: List<String>) {
        dropDrag()
        drag = Drag(ids).takeIf { it.show() }
    }

    /** The finger let go: the heads glide to [place] (by depth, 0 is the front one), then the real ones show there. */
    private fun settle(place: (Int) -> Pair<Int, Int>) {
        val d = drag
        val now = if (openId == null) order.asReversed() else emptyList()
        now.forEachIndexed { depth, id -> heads[id]?.let { h ->
            val (x, y) = place(depth)
            h.moving?.cancel(); h.params.x = x; h.params.y = y
            runCatching { wm.updateViewLayout(h.view, h.params) }
        } }
        if (d == null) { if (openId != null) lineUp() else layoutStack(); return }
        val from = d.pieces.map { it.x to it.y }
        val onRight = stackX + dp(34) >= resources.displayMetrics.widthPixels / 2
        d.pieces.forEachIndexed { depth, it ->
            if (openId == null) {
                it.badge.layoutParams = (it.badge.layoutParams as FrameLayout.LayoutParams).apply { gravity = Gravity.TOP or if (onRight) Gravity.START else Gravity.END }
            }
            val scale = if (openId == null) 1f - minOf(depth, 2) * 0.07f else 0.86f
            it.view.animate().scaleX(scale).scaleY(scale).setDuration(120).start()
        }
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(HEADS_MS)
        d.settling = anim
        anim.interpolator = Spring
        anim.addUpdateListener {
            val f = it.animatedValue as Float
            d.pieces.forEachIndexed { depth, p ->
                val (x, y) = place(depth); val (fx, fy) = from.getOrNull(depth) ?: return@forEachIndexed
                p.put(fx + (x - fx) * f, fy + (y - fy) * f)
            }
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: android.animation.Animator) { if (drag === d) finishDrag() }
        })
        anim.start()
    }

    /** The real heads take over, where the drawn ones are now. */
    private fun finishDrag() {
        val d = drag ?: return
        drag = null; sheetUp.value = false; grown.floatValue = 1f
        showReal()
        if (openId != null) lineUp(animate = false) else layoutStack(animate = false)
        d.remove(soon = true)
    }

    /** Something else needs the heads (a chat opened, they are going away): no more drag layer. */
    private fun dropDrag() {
        val d = drag ?: return
        if (d.leaving) return   // it takes itself away, and the heads with it
        drag = null; sheetUp.value = false; grown.floatValue = 1f
        showReal()
        d.remove(soon = false)
    }
    private fun showReal() = heads.values.forEach { it.image.alpha = 1f; it.badge.alpha = 1f }

    /** A small buzz in the finger, when the phone has touch feedback on. */
    private fun buzz(view: View, kind: Int) { runCatching { view.performHapticFeedback(kind) } }

    /** Let go over the bin: the heads drop in and the lid shuts (felt as a buzz), then they are closed for real. */
    private fun close(chatId: String, all: Boolean) {
        val d = drag ?: return
        val landed = { heads[chatId]?.let { buzz(it.view, if (Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.VIRTUAL_KEY) }; Unit }
        d.leave(landed) {
            if (all) stopSelf()   // the whole stack goes (they stay unseen until the service has ended)
            else {
                drag = null; removeHead(chatId)
                if (chatId in heads) drag = d   // it was the last one: all of them are going
                else { showReal(); d.remove(soon = false) }
            }
        }
    }

    /** Opens the chat (or the chat list) in the floating window; the heads line up in a row above it, like Messenger. */
    private fun openChat(chatId: String) {
        if (com.porch.app.data.AppState.status.value == com.porch.app.data.AppStatus.SignedOut) {
            runCatching { startActivity(Intent(this, com.porch.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            stopSelf()
            return
        }
        if (profileId != com.porch.app.data.AppState.me?.id) {
            stopSelf()
            return
        }
        // The window is already on screen: just swap the chat in it (no trip through Android)
        if (com.porch.app.FloatingChatActivity.showIfOpen(chatId)) {
            if (chatId != LIST) Notifier.clearChat(this, chatId)
            return
        }
        // The heads set off with the tap, before Android is busy bringing the window up.
        lineUpFor(chatId, sheet = openId == null)
        val i = overOthers(Intent(Intent.ACTION_VIEW, Notifier.deepLink("c/$chatId"), this, com.porch.app.FloatingChatActivity::class.java))
        if (runCatching { startActivity(i, asItIs(this)) }.isFailure) { goHome.run(); return }
        // Android wouldn't open the window after all: the heads go back.
        main.removeCallbacks(neverOpened)
        main.postDelayed(neverOpened, 5000)
        if (chatId != LIST) Notifier.clearChat(this, chatId)
    }

    /** The head for all your chats, Porch's logo: always there while any chat head is. */
    private fun addListHead() {
        val h = addHead(LIST)
        h.view.contentDescription = "Your chats"
        h.image.setImageBitmap(logo(dp(60)))
    }

    private fun logo(size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = androidx.core.content.ContextCompat.getColor(this@ChatHeadService, R.color.porch_orange)
        })
        androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_stat_porch)?.mutate()?.let { d ->
            d.setTint(Color.WHITE)
            val pad = (size * 0.24f).toInt()
            d.setBounds(pad, pad, size - pad, size - pad)
            d.draw(c)
        }
        return out
    }

    /** How many full-screen things (a photo opened from a chat) want the heads out of the way. */
    private var covers = 0

    /**
     * A photo is open full screen: the heads fade away (and let touches through) until it
     * closes, like Messenger. Calls must come in pairs: true when it opens, false when it closes.
     */
    fun setCovered(on: Boolean) = main.post {
        val was = covers > 0
        covers = (covers + if (on) 1 else -1).coerceAtLeast(0)
        val now = covers > 0
        if (was == now) return@post
        dropDrag()
        if (now) removePreview()
        heads.values.forEach { h ->
            h.view.animate().cancel()
            h.view.animate().alpha(if (now || openId == null && order.size - 1 - order.indexOf(h.chatId) > 2) 0f else 1f).setDuration(if (now) 120 else 200).start()
            h.params.flags = if (now) h.params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                else h.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            runCatching { wm.updateViewLayout(h.view, h.params) }
        }
    }

    /** The chat was read somewhere else: its head stops showing a count. */
    fun chatRead(chatId: String) = main.post {
        val h = heads[chatId] ?: return@post
        if (h.count == 0) return@post
        h.count = 0
        if (openId != null) lineUp() else layoutStack(animate = false)
    }

    /** The chat window is on screen with this chat: line the heads up above it. */
    fun chatShown(chatId: String) = main.post { lineUpFor(chatId) }

    private val neverOpened = Runnable { if (!ChatHeads.windowVisible) goHome.run() }

    private fun lineUpFor(chatId: String, sheet: Boolean = false) {
        main.removeCallbacks(goHome) // switching chats: stay lined up
        removePreview()
        heads[chatId]?.let { it.count = 0; it.used = android.os.SystemClock.elapsedRealtime() }
        // Opened from the chats head: that chat gets a head of its own too, like Messenger.
        if (chatId != LIST && chatId !in heads) addOpenedHead(chatId)
        openId = chatId
        lineUp(sheet = sheet)
    }

    /**
     * The open chat knows the person's current picture and name: if they changed them since
     * the head was made, the head changes too (it kept the old one before).
     */
    fun updateHead(chatId: String, title: String, url: String?) = main.post {
        val h = heads[chatId] ?: return@post
        if (h.url == url && h.title == title) return@post
        h.url = url; h.title = title
        h.view.contentDescription = "Chat head: $title"
        if (url == null) { h.image.setImageBitmap(letter(title)); return@post }
        thread {
            val bmp = Notifier.loadBitmap(this, url) ?: return@thread
            main.post { if (h.url == url) paint(h, circle(bmp, dp(60))) }
        }
    }

    /** A head for a chat you opened yourself (no message came in): no count, no sound. */
    private fun addOpenedHead(chatId: String) {
        val c = com.porch.app.ui.chats.ChatCache.list?.firstOrNull { it.id == chatId }
        val pv = com.porch.app.ui.chats.ChatCache.previews[chatId]
        val title = c?.title ?: pv?.title ?: "Chat"
        val url = c?.let { if (it.kind == "group") it.avatarUrl else it.otherAvatar } ?: pv?.avatarUrl
        val head = addHead(chatId)
        if (chatId !in heads) return
        bringToFront(chatId)
        head.view.contentDescription = "Chat head: $title"
        head.url = url; head.title = title
        head.image.setImageBitmap(letter(title))
        head.view.alpha = 0f; head.view.scaleX = 0.5f; head.view.scaleY = 0.5f
        head.view.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator()).setDuration(260).start()
        if (url != null) thread {
            val bmp = Notifier.loadBitmap(this, url) ?: return@thread
            main.post { if (head.url == url) paint(head, circle(bmp, dp(60))) }
        }
    }

    /**
     * The chat window left the screen: the heads go back to where they were. [now]: you put the
     * chat away, so they leave together with it. Otherwise wait a moment, in case it's coming back.
     */
    fun chatClosed(now: Boolean = false) {
        main.removeCallbacks(goHome)
        if (now) main.postAtFrontOfQueue(goHome) else main.postDelayed(goHome, 150)
    }

    // The chat window closed: the heads gather back into the stack.
    private val goHome = Runnable {
        val was = openId ?: return@Runnable
        openId = null
        val d = drag
        if (d != null && touching && d.goal == null && !d.pressed && !d.leaving) {
            // One was just being pulled out of the row: the others come along with it, none stays behind.
            holding?.let { bringToFront(it) }
            d.join(order.asReversed())
            return@Runnable
        }
        flying = true
        bringToFront(was); chooseFront()
        flying = false
        if (!gather()) { restack(); layoutStack() }
    }
    private var flying = false

    private fun stackSpot(depth: Int) = Spot(stackX, stackY + minOf(depth, 2) * dp(7), 1f - minOf(depth, 2) * 0.07f, if (depth <= 2) 1f else 0f)

    /** Home into the stack, on the layer like everything else that moves. */
    private fun gather(): Boolean = fly(listOf("home", stackX, stackY) + order, stay = 120, sheet = false) { depth, h ->
        stackSpot(depth) to (depth == 0 && h.count > 0)
    }

    // A row along the top, right to left, newest on the right; the open chat's head is raised a little.
    private fun lineUp(animate: Boolean = true, sheet: Boolean = false) {
        // a finger is pulling one out, or it is dropping into the bin: they line up when that is over
        if (drag?.let { it.leaving || it.goal == null && !it.pressed } == true) return
        val row = order.reversed(); val top = rowTop()
        val away = row.withIndex().any { (i, id) -> heads[id]?.params?.let { it.x != rowX(i) || it.y != top } == true }
        if (animate && (away || drag != null) && fly(listOf("row", openId) + order, stay = 350, sheet = sheet) { i, h ->
                Spot(rowX(i), top, if (h.chatId == openId) 1f else 0.86f, 1f) to (h.count > 0 && h.chatId != openId)
            }) return
        dropDrag()
        row.forEachIndexed { i, id ->
            val h = heads[id] ?: return@forEachIndexed
            if (animate) moveTo(h, rowX(i), top)
            else { h.moving?.cancel(); h.params.x = rowX(i); h.params.y = top; runCatching { wm.updateViewLayout(h.view, h.params) } }
            val scale = if (h.chatId == openId) 1f else 0.86f
            h.view.animate().scaleX(scale).scaleY(scale).alpha(1f).setDuration(if (animate) 160 else 0).start()
            // each head shows its own unread count here
            if (h.count > 0 && h.chatId != openId) {
                h.badge.text = if (h.count > 9) "9+" else "${h.count}"; h.badge.visibility = View.VISIBLE
            } else h.badge.visibility = View.GONE
        }
    }

    private fun rowX(i: Int) = resources.displayMetrics.widthPixels - dp(72) - i * dp(64)
    private fun rowTop() = statusBarHeight() + dp(6)

    /** Where a head goes, how large and how visible it is there. */
    private class Spot(val x: Int, val y: Int, val size: Float, val alpha: Float)

    /**
     * The heads fly to the row or home on the clear layer, as they do while dragged. (Before, their own windows were moved:
     * while Android brings a window up or takes it away it keeps such moves waiting, so the heads hung there and then
     * jumped.) The real ones go there unseen and take over [stay] ms after, when Android has surely put them there.
     * False when there can't be a layer now. [goal] says where to: asked twice for the same, they fly on.
     */
    private fun fly(goal: List<Any?>, stay: Long, sheet: Boolean, spot: (Int, Head) -> Pair<Spot, Boolean>): Boolean {
        if (covers > 0 || drag?.leaving == true) return false
        if (drag?.goal == goal) return true
        val row = order.reversed()
        if (drag?.let { it.goal != null || it.pressed } != true) startDrag(row)
        val d = drag ?: return false
        val now = d.pressed || !d.fresh
        d.goal = goal; d.pressed = false; d.landed = false; d.hideBin()
        d.settling?.run { removeAllListeners(); cancel() }
        d.settling = null
        grown.floatValue = if (sheet) 0f else 1f; if (openId != null) d.sheet?.grown = 1f
        d.join(row)
        val spots = row.mapIndexedNotNull { i, id -> heads[id]?.let { id to spot(i, it) } }.toMap()
        row.asReversed().forEach { id -> d.pieces.firstOrNull { it.id == id }?.view?.bringToFront() }
        d.whenUnseen {
            if (drag === d) {
                spots.forEach { (id, s) -> heads[id]?.let { h ->
                    h.moving?.cancel(); h.params.x = s.first.x; h.params.y = s.first.y
                    runCatching { wm.updateViewLayout(h.view, h.params) }
                } }
                unseenNow = true; restack(); unseenNow = false
            }
        }
        if (sheet) d.sheet = openingSheet().also { d.layer.addView(it, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)); sheetUp.value = true; main.postDelayed({ sheetAway(d) }, 2000) }
        else if (openId == null) sheetAway(d)
        class Way(val p: Drag.Piece, val to: Spot) { val x = p.x; val y = p.y; val from = p.view.scaleX; val alpha = p.view.alpha }
        val inside = Gravity.TOP or if (openId == null && stackX + dp(34) >= resources.displayMetrics.widthPixels / 2) Gravity.START else Gravity.END
        val go = {
            val ways = d.pieces.mapNotNull { p ->
                val h = heads[p.id]; val s = spots[p.id]
                if (s == null || h == null) { p.view.alpha = 0f; return@mapNotNull null }
                p.view.animate().cancel()
                p.badge.text = if (h.count > 9) "9+" else "${h.count}"
                p.badge.visibility = if (s.second) View.VISIBLE else View.GONE
                (p.badge.layoutParams as FrameLayout.LayoutParams).let { if (openId == null && it.gravity != inside) { it.gravity = inside; p.badge.layoutParams = it } }
                Way(p, s.first)
            }
            val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(HEADS_MS)
            d.settling = anim
            anim.interpolator = Spring
            anim.addUpdateListener {
                val f = it.animatedValue as Float
                ways.forEach { w ->
                    w.p.put(w.x + (w.to.x - w.x) * f, w.y + (w.to.y - w.y) * f)
                    val size = w.from + (w.to.size - w.from) * f
                    w.p.view.scaleX = size; w.p.view.scaleY = size
                    w.p.view.alpha = (w.alpha + (w.to.alpha - w.alpha) * f).coerceIn(0f, 1f)
                }
                if (sheet && openId != null) f.coerceIn(0f, 1f).let { g -> d.sheet?.grown = g; grown.floatValue = g }
            }
            anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    main.postDelayed({ if (drag === d && d.goal == goal) { if (d.sheet != null) d.landed = true else finishDrag() } }, stay)
                }
            })
            anim.start()
        }
        flyingUntil = android.os.SystemClock.uptimeMillis() + HEADS_MS + if (now) 0 else 50
        if (now) go() else d.start = go
        return true
    }

    private fun openingSheet(): OpeningSheet {
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val color = getSharedPreferences(ChatHeads.PREFS, Context.MODE_PRIVATE).getInt("sheet", if (dark) Color.rgb(20, 20, 20) else Color.WHITE)
        val from = stackMiddle()
        return OpeningSheet(this, color, (statusBarHeight() + dp(76)).toFloat(), dp(24).toFloat(), from.x, from.y)
    }

    /** The chat is drawn in the real window behind it. */
    fun windowReady() = main.post { drag?.let { if (openId != null) sheetAway(it) } }

    private fun sheetAway(d: Drag) {
        val s = d.sheet ?: return
        if (drag === d) sheetUp.value = false
        s.animate().alpha(0f).setDuration(110).withEndAction {
            if (d.sheet !== s) return@withEndAction
            d.sheet = null; d.layer.removeView(s)
            if (drag === d && d.landed) finishDrag()
        }.start()
    }

    private fun moveTo(h: Head, x: Int, y: Int) {
        // On its way there already (the tap and the window both ask for the row): starting over made
        // every head stop and set off again, once more for each head.
        if (h.moving?.isRunning == true && h.toX == x && h.toY == y) return
        h.moving?.cancel()
        h.toX = x; h.toY = y
        val fx = h.params.x; val fy = h.params.y
        if (fx == x && fy == y) return
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(HEADS_MS)
        h.moving = anim
        anim.interpolator = Spring
        anim.addUpdateListener {
            val f = it.animatedValue as Float
            h.params.x = (fx + (x - fx) * f).toInt(); h.params.y = (fy + (y - fy) * f).toInt()
            runCatching { wm.updateViewLayout(h.view, h.params) }
        }
        anim.start()
    }

    /** The middle of the stack on the screen, in pixels: the chat window grows out of there and shrinks back into it. */
    fun stackMiddle() = androidx.compose.ui.geometry.Offset(stackX + dp(34).toFloat(), stackY + dp(34).toFloat())

    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    private fun statusBarHeight(): Int {
        // The real height on this phone (camera cut-outs make it taller than the standard value).
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = wm.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top
            if (bars > 0) return bars
        }
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun removeHead(chatId: String) {
        // Closing the chats head closes them all; the last chat closing takes it away too.
        if (chatId == LIST || heads.keys.none { it != LIST && it != chatId }) {
            if (openId != null) minimize?.invoke()
            stopSelf(); return
        }
        heads.remove(chatId)?.let { runCatching { wm.removeView(it.view) } }
        order.remove(chatId); lying.remove(chatId)
        if (chatId == openId) minimize?.invoke()
        else if (openId != null) lineUp() else layoutStack()
        if (heads.isEmpty()) stopSelf()
    }

    override fun onDestroy() {
        if (current === this) { current = null; ChatHeads.up.value = false }
        com.porch.app.FloatingChatActivity.closeForGood()
        // Dropped in the bin: the real heads must stay unseen, or they flash at their old place for a moment before they go.
        val dragged = drag; drag = null
        heads.values.forEach { it.image.alpha = 0f; it.badge.alpha = 0f; runCatching { wm.removeViewImmediate(it.view) } }
        dragged?.remove(soon = false)
        work.cancel()
        main.removeCallbacks(goHome)
        main.removeCallbacks(neverOpened)
        removePreview()
        heads.clear()
        order.clear(); lying.clear(); sheetUp.value = false; grown.floatValue = 1f
        super.onDestroy()
    }

    /** The photo as a smooth circle drawn at exactly [size] pixels, so nothing is scaled afterwards. */
    private fun circle(src: Bitmap, size: Int): Bitmap {
        val s = minOf(src.width, src.height).toFloat()
        val scale = size / s
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
            shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                it.setLocalMatrix(android.graphics.Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(-(src.width - s) / 2f * scale, -(src.height - s) / 2f * scale)
                })
            }
        }
        Canvas(out).drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return out
    }

    private fun letter(name: String): Bitmap = Initials.circle(name, dp(60))
}

// A burst can interrupt either the entrance or the swipe/fade out.
internal fun View.restoreChatPreview() {
    animate().cancel()
    alpha = 1f
    translationX = 0f
}
