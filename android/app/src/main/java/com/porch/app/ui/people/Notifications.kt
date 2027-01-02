package com.porch.app.ui.people

import com.porch.app.ui.components.PorchIcons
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
import androidx.compose.material.icons.outlined.Sell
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.NotificationRow
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.pictureTap
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import androidx.compose.foundation.combinedClickable

/**
 * Puts likes, comments and shares on the same post, and new followers, into one row each
 * ("Rafi, Mim and 3 others liked your post"), newest first, like Facebook. Everything else
 * stays on its own row.
 */
internal fun groupNotifications(list: List<NotificationRow>): List<List<NotificationRow>> {
    val groups = LinkedHashMap<String, MutableList<NotificationRow>>()
    list.forEach { n ->
        val key = when {
            n.kind in setOf("like", "comment", "comment_reply", "repost") && n.postId != null -> "${n.kind}:${n.postId}"
            n.kind == "story_reaction" && n.storyId != null && !n.isSuperHeart -> "story:${n.storyId}"
            n.kind == "follow" -> "follow"
            else -> "one:${n.id}"
        }
        groups.getOrPut(key) { mutableListOf() }.add(n)
    }
    return groups.values.toList()
}

/** A super heart always has a row of its own. */
internal val NotificationRow.isSuperHeart get() = kind == "story_reaction" && reaction == com.porch.app.ui.home.SUPER_HEART

/** The filters at the top of the page, and what each one shows. */
internal enum class NotificationFilter(val label: String, val kinds: Set<String>?) {
    All("All", null),
    Comments("Comments", setOf("comment", "comment_reply")),
    Mentions("Mentions and tags", setOf("mention", "tag", "tag_request")),
    Reactions("Reactions", setOf("like", "repost", "message_reaction", "comment_reaction", "story_reaction")),
    People("Friends and followers", setOf("friend_request", "friend_accept", "follow", "follow_request", "follow_accept", "relationship")),
}

/** Sorts a list into New, Today, Yesterday, This week and Earlier. Empty parts are left out. */
internal fun notificationSections(
    list: List<NotificationRow>, now: java.time.Instant = java.time.Instant.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
): List<Pair<String, List<NotificationRow>>> {
    val today = now.atZone(zone).toLocalDate()
    val names = listOf("New", "Today", "Yesterday", "This week", "Earlier")
    val sorted = list.groupBy { n ->
        val day = runCatching { java.time.OffsetDateTime.parse(n.createdAt).atZoneSameInstant(zone).toLocalDate() }.getOrNull()
        when {
            !n.read -> "New"
            day == null -> "Earlier"
            !day.isBefore(today) -> "Today"
            day == today.minusDays(1) -> "Yesterday"
            day.isAfter(today.minusDays(7)) -> "This week"
            else -> "Earlier"
        }
    }
    return names.mapNotNull { name -> sorted[name]?.let { name to it } }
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
    "story_reaction" -> when (val r = n.reaction) {
        com.porch.app.ui.home.SUPER_HEART -> "super hearted your story"
        "❤️" -> "liked your story"
        null -> "reacted to your story"
        else -> "reacted $r to your story"
    }
    "repost" -> "shared your post"
    "friend_request" -> "sent you a friend request"
    "friend_accept" -> "accepted your friend request"
    "mention" -> if (n.chatId != null) "mentioned you in a chat" else "mentioned you"
    "verified" -> "Your verification was approved. " + (com.porch.app.data.AppState.me?.active?.verified?.let { "Your profile now shows: ${com.porch.app.ui.components.verifiedWords(it)}." } ?: "Your tick now shows beside your name.")
    "verify_declined" -> "Your verification request was declined. Open Settings to see why."
    "follow" -> "started following you"
    "follow_request" -> "asked to follow you"
    "follow_accept" -> "accepted your follow request"
    "relationship" -> "updated a relationship with you"
    "group_approved" -> "approved your request to join a group"
    "page_admin" -> "added you as a page admin"
    "team_invite" -> "says you're on its team. Show its logo beside your name?"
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
    onOpenCoins: () -> Unit = {}, onOpenVerification: () -> Unit = onOpenSettings,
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
    // Your story somebody reacted to, while it is still there; afterwards the people.
    var story by remember(session) { mutableStateOf<Pair<com.porch.app.data.StoryGroup, Long>?>(null) }
    var openingStory by remember(session) { mutableStateOf(false) }
    fun openStory(id: Long, gone: () -> Unit) {
        if (openingStory) return
        openingStory = true
        scope.launch {
            attempt { Repo.storyFromReply(profileId, id) }.onSuccess { if (it != null) story = it else gone() }.onFailure { AppState.toast(Errors.message(it)) }
            openingStory = false
        }
    }
    story?.let { (g, id) -> com.porch.app.ui.home.StoryViewer(listOf(g), 0, onOpenProfile, onClose = { story = null }, startStory = id) }

    var menu by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(NotificationFilter.All) }
    var allRequests by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf<List<NotificationRow>?>(null) }
    var everyone by remember { mutableStateOf<List<NotificationRow>?>(null) }   // the people of a grouped row
    // People who started following you and whom you can follow back.
    var back by remember(profileId) { mutableStateOf<Set<String>>(emptySet()) }
    val newFollowers = rows.orEmpty().filter { it.kind == "follow" }.mapNotNull { it.actor?.id }.toSet()
    LaunchedEffect(profileId, newFollowers) { attempt { Repo.followOffers(profileId, newFollowers).second }.onSuccess { back = it } }
    val canFollowBack = back.filterTo(HashSet()) { com.porch.app.data.Followed.of(it) == null }   // (you may have done it on their profile)
    fun followBack(who: com.porch.app.data.MiniProfile) {
        back = back - who.id
        scope.launch {
            attempt { Repo.setFollowing(profileId, who.id, true) }
                .onSuccess { AppState.toast("You followed ${who.displayName} back") }
                .onFailure { back = back + who.id; AppState.toast(Errors.message(it)) }
        }
    }

    /** Takes these off the list at once; they come back if the server says no. */
    fun remove(ids: Set<Long>, work: suspend () -> Unit) {
        val before = rows
        if (!cache.update(session) { list -> list.filter { it.id !in ids } }) return
        rows = rows?.filter { it.id !in ids }
        refreshing = false
        scope.launch {
            attempt { work() }.onFailure {
                if (!cache.isActive(session)) return@onFailure
                AppState.toast(Errors.message(it))
                if (before != null && cache.update(session) { before }) rows = before
            }
        }
    }
    /** A heart on the comment, shown at once and put back if the server says no. */
    val hearting = remember(session) { HashSet<Long>() }
    fun heart(n: NotificationRow) {
        val said = n.said ?: return
        if (!hearting.add(said.id)) return
        fun show(mine: String?) {
            val change = { list: List<NotificationRow> -> list.map { if (it.said?.id == said.id) it.copy(said = it.said.copy(mine = mine)) else it } }
            if (cache.update(session, change)) rows = rows?.let(change)
            refreshing = false
        }
        val next = if (said.mine == null) "love" else null
        show(next)
        scope.launch {
            attempt { Repo.setCommentReaction(said.id, profileId, next) }.onFailure { show(said.mine); AppState.toast(Errors.message(it)) }
            hearting.remove(said.id)
        }
    }
    if (clearing) com.porch.app.ui.components.ConfirmDialog("Clear all notifications?", "They leave this list for good. Your posts, friends and chats stay as they are.", "Clear all", danger = true,
        onConfirm = {
            clearing = false
            remove(rows.orEmpty().map { it.id }.toSet()) { Repo.clearNotifications(profileId) }
        }, onDismiss = { clearing = false })
    picked?.let { group ->
        val many = peopleOf(group).size > 1
        NotificationMenu(group.first(), many, onDismiss = { picked = null },
            onProfile = group.first().actor?.let { a -> { picked = null; if (many) everyone = group else onOpenProfile(a.username) } },
            onRemove = { picked = null; remove(group.map { it.id }.toSet()) { group.forEach { Repo.deleteNotification(it.id) } } })
    }

    everyone?.let { group ->
        PeopleSheet(group, canFollowBack, onDismiss = { everyone = null }, onOpen = { everyone = null; onOpenProfile(it) }, onFollowBack = ::followBack,
            onOpenPost = group.first().postId?.let { id -> { everyone = null; onOpenPost(id) } })
    }

    Scaffold(topBar = {
        PorchTopBar(
            title = { com.porch.app.ui.components.BarTitle("Notifications") },
            navigationIcon = { com.porch.app.ui.components.BackButton(onBack) },
            actions = {
                IconButton(onClick = onOpenSettings) { Icon(PorchIcons.Settings, "Notification settings", Modifier.size(22.dp)) }
                if (!rows.isNullOrEmpty()) Box {
                    IconButton(onClick = { menu = true }) { Icon(PorchIcons.More, "More", Modifier.size(22.dp)) }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Clear all") }, leadingIcon = { Icon(PorchIcons.Trash, null, Modifier.size(20.dp)) },
                            onClick = { menu = false; clearing = true })
                    }
                }
            },
        )
    }) { pad ->
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { load(manual = true) } }, modifier = Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && rows == null -> ErrorState(error!!) { scope.launch { load() } }
                rows == null -> Column { repeat(6) { NotificationSkeleton() } }
                rows!!.isEmpty() -> EmptyState(PorchIcons.Bell, "You're all caught up", "Likes, comments, mentions and friend requests show up here.")
                else -> {
                    val asks = rows!!.filter { it.kind == "follow_request" && it.actor != null }.distinctBy { it.actor!!.id }
                    val shown = rows!!.filter { it.kind != "follow_request" && (filter.kinds == null || it.kind in filter.kinds!!) }
                    val showAsks = asks.isNotEmpty() && (filter == NotificationFilter.All || filter == NotificationFilter.People)
                    fun answer(n: NotificationRow, accept: Boolean) {
                        val same = rows!!.filter { it.kind == "follow_request" && it.actor?.id == n.actor!!.id }.map { it.id }.toSet()
                        remove(same) { Repo.respondFollowRequest(profileId, n.actor!!.id, accept) }
                    }
                    // The filters stay above the list, and each filter has a list of its own: with one list for all,
                    // the old rows were still fading out over the new ones.
                    Column(Modifier.fillMaxSize()) {
                    com.porch.app.ui.components.PillTabs(NotificationFilter.entries.map { it.label }, filter.ordinal, { filter = NotificationFilter.entries[it] })
                    androidx.compose.runtime.key(filter) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xl)) {
                        if (showAsks) {
                            item(key = "asks") {
                                Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Follow requests", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                    Text("  ${asks.size}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                    if (asks.size > ASKS_SHOWN) TextButton(onClick = { allRequests = !allRequests }) { Text(if (allRequests) "Show less" else "See all") }
                                    else Spacer(Modifier.height(48.dp))
                                }
                            }
                            items(if (allRequests) asks else asks.take(ASKS_SHOWN), key = { "ask-${it.id}" }) { n ->
                                FollowAsk(n, Modifier.animateItem(), onOpen = { onOpenProfile(n.actor!!.username) }, onAnswer = { answer(n, it) })
                            }
                        }
                        if (shown.isEmpty() && !showAsks) item(key = "none") {
                            Text("Nothing here yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(Space.xxl))
                        }
                        notificationSections(shown).forEach { (label, list) ->
                            item(key = "h-$label") {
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
                                            n.postId != null -> { n.said?.let { CommentToShow.ask(n.postId, it.id) }; onOpenPost(n.postId) }
                                            n.kind == "friend_request" -> onOpenFriends()
                                            system -> onOpenVerification()
                                            n.notice?.coins() != null -> onOpenCoins()
                                            n.kind == "story_reaction" && n.storyId != null -> openStory(n.storyId) { if (peopleOf(group).size > 1) everyone = group else n.actor?.let { onOpenProfile(it.username) } }
                                            peopleOf(group).size > 1 -> everyone = group
                                            n.actor != null -> onOpenProfile(n.actor.username)
                                        }
                                    },
                                    onLongClick = { picked = group },
                                    onHeart = if (n.said == null || com.porch.app.data.ViewAs.on) null else ({ heart(n) }),
                                    onReply = n.said?.let { s -> { CommentToShow.ask(n.postId!!, s.id, write = true); onOpenPost(n.postId) } },
                                    onFollowBack = n.actor?.takeIf { n.kind == "follow" && it.id in canFollowBack && group.all { g -> g.actor?.id == it.id } }?.let { who -> { followBack(who) } },
                                    onOpenActor = { n.actor?.let { onOpenProfile(it.username) } },
                                    onOpenPerson = { onOpenProfile(it.username) }, onPeople = { everyone = group },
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
                                )
                            }
                        }
                    }
                    }
                    }
                }
            }
        }
    }
}

private const val ASKS_SHOWN = 2

/** Someone who asked to follow your private profile, with the two answers beside the name. */
@Composable
internal fun FollowAsk(n: NotificationRow, modifier: Modifier = Modifier, onOpen: () -> Unit, onAnswer: (Boolean) -> Unit) {
    val a = n.actor ?: return
    Row(modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Space.lg, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(a.avatarUrl, a.displayName, 48.dp, id = a.id)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(a.displayName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${a.username} · ${timeAgo(n.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.sm))
        com.porch.app.ui.components.ProfileButton("Accept", { onAnswer(true) }, primary = true)
        IconButton(onClick = { onAnswer(false) }) {
            Icon(PorchIcons.Close, "Decline ${a.displayName}", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Press and hold a notification: open the person, or take it off the list. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun NotificationMenu(n: NotificationRow, many: Boolean, onDismiss: () -> Unit, onProfile: (() -> Unit)?, onRemove: () -> Unit) {
    com.porch.app.ui.components.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        @Composable
        fun line(icon: ImageVector, text: String, onClick: () -> Unit) = Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.xl, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp)); Spacer(Modifier.width(Space.lg)); Text(text, style = MaterialTheme.typography.bodyLarge)
        }
        if (onProfile != null && n.kind != "verified" && n.kind != "verify_declined") line(if (many) PorchIcons.People else PorchIcons.Person, if (many) "See everyone" else "Open ${n.actor?.displayName ?: "profile"}", onProfile)
        line(PorchIcons.Trash, "Remove this notification", onRemove)
        Spacer(Modifier.height(Space.xl))
    }
}

/** Everyone in a row, each person once, the newest first. */
internal fun peopleOf(group: List<NotificationRow>) = group.mapNotNull { it.actor }.distinctBy { it.id }

/** The people behind "Sam, Dip and 5 others": tap one to open their profile. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PeopleSheet(group: List<NotificationRow>, back: Set<String>, onDismiss: () -> Unit, onOpen: (String) -> Unit, onFollowBack: (com.porch.app.data.MiniProfile) -> Unit, onOpenPost: (() -> Unit)?) =
    com.porch.app.ui.components.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) { PeopleOfRow(group, back, onOpen, onFollowBack, onOpenPost) }

@Composable
internal fun PeopleOfRow(group: List<NotificationRow>, back: Set<String>, onOpen: (String) -> Unit, onFollowBack: (com.porch.app.data.MiniProfile) -> Unit, onOpenPost: (() -> Unit)?) {
    val first = group.first()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val title = when (first.kind) {
        "follow" -> "New followers"; "like" -> "Reacted to your post"; "comment" -> "Commented on your post"
        "comment_reply" -> "Replied to your comments"; "repost" -> "Shared your post"; "story_reaction" -> "Reacted to your story"; else -> "People"
    }
    Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = Space.md).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            first.post?.body?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (onOpenPost != null) TextButton(onClick = onOpenPost) { Text("Open post") }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = Space.xl)) {
        items(group.filter { it.actor != null }.distinctBy { it.actor!!.id }, key = { it.id }) { n ->
            val a = n.actor!!
            Row(Modifier.fillMaxWidth().clickable { onOpen(a.username) }.heightIn(min = 64.dp).padding(horizontal = Space.xl, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(a.avatarUrl, a.displayName, 46.dp, id = a.id)
                Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
                    Text(a.displayName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${a.username} · ${timeAgo(n.createdAt)}", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (n.kind == "like" && n.reaction != null) Text(com.porch.app.data.reactionEmoji(n.reaction), style = MaterialTheme.typography.titleLarge)
                if (n.kind == "follow" && a.id in back) com.porch.app.ui.components.ProfileButton("Follow back", { onFollowBack(a) }, primary = true)
            }
        }
    }
}

/** One notification: their photo with a small coloured sign, "Name did this. 2h", and a dot when new. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun NotificationItem(n: NotificationRow, modifier: Modifier, onClick: () -> Unit, onOpenActor: () -> Unit, onTag: (Boolean) -> Unit,
    onLongClick: () -> Unit = {}, others: List<NotificationRow> = emptyList(), onFollowBack: (() -> Unit)? = null,
    onOpenPerson: (com.porch.app.data.MiniProfile) -> Unit = { onOpenActor() }, onPeople: () -> Unit = onClick,
    onHeart: (() -> Unit)? = null, onReply: (() -> Unit)? = null) {
    if (n.kind == "broadcast" && n.broadcast != null) return BroadcastItem(n, n.broadcast, modifier)
    n.notice?.coins()?.let { if (n.kind == "notice") return CoinItem(n, it, modifier, onClick, onOpenActor, onLongClick) }
    if (n.kind == "notice" && n.notice != null) return BroadcastItem(n, n.notice, modifier)
    // grouped: "Rafi, Mim and 3 others" (each person once)
    val people = peopleOf(listOf(n) + others)
    val actorName = people.firstOrNull()?.displayName ?: "Someone"
    val text = if (others.isNotEmpty() && n.kind == "like" && (listOf(n) + others).map { it.reaction }.distinct().size > 1) "reacted to your post"
        else if (others.isNotEmpty() && n.kind == "story_reaction" && (listOf(n) + others).map { it.reaction }.distinct().size > 1) "reacted to your story"
        else notificationText(n)
    val second = people.getOrNull(1)
    val system = n.kind == "verified" || n.kind == "verify_declined"
    val (sign, signColor) = notificationSign(n.kind)
    Row(
        modifier.fillMaxWidth()
            .background(if (n.read) Color.Transparent else com.porch.app.ui.theme.UnreadBlue.copy(alpha = 0.08f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "More")
            .padding(horizontal = Space.lg, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box {
            if (second != null) {
                // two overlapping photos for a group
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "See everyone", onClick = onPeople)) {
                    Box(Modifier.align(Alignment.TopEnd)) { Avatar(second.avatarUrl, second.displayName, 34.dp, id = second.id) }
                    Box(Modifier.align(Alignment.BottomStart).background(MaterialTheme.colorScheme.background, CircleShape).padding(2.dp)) {
                        Avatar(n.actor?.avatarUrl, n.actor?.displayName ?: "?", 34.dp)
                    }
                }
            } else if (system) {
                // the answer comes from Porch: never show who in the team decided
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.porch.app.R.drawable.ic_porch_logo), "Porch", Modifier.size(48.dp))
            } else
            Box(Modifier.clip(CircleShape).then(if (n.actor != null) Modifier.clickable(onClickLabel = "Open profile of $actorName", onClick = onOpenActor) else Modifier)) { Avatar(n.actor?.avatarUrl, actorName, 48.dp) }
            if (n.isSuperHeart) com.porch.app.ui.home.SuperHeart(Modifier.align(Alignment.BottomEnd).offset(x = 7.dp, y = 6.dp).size(30.dp))
            else Box(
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
                        // every name opens its own person, and "5 others" shows them all
                        val bold = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)
                        val named = if (people.size > 3) 2 else people.size
                        fun part(tag: String, words: String, go: () -> Unit) = withLink(LinkAnnotation.Clickable(tag, TextLinkStyles(bold)) { go() }) { append(words) }
                        if (people.isEmpty()) withStyle(bold) { append(actorName) }
                        people.take(named).forEachIndexed { i, who ->
                            if (i > 0) withStyle(bold) { append(if (i == people.size - 1) " and " else ", ") }
                            part("who:${who.id}", who.displayName) { onOpenPerson(who) }
                        }
                        if (people.size > named) { withStyle(bold) { append(" and ") }; part("others", "${people.size - named} others", onPeople) }
                        append(" ")
                    }
                    append(text)
                    withStyle(androidx.compose.ui.text.SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("  " + timeAgo(n.createdAt)) }
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            // what they said, or else the post it is about
            if (n.said != null) SaidIt(n.said, onHeart.takeIf { people.size < 2 }, onReply)
            else n.post?.body?.takeIf { it.isNotBlank() && n.kind != "comment_reaction" }?.let {   // never the post's words where your comment is meant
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
            if (onFollowBack != null) com.porch.app.ui.components.ProfileButton("Follow back", onFollowBack, Modifier.padding(top = Space.sm), primary = true)
            // Someone named you as their partner: confirm it (shows on both profiles) or not.
            if (n.kind == "relationship" && n.actor != null) PartnerAsk(n.actor.id)
        }
        // the post it's about, so you know which one without opening it
        n.post?.imageUrl?.let {
            coil3.compose.AsyncImage(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.padding(start = Space.md).size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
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

/** Coins: who sent them with a gold coin on their picture, their note, and how many on the right. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CoinItem(n: NotificationRow, c: com.porch.app.data.CoinNews, modifier: Modifier, onClick: () -> Unit, onOpenActor: () -> Unit, onLongClick: () -> Unit) {
    val gold = com.porch.app.ui.apps.CoinGold
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // the sender can be missing if their account is gone: then the words the notice came with
    val sender = n.actor?.takeIf { !c.fromPorch && it.id != AppState.me?.id }
    Row(
        modifier.fillMaxWidth()
            .background(if (n.read) Color.Transparent else com.porch.app.ui.theme.UnreadBlue.copy(alpha = 0.08f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "More")
            .padding(horizontal = Space.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (sender != null) Box {
            Box(Modifier.pictureTap(48.dp, "Open profile of ${sender.displayName}", onOpenActor)) { Avatar(sender.avatarUrl, sender.displayName, 48.dp, id = sender.id) }
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp).size(22.dp)
                    .background(MaterialTheme.colorScheme.background, CircleShape).padding(2.dp).background(gold, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(PorchIcons.Coins, null, Modifier.size(12.dp), tint = Color.White) }
        } else Box(Modifier.size(48.dp).background(if (c.taken) MaterialTheme.colorScheme.surfaceContainerHighest else gold, CircleShape), contentAlignment = Alignment.Center) {
            Icon(PorchIcons.Coins, null, Modifier.size(26.dp), tint = if (c.taken) quiet else Color.White)
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    val bold = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)
                    when {
                        sender != null -> { withStyle(bold) { append(sender.displayName) }; append(if (c.post) " gave coins to your post" else " sent you coins") }
                        c.fromPorch -> { withStyle(bold) { append("Porch") }; append(if (c.taken) " took back some coins" else " gave you coins") }
                        else -> append(c.words.removeSuffix("."))
                    }
                    withStyle(androidx.compose.ui.text.SpanStyle(color = quiet)) { append("  " + timeAgo(n.createdAt)) }
                },
                style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            if (c.quote.isNotBlank()) Text("“${c.quote}”", style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Text((if (c.taken) "−" else "+") + com.porch.app.ui.apps.coins(c.amount), Modifier.padding(start = Space.md), maxLines = 1,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (c.taken) quiet else gold)
        if (!n.read) Box(Modifier.padding(start = Space.sm).size(8.dp).background(com.porch.app.ui.theme.UnreadBlue, CircleShape))
    }
}

/** A message from the Porch team to everyone: the Porch logo, a title and the whole message. */
/** What a gift to everybody leads to (190): the Coins page, inside Porch. */
internal const val COINS_LINK = "https://porch.bd/#/coins"

@Composable
internal fun BroadcastItem(n: NotificationRow, b: com.porch.app.data.BroadcastSnippet, modifier: Modifier) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val link = b.link?.takeIf { it.startsWith("https://") }
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier.fillMaxWidth()
            .then(if (link != null) Modifier.clickable { if (link == COINS_LINK) com.porch.app.ui.PendingLink.open(context, android.net.Uri.parse("porch://apps/coins")) else runCatching { uri.openUri(link) } } else Modifier)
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
            if (link != null) Text(if (link == COINS_LINK) "Claim" else "Open link", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            Text(timeAgo(n.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        if (!n.read) Box(Modifier.padding(start = Space.sm, top = 18.dp).size(8.dp).background(com.porch.app.ui.theme.UnreadBlue, CircleShape))
    }
}

/** The small sign on a notification's photo, and its colour. */
private fun notificationSign(kind: String): Pair<ImageVector, Color> = when (kind) {
    "like" -> Icons.Filled.Favorite to Color(0xFFFF3040)
    "comment", "comment_reply" -> Icons.Filled.ChatBubble to Color(0xFF0A84FF)
    "message_reaction", "comment_reaction", "story_reaction" -> Icons.Filled.Favorite to Color(0xFFFF3040)
    "repost" -> Icons.Filled.Repeat to Color(0xFF00BA7C)
    "friend_request", "friend_accept", "follow", "follow_accept" -> Icons.Filled.PersonAdd to Color(0xFF7C4DFF)
    "follow_request" -> Icons.Filled.Lock to Color(0xFF7C4DFF)
    "mention" -> Icons.Filled.AlternateEmail to Color(0xFF0A84FF)
    "verified", "verify_declined" -> Icons.Filled.Verified to Color(0xFF1D9BF0)
    "group_approved", "team_invite" -> Icons.Filled.Groups to Color(0xFFE2683A)
    "tag", "tag_request" -> Icons.Filled.Sell to Color(0xFFE2683A)
    else -> Icons.Filled.Notifications to Color(0xFF6B6B70)
}


@Composable
internal fun NotificationSkeleton() {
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
