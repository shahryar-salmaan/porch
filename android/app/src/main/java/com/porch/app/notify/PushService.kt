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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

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
        // in the owner's read-only view, this phone still gets the owner's own notifications
        val view = com.porch.app.data.ViewAs.now.value
        val activeId = if (view != null) view.home else com.porch.app.data.AppState.me?.id
        if (activeId != null && d["recipient_id"] != null && d["recipient_id"] != activeId) {
            com.porch.app.data.AppState.recheck()   // perhaps you switched profiles on another device
            return
        }
        if (d["type"] == "call") { if (view == null) com.porch.app.calls.Calls.pushed(applicationContext, d); return }
        // A new message: any open chat (in the app or a chat head) fetches it now,
        // even if the live connection is a moment behind.
        if (d["type"] == "message" && view == null) {
            val c = d["chat_id"]; val to = d["recipient_id"]
            if (c != null && to != null) runCatching { com.porch.app.ui.chats.ChatCache.newPicture(applicationContext, to, c, d["sender_id"], d["sender_avatar"]) }
            com.porch.app.data.AppState.messagePushed(d["chat_id"])
            // "Delivered": tell the sender it reached this phone (needs the saved sign-in; quietly skips if not)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                if (com.porch.app.data.Backend.ensureSession(waitMillis = 3000)) {
                    launch { com.porch.app.data.Repo.markDelivered() }
                    // so the chat (or its chat head) opens with this message already there (it waits for nothing else)
                    val chat = d["chat_id"]; val me = d["recipient_id"]
                    val onScreen = ChatHeads.appVisible && ChatHeads.inAppChat == chat   // that chat fetches it itself
                    if (chat != null && me != null && d["event"] != "1" && !onScreen) runCatching {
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
                val head = d["event"] != "1" && ChatHeads.show(
                    applicationContext,
                    chatId = chatId,
                    title = if (d["chat_kind"] == "group") d["chat_name"] ?: "Group" else d["sender_name"] ?: "Someone",
                    avatarUrl = if (d["chat_kind"] == "group") d["chat_avatar"]?.takeIf { it.isNotBlank() } else d["sender_avatar"],
                    preview = headPreview(d),
                    recipientId = d["recipient_id"],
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
                    myProfileId = d["recipient_id"],
                    headShown = if (d["event"] == "1") null else head,
                )
            }
            "notification" -> {
                val kind = d["kind"] ?: ""
                Notifier.showGeneral(
                    applicationContext,
                    key = d["notification_id"] ?: message.messageId ?: return,
                    channel = if (kind == "verified" || kind == "verify_declined" || kind == "page_admin" || kind == "team_invite") Notifier.CH_ACCOUNT else Notifier.CH_SOCIAL,
                    title = d["title"] ?: "Porch",
                    text = d["text"] ?: "",
                    link = d["link"] ?: "notifications",
                    avatarUrl = d["actor_avatar"],
                )
            }
            else -> Log.d("Porch", "unknown push type ${d["type"]}")
        }
        if (d["type"] != "message") AppState.notificationPushed(d["kind"].orEmpty())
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
                if (Repo.accountId() == null || com.porch.app.data.ViewAs.on) return@launch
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
