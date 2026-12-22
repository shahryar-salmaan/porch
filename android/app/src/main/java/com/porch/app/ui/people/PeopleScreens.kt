package com.porch.app.ui.people

import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.shimmer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton

import androidx.compose.material.icons.outlined.Sell

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FriendRow
import com.porch.app.data.Suggestion
import com.porch.app.data.NotificationRow
import com.porch.app.data.Repo
import com.porch.app.data.SearchResult
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.NameBadges
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PillButton
import com.porch.app.ui.components.SectionTitle
import com.porch.app.ui.components.SmallLoading
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

private fun SearchResult.extraText(key: String) = extra?.get(key)?.jsonPrimitive?.contentOrNull

private val searchKinds = listOf("all" to "All", "posts" to "Posts", "people" to "People", "pages" to "Pages", "groups" to "Groups")

/** One search box for posts, people, pages and groups. The database decides what you may see. */
@Composable
fun SearchScreen(onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onOpenGroup: (String) -> Unit, onBack: (() -> Unit)? = null) {
    val settings = PorchApp.settings
    val history by settings.flow.collectAsState(initial = null)
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("all") }
    var results by remember { mutableStateOf<List<SearchResult>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var end by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Search as the person types, after a short pause.
    LaunchedEffect(query, kind) {
        val q = query.trim()
        if (q.isEmpty()) { results = null; error = null; return@LaunchedEffect }
        delay(350)
        loading = true
        attempt { Repo.search(q, kind) }
            .onSuccess { results = it; end = it.size < 20; error = null }
            .onFailure { error = Errors.message(it) }
        loading = false
    }

    fun remember(q: String) { scope.launch { if (q.isNotBlank()) settings.addSearch(q) } }
    fun open(r: SearchResult) {
        remember(query)
        when (r.kind) {
            "person", "page" -> onOpenProfile(r.extraText("username") ?: r.subtitle.orEmpty().removePrefix("@"))
            "post" -> r.id.toLongOrNull()?.let(onOpenPost)
            "group" -> r.extraText("slug")?.let(onOpenGroup)
        }
    }

    Scaffold(topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Search") }, big = onBack == null,
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            com.porch.app.ui.components.SearchField(
                query, { query = it.take(80) }, "Search Porch",
                Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs),
                onSearch = { remember(query) },
            )
            com.porch.app.ui.components.PillTabs(searchKinds.map { it.second }, searchKinds.indexOfFirst { it.first == kind }, { kind = searchKinds[it].first })
            // a thin line while searching, instead of a spinner jumping around
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                androidx.compose.animation.AnimatedVisibility(loading, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                }
            }
            when {
                query.isBlank() -> {
                    val past = history?.searchHistory.orEmpty()
                    var trending by androidx.compose.runtime.remember { mutableStateOf<List<com.porch.app.data.TrendingTag>>(emptyList()) }
                    LaunchedEffect(Unit) { runCatching { Repo.trendingTags() }.onSuccess { trending = it } }
                    var suggested by androidx.compose.runtime.remember { mutableStateOf<List<com.porch.app.data.Suggestion>>(emptyList()) }
                    LaunchedEffect(Unit) { runCatching { Repo.peopleSuggestions() }.onSuccess { suggested = it.take(8) } }
                    if (past.isEmpty() && trending.isEmpty() && suggested.isEmpty()) EmptyState(Icons.Outlined.PersonSearch, "Find people, posts, pages and groups", "Type a name, a @username, a #tag or a few words.")
                    else LazyColumn {
                        if (trending.isNotEmpty()) item {
                            SectionTitle("Trending this week", Modifier.padding(horizontal = Space.lg))
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs),
                                horizontalArrangement = Arrangement.spacedBy(Space.sm),
                                verticalArrangement = Arrangement.spacedBy(Space.sm),
                            ) {
                                trending.forEach { t ->
                                    androidx.compose.material3.AssistChip(
                                        onClick = { com.porch.app.ui.PendingLink.uri.value = android.net.Uri.Builder().scheme("porch").authority("tag").appendPath(t.tag).build() },
                                        label = { Text("#${t.tag} · ${t.people} people") },
                                    )
                                }
                            }
                        }
                        if (past.isNotEmpty()) item {
                            Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
                                SectionTitle("Recent searches", Modifier.weight(1f))
                                TextButton(onClick = { scope.launch { settings.clearSearchHistory() } }) { Text("Clear") }
                            }
                        }
                        items(past, key = { "h-$it" }) { q ->
                            ListItem(
                                headlineContent = { Text(q) },
                                leadingContent = { Icon(Icons.Outlined.History, null) },
                                trailingContent = {
                                    IconButton(onClick = { scope.launch { settings.removeSearch(q) } }) {
                                        Icon(Icons.Filled.Close, "Remove $q from recent searches", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                modifier = Modifier.animateItem().clickable { query = q },
                            )
                        }
                        // people you may know, so the empty search has somewhere to go
                        if (suggested.isNotEmpty()) item {
                            SectionTitle("People you may know", Modifier.padding(horizontal = Space.lg).padding(top = Space.md))
                        }
                        items(suggested, key = { "s-${it.id}" }) { p ->
                            ListItem(
                                headlineContent = { Text(p.displayName, maxLines = 1) },
                                supportingContent = { Text(if (p.mutualCount > 0) "${p.mutualCount} mutual friend${if (p.mutualCount == 1) "" else "s"}" else "@${p.username}", maxLines = 1) },
                                leadingContent = { com.porch.app.ui.components.Avatar(p.avatarUrl, p.displayName, 44.dp) },
                                modifier = Modifier.clickable { onOpenProfile(p.username) },
                            )
                        }
                    }
                }
                error != null && results == null -> ErrorState(error!!) { val q = query; query = ""; query = q }
                results == null -> Column { repeat(6) { NotificationSkeleton() } }
                results!!.isEmpty() -> EmptyState(Icons.Filled.Search, "No results", "Try different words or another filter.")
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    val asTag = query.trim().takeIf { it.length > 1 && it.startsWith("#") && it.none(Char::isWhitespace) }
                    if (asTag != null) item {
                        ListItem(
                            headlineContent = { Text(asTag) },
                            supportingContent = { Text("See posts with this tag") },
                            leadingContent = { Icon(Icons.Filled.Search, null) },
                            modifier = Modifier.clickable {
                                remember(query)
                                com.porch.app.ui.PendingLink.uri.value = android.net.Uri.Builder().scheme("porch").authority("tag")
                                    .appendPath(asTag.removePrefix("#").lowercase()).build()
                            },
                        )
                    }
                    items(results!!, key = { it.kind + it.id }) { r -> SearchRow(r) { open(r) } }
                    if (!end) item {
                        LaunchedEffect(results!!.size) {
                            attempt { Repo.search(query.trim(), kind, results!!.size) }
                                .onSuccess { more -> results = results!! + more.filter { m -> results!!.none { it.kind == m.kind && it.id == m.id } }; end = more.size < 20 }
                                .onFailure { end = true }
                        }
                        SmallLoading()
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchRow(r: SearchResult, onClick: () -> Unit) {
    val label = when (r.kind) { "person" -> "Person"; "page" -> "Page"; "group" -> "Group"; else -> "Post" }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            when (r.kind) {
                "post" -> Avatar(r.extraText("avatar_url"), r.title, 44.dp)
                "group" -> Avatar(r.imageUrl, r.title, 44.dp)
                else -> Avatar(r.imageUrl, r.title, 44.dp)
            }
        },
        // the kind sits on the right, so names line up on the left
        trailingContent = {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                NameBadges(r.verified, r.extra?.get("is_bot")?.jsonPrimitive?.booleanOrNull == true)
            }
        },
        supportingContent = {
            val text = when (r.kind) {
                "post" -> r.body.orEmpty()
                "group" -> "${(r.extra?.get("members")?.jsonPrimitive?.longOrNull ?: 0)} members · ${if (r.subtitle == "private") "Private" else "Public"}"
                "page" -> listOfNotNull(r.subtitle, r.extraText("category")?.takeIf { it.isNotBlank() }).joinToString(" · ")
                else -> listOfNotNull(r.subtitle, r.body?.takeIf { it.isNotBlank() }).joinToString(" · ")
            }
            if (text.isNotBlank()) Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
    )
}

/** Incoming requests, sent requests and friends. Every action goes through a database function. */
@Composable
fun FriendsScreen(onOpenProfile: (String) -> Unit, onFindPeople: () -> Unit) {
    val viewer = AppState.me?.id ?: return
    var rows by remember(viewer) { mutableStateOf<List<FriendRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    val version by AppState.version.collectAsState()

    var suggestions by remember(viewer) { mutableStateOf<List<Suggestion>?>(null) }
    val sent = remember(viewer) { mutableStateMapOf<String, String>() }

    suspend fun load() {
        attempt { Repo.friendLists() }.onSuccess { rows = it; error = null }.onFailure { error = Errors.message(it) }
        attempt { Repo.peopleSuggestions() }.onSuccess { suggestions = it }.onFailure { if (suggestions == null) suggestions = emptyList() }
        refreshing = false
    }
    LaunchedEffect(viewer, version) { load() }

    fun act(id: String, block: suspend () -> Unit) {
        if (busy[id] == true) return
        busy[id] = true
        scope.launch {
            try {
                attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }
                load(); AppState.refreshCounters()
            } finally { busy.remove(id) }
        }
    }

    val friends = rows.orEmpty().filter { it.relation == "friends" }

    Scaffold(topBar = {
        PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Friends") }, big = true, actions = {
            IconButton(onClick = onFindPeople) { Icon(Icons.Outlined.PersonAdd, "Find people") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            com.porch.app.ui.components.PillTabs(
                listOf(if (friends.isEmpty()) "Friends" else "Friends · ${friends.size}", "Suggested"), tab, { tab = it },
                badges = listOf(0, 0),
            )
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true; scope.launch { load() } }, modifier = Modifier.fillMaxSize()) {
                when {
                    tab == 1 -> SuggestionList(
                        suggestions, sent, busy,
                        onOpen = onOpenProfile, onFindPeople = onFindPeople,
                        onAdd = { s -> act(s.id) { sent[s.id] = Repo.sendFriendRequest(s.id) } },
                        onHide = { s ->
                            suggestions = suggestions?.filterNot { it.id == s.id }
                            val me = AppState.me?.active?.id ?: return@SuggestionList
                            scope.launch { attempt { Repo.hideSuggestion(me, s.id) } }
                        },
                    )
                    error != null && rows == null -> ErrorState(error!!) { scope.launch { load() } }
                    rows == null -> Column { repeat(6) { NotificationSkeleton() } }
                    else -> {
                        val list = friends
                        val active by AppState.activeNow.collectAsState()
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                            if (list.isEmpty()) item {
                                EmptyState(Icons.Outlined.Groups, "No friends yet", "Follow each other to become friends.", "Find people", onFindPeople)
                            }
                            items(list, key = { it.id }) { f ->
                                ListItem(
                                    modifier = Modifier.clickable { onOpenProfile(f.username) },
                                    leadingContent = {
                                        Box {
                                            Avatar(f.avatarUrl, f.displayName, 48.dp)
                                            active[f.id]?.let { com.porch.app.ui.components.ActiveDot(it, 14.dp, Modifier.align(Alignment.BottomEnd)) }
                                        }
                                    },
                                    headlineContent = { NameLine(f.displayName, f.verified, f.isBot) },
                                    supportingContent = {
                                        Text(if (f.since != null) "@${f.username} · friends since ${timeAgo(f.since)}" else "@${f.username}",
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },

                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Friends with Rina", "Follows you" and the like, from the database's reason. */
private fun suggestionReason(s: Suggestion): String? = when (s.reason) {
    "follows_you" -> "Follows you"
    "mutual" -> if (s.mutualCount > 1) "Friends with ${s.reasonName} and ${s.mutualCount - 1} more" else "Friends with ${s.reasonName}"
    "followed_by" -> "Followed by ${s.reasonName}"
    "new" -> "New on Porch"
    else -> null
}

@Composable
private fun SuggestionList(
    list: List<Suggestion>?,
    sent: Map<String, String>,
    busy: Map<String, Boolean>,
    onOpen: (String) -> Unit,
    onFindPeople: () -> Unit,
    onAdd: (Suggestion) -> Unit,
    onHide: (Suggestion) -> Unit,
) {
    if (list == null) { Column { repeat(6) { NotificationSkeleton() } }; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (list.isEmpty()) item {
            EmptyState(Icons.Outlined.PersonAdd, "No suggestions right now", "Search for people you know and add them.", "Find people", onFindPeople)
        } else item {
            Text("People you may know", style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))
        }
        items(list, key = { it.id }) { s ->
            Row(
                Modifier.animateItem().fillMaxWidth().clickable { onOpen(s.username) }.padding(start = Space.lg, end = Space.sm, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(s.avatarUrl, s.displayName, 64.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    NameLine(s.displayName, s.verified, false, style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp))
                    Text(suggestionReason(s) ?: "@${s.username}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(Space.sm))
                    if (sent[s.id] != null) com.porch.app.ui.components.ProfileButton(if (sent[s.id] == "requested") "Requested" else "Following", {}, Modifier.fillMaxWidth(), enabled = false)
                    else com.porch.app.ui.components.ProfileButton("Follow", { onAdd(s) }, Modifier.fillMaxWidth(), primary = true, enabled = busy[s.id] != true)
                }
                IconButton(onClick = { onHide(s) }) {
                    Icon(Icons.Filled.Close, "Remove ${s.displayName} from suggestions", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Puts likes, comments and shares on the same post, and new followers, into one row each
 * ("Rafi, Mim and 3 others liked your post"), newest first, like Facebook. Everything else
 * stays on its own row.
 */
internal fun groupNotifications(list: List<NotificationRow>): List<List<NotificationRow>> {
    val groups = LinkedHashMap<String, MutableList<NotificationRow>>()
    list.forEach { n ->
        val key = when {
            n.kind in setOf("like", "comment", "repost") && n.postId != null -> "${n.kind}:${n.postId}"
            n.kind == "follow" -> "follow"
            else -> "one:${n.id}"
        }
        groups.getOrPut(key) { mutableListOf() }.add(n)
    }
    return groups.values.toList()
}

private fun notificationText(n: NotificationRow): String = when (n.kind) {
    "like" -> when (val r = n.reaction) {
        null -> "reacted to your post"
        "like", "love" -> "loved your post"
        else -> "reacted ${com.porch.app.data.reactionEmoji(r)} to your post"
    }
    "comment" -> "commented on your post"
    "comment_reply" -> "replied to your comment"
    "message_reaction", "comment_reaction" -> {
        val emoji = n.reaction?.let { " " + com.porch.app.data.reactionEmoji(it) }.orEmpty()
        val target = if (n.kind == "message_reaction") "message" else "comment"
        "reacted$emoji to your $target"
    }
    "repost" -> "shared your post"
    "friend_request" -> "sent you a friend request"
    "friend_accept" -> "accepted your friend request"
    "mention" -> if (n.chatId != null) "mentioned you in a chat" else "mentioned you"
    "verified" -> "Your profile is now verified"
    "verify_declined" -> "Your verification request was declined. Open Settings to see why."
    "follow" -> "started following you"
    "follow_request" -> "asked to follow you"
    "follow_accept" -> "accepted your follow request"
    "relationship" -> "updated a relationship with you"
    "group_approved" -> "approved your request to join a group"
    "page_admin" -> "added you as a page admin"
    "tag" -> "tagged you in a post"
    "tag_request" -> "tagged you in a post. Show it on your profile?"
    else -> "sent you a notification"
}


@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenFriends: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val cache = AppState.notificationCache
    val activeSession by cache.session.collectAsState()
    val session = activeSession ?: return
    val profileId = session.profileId
    var rows by remember(session) { mutableStateOf(cache.rows(session)) }
    var error by remember(session) { mutableStateOf<String?>(null) }
    var refreshing by remember(session) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val version by AppState.notificationVersion.collectAsState()

    suspend fun load(manual: Boolean = false) {
        val request = cache.begin(session) ?: return
        if (manual) refreshing = true
        val result = attempt { Repo.notifications(profileId) }
        currentCoroutineContext().ensureActive()
        if (!cache.complete(request, result)) return
        refreshing = false
        val loaded = result.getOrElse {
            val message = Errors.message(it)
            error = message
            if (rows != null) AppState.toast(message)
            return
        }
        rows = loaded
        error = null

        // Only mark notifications from a successful load. Keep the current
        // grouping while showing their updated read status on the next visit.
        if (loaded.any { !it.read }) {
            val marked = attempt { Repo.markNotificationsRead(profileId) }
            if (marked.isSuccess && cache.markRead(request)) AppState.unreadNotifications.value = 0
        }
    }
    LaunchedEffect(session, version) { load() }

    Scaffold(topBar = {
        PorchTopBar(
            title = { com.porch.app.ui.components.BarTitle("Notifications") },
            navigationIcon = { com.porch.app.ui.components.BackButton(onBack) },
            actions = {
                if (!rows.isNullOrEmpty()) TextButton(onClick = {
                    scope.launch {
                        if (!cache.isActive(session)) return@launch
                        attempt { Repo.clearNotifications(profileId) }
                            .onSuccess {
                                if (cache.update(session) { emptyList() }) {
                                    rows = emptyList()
                                    refreshing = false
                                }
                            }
                            .onFailure { if (cache.isActive(session)) AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Clear all") }
            },
        )
    }) { pad ->
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { load(manual = true) } }, modifier = Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && rows == null -> ErrorState(error!!) { scope.launch { load() } }
                rows == null -> Column { repeat(6) { NotificationSkeleton() } }
                rows!!.isEmpty() -> EmptyState(Icons.Outlined.Notifications, "You're all caught up", "Likes, comments, mentions and friend requests show up here.")
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xl)) {
                    val (fresh, older) = rows!!.partition { !it.read }
                    listOf("New" to fresh, "Earlier" to older).forEach { (label, list) ->
                        if (list.isNotEmpty()) item(key = "h-$label") {
                            Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.lg, bottom = Space.xs))
                        }
                        items(groupNotifications(list), key = { it.first().id }) { group ->
                            val n = group.first()
                            NotificationItem(
                                n, Modifier.animateItem(), others = group.drop(1),
                                onClick = {
                                    val system = n.kind == "verified" || n.kind == "verify_declined"
                                    when {
                                        n.chatId != null -> onOpenChat(n.chatId)
                                        n.postId != null -> onOpenPost(n.postId)
                                        n.kind == "friend_request" -> onOpenFriends()
                                        system -> onOpenSettings()
                                        n.actor != null -> onOpenProfile(n.actor.username)
                                    }
                                },
                                onOpenActor = { n.actor?.let { onOpenProfile(it.username) } },
                                onTag = { keep ->
                                    scope.launch {
                                        if (!cache.isActive(session)) return@launch
                                        attempt {
                                            Repo.respondTag(n.postId!!, keep)
                                            if (!keep) Repo.deleteNotification(n.id)
                                        }
                                            .onSuccess {
                                                if (cache.isActive(session)) {
                                                    AppState.toast(if (keep) "It now shows on your profile" else "Tag removed")
                                                    load()
                                                }
                                            }
                                            .onFailure { if (cache.isActive(session)) AppState.toast(Errors.message(it)) }
                                    }
                                },
                                onFollowRequest = { accept ->
                                    scope.launch {
                                        if (!cache.isActive(session)) return@launch
                                        attempt { Repo.respondFollowRequest(profileId, n.actor!!.id, accept) }
                                            .onSuccess {
                                                if (cache.update(session) { list -> list.filter { it.id != n.id } }) {
                                                    rows = rows?.filter { it.id != n.id }
                                                    refreshing = false
                                                }
                                            }
                                            .onFailure { if (cache.isActive(session)) AppState.toast(Errors.message(it)) }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One notification: their photo with a small coloured sign, "Name did this. 2h", and a dot when new. */
@Composable
fun NotificationItem(n: NotificationRow, modifier: Modifier, onClick: () -> Unit, onOpenActor: () -> Unit, onTag: (Boolean) -> Unit, onFollowRequest: (Boolean) -> Unit = {}, others: List<NotificationRow> = emptyList()) {
    if (n.kind == "broadcast" && n.broadcast != null) return BroadcastItem(n, n.broadcast, modifier)
    if (n.kind == "notice" && n.notice != null) return BroadcastItem(n, n.notice, modifier)
    // grouped: "Rafi, Mim and 3 others" (each person once)
    val people = (listOf(n) + others).mapNotNull { it.actor }.distinctBy { it.id }
    val actorName = when {
        people.size <= 1 -> n.actor?.displayName ?: "Someone"
        people.size == 2 -> "${people[0].displayName} and ${people[1].displayName}"
        people.size == 3 -> "${people[0].displayName}, ${people[1].displayName} and ${people[2].displayName}"
        else -> "${people[0].displayName}, ${people[1].displayName} and ${people.size - 2} others"
    }
    val text = if (others.isNotEmpty() && n.kind == "like" && (listOf(n) + others).map { it.reaction }.distinct().size > 1) "reacted to your post"
        else notificationText(n)
    val second = people.getOrNull(1)
    val system = n.kind == "verified" || n.kind == "verify_declined"
    val (sign, signColor) = notificationSign(n.kind)
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box {
            if (second != null) {
                // two overlapping photos for a group
                Box(Modifier.size(48.dp)) {
                    Box(Modifier.align(Alignment.TopEnd)) { Avatar(second.avatarUrl, second.displayName, 34.dp) }
                    Box(Modifier.align(Alignment.BottomStart).background(MaterialTheme.colorScheme.background, CircleShape).padding(2.dp)) {
                        Avatar(n.actor?.avatarUrl, n.actor?.displayName ?: "?", 34.dp)
                    }
                }
            } else
            Box(Modifier.clip(CircleShape).then(if (n.actor != null) Modifier.clickable(onClickLabel = "Open profile of $actorName", onClick = onOpenActor) else Modifier)) { Avatar(n.actor?.avatarUrl, actorName, 48.dp) }
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(22.dp)
                    .background(MaterialTheme.colorScheme.background, CircleShape).padding(2.dp)
                    .background(signColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(sign, null, Modifier.size(11.dp), tint = Color.White) }
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    if (!system) {
                        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) { append(actorName) }
                        append(" ")
                    }
                    append(text)
                    withStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("  " + timeAgo(n.createdAt)) }
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            n.post?.body?.takeIf { it.isNotBlank() }?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
            // Tags: show it on your profile, or take your name off the post.
            if ((n.kind == "tag" || n.kind == "tag_request") && n.postId != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.padding(top = Space.sm)) {
                    if (n.kind == "tag_request") com.porch.app.ui.components.ProfileButton("Show on profile", { onTag(true) }, primary = true)
                    com.porch.app.ui.components.ProfileButton("Remove tag", { onTag(false) })
                }
            }
            // Someone asked to follow your private profile.
            if (n.kind == "follow_request" && n.actor != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.padding(top = Space.sm)) {
                    com.porch.app.ui.components.ProfileButton("Accept", { onFollowRequest(true) }, primary = true)
                    com.porch.app.ui.components.ProfileButton("Decline", { onFollowRequest(false) })
                }
            }
            // Someone named you as their partner: confirm it (shows on both profiles) or not.
            if (n.kind == "relationship" && n.actor != null) PartnerAsk(n.actor.id)
        }
        if (!n.read) Box(Modifier.padding(start = Space.sm, top = 18.dp).size(8.dp).background(com.porch.app.ui.theme.UnreadBlue, CircleShape))
    }
}

@Composable
private fun PartnerAsk(fromId: String) {
    val me = AppState.me ?: return
    var request by remember(fromId) { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(fromId) { request = runCatching { Repo.partnerAskFrom(fromId, me.id) }.getOrNull() }
    val id = request ?: return
    fun answer(yes: Boolean) {
        request = null
        scope.launch {
            attempt { Repo.answerPartnerAsk(id, yes) }
                .onSuccess { AppState.toast(if (yes) "Confirmed. It shows on both profiles." else "Declined"); AppState.bump() }
                .onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.padding(top = Space.sm)) {
        com.porch.app.ui.components.ProfileButton("Confirm", { answer(true) }, primary = true)
        com.porch.app.ui.components.ProfileButton("Decline", { answer(false) })
    }
}

/** A message from the Porch team to everyone: the Porch logo, a title and the whole message. */
@Composable
private fun BroadcastItem(n: NotificationRow, b: com.porch.app.data.BroadcastSnippet, modifier: Modifier) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val link = b.link?.takeIf { it.startsWith("https://") }
    Row(
        modifier.fillMaxWidth()
            .then(if (link != null) Modifier.clickable { runCatching { uri.openUri(link) } } else Modifier)
            .padding(horizontal = Space.lg, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.porch.app.R.drawable.ic_porch_logo), null, Modifier.size(48.dp))
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                Text("  From Porch", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(b.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
            if (link != null) Text("Open link", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            Text(timeAgo(n.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        if (!n.read) Box(Modifier.padding(start = Space.sm, top = 18.dp).size(8.dp).background(com.porch.app.ui.theme.UnreadBlue, CircleShape))
    }
}

/** The small sign on a notification's photo, and its colour. */
private fun notificationSign(kind: String): Pair<ImageVector, Color> = when (kind) {
    "like" -> Icons.Filled.Favorite to Color(0xFFFF3040)
    "comment", "comment_reply" -> Icons.Filled.ChatBubble to Color(0xFF0A84FF)
    "message_reaction", "comment_reaction" -> Icons.Filled.Favorite to Color(0xFFFF3040)
    "repost" -> Icons.Filled.Repeat to Color(0xFF00BA7C)
    "friend_request", "friend_accept", "follow", "follow_accept" -> Icons.Filled.PersonAdd to Color(0xFF7C4DFF)
    "follow_request" -> Icons.Filled.Lock to Color(0xFF7C4DFF)
    "mention" -> Icons.Filled.AlternateEmail to Color(0xFF0A84FF)
    "verified", "verify_declined" -> Icons.Filled.Verified to Color(0xFF1D9BF0)
    "group_approved" -> Icons.Filled.Groups to Color(0xFFE2683A)
    "tag", "tag_request" -> Icons.Filled.Sell to Color(0xFFE2683A)
    else -> Icons.Filled.Notifications to Color(0xFF6B6B70)
}


@Composable
private fun NotificationSkeleton() {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).shimmer())
        Spacer(Modifier.width(Space.md))
        Column {
            Box(Modifier.size(220.dp, 12.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).shimmer())
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(140.dp, 10.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).shimmer())
        }
    }
}
