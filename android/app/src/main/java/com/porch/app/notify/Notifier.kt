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
import com.porch.app.data.AppState
import com.porch.app.data.ProfileScope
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

    /**
     * After an update, forget the chat shortcuts older versions made: Android keeps their
     * pictures (an old logo, for example) until they're replaced. New messages make fresh ones.
     */
    fun refreshShortcutsAfterUpdate(context: Context) {
        val prefs = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)
        val version = com.porch.app.BuildConfig.VERSION_CODE
        if (prefs.getInt("version", -1) == version) return
        runCatching {
            val flags = ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED
            val ids = ShortcutManagerCompat.getShortcuts(context, flags).map { it.id }
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            if (ids.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(context, ids)
        }
        prefs.edit().putInt("version", version).apply()
    }

    /** Remove conversation previews and cached conversation shortcuts, preserving app updates. */
    fun clearProfile(context: Context) {
        visibleChatId = null
        synchronized(history) { history.clear() }
        synchronized(seen) { seen.clear() }
        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.activeNotifications.filter { it.tag == TAG_CHAT || (it.tag == TAG_GENERAL && it.notification.channelId != CH_UPDATES) }
                .forEach { nm.cancel(it.tag, it.id) }
        }
        runCatching {
            val flags = ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED
            val ids = ShortcutManagerCompat.getShortcuts(context, flags).map { it.id }.filter { it.startsWith("chat_") }
            if (ids.isNotEmpty()) {
                ShortcutManagerCompat.removeDynamicShortcuts(context, ids)
                ShortcutManagerCompat.removeLongLivedShortcuts(context, ids)
            }
        }
    }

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

    private fun openIntent(context: Context, uri: Uri, code: Int): PendingIntent {
        // With chat heads on, a message notification opens the floating chat (like Messenger),
        // not the whole app.
        val floating = uri.host == "c" && ChatHeads.active(context)
        val target = if (floating) com.porch.app.FloatingChatActivity::class.java else MainActivity::class.java
        return PendingIntent.getActivity(
            context, code,
            Intent(Intent.ACTION_VIEW, uri, context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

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

    /** Their picture, or their initials when they have none (never the app logo). */
    private fun personIcon(bitmap: Bitmap?, name: String): IconCompat =
        IconCompat.createWithAdaptiveBitmap(bitmap?.let { circleSafe(it) } ?: Initials.adaptive(name))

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
        token: ProfileScope.Token,
        unread: Int = 0,
        /** A chat head is showing this message: no pop-up banner (null: guess from the settings). */
        headShown: Boolean? = null,
    ) {
        if (visibleChatId == chatId) return
        if (!canNotify(context)) return

        val avatar = loadBitmap(context, senderAvatar)
        AppState.profiles.publish(token) {
            if (!firstTime("m:$messageId")) return@publish
            val line = ChatLine(body.ifBlank { "Sent a photo" }, System.currentTimeMillis(), senderId, senderName, avatar)
            val lines = synchronized(history) {
                history.getOrPut(chatId) { ArrayDeque() }.also { q -> q.addLast(line); while (q.size > 6) q.removeFirst() }.toList()
            }
            // With chat heads on screen the head shows the message (Messenger style), so the
            // notification goes quietly into the shade without a pop-up banner or its own sound.
            postConversation(context, chatId, chatKind, chatName, lines, token.profileId, isUpdate = false, quiet = headShown ?: ChatHeads.willShow(context))
        }
    }

    /** Adds the person's own reply to the notification after they reply from it. */
    fun addOwnReply(context: Context, chatId: String, text: String, token: ProfileScope.Token) = AppState.profiles.publish(token) {
        val lines = synchronized(history) {
            history.getOrPut(chatId) { ArrayDeque() }.also { it.addLast(ChatLine(text, System.currentTimeMillis(), null, "You", null)) }.toList()
        }
        val last = lines.lastOrNull { it.senderId != null }
        postConversation(context, chatId, if (lines.map { it.senderId }.distinct().size > 2) "group" else "direct",
            last?.senderName ?: "Chat", lines, token.profileId, isUpdate = true)
    }

    private fun postConversation(
        context: Context, chatId: String, chatKind: String, chatName: String,
        lines: List<ChatLine>, myProfileId: String, isUpdate: Boolean, quiet: Boolean = false,
    ) {
        val me = Person.Builder().setName("You").setKey("me").build()
        val style = NotificationCompat.MessagingStyle(me)
            .setConversationTitle(if (chatKind == "group") chatName else null)
            .setGroupConversation(chatKind == "group")
        lines.forEach { l ->
            val person = if (l.senderId == null) null else Person.Builder()
                .setName(l.senderName).setKey(l.senderId).setIcon(personIcon(l.avatar, l.senderName)).build()
            style.addMessage(NotificationCompat.MessagingStyle.Message(l.text, l.time, person))
        }
        val lastOther = lines.lastOrNull { it.senderId != null }
        val shortcutId = "chat_$chatId"
        val uri = deepLink("c/$chatId?recipient=$myProfileId")
        val icon = personIcon(lastOther?.avatar, if (chatKind == "group") chatName else lastOther?.senderName ?: chatName)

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
            Intent(context, ReplyReceiver::class.java).setAction(ACTION_REPLY).setData(deepLink("reply/$myProfileId/$chatId"))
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
                Intent(context, ReplyReceiver::class.java).setAction(ACTION_MARK_READ).setData(deepLink("read/$myProfileId/$chatId")).putExtra(EXTRA_CHAT, chatId).putExtra(EXTRA_PROFILE, myProfileId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()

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
            .setSilent(quiet)
            // No Android bubbles: Porch's own chat heads do this, Messenger style.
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
    fun showGeneral(context: Context, token: ProfileScope.Token, key: String, channel: String, title: String, text: String, link: String, avatarUrl: String? = null) {
        if (!canNotify(context)) return
        val avatar = loadBitmap(context, avatarUrl)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setColor(ContextCompat.getColor(context, R.color.porch_orange))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setLargeIcon(avatar)
            .setContentIntent(openIntent(context, deepLink(link).buildUpon().appendQueryParameter("recipient", token.profileId).build(), key.hashCode()))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setGroup("porch_activity")
            .build()
        AppState.profiles.publish(token) {
            if (firstTime("n:$key")) runCatching { NotificationManagerCompat.from(context).notify(TAG_GENERAL, key.hashCode(), n) }
        }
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
