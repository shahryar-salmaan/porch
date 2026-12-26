package com.porch.app.ui.chats

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.data.AppState
import com.porch.app.data.ChatSummary
import com.porch.app.data.ViewAs
import com.porch.app.data.parseInstant
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation

/**
 * The red number on Chats: how many chats got something new since you last looked at the list. Looking at the list
 * clears the number only: the chats stay unread there, and nobody is told anything. Kept on this phone, per profile.
 * The website does the same (src/lib/chatBell.js, same examples in both tests).
 */
object ChatBell {
    private val prefs get() = com.porch.app.PorchApp.instance.getSharedPreferences("chats_looked", Context.MODE_PRIVATE)
    private val looking = AtomicInteger(0)

    private fun at(c: ChatSummary): Instant? = c.lastMessageAt?.let(::parseInstant)

    /** Unread chats with something newer than [seen] (the newest message that stood in the list when you looked). */
    fun fresh(chats: List<ChatSummary>, seen: Instant?): Int =
        chats.count { c -> c.unread > 0 && (seen == null || at(c)?.isAfter(seen) == true) }

    fun newest(chats: List<ChatSummary>): Instant? = chats.mapNotNull(::at).maxOrNull()

    fun count(profile: String, chats: List<ChatSummary>): Int {
        if (ViewAs.now.value != null) return chats.count { it.unread > 0 }   // the owner's view remembers nothing
        var seen = prefs.getString(profile, null)?.let(::parseInstant)
        if (looking.get() > 0) newest(chats)?.let { n ->
            if (seen == null || n.isAfter(seen)) { seen = n; prefs.edit().putString(profile, n.toString()).apply() }
        }
        return fresh(chats, seen)
    }

    fun clear(profiles: List<String>) { prefs.edit().apply { profiles.forEach(::remove) }.apply() }

    /** Put beside the chats list. [here]: it's the page in front (a list drawn at the side doesn't count). */
    @Composable
    fun Looked(here: Boolean) {
        val owner = LocalLifecycleOwner.current
        val profile = AppState.me?.id
        LaunchedEffect(here, owner, profile) {
            if (here) owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                looking.incrementAndGet()
                try { AppState.countChats(); awaitCancellation() } finally { looking.decrementAndGet() }
            }
        }
    }
}
