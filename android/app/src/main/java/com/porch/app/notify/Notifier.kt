package com.porch.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.porch.app.BubbleActivity
import com.porch.app.MainActivity
import com.porch.app.R
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Everything about showing notifications on the phone.
 *
 * Chat messages use Android's conversation style (MessagingStyle + a sharing
 * shortcut), which is what lets Android show them as "bubbles" (chat heads)
 * when the person allows it. If bubbles are off, they are normal notifications.
 */
object Notifier {
    const val CH_MESSAGES = "messages"
    const val CH_SOCIAL = "social"
    const val CH_ACCOUNT = "account"
    const val CH_UPDATES = "updates"

    const val ACTION_REPLY = "com.porch.app.REPLY"
    const val ACTION_MARK_READ = "com.porch.app.MARK_READ"
    const val KEY_REPLY = "reply_text"
    const val EXTRA_CHAT = "chat_id"
    const val EXTRA_PROFILE = "profile_id"
    const val EXTRA_LAST = "last_id"

    /** The chat the person is looking at right now (no notifications for it). */
    @Volatile var visibleChatId: String? = null

    // Remembers what was already shown, so the same push never appears twice.
    private val seen = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 200
    }
    // The last few messages of each chat, so a notification shows the conversation.
    private val history = HashMap<String, ArrayDeque<ChatLine>>()

    data class ChatLine(val text: String, val time: Long, val senderId: String?, val senderName: String, val avatar: Bitmap?)

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Direct and group messages"
                if (Build.VERSION.SDK_INT >= 29) setAllowBubbles(true)
            },
            NotificationChannel(CH_SOCIAL, "Activity", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Friend requests, comments, reactions and mentions"
            },
            NotificationChannel(CH_ACCOUNT, "Account", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Verification and other account news"
            },
            NotificationChannel(CH_UPDATES, "App updates", NotificationManager.IMPORTANCE_LOW).apply {
                description = "When a new version of Porch is ready"
            },
        ))
    }

    /** True when Android lets Porch show chat heads (bubbles) for at least some conversations. */
    fun bubblesAllowed(context: Context): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return when {
            Build.VERSION.SDK_INT >= 31 -> nm.bubblePreference != NotificationManager.BUBBLE_PREFERENCE_NONE
            Build.VERSION.SDK_INT >= 29 -> @Suppress("DEPRECATION") nm.areBubblesAllowed()
            else -> false
        }
    }

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun firstTime(key: String): Boolean = synchronized(seen) {
        if (seen.containsKey(key)) false else { seen[key] = true; true }
    }

    fun deepLink(path: String): Uri = Uri.parse("porch://$path")

    private fun openIntent(context: Context, uri: Uri, code: Int): PendingIntent =
        PendingIntent.getActivity(
            context, code,
            Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Downloads a profile picture for a notification (gives up after 4 seconds). */
    fun loadBitmap(context: Context, url: String?, size: Int = 256): Bitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            runBlocking {
                withTimeoutOrNull(4000) {
                    val req = ImageRequest.Builder(context).data(url).size(size).allowHardware(false).build()
                    SingletonImageLoader.get(context).execute(req).image?.toBitmap()
                }
            }
        }.getOrNull()
    }

    private fun personIcon(context: Context, bitmap: Bitmap?): IconCompat =
        if (bitmap != null) IconCompat.createWithAdaptiveBitmap(circleSafe(bitmap))
        else IconCompat.createWithResource(context, R.mipmap.ic_launcher)

    private fun circleSafe(b: Bitmap): Bitmap {
        // An adaptive icon is 108 units wide, and Android shows the middle 72 as the round bubble.
        // Fit the photo's centre square into that middle part, so the bubble shows the same
        // picture as the round avatar in the app, sharp and not stretched. The outer ring is
        // the same photo, larger, for phones whose mask is not a circle.
        val size = 432
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.DITHER_FLAG)
        val side = minOf(b.width, b.height)
        val crop = android.graphics.Rect((b.width - side) / 2, (b.height - side) / 2, (b.width + side) / 2, (b.height + side) / 2)
        canvas.drawBitmap(b, crop, android.graphics.Rect(0, 0, size, size), paint)
        val inset = size / 6   // (108 - 72) / 2 / 108
        canvas.drawBitmap(b, crop, android.graphics.Rect(inset, inset, size - inset, size - inset), paint)
        return out
    }

    /** A chat message arrived. */
    fun showMessage(
        context: Context,
        messageId: String,
        chatId: String,
        chatKind: String,
        chatName: String,
        senderId: String?,
        senderName: String,
        senderAvatar: String?,
        body: String,
        myProfileId: String?,
        unread: Int = 0,
    ) {
        if (!firstTime("m:$messageId")) return
        if (visibleChatId == chatId) return
        if (!canNotify(context)) return

        val avatar = loadBitmap(context, senderAvatar)
        val line = ChatLine(body.ifBlank { "Sent a photo" }, System.currentTimeMillis(), senderId, senderName, avatar)
        val lines = synchronized(history) {
            history.getOrPut(chatId) { ArrayDeque() }.also { q -> q.addLast(line); while (q.size > 6) q.removeFirst() }.toList()
        }
        postConversation(context, chatId, chatKind, chatName, lines, myProfileId, isUpdate = false)
    }

    /** Adds the person's own reply to the notification after they reply from it. */
    fun addOwnReply(context: Context, chatId: String, text: String) {
        val lines = synchronized(history) {
            history.getOrPut(chatId) { ArrayDeque() }.also { it.addLast(ChatLine(text, System.currentTimeMillis(), null, "You", null)) }.toList()
        }
        val last = lines.lastOrNull { it.senderId != null }
        postConversation(context, chatId, if (lines.map { it.senderId }.distinct().size > 2) "group" else "direct",
            last?.senderName ?: "Chat", lines, null, isUpdate = true)
    }

    private fun postConversation(
        context: Context, chatId: String, chatKind: String, chatName: String,
        lines: List<ChatLine>, myProfileId: String?, isUpdate: Boolean,
    ) {
        val me = Person.Builder().setName("You").setKey("me").build()
        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(if (chatKind == "group") chatName else null)
            .setGroupConversation(chatKind == "group")
        lines.forEach { l ->
            val person = if (l.senderId == null) null else Person.Builder()
                .setName(l.senderName).setKey(l.senderId).setIcon(personIcon(context, l.avatar)).build()
            style.addMessage(NotificationCompat.MessagingStyle.Message(l.text, l.time, person))
        }
        val lastOther = lines.lastOrNull { it.senderId != null }
        val shortcutId = "chat_$chatId"
        val uri = deepLink("c/$chatId")
        val icon = personIcon(context, lastOther?.avatar)

        // A long-lived sharing shortcut: Android needs it for conversations and bubbles.
        val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(if (chatKind == "group") chatName else lastOther?.senderName ?: chatName)
            .setLongLived(true)
            .setIcon(icon)
            .setLocusId(LocusIdCompat(shortcutId))
            .setIntent(Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java))
            .apply {
                if (chatKind != "group" && lastOther != null) {
                    setPerson(Person.Builder().setName(lastOther.senderName).setKey(lastOther.senderId).setIcon(icon).build())
                }
            }
            .build()
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }

        val code = chatId.hashCode()
        val replyIntent = PendingIntent.getBroadcast(
            context, code,
            Intent(context, ReplyReceiver::class.java).setAction(ACTION_REPLY)
                .putExtra(EXTRA_CHAT, chatId).putExtra(EXTRA_PROFILE, myProfileId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val reply = NotificationCompat.Action.Builder(R.drawable.ic_stat_porch, "Reply", replyIntent)
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Message").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .setAllowGeneratedReplies(true)
            .build()
        val markRead = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_porch, "Mark as read",
            PendingIntent.getBroadcast(
                context, code + 1,
                Intent(context, ReplyReceiver::class.java).setAction(ACTION_MARK_READ).putExtra(EXTRA_CHAT, chatId).putExtra(EXTRA_PROFILE, myProfileId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()

        // The bubble opens a small window with just this chat.
        val bubbleIntent = PendingIntent.getActivity(
            context, code + 2,
            Intent(context, BubbleActivity::class.java).setAction(Intent.ACTION_VIEW).setData(uri),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val bubble = NotificationCompat.BubbleMetadata.Builder(bubbleIntent, icon)
            // As tall as the phone allows: Android trims it to the space it has.
            .setDesiredHeight(context.resources.configuration.screenHeightDp.coerceAtLeast(640))
            .setSuppressNotification(false)
            .setAutoExpandBubble(false)
            .build()

        val n = NotificationCompat.Builder(context, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setColor(ContextCompat.getColor(context, R.color.porch_orange))
            .setStyle(style)
            .setShortcutId(shortcutId)
            .setLocusId(LocusIdCompat(shortcutId))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openIntent(context, uri, code + 3))
            .setAutoCancel(true)
            .setOnlyAlertOnce(isUpdate)
            // Only one kind of floating chat at a time: Porch's own heads, or Android's bubbles.
            .setBubbleMetadata(if (ChatHeads.active(context)) null else bubble)
            .addAction(reply)
            .addAction(markRead)
            .setWhen(lines.lastOrNull()?.time ?: System.currentTimeMillis())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(TAG_CHAT, code, n) }
    }

    /** Remove a chat's notification (after reading it in the app). */
    fun clearChat(context: Context, chatId: String) {
        synchronized(history) { history.remove(chatId) }
        NotificationManagerCompat.from(context).cancel(TAG_CHAT, chatId.hashCode())
    }

    /** Friend requests, comments, reactions, mentions and account news. */
    fun showGeneral(context: Context, key: String, channel: String, title: String, text: String, link: String, avatarUrl: String? = null) {
        if (!firstTime("n:$key")) return
        if (!canNotify(context)) return
        val avatar = loadBitmap(context, avatarUrl)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setColor(ContextCompat.getColor(context, R.color.porch_orange))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setLargeIcon(avatar)
            .setContentIntent(openIntent(context, deepLink(link), key.hashCode()))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setGroup("porch_activity")
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(TAG_GENERAL, key.hashCode(), n) }
    }

    /** A new version of the app is ready to download. */
    fun showUpdate(context: Context, version: String) {
        if (!canNotify(context)) return
        val n = NotificationCompat.Builder(context, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setContentTitle("Porch $version is ready")
            .setContentText("Tap to see what's new and download it.")
            .setContentIntent(openIntent(context, deepLink("update"), 9001))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(TAG_GENERAL, 9001, n) }
    }

    @Suppress("unused")
    private fun appIcon(context: Context): Bitmap? =
        runCatching { ContextCompat.getDrawable(context, R.mipmap.ic_launcher)?.toBitmap(128, 128) }.getOrNull()

    private const val TAG_CHAT = "chat"
    private const val TAG_GENERAL = "general"
}
