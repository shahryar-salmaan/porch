package com.porch.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Community
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

// The top of a post (the owner's wish, 1 Jan 2027): name, username and time in one line, the words right under it beside the
// picture, and a quiet sign beside the dots to follow. In functions of their own, because PostCard must not grow.

/** The picture beside a post, and the room between it and the words. */
internal val POST_PICTURE = 38.dp
internal val POST_GAP = 10.dp

/** A photo, and what stands under it, starts at the left edge under the picture (the owner's wish, 2 Jan 2027: the empty strip there was too much). */
internal fun Modifier.fromTheEdge(yes: Boolean) = if (!yes) this else layout { part, room ->
    val more = (POST_PICTURE + POST_GAP).roundToPx()
    val p = part.measure(room.copy(minWidth = 0, maxWidth = room.maxWidth + more))
    layout(room.maxWidth, p.height) { p.place(-more, 0) }
}

/** Nothing lies on the picture: a + there looked like a sticker on a face and covered frames from the shop (the owner's wish, 2 Jan 2027). */
@Composable
internal fun PostPicture(post: FeedPost, onOpenProfile: (String) -> Unit) =
    Avatar(post.authorAvatar, post.authorName, POST_PICTURE, Modifier.pictureTap(POST_PICTURE) { onOpenProfile(post.authorUsername) }, id = post.authorId)

/** A quiet sign beside the dots, grey like them. Following can be taken back from the short message, because it is easily touched. */
@Composable
private fun FollowSign(post: FeedPost, me: String, canFollow: Boolean, followsMe: Boolean, onFollowed: () -> Unit) {
    // built only where it was ever there: most posts are from people already followed
    val could = remember(post.id) { booleanArrayOf(false) }
    if (canFollow) could[0] = true
    if (could[0]) AnimatedVisibility(canFollow, enter = fadeIn(), exit = fadeOut()) { FollowButton(post, me, followsMe, onFollowed) }
}

@Composable
private fun FollowButton(post: FeedPost, me: String, followsMe: Boolean, onFollowed: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var busy by remember { mutableStateOf(false) }
    val name = post.authorName
    // a bigger place for the finger than the sign itself, without making the line higher; it ends where the place of the dots begins
    Box(Modifier.layout { sign, _ ->
        val p = sign.measure(Constraints.fixed(42.dp.roundToPx(), 44.dp.roundToPx())); val w = 31.dp.roundToPx(); val h = 22.dp.roundToPx()
        layout(w, h) { p.place(-6.dp.roundToPx(), (h - p.height) / 2) }
    }.clickable(interactionSource = null, indication = null, enabled = !busy, role = Role.Button) {
        busy = true
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            attempt { Repo.setFollowing(me, post.authorId, true) }
                .onSuccess {
                    onFollowed()
                    AppState.toast("You follow $name now", "Undo") { AppState.finish { attempt { Repo.setFollowing(me, post.authorId, false) }.onFailure { AppState.toast(Errors.message(it)) } } }
                }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }.semantics { contentDescription = if (followsMe) "Follow $name back" else "Follow $name" }, contentAlignment = Alignment.Center) {
        Icon(if (busy) PorchIcons.PersonCheck else PorchIcons.PersonPlus, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** With no words the photo comes right under the name: it must not cover the picture beside it (the owner saw it, 2 Jan 2027). */
internal fun topHeight(post: FeedPost) = if (post.imageUrl != null && post.poll == null && postWords(post, post.body).isBlank()) POST_PICTURE else 0.dp

/** "Name ✓ @username · 2m", and the dots at the end. Who may see it stands there only when that isn't everyone. */
@Composable
internal fun PostTop(post: FeedPost, me: String, mine: Boolean, edited: Boolean, canFollow: Boolean, followsMe: Boolean, onFollowed: () -> Unit, onOpenProfile: (String) -> Unit, onHistory: () -> Unit, onMenu: () -> Unit, menu: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = topHeight(post)), verticalAlignment = Alignment.CenterVertically) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodyMedium
    WhoLine(Modifier.weight(1f),
        name = { Box(Modifier.clickable { onOpenProfile(post.authorUsername) }) { NameLine(post.authorName, post.authorVerified, post.authorIsBot, MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), of = post.authorId) } },
        username = { Text("@${post.authorUsername}", Modifier.padding(start = 5.dp), style = small, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        rest = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(" · ${timeAgo(post.createdAt)}", style = small, color = soft, maxLines = 1)
                if (edited) {   // tap it to see what the post said before
                    Text(" · ", style = small, color = soft)
                    Text("Edited", Modifier.clickable(onClickLabel = "See edit history", onClick = onHistory), style = small, color = soft, textDecoration = TextDecoration.Underline, maxLines = 1)
                }
                if (post.audience != "public") Icon(audienceIcon(post.audience), audienceLabel(post.audience), Modifier.padding(start = 6.dp).size(14.dp), tint = soft)
                if (mine && post.hiddenFromProfile) Icon(PorchIcons.Hide, "Hidden from your profile", Modifier.padding(start = 6.dp).size(14.dp), tint = soft)
            }
        })
    FollowSign(post, me, canFollow, followsMe, onFollowed)
    // as high as the line, though the finger has the usual room, and the dots end where the photo does
    Box(Modifier.padding(start = 4.dp).layout { dots, room ->
        val p = dots.measure(Constraints()); val w = 26.dp.roundToPx(); val h = 22.dp.roundToPx()
        layout(w, h) { p.place((w - p.width) / 2, (h - p.height) / 2) }
    }) {
        IconButton(onClick = onMenu) { Icon(PorchIcons.MoreRow, contentDescription = "More options", Modifier.size(20.dp), tint = soft) }
        menu()
    }
}

/** The time always has its room, then the name; the username is cut, or left out when next to nothing of it would show. */
@Composable
private fun WhoLine(modifier: Modifier, name: @Composable () -> Unit, username: @Composable () -> Unit, rest: @Composable () -> Unit) = Layout({ Box { name() }; Box { username() }; Box { rest() } }, modifier) { parts, room ->
    val free = Constraints(maxWidth = room.maxWidth)
    val r = parts[2].measure(free)
    val n = parts[0].measure(Constraints(maxWidth = (room.maxWidth - r.width).coerceAtLeast(0)))
    val left = room.maxWidth - r.width - n.width
    val u = if (left < 44.dp.roundToPx()) null else parts[1].measure(Constraints(maxWidth = left))
    val tall = maxOf(n.height, r.height, u?.height ?: 0)
    layout(room.maxWidth, tall) {
        fun y(h: Int) = (tall - h) / 2
        n.place(0, y(n.height)); u?.place(n.width, y(u.height)); r.place(n.width + (u?.width ?: 0), y(r.height))
    }
}

/** The group a post was made in, above it. */
@Composable
internal fun InGroup(group: Community) = Box(Modifier.clickable { com.porch.app.ui.PendingLink.uri.value = android.net.Uri.parse("porch://g/${group.slug}") }) { WhyHere(PorchIcons.People, group.name) }
