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

/**
 * Floating chat heads, the way Messenger used to do them: a round picture
 * that floats over other apps when a message arrives. Drag it anywhere, tap
 * it to open the chat, or drag it onto the X at the bottom to close it.
 *
 * Off until the person turns it on in Settings, which also asks Android for
 * "Display over other apps". Nothing is shown while Porch itself is open.
 */
object ChatHeads {
    private const val PREFS = "chat_heads"
    const val CHANNEL = "chat_heads"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        if (!on) context.stopService(Intent(context, ChatHeadService::class.java))
    }

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Porch's own heads are switched on and allowed (then Android bubbles are left out). */
    fun active(context: Context): Boolean = enabled(context) && canDraw(context)

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    // Is any Porch screen on top right now?
    @Volatile var appVisible = false
        private set

    fun watchApp(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            var started = 0
            override fun onActivityStarted(a: Activity) {
                // The chat window a head opens keeps the heads on screen.
                if (a is com.porch.app.FloatingChatActivity) return
                started++; appVisible = true
                // Opening Porch itself puts the heads away.
                a.stopService(Intent(a, ChatHeadService::class.java))
            }
            override fun onActivityStopped(a: Activity) {
                if (a is com.porch.app.FloatingChatActivity) return
                started--; appVisible = started > 0
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    /** Called for each new message; shows or updates that chat's head when allowed. */
    fun show(context: Context, chatId: String, title: String, avatarUrl: String?) {
        if (!enabled(context) || !canDraw(context) || appVisible) return
        val i = Intent(context, ChatHeadService::class.java)
            .putExtra("chat_id", chatId).putExtra("title", title).putExtra("avatar", avatarUrl)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }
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

class ChatHeadService : Service() {
    private val LIST = com.porch.app.BubbleActivity.LIST
    companion object {
        /** The running service (same process), so the chat window can tell it when it closes. */
        @Volatile var current: ChatHeadService? = null
            private set
        /** Set by the open chat window: tapping its head again puts the chat away. */
        @Volatile var minimize: (() -> Unit)? = null
    }

    private lateinit var wm: WindowManager
    /** The chat open in the window, or null when the heads float freely. */
    private var openId: String? = null
    /** Where each head was before they lined up at the top. */
    private val home = HashMap<String, Pair<Int, Int>>()
    private val main = Handler(Looper.getMainLooper())
    private val heads = LinkedHashMap<String, Head>()
    private var closeTarget: View? = null

    private inner class Head(val chatId: String, val view: FrameLayout, val image: ImageView, val badge: TextView,
                             val params: WindowManager.LayoutParams) {
        var count = 0
        var moving: android.animation.ValueAnimator? = null
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private val overlayType get() = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        current = this
        ChatHeads.createChannel(this)
        val open = android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, ChatHeads.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setContentTitle("Chat heads are on")
            .setContentText("Drag a chat head onto the X to close it.")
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
        if (LIST !in heads) addListHead()
        val isNew = chatId !in heads
        val head = heads[chatId] ?: addHead(chatId)
        if (isNew && openId != null) { home[chatId] = head.params.x to head.params.y; lineUp() }
        if (chatId == openId) return START_NOT_STICKY
        head.count++
        head.badge.text = if (head.count > 9) "9+" else "${head.count}"
        head.badge.visibility = View.VISIBLE
        head.view.contentDescription = "Chat head: ${intent.getStringExtra("title") ?: "chat"}"
        // little "pop" so a new message is noticed
        head.view.scaleX = 0.6f; head.view.scaleY = 0.6f
        head.view.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator()).setDuration(260).start()
        val url = intent.getStringExtra("avatar")
        thread {
            val bmp = Notifier.loadBitmap(this, url)
            main.post { head.image.setImageBitmap(bmp?.let { circle(it, dp(60)) } ?: letter(intent.getStringExtra("title") ?: "?")) }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addHead(chatId: String): Head {
        // Keep at most 4 chats; the oldest goes.
        heads.keys.filter { it != LIST }.let { chats -> if (chats.size >= 4) removeHead(chats.first()) }
        val size = dp(60)
        val image = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(size, size)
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
        val badge = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            gravity = Gravity.CENTER
            minWidth = dp(20); minHeight = dp(20)
            setPadding(dp(5), 0, dp(5), 0)
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.rgb(255, 48, 64)); setStroke(dp(2), Color.WHITE) }
            elevation = dp(8).toFloat()
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
        }
        val frame = FrameLayout(this).apply {
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(image); addView(badge)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - dp(72)
            y = dp(140) + heads.size * dp(76)
        }
        val head = Head(chatId, frame, image, badge, params)
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        frame.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    head.moving?.cancel()
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false
                    frame.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > slop) { moved = true; showClose() }
                    if (moved) {
                        params.x = startX + dx.toInt(); params.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(frame, params) }
                        closeTarget?.let { it.scaleX = if (nearClose(e.rawX, e.rawY)) 1.25f else 1f; it.scaleY = it.scaleX }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    frame.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
                    val close = moved && nearClose(e.rawX, e.rawY)
                    hideClose()
                    when {
                        close -> removeHead(chatId)
                        moved && openId != null -> lineUp()
                        moved -> snapToEdge(head)
                        e.actionMasked == MotionEvent.ACTION_UP ->
                            if (chatId == openId) minimize?.invoke() else openChat(chatId)
                    }
                }
            }
            true
        }
        wm.addView(frame, params)
        heads[chatId] = head
        return head
    }

    private fun snapToEdge(h: Head) {
        h.moving?.cancel()
        val w = resources.displayMetrics.widthPixels
        val target = if (h.params.x + dp(34) < w / 2) -dp(4) else w - dp(64)
        val from = h.params.x
        val anim = android.animation.ValueAnimator.ofInt(from, target).setDuration(220)
        anim.interpolator = OvershootInterpolator(0.8f)
        anim.addUpdateListener { h.params.x = it.animatedValue as Int; runCatching { wm.updateViewLayout(h.view, h.params) } }
        anim.start()
    }

    private fun nearClose(x: Float, y: Float): Boolean {
        val m = resources.displayMetrics
        return abs(x - m.widthPixels / 2f) < dp(70) && y > m.heightPixels - dp(170)
    }

    private fun showClose() {
        if (closeTarget != null) return
        val v = TextView(this).apply {
            text = "✕"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "Drop here to close"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(200, 20, 20, 20)) }
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56))
        }
        val p = WindowManager.LayoutParams(dp(56), dp(56), overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(64)
        }
        runCatching { wm.addView(v, p); closeTarget = v }
    }

    private fun hideClose() {
        closeTarget?.let { runCatching { wm.removeView(it) } }
        closeTarget = null
    }

    /** Opens the chat (or the chat list) in the floating window; the heads line up in a row above it, like Messenger. */
    private fun openChat(chatId: String) {
        val i = Intent(Intent.ACTION_VIEW, Notifier.deepLink("c/$chatId"), this, com.porch.app.FloatingChatActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(i) }.isFailure) return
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

    /** The chat window is on screen with this chat: line the heads up above it. */
    fun chatShown(chatId: String) = main.post {
        main.removeCallbacks(goHome) // switching chats: stay lined up
        heads[chatId]?.let { it.count = 0; it.badge.visibility = View.GONE }
        if (openId == null) heads.forEach { (id, h) -> home[id] = h.params.x to h.params.y }
        openId = chatId
        lineUp()
    }

    /** The chat window closed: the heads go back to where they were. */
    fun chatClosed() { main.removeCallbacks(goHome); main.postDelayed(goHome, 150) }

    private val goHome = Runnable {
        if (openId == null) return@Runnable
        openId = null
        heads.forEach { (id, h) ->
            val (x, y) = home[id] ?: return@forEach
            moveTo(h, x, y)
            h.view.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }
        home.clear()
    }

    // A row along the top, right to left, newest on the right; the open chat's head is raised a little.
    private fun lineUp() {
        val w = resources.displayMetrics.widthPixels
        val top = statusBarHeight() + dp(6)
        heads.values.reversed().forEachIndexed { i, h ->
            moveTo(h, w - dp(72) - i * dp(64), top)
            h.view.animate().scaleX(if (h.chatId == openId) 1f else 0.86f).scaleY(if (h.chatId == openId) 1f else 0.86f).setDuration(200).start()
        }
    }

    private fun moveTo(h: Head, x: Int, y: Int) {
        h.moving?.cancel()
        val fx = h.params.x; val fy = h.params.y
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(260)
        h.moving = anim
        anim.interpolator = android.view.animation.DecelerateInterpolator(1.6f)
        anim.addUpdateListener {
            val f = it.animatedValue as Float
            h.params.x = (fx + (x - fx) * f).toInt(); h.params.y = (fy + (y - fy) * f).toInt()
            runCatching { wm.updateViewLayout(h.view, h.params) }
        }
        anim.start()
    }

    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    private fun statusBarHeight(): Int {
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
        home.remove(chatId)
        if (chatId == openId) minimize?.invoke()
        else if (openId != null) lineUp()
        if (heads.isEmpty()) stopSelf()
    }

    override fun onDestroy() {
        if (current === this) current = null
        main.removeCallbacks(goHome)
        hideClose()
        heads.values.forEach { runCatching { wm.removeView(it.view) } }
        heads.clear()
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
