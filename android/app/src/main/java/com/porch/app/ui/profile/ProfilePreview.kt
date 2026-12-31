package com.porch.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.FollowCounts
import com.porch.app.data.FriendRow
import com.porch.app.data.MiniProfile
import com.porch.app.data.Profile
import com.porch.app.data.ProfileView
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.ui.components.PostCard
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Who is looking: anyone, a friend, or one friend you picked. */
internal enum class Looker(val key: String) { Anyone("public"), Friend("friend"), Person("person") }

/** What they see: the database's answer, the posts in order, and which one is pinned. */
internal class PreviewPage(val view: ProfileView, val posts: List<FeedPost>, val pinned: Long?, val before: String?, val more: Boolean,
    val partner: Profile? = null, val reposts: List<FeedPost> = emptyList())

/**
 * "View as": your own profile the way other people see it (database update 135). The database picks what is shown;
 * nothing can be pressed in it. (The owner's "See as them" is another thing: ViewAs.)
 */
@Composable
fun ProfilePreviewScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    val p = me.active
    var looker by remember { mutableStateOf(Looker.Anyone) }
    var person by remember { mutableStateOf<FriendRow?>(null) }
    var picking by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<PreviewPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var again by remember { mutableIntStateOf(0) }
    var counts by remember { mutableStateOf(ProfileMemory.ownCounts(me.id)) }
    val scope = rememberCoroutineScope()
    val who = person?.id.takeIf { looker == Looker.Person }
    LaunchedEffect(me.id) { attempt { Repo.followCounts(me.id) }.onSuccess { counts = it } }
    LaunchedEffect(me.id, looker, who, again) {
        page = null; error = null
        attempt {
            coroutineScope {
                val view = async { Repo.profilePreview(looker.key, who) }
                val posts = Repo.profilePreviewPosts(looker.key, who)
                val v = view.await()
                val partner = v.about?.partner?.let { attempt { Repo.profileById(it) }.getOrNull() }
                PreviewPage(v, listOfNotNull(posts.pinned) + posts.posts,
                    posts.pinned?.id, posts.posts.lastOrNull()?.createdAt, posts.posts.size == Repo.PREVIEW_PAGE, partner, posts.reposts)
            }
        }.onSuccess { page = it }.onFailure { error = Errors.message(it) }
    }
    fun more() {
        val now = page ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            attempt { Repo.profilePreviewPosts(looker.key, who, now.before).posts }
                .onSuccess { if (page === now) page = PreviewPage(now.view, now.posts + it, now.pinned, it.lastOrNull()?.createdAt, it.size == Repo.PREVIEW_PAGE, now.partner, now.reposts) }
                .onFailure { AppState.toast(Errors.message(it)) }
            loadingMore = false
        }
    }
    Scaffold(topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle("View as") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            LookerBar(looker, person?.displayName, p.isPage, page?.view) { if (it == Looker.Person) picking = true else looker = it }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.weight(1f)) {
                val now = page
                when {
                    error != null -> ErrorState(error!!) { again++ }
                    now == null -> ProfileLoadingHeader(MiniProfile(p.id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot))
                    else -> PreviewBody(p, counts, looker, now, loadingMore, ::more)
                }
            }
        }
    }
    if (picking) PorchSheet("Choose a friend", scroll = false, onDismiss = { picking = false }) { close ->
        var friends by remember { mutableStateOf<List<FriendRow>?>(null) }
        LaunchedEffect(Unit) {
            friends = attempt { Repo.friendLists().filter { it.relation == "friends" } }.onFailure { AppState.toast(Errors.message(it)) }.getOrDefault(emptyList())
        }
        friends?.let { list -> PartnerList(list, who) { f -> close { person = f; looker = Looker.Person } } }
            ?: Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { com.porch.app.ui.components.SmallLoading() }
    }
}

/** Who is looking, what that means, and which of your lists are closed to them. */
@Composable
internal fun LookerBar(looker: Looker, name: String?, isPage: Boolean, view: ProfileView?, onPick: (Looker) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.md), verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    if (!isPage) Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.padding(bottom = 2.dp)) {
        LookerChoice("Anyone", PorchIcons.Globe, looker == Looker.Anyone, Modifier.weight(1f)) { onPick(Looker.Anyone) }
        LookerChoice("A friend", PorchIcons.People, looker == Looker.Friend, Modifier.weight(1f)) { onPick(Looker.Friend) }
        LookerChoice(name.takeIf { looker == Looker.Person } ?: "Pick one", PorchIcons.Person, looker == Looker.Person, Modifier.weight(1f)) { onPick(Looker.Person) }
    }
    val small = MaterialTheme.typography.bodySmall
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Text(when (looker) {
        Looker.Anyone -> "This is what someone who isn't connected to you sees."
        Looker.Friend -> "This is what your friends see. Close friends, and people you picked for a post, may see more."
        Looker.Person -> "This is what ${name ?: "they"} sees. They aren't told."
    }, style = small, color = grey)
    if (view != null && view.canSee && !isPage) listOfNotNull(
        "Your friends list is hidden from them.".takeIf { !view.friendsList },
        "Your followers and following lists are hidden from them.".takeIf { !view.followsList },
    ).forEach {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(PorchIcons.Lock, null, Modifier.size(14.dp), tint = grey)
            Text(it, style = small, color = grey)
        }
    }
}

@Composable
private fun LookerChoice(text: String, icon: ImageVector, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
    Row(modifier.height(40.dp).clip(shape)
        .then(if (on) Modifier.background(MaterialTheme.colorScheme.onSurface) else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape))
        .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = ink)
        Text(text, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Only to look at: taps do nothing, scrolling still works. */
private fun Modifier.lookOnly() = pointerInput(Unit) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume() }
}

@Composable
internal fun PreviewBody(p: Profile, counts: FollowCounts?, looker: Looker, page: PreviewPage, loadingMore: Boolean, onMore: () -> Unit) {
    val view = page.view
    val friend = looker != Looker.Anyone
    var reposts by rememberSaveable { mutableStateOf(false) }
    val shown = if (reposts) page.reposts else page.posts
    LazyColumn(contentPadding = PaddingValues(bottom = 48.dp), modifier = Modifier.fillMaxSize()) {
        item(contentType = "header") {
            Box(Modifier.lookOnly()) {
                ProfileHeader(if (view.canSee) p else p.copy(coverUrl = null), counts, null, onOpenProfile = {}, canSee = view.canSee, preview = true, about = view.about.takeIf { view.canSee }, actions = {
                    Row(Modifier.fillMaxWidth().padding(bottom = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        ProfileButton(if (friend) "Following" else "Follow", {}, Modifier.weight(1f), primary = !friend)
                        if (view.message) ProfileButton("Message", {}, Modifier.weight(1f))
                    }
                    if (view.canSee) {
                        view.about?.let { AboutBox(it, page.partner, {}) }
                        com.porch.app.ui.home.HighlightsRow(MiniProfile(p.id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot),
                            isMe = false, onOpenProfile = {}, given = view.highlights)
                    }
                })
            }
        }
        if (view.canSee) item { PostsOrReposts(reposts) { reposts = it } }
        if (shown.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (view.canSee) PorchIcons.Article else PorchIcons.Lock, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (view.canSee) (if (reposts) "They see no reposts here." else "They see no posts here.") else "This profile is private", style = MaterialTheme.typography.titleMedium)
                if (!view.canSee) Text("Follow ${p.displayName} to see their posts and stories.", textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(shown, key = { if (it.repostedBy != null) "r${it.id}" else it.id }, contentType = { "post" }) { post ->
            // a screen reader reads the post, without its buttons
            Box(Modifier.lookOnly().clearAndSetSemantics { contentDescription = "${post.authorName}: ${post.body.ifBlank { "Photo" }}" }) {
                androidx.compose.runtime.CompositionLocalProvider(com.porch.app.ui.components.LocalAsOthersSee provides true) {
                    PostCard(post, {}, {}, onChanged = {}, pinned = post.id == page.pinned && post.repostedBy == null)
                }
            }
        }
        if (page.more && !reposts) item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextButton(onClick = onMore, enabled = !loadingMore) { Text(if (loadingMore) "Loading…" else "Show more") } }
        }
    }
}
