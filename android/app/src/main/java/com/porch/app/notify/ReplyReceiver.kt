package com.porch.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.porch.app.data.Backend
import com.porch.app.data.Repo
import io.github.jan.supabase.auth.auth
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
                // Make sure the saved sign-in is loaded (the app may not be open).
                Backend.client.auth.awaitInitialization()
                // The sign-in is only renewed while the app is open; a reply from the
                // notification may need a fresh one (saved straight away, see DurableSessionManager).
                Backend.client.auth.currentSessionOrNull()?.let { s ->
                    if (s.expiresAt.toEpochMilliseconds() < System.currentTimeMillis() + 60_000) Backend.client.auth.refreshCurrentSession()
                }
                val me = profileId ?: Repo.accountId()?.let { Repo.myProfiles(it).let { (list, active) -> active ?: list.firstOrNull()?.id } }
                    ?: return@launch
                when (intent.action) {
                    Notifier.ACTION_REPLY -> {
                        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()?.trim()
                        if (!text.isNullOrEmpty()) {
                            val sent = Repo.sendMessage(chatId, me, text)
                            Repo.markChatRead(chatId, me, sent.id)
                            Notifier.addOwnReply(context, chatId, text)
                        }
                    }
                    Notifier.ACTION_MARK_READ -> {
                        val last = Repo.messages(chatId, limit = 1).lastOrNull()
                        if (last != null) Repo.markChatRead(chatId, me, last.id)
                        Notifier.clearChat(context, chatId)
                    }
                }
            } catch (t: Throwable) {
                Log.w("Porch", "notification action failed", t)
            } finally {
                pending.finish()
            }
        }
    }
}
