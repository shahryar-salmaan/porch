package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import com.porch.app.data.ChatMember
import com.porch.app.data.Message
import com.porch.app.data.MiniProfile
import com.porch.app.data.Repo
import com.porch.app.data.attempt

// Someone who left a group keeps their name and picture on what they wrote there (it said "Someone", with the group's
// picture, 1 Jan 2027). They are looked up once while the app is open. The website does the same (formerMembers).

private val known = mutableStateMapOf<String, MiniProfile>()

/** Who wrote something here (or is quoted) but isn't in the group any more. Before the members are known: nobody. */
internal fun leftOnes(messages: Collection<Message>, members: Collection<ChatMember>): List<String> {
    if (members.isEmpty()) return emptyList()
    val here = members.mapTo(HashSet()) { it.profileId }
    return messages.mapNotNull { it.senderId }.filterNot { it in here }.distinct().sorted()
}

/** Everyone whose name may be needed: who is in the chat, and who has left it (their role is "former"). */
@Composable
internal fun everyoneHere(members: List<ChatMember>, messages: List<Message>, quoted: Map<Long, Message>): Map<String, ChatMember> {
    val left = remember(members, messages, quoted) { leftOnes(messages + quoted.values, members) }
    val missing = left.filterNot { it in known }
    LaunchedEffect(missing) {
        if (missing.isEmpty()) return@LaunchedEffect
        missing.chunked(50).forEach { some ->
            attempt { Repo.profilesById(some) }.onSuccess { found ->
                known.putAll(found.mapValues { (id, p) -> MiniProfile(id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot) })
            }
        }
    }
    val gone = left.mapNotNull { known[it] }
    return remember(members, gone) { gone.associate { it.id to ChatMember(profileId = it.id, role = "former", profile = it) } + members.associateBy { it.profileId } }
}
