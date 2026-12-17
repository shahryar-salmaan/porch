package com.porch.app.ui.people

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
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FriendRow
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

private fun SearchResult.extraText(key: String) = extra?.get(key)?.jsonPrimitive?.contentOrNull

private val searchKinds = listOf("all" to "All", "posts" to "Posts", "people" to "People", "pages" to "Pages", "groups" to "Groups")

/** One search box for posts, people, pages and groups. The database decides what you may see. */
@Composable
fun SearchScreen(onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onOpenGroup: (String) -> Unit) {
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

    Scaffold(topBar = { TopAppBar(title = { Text("Search") }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it.take(80) },
                placeholder = { Text("Search Porch") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { remember(query) }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm),
            )
            LazyRow(contentPadding = PaddingValues(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                items(searchKinds) { (k, label) -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(label) }) }
            }
            when {
                query.isBlank() -> {
                    val past = history?.searchHistory.orEmpty()
                    if (past.isEmpty()) EmptyState(Icons.Outlined.PersonSearch, "Find people, posts, pages and groups", "Type a name, a @username or a few words.")
                    else LazyColumn {
                        item {
                            Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
                                SectionTitle("Recent searches", Modifier.weight(1f))
                                TextButton(onClick = { scope.launch { settings.clearSearchHistory() } }) { Text("Clear") }
                            }
                        }
                        items(past) { q ->
                            ListItem(
                                headlineContent = { Text(q) },
                                leadingContent = { Icon(Icons.Outlined.History, null) },
                                modifier = Modifier.clickable { query = q },
                            )
                        }
                    }
                }
                error != null && results == null -> ErrorState(error!!) { val q = query; query = ""; query = q }
                results == null -> Loading()
                results!!.isEmpty() -> EmptyState(Icons.Filled.Search, "No results", "Try different words or another filter.")
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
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
            if (loading && results != null) SmallLoading()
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
                Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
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
            Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
    )
}

/** Incoming requests, sent requests and friends. Every action goes through a database function. */
@Composable
fun FriendsScreen(onOpenProfile: (String) -> Unit, onFindPeople: () -> Unit) {
    var rows by remember { mutableStateOf<List<FriendRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    val version by AppState.version.collectAsState()

    suspend fun load() {
        attempt { Repo.friendLists() }.onSuccess { rows = it; error = null }.onFailure { error = Errors.message(it) }
        refreshing = false
    }
    LaunchedEffect(version) { load() }

    fun act(id: String, block: suspend () -> Unit) {
        if (busy[id] == true) return
        busy[id] = true
        scope.launch {
            attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }
            load(); AppState.refreshCounters()
            busy.remove(id)
        }
    }

    val incoming = rows.orEmpty().filter { it.relation == "incoming" }
    val outgoing = rows.orEmpty().filter { it.relation == "outgoing" }
    val friends = rows.orEmpty().filter { it.relation == "friends" }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Friends") }, actions = {
            IconButton(onClick = onFindPeople) { Icon(Icons.Outlined.PersonAdd, "Find people") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            SecondaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = {
                    BadgedBox(badge = { if (incoming.isNotEmpty()) Badge { Text("${incoming.size}") } }) { Text("Requests") }
                })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Friends (${friends.size})") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Sent") })
            }
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true; scope.launch { load() } }, modifier = Modifier.fillMaxSize()) {
                when {
                    error != null && rows == null -> ErrorState(error!!) { scope.launch { load() } }
                    rows == null -> Loading()
                    else -> {
                        val list = when (tab) { 0 -> incoming; 1 -> friends; else -> outgoing }
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                            if (list.isEmpty()) item {
                                when (tab) {
                                    0 -> EmptyState(Icons.Outlined.PersonAdd, "No friend requests", "When someone asks to be your friend, it shows up here.")
                                    1 -> EmptyState(Icons.Outlined.Groups, "No friends yet", "Search for people you know and add them.", "Find people", onFindPeople)
                                    else -> EmptyState(Icons.Outlined.PersonAdd, "No sent requests", "Requests you send and that are still waiting show here.")
                                }
                            }
                            items(list, key = { it.id }) { f ->
                                val isBusy = busy[f.id] == true
                                ListItem(
                                    modifier = Modifier.clickable { onOpenProfile(f.username) },
                                    leadingContent = { Avatar(f.avatarUrl, f.displayName, 48.dp) },
                                    headlineContent = { NameLine(f.displayName, f.verified, f.isBot) },
                                    supportingContent = {
                                        Text(if (tab == 1 && f.since != null) "@${f.username} · friends since ${timeAgo(f.since)}" else "@${f.username}",
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                                            when (f.relation) {
                                                "incoming" -> {
                                                    PillButton("Accept", { act(f.id) { Repo.respondFriendRequest(f.id, true) } }, primary = true, enabled = !isBusy)
                                                    PillButton("Decline", { act(f.id) { Repo.respondFriendRequest(f.id, false) } }, primary = false, enabled = !isBusy)
                                                }
                                                "outgoing" -> PillButton("Cancel", { act(f.id) { Repo.removeFriend(f.id) } }, primary = false, enabled = !isBusy)
                                                else -> Unit
                                            }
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
}

private fun notificationText(n: NotificationRow): String = when (n.kind) {
    "like" -> "liked your post"
    "comment" -> "commented on your post"
    "repost" -> "shared your post"
    "friend_request" -> "sent you a friend request"
    "friend_accept" -> "accepted your friend request"
    "mention" -> if (n.chatId != null) "mentioned you in a chat" else "mentioned you"
    "verified" -> "Your profile is now verified"
    "verify_declined" -> "Your verification request was declined. Open Settings to see why."
    "follow" -> "started following you"
    "relationship" -> "updated a relationship with you"
    "group_approved" -> "approved your request to join a group"
    "page_admin" -> "added you as a page admin"
    "tag" -> "tagged you in a post"
    "tag_request" -> "tagged you in a post. Show it on your profile?"
    else -> "sent you a notification"
}

private fun notificationIcon(kind: String): ImageVector = when (kind) {
    "like" -> Icons.Outlined.Favorite
    "comment" -> Icons.Outlined.ChatBubbleOutline
    "repost" -> Icons.Outlined.Repeat
    "friend_request", "friend_accept", "follow" -> Icons.Outlined.PersonAdd
    "mention" -> Icons.Outlined.AlternateEmail
    "verified", "verify_declined" -> Icons.Outlined.Verified
    "group_approved" -> Icons.Outlined.Groups
    "tag", "tag_request" -> Icons.Outlined.Sell
    else -> Icons.Outlined.Notifications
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
    val me = AppState.me ?: return
    var rows by remember { mutableStateOf<List<NotificationRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val version by AppState.version.collectAsState()

    suspend fun load() {
        attempt { Repo.notifications(me.id) }.onSuccess { rows = it; error = null }.onFailure { error = Errors.message(it) }
        refreshing = false
        // Seeing the list marks everything as read.
        if (rows.orEmpty().any { !it.read }) {
            attempt { Repo.markNotificationsRead(me.id) }
            AppState.unreadNotifications.value = 0
        }
    }
    LaunchedEffect(version) { load() }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Notifications") },
            navigationIcon = { com.porch.app.ui.components.BackButton(onBack) },
            actions = {
                if (!rows.isNullOrEmpty()) TextButton(onClick = {
                    scope.launch { attempt { Repo.clearNotifications(me.id) }.onSuccess { rows = emptyList() }.onFailure { AppState.toast(Errors.message(it)) } }
                }) { Text("Clear all") }
            },
        )
    }) { pad ->
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true; scope.launch { load() } }, modifier = Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && rows == null -> ErrorState(error!!) { scope.launch { load() } }
                rows == null -> Loading()
                rows!!.isEmpty() -> EmptyState(Icons.Outlined.Notifications, "You're all caught up", "Likes, comments, mentions and friend requests show up here.")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(rows!!, key = { it.id }) { n ->
                        val actorName = n.actor?.displayName ?: "Someone"
                        val system = n.kind == "verified" || n.kind == "verify_declined"
                        ListItem(
                            colors = ListItemDefaults.colors(
                                containerColor = if (n.read) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier.clickable {
                                when {
                                    n.chatId != null -> onOpenChat(n.chatId)
                                    n.postId != null -> onOpenPost(n.postId)
                                    n.kind == "friend_request" -> onOpenFriends()
                                    system -> onOpenSettings()
                                    n.actor != null -> onOpenProfile(n.actor.username)
                                }
                            },
                            leadingContent = {
                                BadgedBox(badge = {
                                    Icon(notificationIcon(n.kind), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                }) { Avatar(n.actor?.avatarUrl, actorName, 44.dp) }
                            },
                            headlineContent = {
                                Text(if (system) notificationText(n) else "$actorName ${notificationText(n)}", maxLines = 3)
                            },
                            supportingContent = {
                                Column {
                                    n.post?.body?.takeIf { it.isNotBlank() }?.let {
                                        Text("“$it”", maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(timeAgo(n.createdAt), style = MaterialTheme.typography.labelSmall)
                                    // Tags: show it on your profile, or take your name off the post.
                                    if ((n.kind == "tag" || n.kind == "tag_request") && n.postId != null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.padding(top = Space.xs)) {
                                            if (n.kind == "tag_request") Button(onClick = {
                                                scope.launch {
                                                    attempt { Repo.respondTag(n.postId, true) }
                                                        .onSuccess { AppState.toast("It now shows on your profile"); load() }
                                                        .onFailure { AppState.toast(Errors.message(it)) }
                                                }
                                            }) { Text("Show on profile") }
                                            OutlinedButton(onClick = {
                                                scope.launch {
                                                    attempt { Repo.respondTag(n.postId, false); Repo.deleteNotification(n.id) }
                                                        .onSuccess { AppState.toast("Tag removed"); load() }
                                                        .onFailure { AppState.toast(Errors.message(it)) }
                                                }
                                            }) { Text("Remove tag") }
                                        }
                                    }
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

