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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
        val activeId = com.porch.app.data.AppState.me?.id
        if (activeId != null && d["recipient_id"] != null && d["recipient_id"] != activeId) return
        // A new message: any open chat (in the app or a chat head) fetches it now,
        // even if the live connection is a moment behind.
        if (d["type"] == "message") {
            com.porch.app.data.AppState.bumpChats()
            // "Delivered": tell the sender it reached this phone (needs the saved sign-in; quietly skips if not)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                if (com.porch.app.data.Backend.ensureSession(waitMillis = 3000)) {
                    com.porch.app.data.Repo.markDelivered()
                    // so the chat (or its chat head) opens with this message already there
                    val chat = d["chat_id"]; val me = d["recipient_id"]
                    if (chat != null && me != null && d["event"] != "1") runCatching {
                        com.porch.app.ui.chats.ChatCache.catchUp(applicationContext, me, chat)
                    }
                }
            }
        }
        when (d["type"]) {
            "audio_call" -> {
                val callId = d["call_id"]?.takeIf(com.porch.app.data.AudioCalls::validId) ?: return
                val expires = d["expires_at"]?.let {
                    runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
                } ?: return
                CoroutineScope(Dispatchers.IO).launch {
                    if (expires > System.currentTimeMillis() && com.porch.app.data.Backend.ensureSession()) {
                        val state = runCatching {
                            com.porch.app.data.AudioCalls.state(callId).jsonObject["state"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull()
                        if (state == "invited") {
                            Notifier.showAudioCall(applicationContext, callId, expires)
                        }
                    }
                }
            }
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
