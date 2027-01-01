package com.porch.app.ui.home

import com.porch.app.ui.components.PorchSheet
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import kotlinx.coroutines.async
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Button
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.style.TextOverflow
import com.porch.app.ui.components.MAX_PHOTOS
import com.porch.app.ui.components.SelectedPhotos
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.data.FriendRow
import com.porch.app.ui.components.AUDIENCES
import com.porch.app.ui.components.QuotedPost
import com.porch.app.ui.components.audienceIcon
import com.porch.app.ui.components.audienceLabel
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Comment
import com.porch.app.data.Community
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.pictureTap
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.MentionTextField
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PostCard
import com.porch.app.ui.components.ReportDialog
import com.porch.app.ui.components.RichText
import com.porch.app.ui.components.SmallLoading
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Longest post allowed (the database allows 5000). Long posts get "Show more". */
const val POST_MAX = 5000

/**
 * One visit to For You (database update 110). Posts seen before the visit go under "You're all caught up"; the ones
 * you scroll past now stay where they are. A new visit starts when you pull to refresh, or after 15 minutes away.
 */
class FeedVisit(private val now: () -> Long = android.os.SystemClock::elapsedRealtime) {
    private var began: String? = null
    private var used = 0L
    val start: String get() = began?.takeIf { now() - used < 15 * 60_000 } ?: "infinity"   // the database reads it as "now"
    /** The posts to ask "Interested?" about in this visit (112), and whether it is too soon to ask again. */
    val asks = mutableStateMapOf<Long, Int>()   // post -> your answer, WAITING until you gave one
    var mayAsk: Boolean? = null
    fun end() { began = null; asks.clear(); mayAsk = null }
    fun seen(page: List<FeedPost>) { page.firstOrNull()?.rankedAt?.let { if (it != began) { asks.clear(); mayAsk = null }; began = it; used = now() } }
    companion object { const val WAITING = 9 }
}

/**
 * A list of posts that loads 20 at a time. Used by the feed, profiles and groups.
 * [load] gets the next page: posts older than the given time (null = newest).
 */
class PostListModel(
    // For You is ranked, so its next page is "skip the ones I have", not "older than".
    private val loadAt: (suspend (offset: Int) -> List<FeedPost>)? = null,
    // Feeds name the group a post was made in; For You also offers "Follow".
    private val showGroups: Boolean = true,
    private val suggestFollows: Boolean = false,
    // set for the home feeds: the first page is saved on the phone so it opens offline
    private val offlineKey: String? = null,
    private val cursor: (FeedPost) -> String = { it.createdAt },
    val profileId: String? = null,
    private val visit: FeedVisit? = null,   // For You only
    // opened again, this list is there at once (kept in memory only) and then checked
    private val keptAs: String? = null,
    private val load: suspend (before: String?) -> List<FeedPost>,
) : ViewModel() {
    val posts = mutableStateListOf<FeedPost>()
    var pinned by mutableStateOf<FeedPost?>(null)
        private set

    /** Home feeds only: "Hide post" and "Snooze" (database update 087). */
    val homeFeed: Boolean get() = offlineKey != null

    fun hide(post: FeedPost) {
        val at = posts.indexOfFirst { it.id == post.id }
        posts.removeAll { it.id == post.id }
        viewModelScope.launch {
            attempt { Repo.hidePost(post.id, true) }
                .onSuccess {
                    AppState.toast("Post hidden. You won't see it in your feeds.", "Undo") {
                        viewModelScope.launch {
                            attempt { Repo.hidePost(post.id, false) }.onSuccess { if (posts.none { it.id == post.id }) posts.add(at.coerceIn(0, posts.size), post) }
                        }
                    }
                }
                .onFailure { if (at >= 0) posts.add(at.coerceIn(0, posts.size), post); AppState.toast(Errors.message(it)) }
        }
    }

    val forYou: Boolean get() = visit != null

    private fun chooseAsks() {
        val v = visit ?: return
        val me = AppState.me?.id ?: return
        if (com.porch.app.data.ViewAs.on) return
        if (v.mayAsk == null) v.mayAsk = AskRest.over(me)
        if (v.mayAsk != true) return
        (pickAsk(posts, v.asks.keys.toSet()) - v.asks.keys).forEach { v.asks[it] = FeedVisit.WAITING; AskRest.start(me) }
    }

    /** What to show under a post: null nothing, WAITING the question, else your answer. */
    fun asked(id: Long): Int? = visit?.asks?.get(id)?.takeIf { it != 0 }

    /** The answer to "Interested in posts from ...?"; the post stays where it is. */
    fun answer(post: FeedPost, value: Int?) {
        val asks = visit?.asks ?: return
        val was = asks[post.id]
        asks[post.id] = value ?: FeedVisit.WAITING
        viewModelScope.launch { attempt { Repo.setInterest(post.id, value) }.onFailure { if (was != null) asks[post.id] = was; AppState.toast(Errors.message(it)) } }
    }

    /** Interested / Not interested from the post's menu; a no takes the post away at once. */
    fun interest(post: FeedPost, yes: Boolean) {
        val at = posts.indexOfFirst { it.id == post.id }
        if (!yes) posts.removeAll { it.id == post.id }
        fun back() { if (!yes && at >= 0 && posts.none { it.id == post.id }) posts.add(at.coerceIn(0, posts.size), post) }
        viewModelScope.launch {
            attempt { Repo.setInterest(post.id, if (yes) 1 else -1) }
                .onSuccess {
                    // no need to ask about them any more
                    posts.filter { it.authorId == post.authorId }.forEach { p -> if (visit?.asks?.get(p.id) == FeedVisit.WAITING) visit.asks[p.id] = 0 }
                    AppState.toast(if (yes) "Thanks. You'll see more from ${post.authorName}." else "Thanks. You'll see less from ${post.authorName}.", "Undo") {
                        viewModelScope.launch { attempt { Repo.setInterest(post.id, null) }.onSuccess { back() }.onFailure { AppState.toast(Errors.message(it)) } }
                    }
                }
                .onFailure { back(); AppState.toast(Errors.message(it)) }
        }
    }

    fun snooze(post: FeedPost) {
        val before = posts.toList()
        posts.removeAll { it.authorId == post.authorId }
        viewModelScope.launch {
            attempt { Repo.snooze(post.authorId, true) }
                .onSuccess {
                    AppState.toast("${post.authorName} snoozed for 30 days", "Undo") {
                        viewModelScope.launch { attempt { Repo.snooze(post.authorId, false) }.onSuccess { refresh() } }
                    }
                }
                .onFailure { posts.clear(); posts.addAll(before); AppState.toast(Errors.message(it)) }
        }
    }

    fun togglePin(post: FeedPost) {
        val pin = pinned?.id != post.id
        viewModelScope.launch {
            attempt { Repo.setPin("post", post.id, pin) }
                .onSuccess {
                    pinned = if (pin) post else null
                    keepForNextTime()
                    AppState.toast(if (pin) "Pinned to profile" else "Post unpinned")
                }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    private val savedPosts = kotlinx.serialization.builtins.ListSerializer(FeedPost.serializer())
    val groups = mutableStateMapOf<String, Community>()
    val canFollow = mutableStateMapOf<String, Boolean>()
    val followsMe = mutableStateMapOf<String, Boolean>()   // offered as "Follow back"

    private fun loadExtras(page: List<FeedPost>) {
        val me = AppState.me?.id ?: return
        viewModelScope.launch {
            if (showGroups) {
                val ids = page.mapNotNull { it.communityId }.filter { it !in groups }.toSet()
                if (ids.isNotEmpty()) runCatching { Repo.groupsByIds(ids) }.onSuccess { groups.putAll(it) }
            }
            if (suggestFollows) {
                val ids = page.filter { !it.authorIsBot }.map { it.authorId }.toSet()
                runCatching { Repo.followSuggestions(me, ids) }.onSuccess { ok ->
                    val back = runCatching { Repo.followersAmong(me, ok) }.getOrDefault(emptySet())
                    ids.forEach { followsMe[it] = it in back; canFollow[it] = it in ok }
                }
            }
        }
    }

    /** The first page as it would be now, without starting a new visit. */
    suspend fun checkAgain(tab: String): List<FeedPost> = Repo.feed(tab, visit?.start)

    fun followed(profileId: String) { canFollow[profileId] = false }
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var endReached by mutableStateOf(false); private set
    var loadedOnce by mutableStateOf(false); private set

    init {
        val me = AppState.me?.id
        val app = com.porch.app.data.OfflineStore.app
        if (offlineKey != null && me != null && app != null) {
            com.porch.app.data.OfflineStore.load(app, me, offlineKey, savedPosts)?.let { posts.addAll(it) }
        }
        // a profile you were just on: its posts are there at once, then checked again
        if (profileId != null && me != null) com.porch.app.ui.profile.ProfileMemory.posts(me, profileId)?.let { posts.addAll(it.first); pinned = it.second }
        if (keptAs != null && me != null) (com.porch.app.ui.components.LastSeen.get("$me/$keptAs") as? List<*>)?.let { posts.addAll(it.filterIsInstance<FeedPost>()) }
        refresh()
        // your comments count at once under the post, in every list it is in
        viewModelScope.launch {
            AppState.commentChanges.collect { (id, by) ->
                fun FeedPost.counted() = copy(commentCount = (commentCount + by).coerceAtLeast(0))
                for (i in posts.indices) if (posts[i].id == id) posts[i] = posts[i].counted()
                pinned?.let { if (it.id == id) pinned = it.counted() }
            }
        }
    }

    private fun keepForNextTime() {
        val me = AppState.me?.id ?: return
        if (profileId != null) com.porch.app.ui.profile.ProfileMemory.putPosts(me, profileId, posts.take(20), pinned)
        if (keptAs != null) com.porch.app.ui.components.LastSeen.put("$me/$keptAs", posts.take(20))
    }

    // Keep the ranking we checked so tapping the pill cannot fetch a different page.
    fun showPage(page: List<FeedPost>) {
        posts.clear()
        posts.addAll(page)
        endReached = page.size < 20
        error = null
        chooseAsks()
        loadExtras(page)
    }

    fun refresh(pull: Boolean = false) {
        if (loading) return
        loading = true; refreshing = pull
        viewModelScope.launch {
            // pulled: what you just saw counts as seen
            if (pull && visit != null) { com.porch.app.data.PostViews.flush(true); visit.end() }
            // which post is pinned is asked at the same time, so it doesn't push the others down later
            val pin = if (profileId == null) null else async { attempt { Repo.pinnedPostId(profileId) } }
            attempt { load(null) }
                .onSuccess {
                    if (profileId != null) {
                        val asked = pin?.await()
                        val id = asked?.getOrNull()
                        val top = if (id == null) null else it.find { p -> p.id == id && p.repostedBy == null } ?: attempt { Repo.post(id) }.getOrNull()
                        if (asked?.isSuccess == true) pinned = top
                    }
                    showPage(it)
                    keepForNextTime()
                    val me = AppState.me?.id
                    val app = com.porch.app.data.OfflineStore.app
                    if (offlineKey != null && me != null && app != null) viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        com.porch.app.data.OfflineStore.save(app, me, offlineKey, savedPosts, it)
                    }
                }
                .onFailure {
                    when {
                        posts.isEmpty() -> error = Errors.message(it)
                        // offline with saved posts: the "No internet" note already says so
                        !Errors.isOffline(it) -> AppState.toast(Errors.message(it))
                    }
                }
            loading = false; refreshing = false; loadedOnce = true
        }
    }

    fun more() {
        if (loading || endReached || posts.isEmpty()) return
        loading = true
        viewModelScope.launch {
            // reposts mixed into a profile don't count for "older than"
            attempt { loadAt?.invoke(posts.size) ?: load(cursor(posts.lastOrNull { it.repostedBy == null } ?: posts.last())) }
                .onSuccess { page ->
                    val fresh = page.filter { p -> posts.none { it.id == p.id && it.repostedBy == p.repostedBy } }
                    posts.addAll(fresh)
                    chooseAsks()
                    loadExtras(fresh)
                    endReached = page.size < 20 || fresh.isEmpty()
                }
                .onFailure { AppState.toast(Errors.message(it)) }
            loading = false
        }
    }

    fun replace(id: Long, p: FeedPost?) {
        if (pinned?.id == id) pinned = p?.takeUnless { it.hiddenFromProfile }?.copy(repostedBy = null, repostedAt = null)
        // the same post can be there twice on a profile (posted and reposted)
        if (p == null) posts.removeAll { it.id == id }
        else for (i in posts.indices) if (posts[i].id == id) posts[i] = p.copy(repostedBy = posts[i].repostedBy, repostedAt = posts[i].repostedAt)
        keepForNextTime()
    }
}

/** Tells [com.porch.app.data.PostViews] which posts are at least half on screen while the app is open. */
@Composable
private fun TrackPostViews(state: LazyListState) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> { resumed = true; com.porch.app.data.PostViews.resetClock() }
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                    resumed = false
                    com.porch.app.data.PostViews.pause()
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { com.porch.app.data.PostViews.flush(feedOpen = true) }
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); com.porch.app.data.PostViews.pause() }
    }
    LaunchedEffect(state, resumed) {
        if (!resumed) return@LaunchedEffect
        snapshotFlow {
            val info = state.layoutInfo
            val view = info.viewportEndOffset - info.viewportStartOffset
            info.visibleItemsInfo.mapNotNull { item ->
                val id = when (val k = item.key) { is Long -> k; is String -> k.removePrefix("r").toLongOrNull(); else -> null } ?: return@mapNotNull null
                val seen = minOf(item.offset + item.size, info.viewportEndOffset) - maxOf(item.offset, info.viewportStartOffset)
                if (seen * 2 >= item.size || seen * 2 >= view) id else null
            }.toSet()
        }.collect { com.porch.app.data.PostViews.update(it) }
    }
    LaunchedEffect(resumed) {
        while (resumed) {
            kotlinx.coroutines.delay(10_000)
            com.porch.app.data.PostViews.flush(feedOpen = true)
        }
    }
}

/** Shows posts with pull-to-refresh, loading more near the end. */
@Composable
fun PostList(
    model: PostListModel,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    emptyTitle: String,
    emptyText: String,
    state: LazyListState = rememberLazyListState(),
    header: @Composable () -> Unit = {},
    canModerate: Boolean = false,
    savedOnly: Boolean = false,
    collection: String? = null,   // Saved posts: the collection shown (a post moved elsewhere leaves it)
    onFindPeople: () -> Unit = {},
) {
    val nearEnd by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 >= state.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, model, model.loadedOnce) { if (nearEnd) model.more() }
    if (!savedOnly) TrackPostViews(state)
    PullToRefreshBox(isRefreshing = model.refreshing, onRefresh = { model.refresh(pull = true) }, modifier = Modifier.fillMaxSize()) {
        AppState.me?.id?.let { id -> LaunchedEffect(id) { com.porch.app.data.MutedWords.load(id) } }
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.fillMaxSize()) {
            item(contentType = "header") { header() }
            when {
                model.error != null && model.posts.isEmpty() -> item { ErrorState(model.error!!) { model.refresh() } }
                !model.loadedOnce && model.posts.isEmpty() -> items(4) { com.porch.app.ui.components.PostSkeleton() }
                model.posts.isEmpty() -> item { EmptyState(PorchIcons.Article, emptyTitle, emptyText) }
            }
            val pin = model.pinned
            // Keep the chronological cursor independent from the pinned item.
            val displayed = if (pin == null) model.posts else listOf(pin) + model.posts.filterNot { it.id == pin.id && it.repostedBy == null }
            val firstAgain = if (model.homeFeed) displayed.firstOrNull { it.again }?.id else null
            val people = if (model.forYou) PeopleRest.above(displayed, AppState.me?.id) else null
            // a card of the same kind that left the screen is used again for the next one
            items(displayed, key = { if (it.repostedBy != null) "r${it.id}" else it.id },
                contentType = { (if (it.imageUrl != null) 1 else 0) + (if (it.poll != null) 2 else 0) + (if (it.quoteOf != null) 4 else 0) }) { p ->
                Column {
                if (model.homeFeed && p.again && p.id == firstAgain) { CaughtUp(); if (people == null) SomePeople(onOpenProfile, onFindPeople) }
                if (p.id == people) SomePeople(onOpenProfile, onFindPeople)
                if (model.homeFeed && p.back) BackAgain()
                // No sliding into place: when something above changed size, posts slid across it.
                MutedFold(p, Modifier.animateItem(placementSpec = null)) {
                PostCard(
                    p, onOpenProfile, onOpenPost,
                    onChanged = { updated -> model.replace(p.id, updated?.takeIf { !savedOnly || (it.bookmarkId != null && (collection == null || it.collection == collection)) }) },
                    group = p.communityId?.let { model.groups[it] },
                    canFollow = model.canFollow[p.authorId] == true && com.porch.app.data.Followed.of(p.authorId) == null,
                    followsMe = model.followsMe[p.authorId] == true,
                    canModerate = canModerate,
                    pinned = p.id == pin?.id && p.repostedBy == null,
                    onPin = if (model.profileId == p.authorId && p.repostedBy == null) ({ model.togglePin(p) }) else null,
                    onFollowed = { model.followed(p.authorId) },
                    onHide = if (model.homeFeed) ({ model.hide(p) }) else null,
                    onSnooze = if (model.homeFeed) ({ model.snooze(p) }) else null,
                    onInterest = if (model.forYou) ({ yes -> model.interest(p, yes) }) else null,
                )
                }
                model.asked(p.id)?.let { a -> AskInterest(p.authorName, a.takeIf { it != FeedVisit.WAITING }) { model.answer(p, it) } }
                }
            }
            if (model.loading && model.posts.isNotEmpty()) item { SmallLoading() }
        }
    }
}

/** Where the new posts of For You end (110). */
@Composable
internal fun CaughtUp() {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).background(androidx.compose.ui.graphics.Color(0xFF2F9E5B), CircleShape), contentAlignment = Alignment.Center) {
            Icon(PorchIcons.Check, null, Modifier.size(20.dp), tint = androidx.compose.ui.graphics.Color.White)
        }
        Text("You're all caught up", Modifier.padding(top = Space.sm), style = MaterialTheme.typography.titleMedium)
        Text("You've seen everything new. Below are posts you saw before.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** Why a post you saw is up here again. */
@Composable
internal fun BackAgain() = Row(Modifier.padding(start = Space.lg, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(PorchIcons.Message, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("  New comments since you saw this", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val tabs = listOf("for_you" to "For You", "following" to "Following", "friends" to "Friends")

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FeedScreen(onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onCompose: () -> Unit, onFindPeople: () -> Unit = {}, here: Boolean = false, topBarActions: @Composable () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val key = tabs[tab].first
    val model = viewModel(key = "feed-$key") {
        val visit = if (key == "for_you") FeedVisit() else null
        PostListModel(
            loadAt = if (visit != null) { off -> Repo.feed(key, visit.start, off).also(visit::seen) } else null,
            load = { before -> Repo.feed(key, visit?.start ?: before).also { visit?.seen(it) } },
            visit = visit,
            suggestFollows = key == "for_you",
            offlineKey = "feed-$key",
        )
    }
    val version by AppState.homeFeedVersion.collectAsState()
    // builds the next posts between frames and keeps the last ones, so nothing big happens while your finger moves
    val ahead = remember { androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(aheadFraction = 0.6f, behindFraction = 0.4f) }
    val states = tabs.map { rememberLazyListState(cacheWindow = ahead) }
    val listState = states[tab]
    var pending by remember(model) { mutableStateOf<List<FeedPost>?>(null) }
    var checked by remember(model) { mutableStateOf(AppState.newPosts.value) }
    val fresh by AppState.newPosts.collectAsState()
    LaunchedEffect(model, version) {
        // New activity: refresh quietly if the person is looking at the top.
        if (version > 0 && listState.firstVisibleItemIndex == 0) model.refresh()
    }
    // Someone posted while you're further down: offer a pill instead of moving things under your finger.
    LaunchedEffect(model, fresh) {
        if (fresh == checked) return@LaunchedEffect
        pending = null
        checked = fresh
        if (model.loading || listState.firstVisibleItemIndex == 0 || model.posts.any { it.id == fresh }) return@LaunchedEffect
        attempt { model.checkAgain(key) }.onSuccess { page ->
            if (listState.firstVisibleItemIndex > 0) pending = pageForNewPost(fresh, model.posts, page)
        }
    }
    // Discard a staged page after a manual refresh or a long pause.
    LaunchedEffect(pending, model.refreshing) {
        if (pending != null) {
            if (!model.refreshing) kotlinx.coroutines.delay(60_000)
            pending = null
        }
    }
    val newPosts = pending != null && !model.loading && model.posts.none { it.id == checked }
    val atTop by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    LaunchedEffect(atTop, model, newPosts) {
        if (atTop) {
            if (newPosts) pending?.let(model::showPage)
            pending = null
        }
    }
    val me = AppState.me
    val scope = rememberCoroutineScope()
    // The top bar hides while you scroll down and comes back as soon as you scroll up.
    val bar = TopAppBarDefaults.enterAlwaysScrollBehavior()
    suspend fun toTop() {
        if (listState.firstVisibleItemIndex > 12) listState.scrollToItem(8)
        listState.animateScrollToItem(0)
        bar.state.heightOffset = 0f
    }
    val veryTop by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 } }
    var goingUp by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    HomeBack(here, veryTop) { if (goingUp?.isActive != true) goingUp = scope.launch { toTop(); model.refresh(pull = true) } }
    // Tapping Home again: back to the top; if already there, look for new posts.
    LaunchedEffect(model, listState) {
        com.porch.app.ui.TabReselect.events.collect { key ->
            if (key != com.porch.app.ui.HomeRoute) return@collect
            if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) model.refresh(pull = true)
            else toTop()
        }
    }
    Scaffold(
        modifier = Modifier.nestedScroll(bar.nestedScrollConnection),
        topBar = {
            PorchTopBar(title = { Wordmark() }, actions = { topBarActions() }, scrollBehavior = bar)
        },
        floatingActionButton = {
            androidx.compose.material3.ExtendedFloatingActionButton(
                onClick = onCompose,
                containerColor = MaterialTheme.colorScheme.onBackground,
                contentColor = MaterialTheme.colorScheme.background,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                icon = { Icon(PorchIcons.Edit, null) },
                text = { Text("Post") },
                expanded = atTop,
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            com.porch.app.ui.components.PillTabs(tabs.map { it.second }, tab, { i -> if (tab == i) model.refresh(pull = true) else tab = i })
            Box {
                PostList(
                    model, onOpenProfile, onOpenPost,
                    onFindPeople = onFindPeople,
                    emptyTitle = when (tab) { 0 -> "No posts yet"; 1 -> "Nothing from people you follow"; else -> "Nothing from friends yet" },
                    emptyText = when (tab) {
                        0 -> "Be the first to share something."
                        1 -> "Follow people or add friends to see their posts here."
                        else -> "Add friends to see their posts here."
                    },
                    state = listState,
                    header = {
                        if (me != null) {
                            com.porch.app.ui.components.SuspendedNotice()
                            AnnouncementBanner()
                            AddPhotoCard()
                            SayHello(onCompose)
                            com.porch.app.ui.settings.GenderQuestion()
                            StoriesRow(onOpenProfile)
                            com.porch.app.ui.components.PostOnItsWay()
                            BirthdaysCard(onOpenProfile)
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            // Threads-style: your picture and a quiet prompt, no grey box.
                            Row(
                                Modifier.fillMaxWidth().clickable(onClick = onCompose).padding(horizontal = Space.lg, vertical = Space.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // your picture and name open your profile; the rest opens the composer
                                val openMe = { onOpenProfile(me.active.username) }
                                Avatar(me.active.avatarUrl, me.active.displayName, 40.dp,
                                    Modifier.clip(CircleShape).clickable(onClickLabel = "Open your profile", onClick = openMe))
                                Spacer(Modifier.width(Space.md))
                                Column(Modifier.weight(1f)) {
                                    Text(me.active.displayName, style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.clickable(onClick = openMe))
                                    Text("What's new?", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                                Icon(PorchIcons.Photo, "Add a photo", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    },
                )
                // "New posts" pill: back to the top and load them.
                androidx.compose.animation.AnimatedVisibility(
                    newPosts,
                    enter = androidx.compose.animation.slideInVertically { -it } + androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = Space.sm),
                ) {
                    androidx.compose.material3.Surface(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
                        shadowElevation = 6.dp,
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(PorchIcons.Up, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New posts", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SavedPostsScreen(onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit) {
    val profileId = AppState.me?.id ?: return
    // collections (090): "All" or one collection
    var collection by rememberSaveable { mutableStateOf<String?>(null) }
    var collections by com.porch.app.ui.components.rememberLast<List<Pair<String, Int>>>("saved-collections", emptyList())
    val model = viewModel(key = "saved-posts-$profileId-${collection.orEmpty()}") {
        PostListModel(keptAs = "saved/${collection.orEmpty()}", cursor = { checkNotNull(it.bookmarkId).toString() }, load = { Repo.savedPosts(it?.toLong(), collection) })
    }
    suspend fun loadCollections() { runCatching { Repo.savedCollections() }.onSuccess { collections = it } }
    LaunchedEffect(Unit) { loadCollections() }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (model.loadedOnce) model.refresh()
    }
    // a post moved out of the shown collection leaves the list; the counts update
    LaunchedEffect(model.posts.map { it.collection }) { loadCollections() }
    Scaffold(topBar = { PorchTopBar(title = { Text(collection ?: "Saved posts") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad)) {
            if (collections.isNotEmpty() || collection != null) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = Space.xs),
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                FilterChip(selected = collection == null, onClick = { collection = null }, label = { Text("All") })
                collections.forEach { (name, n) ->
                    FilterChip(selected = collection == name, onClick = { collection = name }, label = { Text("$name · $n") })
                }
            }
            Box(Modifier.weight(1f)) {
                PostList(model, onOpenProfile, onOpenPost, if (collection == null) "No saved posts" else "Nothing in $collection",
                    if (collection == null) "Use the menu on a post to save it here." else "Use a saved post's menu to add it to this collection.",
                    savedOnly = true, collection = collection)
            }
        }
    }
}

/** Every post with one #hashtag that you may see, newest first. */
@Composable
fun TagScreen(tag: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit) {
    val clean = tag.removePrefix("#").lowercase()
    val model = viewModel(key = "tag-$clean") {
        PostListModel(cursor = { it.id.toString() }, load = { Repo.tagPosts(clean, it?.toLong()) })
    }
    Scaffold(topBar = { PorchTopBar(title = { Text("#$clean", maxLines = 1) }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Box(Modifier.padding(pad)) {
            PostList(model, onOpenProfile, onOpenPost, "No posts with #$clean yet",
                "Write #$clean in a post to start it.")
        }
    }
}

/** A post with one of your muted words: one quiet line with "Show anyway" (never your own posts). */
@Composable
private fun MutedFold(p: FeedPost, modifier: Modifier, content: @Composable () -> Unit) {
    val muted by com.porch.app.data.MutedWords.words.collectAsState()
    var reveal by remember(p.id) { mutableStateOf(false) }
    val me = AppState.me?.id
    val word = if (reveal || p.authorId == me || muted.isEmpty()) null
        else remember(p, muted) { com.porch.app.data.MutedWords.match(p.body + " " + p.poll?.options.orEmpty().joinToString(" "), muted) }
    if (word == null) { Box(modifier) { content() }; return }
    Row(
        modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Hidden: it mentions “$word”, a word you muted.", Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.TextButton(onClick = { reveal = true }) { Text("Show anyway") }
    }
}

/** Set just before opening a post with the comment button, so the comment box gets the keyboard. */
object CommentFocus { var postId: Long? = null }

/** "porch." in bold, with the dot in Porch orange. */
@Composable
fun Wordmark() {
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            append("porch")
            withStyle(androidx.compose.ui.text.SpanStyle(color = com.porch.app.ui.theme.PorchOrange)) { append(".") }
        },
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.2).sp, fontSize = 27.sp),
    )
}

/** Write a post (optionally inside a group, or quoting another post). */
@Composable
fun ComposeScreen(communityId: String?, onDone: () -> Unit, quoteOf: Long? = null) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    // An unfinished post is kept as a draft (on this phone only) until it's posted.
    val drafts = remember { context.getSharedPreferences("drafts", android.content.Context.MODE_PRIVATE) }
    val draftKey = if (quoteOf == null && communityId == null) "post-${me.id}" else null
    var text by remember {
        val d = draftKey?.let { drafts.getString(it, null) }.orEmpty()
        mutableStateOf(TextFieldValue(d, TextRange(d.length)))
    }
    LaunchedEffect(text.text) {
        if (draftKey == null) return@LaunchedEffect
        kotlinx.coroutines.delay(400)
        drafts.edit().apply { if (text.text.isBlank()) remove(draftKey) else putString(draftKey, text.text) }.apply()
    }
    // Your default audience (Settings > Privacy), or Public; pages always post publicly.
    var audience by rememberSaveable {
        mutableStateOf(AppState.me?.active?.let { if (it.isPage) "public" else if (it.isPrivate && it.defaultAudience == "public") "friends" else it.defaultAudience } ?: "public")
    }
    var photos by remember { mutableStateOf(emptyList<Uri>()) }
    val uploadedPhotos = remember { mutableMapOf<Uri, String>() }
    val pasteScope = rememberCoroutineScope()
    val pasteContext = androidx.compose.ui.platform.LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var audienceMenu by remember { mutableStateOf(false) }
    var feeling by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    var showFeeling by rememberSaveable { mutableStateOf(false) }
    // a poll: the post's text is the question; 2 to 6 choices (089), one pick or several
    var pollOn by rememberSaveable { mutableStateOf(false) }
    var pollOpts by rememberSaveable { mutableStateOf(listOf("", "")) }
    var pollDays by rememberSaveable { mutableStateOf(1) }
    var pollMulti by rememberSaveable { mutableStateOf(false) }
    // chosen friends: who can see it ("Specific friends") and who is tagged
    var people by remember { mutableStateOf<List<FriendRow>>(emptyList()) }
    var tagged by remember { mutableStateOf<List<FriendRow>>(emptyList()) }
    var picking by remember { mutableStateOf<String?>(null) }   // "audience" or "tags"
    val scope = rememberCoroutineScope()
    fun addPhotos(added: List<Uri>) {
        val combined = (photos + added).distinct()
        if (combined.size > MAX_PHOTOS) AppState.toast("You can attach up to $MAX_PHOTOS photos.")
        photos = combined.take(MAX_PHOTOS)
    }
    // one video instead of photos (update 139): made small while you write, sent after Post, when this page has closed
    var video by remember { mutableStateOf<com.porch.app.data.FilmMaking?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { video?.forget() } }   // left without posting (a posted one is no longer here)
    val pickMedia = com.porch.app.ui.components.rememberMediaPick(MAX_PHOTOS, chat = false, havePhotos = photos.isNotEmpty(), haveVideo = video != null, onPhotos = ::addPhotos) { film -> video?.forget(); video = com.porch.app.data.FilmMaking(pasteContext, film) }
    // shared from another app: it stands here already
    LaunchedEffect(Unit) {
        if (draftKey != null) com.porch.app.ui.components.ShareInto.takeForPost()?.let { s ->
            if (s.text.isNotEmpty()) { val t = if (text.text.isBlank()) s.text else text.text.trimEnd() + "\n" + s.text; text = TextFieldValue(t, TextRange(t.length)) }
            if (s.media.isNotEmpty()) pickMedia.take(s.media)
        }
    }
    val left = POST_MAX - text.text.length
    val pollChoices = pollOpts.map { it.trim() }.filter { it.isNotEmpty() }
    val canPost = !busy && left >= 0 && (text.text.isNotBlank() || photos.isNotEmpty() || video != null || quoteOf != null) &&
        (audience != "custom" || people.isNotEmpty()) &&
        (!pollOn || pollNeeds(text.text, pollOpts) == null)
    val fixedPublic = communityId != null || me.active.isPage || (quoteOf != null && !me.active.isPrivate)

    fun post() {
        busy = true; error = null
        val selected = photos
        val body = text.text
        val visibility = if (fixedPublic) "public" else audience
        val postFeeling = feeling
        val postLocation = location
        val audienceIds = people.map { it.id }
        val tagIds = tagged.map { it.id }
        val poll = if (pollOn) pollChoices to pollDays else null
        val multi = pollMulti
        val film = video
        suspend fun publish(urls: List<String>, clip: com.porch.app.data.VideoRef? = null) {
            val id = Repo.createPost(
                me.id, body, visibility, urls, communityId,
                feeling = postFeeling, location = postLocation, quoteOf = quoteOf,
                people = audienceIds, tags = tagIds, video = clip,
            )
            if (poll != null) {
                // a question without its choices makes no sense: take the post back if the poll fails
                try { Repo.addPoll(id, poll.first, poll.second, multi) }
                catch (e: Exception) { runCatching { Repo.deletePost(id) }; throw e }
            }
        }
        if (film != null) {
            // Home shows how far it is; what was sent already isn't sent again after "Try again"
            var sent: Pair<com.porch.app.data.VideoRef, String>? = null
            com.porch.app.data.BackSends.start(com.porch.app.data.BackSend(com.porch.app.data.BackSend.POST, me.id, done = { AppState.bump() }, forget = film::forget) { progress ->
                val half = com.porch.app.data.Sending.SMALL
                val (ref, cover) = sent ?: kotlinx.coroutines.coroutineScope {
                    val watch = launch { androidx.compose.runtime.snapshotFlow { film.far }.collect { progress(it * half) } }
                    val ready = try { film.ready() } finally { watch.cancel() }
                    com.porch.app.data.Videos.upload(me.id, null, ready, { progress(half + it * (0.99f - half)) })
                }.also { sent = it }
                publish(listOf(cover), ref)
            })
            draftKey?.let { drafts.edit().remove(it).apply() }
            text = TextFieldValue(""); video = null; onDone()
            return
        }
        scope.launch {
            attempt {
                publish(selected.map { uri ->
                    uploadedPhotos[uri] ?: run {
                        val (bytes, gif) = withContext(Dispatchers.IO) { readPhoto(context, uri) }
                        Repo.uploadPhoto(me.id, bytes, gif).also { uploadedPhotos[uri] = it }
                    }
                })
            }.onSuccess {
                draftKey?.let { drafts.edit().remove(it).apply() }
                text = TextFieldValue("")
                AppState.toast("Posted"); AppState.bump(); onDone()
            }
                .onFailure { error = Errors.message(it) }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            PorchTopBar(
                title = { com.porch.app.ui.components.BarTitle(when { quoteOf != null -> "Quote post"; communityId != null -> "Post in group"; else -> "New post" }) },
                navigationIcon = { IconButton(onClick = onDone) { Icon(PorchIcons.Close, "Close") } },
                actions = {
                    Button(
                        onClick = { post() }, enabled = canPost,
                        modifier = Modifier.padding(end = Space.sm).height(36.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                    ) {
                        if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        else Text("Post", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(me.active.avatarUrl, me.active.displayName, 48.dp, id = me.active.id)
                Spacer(Modifier.width(Space.md))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    com.porch.app.ui.components.NameLine(me.active.displayName, me.active.verified, style = MaterialTheme.typography.titleMedium)
                    if (!fixedPublic) Row(
                        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(onClickLabel = "Choose who can see it") { audienceMenu = true }.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(audienceIcon(audience), null, Modifier.size(15.dp))
                        Text(if (audience == "custom" && people.isNotEmpty()) (if (people.size == 1) "1 friend" else "${people.size} friends") else audienceLabel(audience),
                            style = MaterialTheme.typography.labelLarge)
                        Icon(PorchIcons.Down, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(Space.md))
            // The keyboard opens straight away, ready to write.
            val writeFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { writeFocus.requestFocus() } }
            MentionTextField(
                text, { text = it },
                if (quoteOf != null) "Say something about this…" else if (pollOn) "Ask a question…" else "What's new? Type @ to mention someone.",
                minLines = if (pollOn) 2 else 4, maxLines = 20, maxLength = POST_MAX + 20, plain = true,
                fieldModifier = Modifier.focusRequester(writeFocus),
                // a pasted photo, or a GIF or sticker from the keyboard, becomes the post's photo
                onImage = { uri ->
                    pasteScope.launch {
                        runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.porch.app.ui.components.keepKeyboardImage(pasteContext, uri) } }
                            .onSuccess { addPhotos(listOf(it)) }.onFailure { AppState.toast(Errors.message(it)) }
                    }
                },
            )
            com.porch.app.ui.components.GrowIn(showFeeling) {
                ComposerExtra(PorchIcons.Smile, ToolYellow, feeling, { feeling = it.take(60) }, "Feeling… happy, excited, tired",
                    onClear = { feeling = ""; showFeeling = false })
            }
            com.porch.app.ui.components.GrowIn(location.takeIf { it.isNotBlank() }) { at -> ComposerPlace(at, { picking = "place" }) { location = "" } }
            com.porch.app.ui.components.GrowIn(pollOn) {
                Box(Modifier.padding(top = Space.sm)) {
                    PollMaker(text.text, pollOpts, { pollOpts = it }, pollDays, { pollDays = it }, pollMulti, { pollMulti = it }, onRemove = { pollOn = false })
                }
            }
            if (tagged.isNotEmpty()) {
                Text(
                    "With " + tagged.joinToString { it.displayName },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Space.sm).clickable { picking = "tags" },
                )
            }
            if (photos.isNotEmpty()) {
                Spacer(Modifier.height(Space.sm))
                SelectedPhotos(photos, { photos = photos - it })
            }
            video?.let { v ->
                Spacer(Modifier.height(Space.sm))
                com.porch.app.ui.components.ChosenVideo(v) { v.forget(); video = null }
                v.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = Space.sm)) }
            }
            if (quoteOf != null) {
                Spacer(Modifier.height(Space.sm))
                QuotedPost(quoteOf) {}
            }
            com.porch.app.ui.components.GrowIn(error) {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = Space.sm))
            }
        }
        // Tools sit just above the keyboard: photo, tag friends, feeling, place, and how much room is left.
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.sm, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ComposerTool(PorchIcons.AddPhoto, "Add photos or a video", ToolGreen, photos.isNotEmpty() || video != null) { if (!busy) pickMedia.phone() }
            if (communityId == null && !me.active.isPage) ComposerTool(PorchIcons.AddPeople, "Tag friends", ToolBlue, tagged.isNotEmpty()) { picking = "tags" }
            ComposerTool(PorchIcons.Smile, "Feeling", ToolYellow, showFeeling) { if (showFeeling) feeling = ""; showFeeling = !showFeeling }
            ComposerTool(PorchIcons.Place, "Location", ToolRed, location.isNotBlank()) { picking = "place" }
            if (quoteOf == null) ComposerTool(PorchIcons.Poll, "Poll", ToolBlue, pollOn) { pollOn = !pollOn }
            Spacer(Modifier.weight(1f))
            CharRing(left, POST_MAX)
        }
        }
    }

    if (audienceMenu) PorchSheet("Who can see this post?", onDismiss = { audienceMenu = false }) { close ->
        com.porch.app.ui.settings.PickList(
            AUDIENCES.filterNot { me.active.isPrivate && it.first == "public" }.map { (k, label) -> com.porch.app.ui.settings.Pick(k, label, when (k) {
                "public" -> "Anyone on Porch"; "friends" -> "Only your friends"; "fof" -> "Your friends and their friends"
                "only_me" -> "Nobody else sees it"; else -> "You choose who"
            }, audienceIcon(k)) }, audience,
        ) { k -> close { audience = k; if (k == "custom") picking = "audience" } }
    }

    if (picking == "place") PlacePickerSheet(me.active.id, onPick = { location = it }, onDismiss = { picking = null })
    picking?.takeIf { it != "place" }?.let { what ->
        FriendPickerDialog(
            title = if (what == "tags") "Tag friends" else "Who can see this?",
            chosen = if (what == "tags") tagged else people,
            onDone = { list ->
                if (what == "tags") tagged = list
                else { people = list; if (list.isEmpty()) audience = "friends" }
                picking = null
            },
        )
    }
}

private val ToolGreen = Color(0xFF34C759)
private val ToolBlue = Color(0xFF0A84FF)
private val ToolYellow = Color(0xFFF5A623)
private val ToolRed = Color(0xFFFF453A)

@Composable
private fun ComposerTool(icon: ImageVector, label: String, tint: Color, active: Boolean, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (active) tint.copy(alpha = 0.14f) else Color.Transparent, label = "toolBg")
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.size(44.dp).pressedScaleMod(src)
            .clip(CircleShape).background(bg)
            .clickable(interactionSource = src, indication = androidx.compose.material3.ripple(bounded = true), onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(23.dp), tint = tint) }
}

@Composable
private fun Modifier.pressedScaleMod(src: androidx.compose.foundation.interaction.MutableInteractionSource): Modifier {
    val s = com.porch.app.ui.components.pressedScale(src, 0.88f)
    return graphicsLayer { scaleX = s; scaleY = s }
}

/** A small ring that fills up as the post gets longer; shows a number near the end. */
@Composable
private fun CharRing(left: Int, max: Int) {
    val used = ((max - left).toFloat() / max).coerceIn(0f, 1f)
    val p by androidx.compose.animation.core.animateFloatAsState(used, label = "ring")
    val color = when { left < 0 -> MaterialTheme.colorScheme.error; left < 100 -> ToolYellow; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    androidx.compose.animation.AnimatedVisibility(left < max, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = Space.sm)) {
            if (left < 100) Text("$left", color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 6.dp))
            Box(contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(
                    progress = { 1f }, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), trackColor = Color.Transparent,
                )
                androidx.compose.material3.CircularProgressIndicator(
                    progress = { p }, modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = color, trackColor = Color.Transparent,
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
            }
        }
    }
}

/** A light rounded line under the writing box for a feeling or a place, with a clear button. */
@Composable
private fun ComposerExtra(icon: ImageVector, tint: Color, value: String, onChange: (String) -> Unit, hint: String, onClear: () -> Unit) {
    Row(
        Modifier.padding(top = Space.sm).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        androidx.compose.foundation.text.BasicTextField(
            value, onChange, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 14.dp),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                inner()
            },
        )
        IconButton(onClick = onClear) { Icon(PorchIcons.Close, "Remove", Modifier.size(18.dp)) }
    }
}

/** The place you picked: tap to pick another, or the cross to take it away. */
@Composable
internal fun ComposerPlace(at: String, onChange: () -> Unit, onClear: () -> Unit) = Row(
    Modifier.padding(top = Space.sm).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
        .clickable(onClickLabel = "Change the location", onClick = onChange).padding(start = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(PorchIcons.Place, null, Modifier.size(20.dp), tint = ToolRed)
    Text(at, Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    IconButton(onClick = onClear) { Icon(PorchIcons.Close, "Remove the location", Modifier.size(18.dp)) }
}

/** Choose some of your friends (for tags or a "Specific friends" post). */
@Composable
fun FriendPickerDialog(title: String, chosen: List<FriendRow>, onDone: (List<FriendRow>) -> Unit) {
    val rows by com.porch.app.ui.components.rememberFriendRows()
    val friends = remember(rows) { rows?.filter { it.relation == "friends" } }
    var picked by remember { mutableStateOf(chosen.map { it.id }.toSet()) }
    var query by remember { mutableStateOf("") }
    var finished by remember { mutableStateOf<List<FriendRow>?>(null) }   // set by Done; closing any other way keeps what was chosen before
    PorchSheet(title, scroll = false, onDismiss = { onDone(finished ?: chosen) }) { close ->
        com.porch.app.ui.components.SheetSearch(query, { query = it }, "Search friends")
        val list = friends
        val shown = list.orEmpty().filter { query.isBlank() || it.displayName.contains(query, true) || it.username.contains(query, true) }
        if (list == null) Loading(Modifier.fillMaxWidth().height(260.dp))
        else LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 260.dp).padding(horizontal = Space.sm)) {
            if (shown.isEmpty()) item { com.porch.app.ui.components.SheetNote(if (list.isEmpty()) "Add friends first." else "No one found.") }
            items(shown, key = { it.id }) { f ->
                val on = f.id in picked
                com.porch.app.ui.components.PersonRow(f.avatarUrl, f.displayName, f.username, f.verified, Modifier.semantics { selected = on },
                    trailing = { com.porch.app.ui.components.PickMark(on) }) { picked = if (on) picked - f.id else picked + f.id }
            }
        }
        DialogConfirm({ finished = friends.orEmpty().filter { it.id in picked }; close {} }, Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(top = Space.md), enabled = list != null) {
            Text(if (picked.isEmpty()) "Done" else "Done (${picked.size})")
        }
    }
}

/** One post with all its comments. */
@Composable
fun PostScreen(postId: Long, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit) =
    PostDiscussion(postId, sheet = false, onBack = onBack, onOpenProfile = onOpenProfile, onOpenPost = onOpenPost)

/**
 * A post's comments in a sheet that slides up over the feed (the Comments button): the whole height,
 * comments first, and the comment box sits right above the keyboard. Dragging down or Back closes it.
 */
@Composable
fun CommentsSheet(post: FeedPost, onDismiss: () -> Unit, onOpenProfile: (String) -> Unit) {
    com.porch.app.ui.components.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // the room for the phone's buttons belongs to the sheet: kept inside it, the keyboard took it away and covered the box
        contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets.navigationBars },
        dragHandle = null,
    ) {
        PostDiscussion(post.id, sheet = true, known = post, onBack = onDismiss, onOpenProfile = { onDismiss(); onOpenProfile(it) })
    }
}

/** The order you last chose for comments (until Porch is closed). */
private object CommentOrder { var last = "top" }

private val COMMENT_ORDERS = listOf("top" to "Most relevant", "newest" to "Newest first", "oldest" to "Oldest first")

/** "Most relevant ⌄": tap to choose the order of the comments. */
@Composable
internal fun CommentOrderPick(order: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = Space.sm)) {
        Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Change the order") { open = true }.padding(horizontal = Space.sm, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(COMMENT_ORDERS.first { it.first == order }.second, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
            Icon(PorchIcons.Down, null, Modifier.padding(start = 4.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp)) {
            COMMENT_ORDERS.forEach { (key, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(key) },
                    trailingIcon = { if (key == order) Icon(PorchIcons.Check, "Chosen", Modifier.size(18.dp)) })
            }
        }
    }
}

/** Comments you opened a moment ago: opened again they are there at once, and the newest come right after. In memory only. */
internal object CommentsKept {
    class Kept(val comments: List<Comment>, val reactions: Map<Long, List<com.porch.app.data.CommentReaction>>, val pinned: Long?)
    private val all = object : LinkedHashMap<String, Kept>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>?) = size > 30
    }
    private fun key(me: String, post: Long) = "$me/$post"
    fun of(me: String, post: Long): Kept? = if (com.porch.app.data.ViewAs.on) null else all[key(me, post)]
    fun keep(me: String, post: Long, kept: Kept) { if (!com.porch.app.data.ViewAs.on) all[key(me, post)] = kept }
}

/** Comments stand still when they first appear; only what comes or moves later is seen moving. */
@Composable
private fun LazyItemScope.calm(moving: Boolean): Modifier = if (moving) Modifier.animateItem() else Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)

/** The comment a notification is about: brought into view and lit for a moment. [place]: where it stands in the list now. */
private class ShownComment {
    var comment by mutableStateOf<Long?>(null)
    var place = -1
    suspend fun show(list: LazyListState) {
        if (comment == null) return
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }   // its thread is open and the list knows where it stands
        // a little below the top, so what it answers can be seen too
        if (place in 0 until list.layoutInfo.totalItemsCount) list.scrollToItem(place, -list.layoutInfo.viewportSize.height / 4)
        kotlinx.coroutines.delay(2200)
        comment = null
    }
}

@Composable
private fun Modifier.litWhen(on: Boolean): Modifier {
    val light by androidx.compose.animation.animateColorAsState(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent, androidx.compose.animation.core.tween(if (on) 0 else 700), label = "lit")
    return drawBehind { drawRect(light) }
}

/** The page or the sheet around the comments. */
@Composable
private fun DiscussionFrame(sheet: Boolean, count: Int?, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    if (!sheet) {
        Scaffold(topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Post") }, navigationIcon = { BackButton(onBack) }) }, content = content)
        return
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(if (count == null || count == 0) "Comments" else "Comments · $count", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(PorchIcons.Close, "Close comments") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
        Box(Modifier.weight(1f).navigationBarsPadding()) { content(PaddingValues(0.dp)) }
    }
}

@Composable
private fun PostDiscussion(postId: Long, sheet: Boolean, onBack: () -> Unit, onOpenProfile: (String) -> Unit, known: FeedPost? = null, onOpenPost: (Long) -> Unit = {}) {
    val me = AppState.me ?: return
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val list = rememberLazyListState()
    // Opened with the comment button: the keyboard is ready to write.
    val wantFocus = remember { !sheet && CommentFocus.postId == postId }.also { if (!sheet) CommentFocus.postId = null }
    var post by remember { mutableStateOf(known) }   // in the sheet the post is already here: the comment box shows at once
    var gone by remember { mutableStateOf(false) }
    val kept = remember(postId) { CommentsKept.of(me.id, postId) }
    var pinnedComment by remember(postId) { mutableStateOf(kept?.pinned) }
    // who can comment (086): the box is replaced by a note when you can't
    var whoComments by remember(postId) { mutableStateOf("everyone") }
    var mayComment by remember(postId) { mutableStateOf(true) }
    var commentSetting by remember { mutableStateOf(false) }
    var comments by remember { mutableStateOf(kept?.comments) }
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(comments != null) { if (comments != null) { kotlinx.coroutines.delay(300); moving = true } }
    var error by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf(TextFieldValue("")) }
    // a photo to go with the comment you're writing
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) photo = it }
    val context = LocalContext.current
    var sending by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Comment?>(null) }
    var reporting by remember { mutableStateOf<Comment?>(null) }
    var editing by remember { mutableStateOf<Comment?>(null) }
    var ownerEditing by remember { mutableStateOf<Comment?>(null) }
    // Comments you just wrote: shown at once, greyed while saving, with "Retry" if it failed.
    var mine by remember { mutableStateOf<List<Comment>>(emptyList()) }
    // saved comments you just wrote -> the id they had while saving, so they keep their place on screen
    var savedAs by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    // The comment you're answering: yours goes under it.
    var replyingTo by remember { mutableStateOf<Comment?>(null) }
    // Threads with every reply showing (others show the first two).
    var openThreads by remember { mutableStateOf(setOf<Long>()) }
    // the order of comments: "top" (most reactions and replies), "newest" or "oldest"; kept for this session
    var commentOrder by rememberSaveable { mutableStateOf(CommentOrder.last) }
    LaunchedEffect(commentOrder) { CommentOrder.last = commentOrder }
    var reactions by remember { mutableStateOf(kept?.reactions ?: emptyMap()) }
    var reactTaps by remember { mutableIntStateOf(0) }
    var reactSaving by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    /** A photo or GIF from the keyboard, or pasted. It is only lent for a moment, so it is copied at once. */
    fun keepPhoto(uri: android.net.Uri) {
        if (editing != null) return
        scope.launch {
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.porch.app.ui.components.keepKeyboardImage(context, uri) } }
                .onSuccess { photo = it }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    androidx.compose.runtime.DisposableEffect(postId) { onDispose { comments?.let { CommentsKept.keep(me.id, postId, CommentsKept.Kept(it, reactions, pinnedComment)) } } }
    val version by AppState.version.collectAsState()
    val shown = remember(postId) { ShownComment() }
    LaunchedEffect(shown.comment) { shown.show(list) }

    fun answer(c: Comment) {
        val u = c.author?.username ?: return
        editing = null; replyingTo = c
        text = TextFieldValue("@$u ", TextRange(u.length + 2)); runCatching { focus.requestFocus() }
    }

    suspend fun load() {
        val taps = reactTaps
        scope.launch { runCatching { whoComments = Repo.whoCanComment(postId) } }
        scope.launch { runCatching { mayComment = Repo.canComment(postId, me.id) } }
        // everything that decides the order comes together, so nothing changes places once it is on the screen
        attempt {
            kotlinx.coroutines.coroutineScope {
                val p = async { Repo.post(postId) }
                val c = async { Repo.comments(postId) }
                val pin = async { attempt { Repo.pinnedCommentId(postId) } }
                Triple(p.await(), c.await(), pin.await())
            }
        }
            .onSuccess { (p, c, pin) ->
                post = p; gone = p == null; comments = c; error = null
                pin.onSuccess { pinnedComment = it }
                // you reacted meanwhile: this answer may miss it, so it would vanish for a moment
                if (taps == reactTaps && reactSaving == 0) reactions = c.filter { it.reactions.isNotEmpty() }.associate { it.id to it.reactions }
                // from a notification: the comment it is about, and "Reply" answers it once the box is there
                com.porch.app.ui.people.CommentToShow.take(postId)?.let { a -> c.firstOrNull { it.id == a.comment }?.let { found ->
                    found.replyTo?.let { openThreads = openThreads + it }
                    shown.comment = found.id
                    if (a.write) scope.launch { kotlinx.coroutines.delay(300); answer(found) }
                } }
            }
            .onFailure { error = Errors.message(it) }
    }

    // React to a comment: shown at once, put back if the database says no.
    fun react(c: Comment, emoji: String?) {
        if (c.id <= 0) return
        val before = reactions
        val others = before[c.id].orEmpty().filter { it.profileId != me.id }
        reactions = before + (c.id to (others + listOfNotNull(emoji?.let { com.porch.app.data.CommentReaction(c.id, me.id, it) })))
        reactTaps++; reactSaving++
        scope.launch {
            attempt { Repo.setCommentReaction(c.id, me.id, emoji) }
                .onFailure {
                    // only this comment goes back, not reactions that arrived meanwhile
                    reactions = reactions + (c.id to before[c.id].orEmpty()); AppState.toast(Errors.message(it))
                }
            reactSaving--
        }
    }
    LaunchedEffect(postId, version) { load() }
    LaunchedEffect(postId) { AppState.postNews.collect { if (it == postId) load() } }

    val sent = remember { HashMap<Long, String>() }   // photos uploaded for comments still being posted
    fun save(c: Comment) {
        mine = mine.map { if (it.id == c.id) it.copy(pending = true, failed = false) else it }
        scope.launch {
            // closing the comments must not stop it halfway
            attempt {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    // the photo first; "Retry" doesn't send it a second time
                    val local = c.imageUrl?.takeIf { !it.startsWith("https://") }
                    val url = if (local == null) c.imageUrl else {
                        val (bytes, kind) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.porch.app.ui.components.readCommentPhoto(context, android.net.Uri.parse(local)) }
                        Repo.uploadPhoto(me.id, bytes, ext = kind).also { up ->
                            com.porch.app.ui.chats.PhotoShapes.of(local)?.let { com.porch.app.ui.chats.PhotoShapes.remember(up, it) }
                            sent[c.id] = up
                            mine = mine.map { if (it.id == c.id) it.copy(imageUrl = up) else it }
                        }
                    }
                    Repo.addComment(postId, me.id, c.body, c.replyTo, url).also { AppState.commentChanges.tryEmit(postId to 1); if (c.replyTo == null) com.porch.app.data.PostMemory.said(me.id, postId, c.body) }
                }
            }
                .onSuccess { id ->
                    // "Posting…" turns into the saved comment in one step: never both at once
                    if (id != null) {
                        savedAs = savedAs + (id to c.id)
                        comments = comments.orEmpty().filter { it.id != id } + c.copy(id = id, pending = false, imageUrl = sent.remove(c.id) ?: c.imageUrl)
                        mine = mine.filter { it.id != c.id }
                        load()
                    } else { load(); mine = mine.filter { it.id != c.id } }
                }
                .onFailure { mine = mine.map { x -> if (x.id == c.id) x.copy(pending = false, failed = true) else x } }
        }
    }

    ownerEditing?.let { c ->
        com.porch.app.ui.components.OwnerTextEdit("comment", c.body, 500, onDismiss = { ownerEditing = null }) { body, reason ->
            Repo.ownerEditComment(c.id, body, reason)
            comments = comments?.map { if (it.id == c.id) it.copy(body = body, editedAt = java.time.Instant.now().toString()) else it }
        }
    }

    fun submit() {
        val body = text.text.trim()
        val e = editing
        if (body.isEmpty() && (if (e != null) e.imageUrl == null else photo == null)) return
        text = TextFieldValue("")
        if (e != null) {
            // Edit: change it on screen at once, put it back if saving fails.
            editing = null
            val before = comments
            comments = comments?.map { if (it.id == e.id) it.copy(body = body, editedAt = java.time.Instant.now().toString()) else it }
            scope.launch {
                attempt { Repo.editComment(e.id, body) }.onSuccess { com.porch.app.data.PostMemory.said(me.id, postId, null) }.onFailure { comments = before; AppState.toast(Errors.message(it)) }
            }
            return
        }
        val root = replyingTo?.let { it.replyTo ?: it.id }
        val picture = photo?.toString()
        photo = null
        replyingTo = null
        if (root != null) openThreads = openThreads + root
        val c = Comment(
            id = -System.nanoTime(), postId = postId, authorId = me.id, body = body, replyTo = root, imageUrl = picture,
            createdAt = java.time.Instant.now().toString(), pending = true,
            author = com.porch.app.data.MiniProfile(me.active.id, me.active.username, me.active.displayName, me.active.avatarUrl, me.active.verified, me.active.isBot),
        )
        mine = mine + c
        // a new comment goes at the end; a reply stays where you are, under its comment
        if (root == null) scope.launch { kotlinx.coroutines.delay(50); list.animateScrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }
        save(c)
    }

    DiscussionFrame(sheet, comments?.let { it.size + mine.size }, onBack) { pad ->
        Column(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize().imePadding()) {
            when {
                error != null && post == null -> ErrorState(error!!) { scope.launch { load() } }
                gone -> EmptyState(PorchIcons.Article, "This post isn't available", "It may have been deleted, or you can't see it.")
                post == null -> Column(Modifier.weight(1f)) { com.porch.app.ui.components.PostSkeleton() }
                else -> {
                    LaunchedEffect(Unit) { if (wantFocus) runCatching { focus.requestFocus() } }
                    // in the sheet, with nothing to read yet, the keyboard comes up to write the first one
                    LaunchedEffect(comments != null) { if (sheet && comments?.isEmpty() == true) runCatching { focus.requestFocus() } }
                    // Pull down to load the post, its comments and reactions again.
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
                        modifier = Modifier.weight(1f),
                    ) {
                    LazyColumn(Modifier.fillMaxSize(), state = list) {
                        if (!sheet) item { PostCard(post!!, onOpenProfile, onOpenPost = { if (it != postId) onOpenPost(it) }, onChanged = { if (it == null) onBack() else post = it }, expanded = true) }
                        if (!sheet) item {
                            Text(
                                if (comments.isNullOrEmpty()) "Comments" else "Comments · ${comments!!.size}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = Space.xs),
                            )
                        }
                        if ((comments?.size ?: 0) > 2) item(key = "order") {
                            CommentOrderPick(commentOrder) { commentOrder = it }
                        }
                        if (comments == null && error != null) item { ErrorState(error!!) { scope.launch { load() } } }
                        else if (comments == null && mine.isEmpty() && post!!.commentCount > 0) item { com.porch.app.ui.components.PostSkeleton() }
                        else if (comments.isNullOrEmpty() && mine.isEmpty()) item {
                            EmptyState(PorchIcons.Message, "No comments yet", "Start the conversation.")
                        }
                        // Threads: each comment, then the replies under it (like Facebook).
                        val all = comments.orEmpty() + mine
                        val ids = all.mapTo(HashSet()) { it.id }
                        val repliesOf = all.filter { it.replyTo != null && it.replyTo in ids }.groupBy { it.replyTo!! }
                        // pinned first, then the chosen order; your unsent ones stay at the end
                        val tops = all.filter { it.replyTo == null || it.replyTo !in ids }.let { list ->
                            when (commentOrder) {
                                "top" -> list.sortedWith(compareByDescending<Comment> { it.id > 0 && (reactions[it.id].orEmpty().size + 2 * repliesOf[it.id].orEmpty().size) > 0 }
                                    .thenByDescending { reactions[it.id].orEmpty().size + 2 * repliesOf[it.id].orEmpty().size }.thenBy { if (it.id < 0) Long.MAX_VALUE else it.id })
                                "newest" -> list.sortedByDescending { if (it.id < 0) Long.MAX_VALUE else it.id }
                                else -> list
                            }
                        }.sortedByDescending { it.id == pinnedComment }
                        val rows = buildList<Any> {
                            tops.forEach { t ->
                                add(t)
                                val replies = repliesOf[t.id].orEmpty()
                                if (replies.size > 2 && t.id !in openThreads) { addAll(replies.take(2)); add(t.id to replies.size - 2) }
                                else addAll(replies)
                            }
                        }
                        shown.place = rows.indexOfFirst { it is Comment && it.id == shown.comment }.let { if (it < 0) -1 else it + (if (sheet) 0 else 2) + (if ((comments?.size ?: 0) > 2) 1 else 0) }
                        items(rows, key = { r -> if (r is Comment) savedAs[r.id] ?: r.id else "more-${(r as Pair<*, *>).first}" }) { r ->
                            if (r is Pair<*, *>) {
                                val threadId = r.first as Long
                                Text("View ${r.second} more ${if (r.second == 1) "reply" else "replies"}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = calm(moving).clickable { openThreads = openThreads + threadId }
                                        .padding(start = Space.lg + 48.dp, top = Space.xs, bottom = Space.sm, end = Space.lg))
                                return@items
                            }
                            val c = r as Comment
                            CommentRow(
                                c, modifier = calm(moving).litWhen(c.id == shown.comment),
                                pinned = c.id == pinnedComment,
                                onPin = if (post?.authorId == me.id && c.id > 0 && c.replyTo == null) ({
                                    val pin = pinnedComment != c.id
                                    scope.launch {
                                        attempt { Repo.setPin("comment", c.id, pin) }
                                            .onSuccess { pinnedComment = if (pin) c.id else null }
                                            .onFailure { AppState.toast(Errors.message(it)) }
                                    }
                                    Unit
                                }) else null,
                                isReply = c.replyTo != null && c.replyTo in ids,
                                reactions = reactions[c.id].orEmpty(),
                                meId = me.id,
                                onReact = { e -> react(c, e) },
                                byAuthor = c.authorId != null && c.authorId == post?.authorId,
                                canDelete = c.id > 0 && (c.authorId == me.id || post?.authorId == me.id || me.can("content.remove") || com.porch.app.data.ViewAs.on),
                                canEdit = c.id > 0 && !com.porch.app.data.ViewAs.on && (c.authorId == me.id || me.staffRole == "owner"),
                                canReport = c.authorId != me.id,
                                onOpenProfile = onOpenProfile,
                                onReply = { answer(c) },
                                onEdit = { if (c.authorId != me.id) ownerEditing = c else { editing = c; text = TextFieldValue(c.body, TextRange(c.body.length)); runCatching { focus.requestFocus() } } },
                                onDelete = { deleting = c },
                                onReport = { reporting = c },
                                onRetry = { save(c) },
                                onDiscard = {
                                    mine = mine.filter { it.id != c.id }
                                    sent.remove(c.id)?.let { AppState.finish { Repo.deleteMyPhotos(me.id, listOf(it)) } }
                                },
                            )
                        }
                        item { Spacer(Modifier.height(Space.lg)) }
                    }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                    com.porch.app.ui.components.GrowIn(replyingTo.takeIf { editing == null }) { to ->
                        Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                            Icon(PorchIcons.Reply, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("  Replying to ${to.author?.displayName ?: "a comment"}", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
                            TextButton(onClick = { replyingTo = null; text = TextFieldValue("") }) { Text("Cancel") }
                        }
                    }
                    com.porch.app.ui.components.GrowIn(editing != null) {
                        Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                            Icon(PorchIcons.Edit, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("  Editing your comment", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f))
                            TextButton(onClick = { editing = null; text = TextFieldValue("") }) { Text("Cancel") }
                        }
                    }
                    val isAuthor = post?.authorId == me.id
                    if (whoComments != "everyone" && (isAuthor || mayComment)) {
                        // tell the author (and allowed friends) that comments are limited
                        Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                            Icon(PorchIcons.Message, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (whoComments == "off") "  Comments are off. Only you can comment." else "  Only friends can comment.",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            if (isAuthor) TextButton(onClick = { commentSetting = true }) { Text("Change") }
                        }
                    }
                    if (!mayComment && !isAuthor) {
                        Text(
                            if (whoComments == "off") "${post?.authorName ?: "The author"} turned off comments on this post."
                            else "Only ${post?.authorName ?: "the author"}'s friends can comment on this post.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(Space.lg),
                        )
                    } else
                    // Comment box: your picture, a rounded field, and a send button, like Instagram. A photo waits above it.
                    Column {
                    com.porch.app.ui.chats.PastePhotoChip(editing == null && photo == null) {
                        com.porch.app.ui.chats.ClipPhotos.take(context).firstOrNull()?.let(::keepPhoto) ?: AppState.toast("There's no photo to paste.")
                    }
                    QuickEmojiRow(text, editing == null) { text = it }
                    com.porch.app.ui.components.GrowIn(photo.takeIf { editing == null }) { p -> CommentPhotoPreview(p) { photo = null } }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(me.active.avatarUrl, me.active.displayName, 34.dp, id = me.active.id)
                        Spacer(Modifier.width(Space.sm))
                        MentionTextField(
                            text, { text = it }, if (replyingTo != null) "Write a reply…" else "Add a comment…",
                            Modifier.weight(1f), maxLines = 4, maxLength = 500, pill = true,
                            fieldModifier = Modifier.focusRequester(focus),
                            onImage = ::keepPhoto,
                        )
                        if (editing == null) IconButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(PorchIcons.Photo, "Add a photo", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val ready = text.text.isNotBlank() || (if (editing != null) editing?.imageUrl != null else photo != null)
                        IconButton(enabled = ready, onClick = { submit() }) {
                            Icon(if (editing != null) PorchIcons.Check else PorchIcons.Send,
                                if (editing != null) "Save comment" else "Send comment",
                                tint = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        }
                    }
                    }
                }
            }
        }
    }
    deleting?.let { c ->
        // your own comments, or on your own post, delete directly; staff use the logged moderation function,
        // which also tells the author why
        val asStaff = com.porch.app.data.ViewAs.on || (c.authorId != me.id && post?.authorId != me.id)
        var reason by remember(c.id) { mutableStateOf("") }
        fun remove() {
            val before = comments
            comments = comments?.filter { it.id != c.id }
            deleting = null
            scope.launch {
                attempt { if (asStaff) Repo.modRemoveComment(c.id, reason.trim()) else Repo.deleteComment(c.id) }
                    // its replies go with it, and its photo
                    .onSuccess {
                        if (!asStaff && c.authorId == me.id && c.imageUrl != null) AppState.finish { Repo.deleteMyPhotos(me.id, listOf(c.imageUrl)) }
                        if (c.authorId == me.id) com.porch.app.data.PostMemory.said(me.id, postId, null)
                        AppState.commentChanges.tryEmit(postId to -(1 + before.orEmpty().count { it.replyTo == c.id }))
                    }
                    .onFailure { comments = before; AppState.toast(Errors.message(it)) }
            }
        }
        if (asStaff) PorchDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove this comment?") },
            text = {
                Column {
                    val viewing = com.porch.app.data.ViewAs.on
                    Text("The author gets a \"We removed your comment\" notice" + (if (viewing) "" else " with your reason") + ". This is logged.")
                    if (viewing) return@Column
                    Spacer(Modifier.height(Space.sm))
                    androidx.compose.material3.OutlinedTextField(reason, { reason = it.take(300) },
                        label = { Text("Reason (the author sees it)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { DialogConfirm(danger = true, onClick = { remove() }) { Text("Remove") } },
            dismissButton = { DialogCancel(onClick = { deleting = null }) { Text("Cancel") } },
        )
        else ConfirmDialog("Delete comment?", "This can't be undone.", "Delete", danger = true,
            onConfirm = { remove() },
            onDismiss = { deleting = null })
    }
    if (commentSetting) com.porch.app.ui.components.WhoCanCommentDialog(postId) {
        commentSetting = false
        scope.launch { runCatching { whoComments = Repo.whoCanComment(postId) } }
    }
    reporting?.let { c ->
        ReportDialog(onDismiss = { reporting = null }) { cat, reason -> attempt { Repo.report(me.id, commentId = c.id, category = cat, reason = reason) } }
    }
}

/**
 * One comment, like Instagram: picture and bold name (both open the profile), the text, "Reply" under it, and your
 * reaction with the count on the right. Everything else (copy, pin, edit, report, delete) is behind ⋯ or press and hold.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun CommentRow(
    c: Comment,
    modifier: Modifier = Modifier,
    pinned: Boolean,
    onPin: (() -> Unit)?,
    canDelete: Boolean,
    canReport: Boolean,
    onOpenProfile: (String) -> Unit,
    onReply: (String) -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
    canEdit: Boolean = false,
    onEdit: () -> Unit = {},
    onRetry: () -> Unit = {},
    onDiscard: () -> Unit = {},
    isReply: Boolean = false,
    reactions: List<com.porch.app.data.CommentReaction> = emptyList(),
    meId: String = "",
    onReact: (String?) -> Unit = {},
    byAuthor: Boolean = false,
) {
    var menu by remember(c.id) { mutableStateOf(false) }
    var who by remember(c.id) { mutableStateOf(false) }   // who reacted
    val held = LocalHapticFeedback.current
    val open = { c.author?.let { onOpenProfile(it.username) }; Unit }
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    // greyed while it's still being saved
    val fade by androidx.compose.animation.core.animateFloatAsState(if (c.pending) 0.5f else 1f, label = "pending")
    Row(modifier.fillMaxWidth().graphicsLayer { alpha = fade }
        .combinedClickable(enabled = c.id > 0, interactionSource = null, indication = null, onLongClickLabel = "More options",
            onLongClick = { held.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); menu = true }) {}
        .padding(start = Space.lg + if (isReply) 48.dp else 0.dp, end = Space.sm, top = Space.sm, bottom = Space.xs)) {
        Avatar(c.author?.avatarUrl, c.author?.displayName ?: "?", if (isReply) 28.dp else 36.dp, Modifier.pictureTap(if (isReply) 28.dp else 36.dp, onClick = open), id = c.authorId)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            if (pinned) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
                Icon(PorchIcons.PinFull, null, Modifier.size(12.dp), tint = grey)
                Text(" Pinned", style = MaterialTheme.typography.labelSmall, color = grey)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false).clickable(onClick = open)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NameLine(
                            c.author?.displayName ?: "Someone", c.author?.verified, c.author?.isBot == true,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),   // plain, like in the feed (no id)
                        )
                    }
                }
                val time = when {
                    c.pending -> "Posting…"
                    c.failed -> ""
                    c.editedAt != null -> "${timeAgo(c.createdAt)} · Edited"
                    else -> timeAgo(c.createdAt)
                }
                if (byAuthor) Text("Author", style = MaterialTheme.typography.labelSmall, color = grey, modifier = Modifier.padding(start = 6.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                Text("  $time", style = MaterialTheme.typography.bodySmall, color = grey, maxLines = 1)
            }
            val muted by com.porch.app.data.MutedWords.words.collectAsState()
            var reveal by remember(c.id) { mutableStateOf(false) }
            val mutedBy = if (c.authorId != meId && meId.isNotEmpty() && !reveal) com.porch.app.data.MutedWords.match(c.body, muted) else null
            if (mutedBy != null) Text(
                "Hidden: it mentions “$mutedBy”, a word you muted. Show anyway",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable(onClickLabel = "Show anyway") { reveal = true },
            ) else {
                if (c.body.isNotBlank()) RichText(c.body, onMention = onOpenProfile, style = MaterialTheme.typography.bodyMedium)
                c.imageUrl?.let { CommentPhoto(it) }
            }
            val action = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            if (c.failed) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.Alert, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                Text("Couldn't post", style = action, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                Text("Retry", style = action, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable(onClick = onRetry).padding(horizontal = 6.dp, vertical = 12.dp))
                Text("Remove", style = action, color = grey, modifier = Modifier.clickable(onClick = onDiscard).padding(horizontal = 6.dp, vertical = 12.dp))
            } else if (!c.pending) Row(verticalAlignment = Alignment.CenterVertically) {
                c.author?.username?.let { u -> Text("Reply", style = action, color = grey,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onReply(u) }.padding(top = 8.dp, bottom = 8.dp, end = Space.md)) }
                Icon(PorchIcons.MoreRow, "More options", Modifier.clip(CircleShape).clickable { menu = true }.padding(8.dp).size(18.dp), tint = grey)
                if (reactions.isNotEmpty()) { Spacer(Modifier.weight(1f)); ReactedPill(reactions) { who = true } }
            }
        }
        // React: tap for a heart (tap again to take it back), hold to pick another. How many, and who: the pill below the words.
        if (!c.pending && !c.failed) {
            val mineR = reactions.firstOrNull { it.profileId == meId }?.emoji
            var picking by remember { mutableStateOf(false) }
            var allEmojis by remember { mutableStateOf(false) }
            Box(Modifier.padding(start = Space.xs)) {
                Column(
                    Modifier.width(44.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).combinedClickable(
                        onClick = {
                            if (mineR == null) held.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onReact(if (mineR == null) "love" else null)
                        },
                        onLongClick = { held.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); picking = true },
                        onClickLabel = if (mineR == null) "React with ${com.porch.app.data.reactionName("love")}" else "Remove reaction",
                        onLongClickLabel = "Pick a reaction",
                    ).padding(top = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
                    val before = remember { arrayOf(mineR) }
                    LaunchedEffect(mineR) {
                        if (mineR != null && mineR != before[0]) { pop.snapTo(0.6f); pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f)) }
                        before[0] = mineR
                    }
                    if (mineR == null) Icon(PorchIcons.Heart, "React", Modifier.size(22.dp), tint = grey)
                    else if (mineR == "love") Icon(PorchIcons.HeartFull, null, Modifier.size(22.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, tint = CommentRed)
                    else com.porch.app.ui.components.Emoji(com.porch.app.data.reactionEmoji(mineR), 22.dp, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
                }
            DropdownMenu(picking, { picking = false }, shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)) {
                Row(Modifier.padding(horizontal = Space.sm)) {
                    com.porch.app.data.MyReactions.set.forEach { (key, emoji) ->
                        Text(emoji, fontSize = 26.sp, modifier = Modifier.clip(CircleShape)
                            .background(if (mineR == key) MaterialTheme.colorScheme.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable(onClickLabel = com.porch.app.data.reactionName(key)) { picking = false; onReact(if (mineR == key) null else key) }
                            .padding(6.dp))
                    }
                    // + : every emoji
                    Box(
                        Modifier.padding(4.dp).size(34.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable { picking = false; allEmojis = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(PorchIcons.Plus, "More emojis", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (allEmojis) com.porch.app.ui.components.EmojiPickerSheet(
                selected = mineR?.let { com.porch.app.data.reactionEmoji(it) },
                onPick = { e -> val key = com.porch.app.data.reactionKind(e); onReact(if (mineR == key) null else key) },
                onDismiss = { allEmojis = false },
            )
            }
        }
    }
    if (who) com.porch.app.ui.components.ReactionsSheet("comment${c.id}", { Repo.commentReactors(c.id) }, onOpenProfile) { who = false }
    if (menu) CommentMenu(c, pinned, onPin, onReply = c.author?.username?.let { u -> { onReply(u) } }, onEdit = onEdit.takeIf { canEdit },
        onReport = onReport.takeIf { canReport }, onDelete = onDelete.takeIf { canDelete }) { menu = false }
}

private val CommentRed = androidx.compose.ui.graphics.Color(0xFFFF3040)

/** Which reactions a comment has and how many; press it to see who. */
@Composable
private fun ReactedPill(reactions: List<com.porch.app.data.CommentReaction>, onOpen: () -> Unit) {
    val kinds = reactions.groupingBy { it.emoji }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
    androidx.compose.material3.Surface(onClick = onOpen, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.semantics { contentDescription = "${reactions.size} ${if (reactions.size == 1) "reaction" else "reactions"}, see who" }) {
        Row(Modifier.padding(start = 7.dp, end = 9.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy((-3).dp)) { kinds.forEach { com.porch.app.ui.components.Emoji(com.porch.app.data.reactionEmoji(it), 16.dp) } }
            Text("${reactions.size}", Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The photo of a comment: its own shape, never very tall. Tap to see it whole. */
@Composable
private fun CommentPhoto(url: String) {
    var shape by remember(url) { mutableStateOf(com.porch.app.ui.chats.PhotoShapes.of(url)) }
    var viewing by remember { mutableStateOf(false) }
    val ratio = (shape ?: 1.2f).coerceIn(0.7f, 1.9f)
    com.porch.app.ui.components.SaverImage(url, "Photo in a comment", androidx.compose.ui.layout.ContentScale.Crop,
        // at most 220 wide or 240 tall
        Modifier.padding(top = 6.dp).width(minOf(220f, 240f * ratio).dp).aspectRatio(ratio).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        onSuccess = { s ->
            val size = s.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) { shape = size.width / size.height; com.porch.app.ui.chats.PhotoShapes.remember(url, size.width / size.height) }
        },
        onOpen = { viewing = true })
    if (viewing) com.porch.app.ui.components.PhotoViewer(url, onDismiss = { viewing = false })
}

/** The photo you picked for a comment, above the box, with a cross to take it away. */
@Composable
internal fun CommentPhotoPreview(uri: Any, onRemove: () -> Unit) = Box(Modifier.padding(start = Space.lg, top = Space.sm)) {
    AsyncImage(uri, "Your photo", contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = Modifier.padding(top = 6.dp, end = 6.dp).size(84.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
    Box(Modifier.align(Alignment.TopEnd).size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface).clickable(onClickLabel = "Remove the photo", onClick = onRemove), contentAlignment = Alignment.Center) {
        Icon(PorchIcons.Close, "Remove the photo", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.surface)
    }
}

/** What you can do with a comment, from ⋯ or by pressing and holding it. */
@Composable
internal fun CommentMenu(
    c: Comment, pinned: Boolean, onPin: (() -> Unit)?, onReply: (() -> Unit)?, onEdit: (() -> Unit)?, onReport: (() -> Unit)?, onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) = PorchSheet("Comment", c.author?.displayName, onDismiss = onDismiss) { close ->
    Column(Modifier.padding(horizontal = Space.sm)) { CommentChoices(c, pinned, onPin, onReply, onEdit, onReport, onDelete, close) }
}

@Composable
internal fun CommentChoices(
    c: Comment, pinned: Boolean, onPin: (() -> Unit)?, onReply: (() -> Unit)?, onEdit: (() -> Unit)?, onReport: (() -> Unit)?, onDelete: (() -> Unit)?,
    close: (after: () -> Unit) -> Unit,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    @Composable fun row(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, act: () -> Unit) =
        com.porch.app.ui.settings.ItemRow(title, icon = icon, danger = danger, arrow = false, onClick = { close(act) })
    if (onReply != null) row("Reply", PorchIcons.Reply, act = onReply)
    if (c.body.isNotBlank()) row("Copy text", PorchIcons.Copy) { clipboard.setText(androidx.compose.ui.text.AnnotatedString(c.body)); AppState.toast("Copied") }
    if (onPin != null) row(if (pinned) "Unpin" else "Pin to the top", PorchIcons.Pin, act = onPin)
    if (onEdit != null) row("Edit", PorchIcons.Edit, act = onEdit)
    if (onReport != null) row("Report", PorchIcons.Flag, act = onReport)
    if (onDelete != null) row("Delete", PorchIcons.Trash, danger = true, act = onDelete)
}

/** The owner's message to everyone. Closing it hides this version on this phone; a new message shows again. */
@Composable
private fun AnnouncementBanner() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("announcement", android.content.Context.MODE_PRIVATE) }
    var a by com.porch.app.ui.components.rememberLast<com.porch.app.data.SiteAnnouncement?>("announcement", null)
    var hidden by remember { mutableStateOf(prefs.getString("hidden", null)) }
    val version by AppState.version.collectAsState()
    LaunchedEffect(version) { attempt { Repo.announcement() }.onSuccess { a = it } }
    val ann = a ?: return
    if (ann.body.isBlank() || hidden == ann.updatedAt) return
    val celebrate = ann.tone == "celebrate"
    val warning = ann.tone == "warning"
    val bg = when {
        warning -> androidx.compose.ui.graphics.Color(0xFFE0A100).copy(alpha = 0.22f)
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    androidx.compose.material3.Surface(
        color = bg,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm),
    ) {
        Row(Modifier.padding(start = Space.md, top = Space.sm, bottom = Space.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(if (celebrate) "🎉" else if (warning) "⚠️" else "📣", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(ann.body, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                ann.link?.takeIf { it.startsWith("https://") }?.let { link ->
                    Text("Learn more", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp).clickable {
                            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))) }
                        })
                }
            }
            androidx.compose.material3.IconButton(onClick = { prefs.edit().putString("hidden", ann.updatedAt).apply(); hidden = ann.updatedAt }) {
                Icon(PorchIcons.Close, "Close", Modifier.size(18.dp))
            }
        }
    }
}

/** "Today is Rafi's birthday": friends' birthdays today and this week (database update 057).
 *  Hidden for the rest of the day with the ×. */
@Composable
private fun BirthdaysCard(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    if (me.active.isPage || me.active.isBot) return
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("birthdays", android.content.Context.MODE_PRIVATE) }
    val today = remember { java.time.LocalDate.now(java.time.ZoneId.of("Asia/Dhaka")).toString() }
    var hidden by remember(me.id) { mutableStateOf(prefs.getString(me.id, null) == today) }
    var list by com.porch.app.ui.components.rememberLast("birthdays/$today", emptyList<com.porch.app.data.FriendBirthday>())
    val scope = rememberCoroutineScope()
    LaunchedEffect(me.id, hidden) {
        if (!hidden) attempt { Repo.friendBirthdays() }.onSuccess { list = it }  // quietly nothing before 057
    }
    // Only on the day itself, like Facebook: upcoming birthdays are in the Calendar app.
    val todays = list.filter { it.daysAway == 0 }
    val soon = emptyList<com.porch.app.data.FriendBirthday>()
    if (hidden || todays.isEmpty()) return
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm),
    ) {
        Column(Modifier.padding(start = Space.lg, end = Space.xs, top = Space.xs, bottom = Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.Cake, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Space.sm))
                Text("Birthdays", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                IconButton(onClick = { prefs.edit().putString(me.id, today).apply(); hidden = true }) {
                    Icon(PorchIcons.Close, "Hide for today")
                }
            }
            todays.forEach { b ->
                Row(Modifier.fillMaxWidth().padding(end = Space.md, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.pictureTap(40.dp) { onOpenProfile(b.username) }) { Avatar(b.avatarUrl, b.displayName, 40.dp, id = b.profileId) }
                    Spacer(Modifier.width(Space.md))
                    Text("Today is ${b.displayName}'s birthday", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = {
                        scope.launch {
                            attempt { Repo.startDirectChat(b.profileId) }
                                .onSuccess { id -> com.porch.app.ui.PendingLink.uri.value = android.net.Uri.parse("porch://c/$id") }
                                .onFailure { AppState.toast(Errors.message(it)) }
                        }
                    }) { Text("Send wishes") }
                }
            }
            if (soon.isNotEmpty()) Text(
                "Coming up: " + soon.take(5).joinToString { b ->
                    b.displayName + " (" + (if (b.daysAway == 1) "tomorrow" else
                        java.time.LocalDate.parse(b.nextBirthday).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)) + ")"
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = Space.md, top = 4.dp),
            )
        }
    }
}

/** New here without a picture: a friendly nudge to add one (like the website). */
@Composable
private fun AddPhotoCard() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("add_photo", android.content.Context.MODE_PRIVATE) }
    var later by remember(me.id) { mutableStateOf(prefs.getBoolean(me.id, false)) }
    val face = rememberFacePick(me)
    val busy = face.busy
    val p = me.active
    if (p.avatarUrl != null || p.isPage || p.isBot || later || Welcome.isNew(me)) return
    fun choose() = face.choose()
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm),
    ) {
        Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.Top) {
            Box(Modifier.clip(CircleShape).clickable(enabled = !busy, onClickLabel = "Add photo") { choose() }) {
                Avatar(null, p.displayName, 56.dp)
                Box(
                    Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) { Icon(PorchIcons.Camera, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onPrimary) }
            }
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text("Add a profile picture", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Text("Friends recognise you faster in chats, comments and requests.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Button(onClick = { choose() }, enabled = !busy) { Text(if (busy) "Saving…" else "Add photo") }
                    androidx.compose.material3.OutlinedButton(onClick = { prefs.edit().putBoolean(me.id, true).apply(); later = true }) { Text("Not now") }
                }
            }
        }
    }
}

// Show the promised post first without changing the page size or the order of other posts.
internal fun pageForNewPost(id: Long, shown: List<FeedPost>, ranked: List<FeedPost>): List<FeedPost>? {
    if (shown.any { it.id == id }) return null
    val fresh = ranked.firstOrNull { it.id == id } ?: return null
    return listOf(fresh) + ranked.filterNot { it.id == id }
}
