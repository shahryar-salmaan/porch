package com.porch.app.ui.home

import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Edit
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Comment
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A list of posts that loads 20 at a time. Used by the feed, profiles and groups.
 * [load] gets the next page: posts older than the given time (null = newest).
 */
class PostListModel(private val load: suspend (before: String?) -> List<FeedPost>) : ViewModel() {
    val posts = mutableStateListOf<FeedPost>()
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var endReached by mutableStateOf(false); private set
    var loadedOnce by mutableStateOf(false); private set

    init { refresh() }

    fun refresh(pull: Boolean = false) {
        if (loading) return
        loading = true; refreshing = pull
        viewModelScope.launch {
            attempt { load(null) }
                .onSuccess { posts.clear(); posts.addAll(it); endReached = it.size < 20; error = null }
                .onFailure { if (posts.isEmpty()) error = Errors.message(it) else AppState.toast(Errors.message(it)) }
            loading = false; refreshing = false; loadedOnce = true
        }
    }

    fun more() {
        if (loading || endReached || posts.isEmpty()) return
        loading = true
        viewModelScope.launch {
            attempt { load(posts.last().createdAt) }
                .onSuccess { page -> posts.addAll(page.filter { p -> posts.none { it.id == p.id } }); endReached = page.size < 20 }
                .onFailure { AppState.toast(Errors.message(it)) }
            loading = false
        }
    }

    fun replace(id: Long, p: FeedPost?) {
        val i = posts.indexOfFirst { it.id == id }
        if (i >= 0) { if (p == null) posts.removeAt(i) else posts[i] = p }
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
) {
    val nearEnd by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 >= state.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd) { if (nearEnd) model.more() }
    PullToRefreshBox(isRefreshing = model.refreshing, onRefresh = { model.refresh(pull = true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 96.dp), modifier = Modifier.fillMaxSize()) {
            item { header() }
            when {
                model.error != null && model.posts.isEmpty() -> item { ErrorState(model.error!!) { model.refresh() } }
                !model.loadedOnce -> item { Loading(Modifier.fillMaxWidth().height(240.dp)) }
                model.posts.isEmpty() -> item { EmptyState(Icons.Outlined.Article, emptyTitle, emptyText) }
            }
            items(model.posts, key = { it.id }) { p ->
                PostCard(p, onOpenProfile, onOpenPost, onChanged = { model.replace(p.id, it) }, modifier = Modifier.animateItem())
            }
            if (model.loading && model.posts.isNotEmpty()) item { SmallLoading() }
        }
    }
}

private val tabs = listOf("for_you" to "For You", "following" to "Following", "friends" to "Friends")

@Composable
fun FeedScreen(onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onCompose: () -> Unit, topBarActions: @Composable () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val models = tabs.map { (key, _) -> viewModel(key = "feed-$key") { PostListModel { before -> Repo.feed(key, before) } } }
    val model = models[tab]
    val version by AppState.version.collectAsState()
    val states = tabs.map { rememberLazyListState() }
    val listState = states[tab]
    LaunchedEffect(version) {
        // New activity: refresh quietly if the person is looking at the top.
        if (version > 0 && listState.firstVisibleItemIndex == 0) model.refresh()
    }
    val me = AppState.me
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Porch", style = MaterialTheme.typography.headlineSmall) }, actions = { topBarActions() })
        },
        floatingActionButton = {
            androidx.compose.material3.ExtendedFloatingActionButton(
                onClick = onCompose,
                icon = { Icon(Icons.Outlined.Edit, null) },
                text = { Text("Post") },
                expanded = listState.firstVisibleItemIndex == 0,
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            SecondaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, (_, label) ->
                    Tab(selected = tab == i, onClick = {
                        if (tab == i) model.refresh() else tab = i
                    }, text = { Text(label) })
                }
            }
            PostList(
                model, onOpenProfile, onOpenPost,
                emptyTitle = when (tab) { 0 -> "No posts yet"; 1 -> "Nothing from people you follow"; else -> "Nothing from friends yet" },
                emptyText = when (tab) {
                    0 -> "Be the first to share something."
                    1 -> "Follow people or add friends to see their posts here."
                    else -> "Add friends to see their posts here."
                },
                state = listState,
                header = {
                    if (me != null) {
                        Card(
                            onClick = onCompose,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth().padding(Space.md),
                        ) {
                            Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(me.active.avatarUrl, me.active.displayName, 36.dp)
                                Spacer(Modifier.width(Space.md))
                                Text(
                                    "What's on your mind, ${me.active.displayName.substringBefore(' ')}?",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}

/** Write a post (optionally inside a group). */
@Composable
fun ComposeScreen(communityId: String?, onDone: () -> Unit) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    var text by remember { mutableStateOf(TextFieldValue("")) }
    var audience by rememberSaveable { mutableStateOf("public") }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var audienceMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) photo = it }
    val left = 280 - text.text.length
    val canPost = !busy && left >= 0 && (text.text.isNotBlank() || photo != null)
    val fixedPublic = communityId != null || me.active.isPage

    fun post() {
        busy = true; error = null
        scope.launch {
            attempt {
                val url = photo?.let { uri ->
                    val (bytes, gif) = withContext(Dispatchers.IO) { readPhoto(context, uri) }
                    Repo.uploadPhoto(me.id, bytes, gif)
                }
                Repo.createPost(me.id, text.text, if (fixedPublic) "public" else audience, url, communityId)
            }.onSuccess { AppState.toast("Posted"); AppState.bump(); onDone() }
                .onFailure { error = Errors.message(it) }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (communityId != null) "Post in group" else "New post") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.Filled.Close, "Close") } },
                actions = {
                    TextButton(onClick = { post() }, enabled = canPost) { Text(if (busy) "Posting…" else "Post") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(me.active.avatarUrl, me.active.displayName, 40.dp)
                Spacer(Modifier.width(Space.md))
                Column {
                    Text(me.active.displayName, style = MaterialTheme.typography.titleSmall)
                    if (!fixedPublic) {
                        Box {
                            FilterChip(
                                selected = true, onClick = { audienceMenu = true },
                                label = { Text(if (audience == "public") "Public" else "Friends only") },
                            )
                            DropdownMenu(expanded = audienceMenu, onDismissRequest = { audienceMenu = false }) {
                                DropdownMenuItem(text = { Text("Public: anyone on Porch") }, onClick = { audience = "public"; audienceMenu = false })
                                DropdownMenuItem(text = { Text("Friends only") }, onClick = { audience = "friends"; audienceMenu = false })
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Space.md))
            MentionTextField(text, { text = it }, "What's happening? Type @ to mention someone.", minLines = 5, maxLines = 12, maxLength = 300)
            Text(
                "$left",
                color = if (left < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.End).padding(top = Space.xs),
            )
            if (photo != null) {
                Box {
                    AsyncImage(photo, "Chosen photo", contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(MaterialTheme.shapes.medium))
                    FilledIconButton(onClick = { photo = null }, modifier = Modifier.align(Alignment.TopEnd).padding(Space.sm)) {
                        Icon(Icons.Filled.Close, "Remove photo")
                    }
                }
            }
            TextButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Outlined.AddPhotoAlternate, null)
                Spacer(Modifier.width(Space.sm))
                Text(if (photo == null) "Add a photo" else "Change photo")
            }
            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(Space.lg))
            BusyButton("Post", busy, onClick = { post() }, enabled = canPost)
        }
    }
}

/** One post with all its comments. */
@Composable
fun PostScreen(postId: Long, onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    var post by remember { mutableStateOf<FeedPost?>(null) }
    var gone by remember { mutableStateOf(false) }
    var comments by remember { mutableStateOf<List<Comment>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf(TextFieldValue("")) }
    var sending by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Comment?>(null) }
    var reporting by remember { mutableStateOf<Comment?>(null) }
    val scope = rememberCoroutineScope()
    val version by AppState.version.collectAsState()

    suspend fun load() {
        attempt { Repo.post(postId) to Repo.comments(postId) }
            .onSuccess { (p, c) -> post = p; gone = p == null; comments = c; error = null }
            .onFailure { error = Errors.message(it) }
    }
    LaunchedEffect(postId, version) { load() }

    Scaffold(topBar = { TopAppBar(title = { Text("Post") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            when {
                error != null && post == null -> ErrorState(error!!) { scope.launch { load() } }
                gone -> EmptyState(Icons.Outlined.Article, "This post isn't available", "It may have been deleted, or you can't see it.")
                post == null -> Loading()
                else -> {
                    LazyColumn(Modifier.weight(1f)) {
                        item { PostCard(post!!, onOpenProfile, onOpenPost = {}, onChanged = { if (it == null) onBack() }) }
                        item {
                            Text(
                                if (comments.isNullOrEmpty()) "Comments" else "Comments · ${comments!!.size}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = Space.xs),
                            )
                        }
                        if (comments.isNullOrEmpty()) item {
                            EmptyState(Icons.Outlined.ChatBubbleOutline, "No comments yet", "Start the conversation.")
                        }
                        items(comments.orEmpty(), key = { it.id }) { c ->
                            CommentRow(
                                c,
                                canDelete = c.authorId == me.id || post?.authorId == me.id,
                                canReport = c.authorId != me.id,
                                onOpenProfile = onOpenProfile,
                                onReply = { u -> text = TextFieldValue("@$u ", TextRange(u.length + 2)) },
                                onDelete = { deleting = c },
                                onReport = { reporting = c },
                            )
                        }
                        item { Spacer(Modifier.height(Space.lg)) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                    // Comment box: your picture, a rounded field, and a send button, like Instagram.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(me.active.avatarUrl, me.active.displayName, 34.dp)
                        Spacer(Modifier.width(Space.sm))
                        MentionTextField(
                            text, { text = it }, "Add a comment for ${post?.authorName ?: "this post"}…",
                            Modifier.weight(1f), maxLines = 4, maxLength = 500, pill = true,
                        )
                        Spacer(Modifier.width(Space.xs))
                        IconButton(
                            enabled = text.text.isNotBlank() && !sending,
                            onClick = {
                                sending = true
                                scope.launch {
                                    attempt { Repo.addComment(postId, me.id, text.text) }
                                        .onSuccess { text = TextFieldValue(""); load() }
                                        .onFailure { AppState.toast(Errors.message(it)) }
                                    sending = false
                                }
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, "Send comment",
                                tint = if (text.text.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
    }
    deleting?.let { c ->
        ConfirmDialog("Delete comment?", "This can't be undone.", "Delete", danger = true,
            onConfirm = { scope.launch { attempt { Repo.deleteComment(c.id) }.onFailure { AppState.toast(Errors.message(it)) }; load() } },
            onDismiss = { deleting = null })
    }
    reporting?.let { c ->
        ReportDialog(onDismiss = { reporting = null }) { cat, reason -> attempt { Repo.report(me.id, commentId = c.id, category = cat, reason = reason) } }
    }
}

/** One comment: picture and bold name (both open the profile), the text, then small grey actions. */
@Composable
private fun CommentRow(
    c: Comment,
    canDelete: Boolean,
    canReport: Boolean,
    onOpenProfile: (String) -> Unit,
    onReply: (String) -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    val open = { c.author?.let { onOpenProfile(it.username) }; Unit }
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm)) {
        Avatar(c.author?.avatarUrl, c.author?.displayName ?: "?", 36.dp, Modifier.clickable(onClick = open))
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false).clickable(onClick = open)) {
                    NameLine(
                        c.author?.displayName ?: "Someone", c.author?.verified, c.author?.isBot == true,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
                Text("  ${timeAgo(c.createdAt)}", style = MaterialTheme.typography.bodySmall, color = grey, maxLines = 1)
            }
            RichText(c.body, onMention = onOpenProfile, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                val action = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                c.author?.username?.let { u -> Text("Reply", style = action, color = grey, modifier = Modifier.clickable { onReply(u) }) }
                if (canReport) Text("Report", style = action, color = grey, modifier = Modifier.clickable(onClick = onReport))
                if (canDelete) Text("Delete", style = action, color = MaterialTheme.colorScheme.error, modifier = Modifier.clickable(onClick = onDelete))
            }
        }
    }
}
