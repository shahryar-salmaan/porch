package com.porch.app.notify

import android.content.Context
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.Repo
import com.porch.app.data.ProfileScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Cold starts and old notification actions must agree with both the phone and public.me(). */
internal suspend fun verifiedRecipient(recipient: String?): ProfileScope.Token? {
    if (recipient.isNullOrBlank()) return null
    return withTimeoutOrNull(5000) {
        if (!com.porch.app.data.Backend.ensureSession()) return@withTimeoutOrNull null
        AppState.status.first { it !is com.porch.app.data.AppStatus.Starting }
        val token = AppState.profiles.capture(recipient) ?: return@withTimeoutOrNull null
        if (Repo.activeProfileId() != recipient) {
            AppState.reload()
            return@withTimeoutOrNull null
        }
        token.takeIf { AppState.profiles.current(it) }
    }
}

/**
 * Receives push messages from Firebase Cloud Messaging.
 * The server (supabase/functions/push) sends "data" messages; this decides how to show them.
 */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushTokens.register(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        val token = runCatching { runBlocking { verifiedRecipient(d["recipient_id"]) } }.getOrNull() ?: return
        // A new message: any open chat (in the app or a chat head) fetches it now,
        // even if the live connection is a moment behind.
        if (d["type"] == "message") {
            com.porch.app.data.AppState.bumpChats()
            // "Delivered": tell the sender it reached this phone (needs the saved sign-in; quietly skips if not)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                if (AppState.profiles.current(token)) {
                    com.porch.app.data.Repo.markDelivered()
                    // so the chat (or its chat head) opens with this message already there
                    val chat = d["chat_id"]; val me = d["recipient_id"]
                    if (chat != null && me != null && d["event"] != "1" && AppState.profiles.current(token)) runCatching {
                        com.porch.app.ui.chats.ChatCache.catchUp(applicationContext, me, chat)
                    }
                }
            }
        }
        when (d["type"]) {
            "message" -> {
                val chatId = d["chat_id"] ?: return
                // The floating chat head first (if turned on; not for the grey event lines), so the
                // notification knows whether it still needs its own pop-up banner.
                val head = d["event"] != "1" && AppState.profiles.current(token) && ChatHeads.show(
                    token,
                    applicationContext,
                    chatId = chatId,
                    title = if (d["chat_kind"] == "group") d["chat_name"] ?: "Group" else d["sender_name"] ?: "Someone",
                    avatarUrl = if (d["chat_kind"] == "group") d["chat_avatar"]?.takeIf { it.isNotBlank() } else d["sender_avatar"],
                    preview = headPreview(d),
                )
                Notifier.showMessage(
                    applicationContext,
                    messageId = d["message_id"] ?: message.messageId ?: return,
                    chatId = chatId,
                    chatKind = d["chat_kind"] ?: "direct",
                    chatName = d["chat_name"] ?: "Group",
                    senderId = d["sender_id"],
                    senderName = d["sender_name"] ?: "Someone",
                    senderAvatar = d["sender_avatar"],
                    body = d["body"] ?: "",
                    token = token,
                    headShown = if (d["event"] == "1") null else head,
                )
            }
            "notification" -> {
                val kind = d["kind"] ?: ""
                Notifier.showGeneral(
                    applicationContext,
                    token = token,
                    key = d["notification_id"] ?: message.messageId ?: return,
                    channel = if (kind == "verified" || kind == "verify_declined" || kind == "page_admin") Notifier.CH_ACCOUNT else Notifier.CH_SOCIAL,
                    title = d["title"] ?: "Porch",
                    text = d["text"] ?: "",
                    link = d["link"] ?: "notifications",
                    avatarUrl = d["actor_avatar"],
                )
            }
            else -> Log.d("Porch", "unknown push type ${d["type"]}")
        }
        AppState.refreshCounters()
    }

    /** The words in a chat head's speech bubble: "Name: text" in groups, a short note for photos and voice. */
    private fun headPreview(d: Map<String, String>): String {
        val raw = d["body"].orEmpty()
        val text = com.porch.app.ui.chats.NoteReply.parse(raw)?.let { "Replied to your note: ${it.reply}" }
            ?: raw.ifBlank { "Sent a photo" }
        return if (d["chat_kind"] == "group") "${d["sender_name"] ?: "Someone"}: $text" else text
    }
}

/** Saves this phone's push address on the server (one per phone; an account can have several phones). */
object PushTokens {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** False when the app was built without Firebase settings (google-services.json). */
    fun available(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    fun register(context: Context, token: String? = null) {
        if (!available(context)) return
        scope.launch {
            runCatching {
                if (Repo.accountId() == null) return@launch
                val t = token ?: FirebaseMessaging.getInstance().token.await()
                Repo.registerPushDevice(t, BuildConfig.VERSION_CODE, "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            }.onFailure { Log.w("Porch", "push registration failed", it) }
        }
    }

    /** Called before signing out so this phone stops getting that account's notifications. */
    suspend fun unregister(context: Context) {
        if (!available(context)) return
        runCatching {
            val t = FirebaseMessaging.getInstance().token.await()
            Repo.unregisterPushDevice(t)
        }.onFailure { Log.w("Porch", "push unregister failed", it) }
    }

}
