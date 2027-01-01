package com.porch.app.data

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * An @username in a post, comment or message is shown as the person's name. The text itself keeps the username, so a
 * changed name is right everywhere. Names come from the people already on this phone, or are asked for together, once a
 * visit; a username nobody has (or that you may not see) stays as it is written.
 */
object MentionNames {
    private const val MAX = 400
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val names = mutableStateMapOf<String, String>()
    private val asked = HashSet<String>(); private val waiting = LinkedHashSet<String>()
    private var whose: String? = null
    private val kind = MapSerializer(String.serializer(), String.serializer())

    /** The name to show for [username], or null. It is looked up when it isn't known yet, and shows by itself then. */
    fun of(username: String): String? {
        val me = AppState.me?.id ?: return null
        val u = username.lowercase()
        KnownPeople.get(me, u)?.displayName?.ifBlank { null }?.let { return it }
        ask(me, u)
        return if (whose == me) names[u]?.ifBlank { null } else null
    }

    /** The words with names instead of usernames, for one line of text (the chats list, a quoted message). */
    fun plain(text: String, chat: Boolean = false): String = if ('@' !in text) text else MENTION.replace(text) { m -> of(m.groupValues[1])?.let { if (chat) "@$it" else it } ?: m.value }

    private fun ask(me: String, u: String) {
        if (u == "everyone" || whose == me && u in asked) return
        scope.launch {   // not in the middle of drawing
            if (whose != me) { whose = me; asked.clear(); waiting.clear(); names.clear(); OfflineStore.app?.let { c -> OfflineStore.load(c, me, "names", kind)?.let(names::putAll) } }
            if (!asked.add(u)) return@launch
            waiting += u
            delay(150)   // everything on this screen in one question
            if (whose != me || waiting.isEmpty()) return@launch
            val now = waiting.take(60).toSet(); waiting -= now
            attempt { withContext(Dispatchers.IO) { Repo.namesOf(now.toList()) } }.onSuccess { found ->
                if (whose != me) return@onSuccess
                learn(me, now.associateWith { found[it].orEmpty() })
            }.onFailure { asked -= now }
        }
    }

    private fun learn(me: String, more: Map<String, String>) {
        Snapshot.withMutableSnapshot { names.putAll(more); if (names.size > MAX) names.keys.take(names.size - MAX).filter { it !in more }.forEach(names::remove) }
        val all = names.toMap()
        scope.launch(Dispatchers.IO) { OfflineStore.app?.let { OfflineStore.save(it, me, "names", kind, all) } }
    }

    internal fun forTests(me: String, known: Map<String, String>) { whose = me; names.clear(); names.putAll(known); asked += known.keys }
    val MENTION = Regex("(?<![A-Za-z0-9._@/-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])")
}
