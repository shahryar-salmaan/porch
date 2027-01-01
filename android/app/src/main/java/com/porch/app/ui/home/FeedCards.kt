package com.porch.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.Followed
import com.porch.app.data.Repo
import com.porch.app.data.Suggestion
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

// "Interested in posts from ...?" (database update 112): asked under a post in For You now and then, at most twice a
// visit and not again for three hours. The database says which posts it makes sense for (FeedPost.ask); this picks
// among them. The website does the same (feedAsk.js).
private const val FIRST = 3
private const val GAP = 12
private const val MOST = 2

/** The posts to ask about: the ones [asked] already, and up to two in all, going down the list. */
internal fun pickAsk(posts: List<FeedPost>, asked: Set<Long>): Set<Long> {
    val out = LinkedHashSet(asked)
    var last = -GAP
    posts.forEachIndexed { i, p ->
        if (p.id in out) last = i
        else if (p.ask && out.size < MOST && i >= FIRST && i - last >= GAP) { out += p.id; last = i }
    }
    return out
}

internal object AskRest {
    private val prefs get() = com.porch.app.PorchApp.instance.getSharedPreferences("feed_ask", 0)
    fun over(me: String) = System.currentTimeMillis() - prefs.getLong(me, 0) >= 3 * 3_600_000L
    fun start(me: String) = prefs.edit().putLong(me, System.currentTimeMillis()).apply()
}

/** People to follow partway down For You, for who follows few (183): once a day, and it stays while Porch is open. */
internal object PeopleRest {
    const val AFTER = 5
    private var showing: String? = null
    fun may(me: String): Boolean {
        if (showing == me) return true
        val prefs = com.porch.app.PorchApp.instance.getSharedPreferences("feed_ask", 0)
        if (System.currentTimeMillis() - prefs.getLong("people-$me", 0) < 20 * 3_600_000L) return false
        prefs.edit().putLong("people-$me", System.currentTimeMillis()).apply(); showing = me
        return true
    }
    /** The post they stand above, or null: only when enough new posts come first. */
    fun above(posts: List<FeedPost>, me: String?, mayShow: (String) -> Boolean = ::may): Long? {
        val at = posts.getOrNull(AFTER) ?: return null
        return if (me == null || ViewAs.on || !posts[0].fewFollowed || posts.take(AFTER + 1).any { it.again } || !mayShow(me)) null else at.id
    }
}

/** What the one quiet line under a post is about: what you just wrote, a comment to read, an invitation to write the first one, or who liked it. */
internal enum class Talk { Yours, Peek, First, Liked, Nothing }

/** The invitation comes only where nobody wrote yet and you gave a heart just now: most posts got hearts but no words (Dec 2026). */
internal fun talkOf(post: FeedPost, feed: Boolean, me: String?, said: String?, hearted: Boolean, likes: Long): Talk = when {
    feed && said != null -> Talk.Yours
    post.peek != null -> Talk.Peek
    feed && hearted && post.commentCount == 0L && post.authorId != me && !post.authorIsBot -> Talk.First
    post.likedBy != null && likes > 0 -> Talk.Liked
    else -> Talk.Nothing
}

/** One quiet line under a post in the feeds (183), never two. [feed]: Home's lists, not a profile. */
@Composable
internal fun PostTalk(post: FeedPost, likes: Long, feed: Boolean, onLikes: () -> Unit, onComments: () -> Unit) {
    val me = AppState.me?.active
    val said = if (feed && me != null) com.porch.app.data.PostMemory.saidOn(me.id, post.id) else null
    val hearted = feed && me != null && !ViewAs.on && com.porch.app.data.PostMemory.justHearted(me.id, post.id)
    when (talkOf(post, feed, me?.id, said, hearted, likes)) {
        Talk.Yours -> TalkLine(me?.avatarUrl, me?.displayName.orEmpty(), null, "You", said.orEmpty(), "Open the comments", onComments)
        Talk.Peek -> post.peek?.let { peek ->
            val muted by com.porch.app.data.MutedWords.words.collectAsState()
            if (com.porch.app.data.MutedWords.match(peek.text, muted) == null) TalkLine(peek.avatar, peek.name, peek.authorId, peek.name, peek.text, "Open the comments", onComments)
        }
        Talk.First -> TalkLine(me?.avatarUrl, me?.displayName.orEmpty(), null, null, if (post.authorIsPage) "Write the first comment…" else "Say something to ${post.authorName.trim().substringBefore(' ')}…", "Write a comment", onComments)
        Talk.Liked -> Text(likedWords(post.likedBy?.displayName.orEmpty(), likes), Modifier.fillMaxWidth().clickable(onClickLabel = "See who reacted", onClick = onLikes).padding(start = Space.lg, end = Space.lg, top = 2.dp, bottom = 14.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Talk.Nothing -> Unit
    }
}

@Composable
private fun TalkLine(picture: String?, name: String, id: String?, who: String?, words: String, does: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = does, onClick = onClick).padding(start = Space.lg, end = Space.lg, top = 2.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(picture, name, 22.dp, id = id)
        Text(androidx.compose.ui.text.buildAnnotatedString {
            if (who != null) { pushStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)); append(who); pop(); append("  ") }
            append(com.porch.app.data.MentionNames.plain(words))
        }, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
internal fun likedWords(name: String, likes: Long) = if (likes < 2) "$name liked this" else "$name and ${likes - 1} other${if (likes == 2L) "" else "s"} liked this"

/** The question under a post. [answer]: null not yet, 1 yes, -1 no. */
@Composable
internal fun AskInterest(name: String, answer: Int?, onAnswer: (Int?) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp).clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = if (answer == null) 12.dp else 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (answer) { null -> "Interested in posts from $name?"; 1 -> "Thanks. You'll see more from $name."; else -> "Thanks. You'll see less from $name." },
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = if (answer == null) FontWeight.SemiBold else null,
                color = if (answer == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (answer == null) IconButton(onClick = { onAnswer(0) }) { Icon(PorchIcons.Close, "Close the question", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            else TextButton(onClick = { onAnswer(null) }) { Text("Undo") }
        }
        if (answer == null) Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            ProfileButton("Interested", { onAnswer(1) }, Modifier.weight(1f), icon = PorchIcons.ThumbUp)
            ProfileButton("Not interested", { onAnswer(-1) }, Modifier.weight(1f), icon = PorchIcons.ThumbDown)
        }
    }
}

/** A few people to follow, where the new posts of For You end: what comes after was seen before. */
@Composable
internal fun SomePeople(onOpenProfile: (String) -> Unit, onFindPeople: () -> Unit) {
    if (ViewAs.on) return
    val me = AppState.me?.id ?: return
    var people by com.porch.app.ui.components.rememberLast<List<Suggestion>?>("feed-people", null)
    val sent = remember(me) { mutableStateMapOf<String, String>() }
    val scope = rememberCoroutineScope()
    // Coming back to the card: who you followed meanwhile (here or on their profile) makes room for someone new.
    remember(me) { people = people?.let { Followed.open(it) { s -> s.id } }?.ifEmpty { null } }
    LaunchedEffect(me) { if (people == null) attempt { Repo.peopleSuggestions() }.onSuccess { people = Followed.open(it) { s -> s.id }.take(12).shuffled() } }
    val three = people.orEmpty().take(3)
    SomePeopleCard(three, sent + three.mapNotNull { s -> Followed.of(s.id)?.let { s.id to it } }, onOpenProfile, onFindPeople,
        onFollow = { s ->
            if (sent[s.id] == null) {
                sent[s.id] = "busy"
                scope.launch { attempt { Repo.sendFriendRequest(s.id) }.onSuccess { sent[s.id] = it }.onFailure { sent.remove(s.id); AppState.toast(Errors.message(it)) } }
            }
        },
        onHide = { s -> people = people?.filterNot { it.id == s.id }; scope.launch { attempt { Repo.hideSuggestion(me, s.id) } } })
}

@Composable
internal fun SomePeopleCard(
    people: List<Suggestion>, sent: Map<String, String>, onOpenProfile: (String) -> Unit, onFindPeople: () -> Unit,
    onFollow: (Suggestion) -> Unit, onHide: (Suggestion) -> Unit,
) {
    if (people.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Text("People you may know", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = onFindPeople) { Text("Find people") }
    }
    people.forEach { s ->
        Row(Modifier.fillMaxWidth().clickable { onOpenProfile(s.username) }.padding(start = Space.lg, end = Space.xs, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(s.avatarUrl, s.displayName, 44.dp, id = s.id)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                NameLine(s.displayName, s.verified, false, style = MaterialTheme.typography.titleSmall)
                Text(com.porch.app.ui.people.suggestionReason(s) ?: "@${s.username}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val now = sent[s.id]
            if (now != null && now != "busy") ProfileButton(if (now == "requested") "Requested" else "Following", {}, enabled = false)
            else ProfileButton(if (s.reason == "follows_you") "Follow back" else "Follow", { onFollow(s) }, primary = true, enabled = now == null)
            IconButton(onClick = { onHide(s) }) { Icon(PorchIcons.Close, "Remove ${s.displayName} from suggestions", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    HorizontalDivider(Modifier.padding(top = Space.sm), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}
