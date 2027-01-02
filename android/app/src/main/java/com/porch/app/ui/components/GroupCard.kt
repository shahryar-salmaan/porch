package com.porch.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.PendingLink
import com.porch.app.ui.PorchWebLink
import com.porch.app.ui.porchWebLink

// A link to a group (porch.bd/g/name) or a group chat (porch.bd/j/secret) in a chat or a post, shown as a card with its picture,
// how many are in it and one button. The website has the same in GroupCard.jsx, with the same examples in both tests.

private val LINK = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
private fun groupAt(url: String) = porchWebLink(url, BuildConfig.SITE_URL)?.takeIf { it.type == "g" || it.type == "j" }

/** The first link to a group in a post's words. */
internal fun firstGroupLink(text: String): PorchWebLink? =
    if (!text.contains("http", ignoreCase = true)) null else LINK.findAll(text).firstNotNullOfOrNull { groupAt(it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'', '"')) }

/** The group when the whole text is only its link, else null. */
internal fun sharedGroup(text: String?): PorchWebLink? = text?.trim()?.takeIf { LINK.matchEntire(it) != null }?.let(::groupAt)

/** [chat]: the chat's number, only when you are in it already. */
internal data class GroupCardFacts(val name: String, val picture: String?, val members: Int, val page: Boolean, val approval: Boolean = false, val chat: String? = null)

/** What a card says under the name, and on its button (null: nothing to press). [here]: the chat the card stands in. */
internal fun groupCardWords(g: GroupCardFacts, here: String? = null): Pair<String, String?> {
    val people = if (g.members == 1) "1 member" else "${g.members} members"
    return when {
        g.page -> "Group · $people" to "View group"
        g.chat != null && g.chat == here -> "This group · $people" to null
        g.chat != null -> "Group chat · $people" to "Open the chat"
        else -> "Group chat · $people" to if (g.approval) "Ask to join" else "Join the group"
    }
}

/** Asked once a minute at most, and kept per profile: another profile of yours may not be in the group. */
internal object GroupCards {
    class Kept(val facts: GroupCardFacts?, val at: Long)
    private val known = java.util.concurrent.ConcurrentHashMap<String, Kept>()
    private fun key(l: PorchWebLink) = "${AppState.me?.id}:${l.type}:${l.id}"
    fun of(l: PorchWebLink): Kept? = known[key(l)]
    fun remember(l: PorchWebLink, facts: GroupCardFacts?) { known[key(l)] = Kept(facts, System.currentTimeMillis()) }
    fun forget() = known.clear()
    suspend fun load(l: PorchWebLink): Result<GroupCardFacts?> {
        val key = key(l)
        return attempt {
            if (l.type == "j") Repo.linkedChat(l.id)?.let { GroupCardFacts(it.name.orEmpty(), it.avatarUrl, it.members, false, it.approval, it.chat) }
            else Repo.linkedGroup(l.id)?.let { GroupCardFacts(it.name, it.coverUrl, it.members, true) }
        }.onSuccess { known[key] = Kept(it, System.currentTimeMillis()) }
    }
}

@Composable
internal fun GroupLinkCard(link: PorchWebLink, modifier: Modifier = Modifier, here: String? = null) {
    val context = LocalContext.current
    var kept by remember(link) { mutableStateOf(GroupCards.of(link)) }
    LaunchedEffect(link) { if (kept.let { it == null || System.currentTimeMillis() - it.at > 60_000 }) GroupCards.load(link).onSuccess { kept = GroupCards.of(link) } }
    GroupCardBody(kept?.facts, gone = kept != null && kept?.facts == null, here, modifier) { openGroup(context, link, kept?.facts) }
}

/** Opens the chat you are in already, the group's page, or the sheet to join. */
internal fun openGroup(context: android.content.Context, link: PorchWebLink, facts: GroupCardFacts? = GroupCards.of(link)?.facts) =
    PendingLink.open(context, android.net.Uri.parse(facts?.chat?.let { "porch://c/$it" } ?: link.appUri()))

@Composable
internal fun GroupCardBody(g: GroupCardFacts?, gone: Boolean, here: String?, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier) {
        if (gone) return@Surface Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Link, null, Modifier.size(16.dp), tint = soft)
            Spacer(Modifier.width(8.dp))
            Text("This group link no longer works", style = MaterialTheme.typography.bodyMedium, color = soft)
        }
        // while it is asked for, the card already has its size, so the chat doesn't jump
        val words = g?.let { groupCardWords(it, here) } ?: ("Group" to "Open")
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(g?.picture, g?.name?.ifBlank { null } ?: "Group", 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g?.name?.ifBlank { null } ?: "Group", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(words.first, Modifier.padding(top = 1.dp), style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            words.second?.let { ProfileButton(it, onOpen, Modifier.fillMaxWidth().padding(top = 12.dp), primary = g != null && g.chat == null && !g.page) }
        }
    }
}

/** The card under a post's photo: one line, so the photo stays the big thing. */
@Composable
internal fun PhotoGroupCard(post: com.porch.app.data.FeedPost, text: String) {
    val link = remember(text) { firstGroupLink(text) }.takeIf { hasGroupCard(post) } ?: return
    val context = LocalContext.current
    var kept by remember(link) { mutableStateOf(GroupCards.of(link)) }
    LaunchedEffect(link) { if (kept.let { it == null || System.currentTimeMillis() - it.at > 60_000 }) GroupCards.load(link).onSuccess { kept = GroupCards.of(link) } }
    GroupLine(kept?.facts, gone = kept != null && kept?.facts == null, Modifier.fromTheEdge(true).padding(top = 8.dp)) { openGroup(context, link, kept?.facts) }
}

@Composable
internal fun GroupLine(g: GroupCardFacts?, gone: Boolean, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    if (gone) return GroupCardBody(null, true, null, modifier, onOpen)
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(g?.picture, g?.name?.ifBlank { null } ?: "Group", 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(g?.name?.ifBlank { null } ?: "Group", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(g?.let { groupCardWords(it).first } ?: "Group", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            ProfileButton(shortGroupWord(g), onOpen, primary = g != null && g.chat == null && !g.page)
        }
    }
}

/** The button when the card is only one line. */
internal fun shortGroupWord(g: GroupCardFacts?): String = when { g == null || g.page || g.chat != null -> "Open"; g.approval -> "Ask to join"; else -> "Join" }

private fun hasGroupCard(post: com.porch.app.data.FeedPost) = post.quoteOf == null && post.poll == null

/** A post's words as they are shown: a group's link on the last line goes, its card says it better. */
internal fun wordsBesideCard(text: String): String {
    val end = text.trimEnd(); val last = end.substringAfterLast('\n')
    return if (sharedGroup(last) != null && firstGroupLink(text) == sharedGroup(last)) end.dropLast(last.length).trimEnd() else text
}
internal fun postWords(post: com.porch.app.data.FeedPost, text: String) = if (com.porch.app.data.Songs.only(text, post.song)) "" else if (hasGroupCard(post)) wordsBesideCard(text) else text
