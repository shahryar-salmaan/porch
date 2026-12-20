package com.porch.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.porch.app.data.AppState
import com.porch.app.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Handles "Reply" and "Mark as read" on a message notification. */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val chatId = intent.getStringExtra(Notifier.EXTRA_CHAT) ?: return
        val profileId = intent.getStringExtra(Notifier.EXTRA_PROFILE)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val token = verifiedRecipient(profileId) ?: return@launch
                val me = token.profileId
                when (intent.action) {
                    Notifier.ACTION_REPLY -> {
                        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()?.trim()
                        if (!text.isNullOrEmpty()) {
                            val sent = Repo.sendMessage(chatId, me, text)
                            if (!AppState.profiles.current(token)) return@launch
                            Repo.markChatRead(chatId, me, sent.id)
                            Notifier.addOwnReply(context, chatId, text, token)
                        }
                    }
                    Notifier.ACTION_MARK_READ -> {
                        val last = Repo.messages(chatId, limit = 1).lastOrNull()
                        if (!AppState.profiles.current(token)) return@launch
                        if (last != null) Repo.markChatRead(chatId, me, last.id)
                        AppState.profiles.publish(token) { Notifier.clearChat(context, chatId) }
                    }
                }
            } catch (t: Throwable) {
                Log.w("Porch", "notification action failed")
            } finally {
                pending.finish()
            }
        }
    }
}
