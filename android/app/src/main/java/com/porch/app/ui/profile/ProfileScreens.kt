package com.porch.app.ui.profile

import com.porch.app.ui.components.badgeColor
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.porch.app.ui.components.avatarColor
import com.porch.app.ui.components.ProfileButton
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.CalendarMonth
import android.content.Intent
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Share
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.BuildConfig
import com.porch.app.data.MutualRow
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.ReportDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.compactCount
import com.porch.app.ui.components.shimmer
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Community
import com.porch.app.data.Errors
import com.porch.app.data.FollowCounts
import com.porch.app.data.MyCommunity
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.SharedActivity
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.NameBadges
import com.porch.app.ui.components.RichText
import com.porch.app.ui.components.SectionTitle
import com.porch.app.ui.components.cleanUsername
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.validUsername
import com.porch.app.ui.components.verifiedLabel
import com.porch.app.ui.home.PostList
import com.porch.app.ui.home.PostListModel
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Cover photo, picture, name, and buttons: shared by your own profile and others'. */
@Composable
internal fun ProfileHeader(
    p: Profile,
    counts: FollowCounts?,
    activity: SharedActivity?,
    actions: @Composable () -> Unit,
    onOpenProfile: (String) -> Unit,
    mine: Boolean = false,
    owned: Boolean = mine,
    canSee: Boolean = true,
    isFriend: Boolean = false,
    onCountsChanged: () -> Unit = {},
) {
    // Friends / Followers / Following sheet, opened on a tab; null = closed.
    var lists by remember(p.id) { mutableStateOf<PeopleTab?>(null) }
    // Opening someone from the list: open it again on the same tab when you come Back.
    var reopen by rememberSaveable(p.id) { mutableStateOf<PeopleTab?>(null) }
    LaunchedEffect(p.id) { reopen?.let { lists = it; reopen = null } }
    lists?.let { t ->
        FollowListSheet(p, t, mine, owned, canSee, isFriend, { username, from ->
            reopen = from
            onOpenProfile(username)
        }, onCountsChanged) { lists = null }
    }
    Column {
        Box(Modifier.fillMaxWidth().height(176.dp)) {
            // A cover photo, or a soft wash of the person's colour when there isn't one.
            val tint = avatarColor(p.displayName)
            Box(
                Modifier.fillMaxWidth().height(132.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f)))),
            ) {
                if (p.coverUrl != null) AsyncImage(p.coverUrl, "Cover photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            val active by AppState.activeNow.collectAsState()
            Box(Modifier.align(Alignment.BottomStart).offset(x = Space.lg)) {
                com.porch.app.ui.home.StoryAvatar(p.id, p.avatarUrl, p.displayName, 88.dp, onOpenProfile)
                if (p.id != AppState.me?.id) active[p.id]?.let {
                    com.porch.app.ui.components.ActiveDot(it, 20.dp, Modifier.align(Alignment.BottomEnd).offset((-4).dp, (-4).dp))
                }
            }
        }
        Column(Modifier.padding(horizontal = Space.lg)) {
            Spacer(Modifier.height(Space.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.displayName, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(Space.xs))
                NameBadges(p.verified, p.isBot, 20.dp)
                if (p.isPrivate) Icon(Icons.Outlined.Lock, "Private profile", Modifier.padding(start = 4.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val kind = p.verified?.let { verifiedLabel(it) }.orEmpty()
            Text(
                listOfNotNull(
                    "@${p.username}",
                    // "Business · Verified business" says it twice: keep only the second.
                    p.pageCategory.takeIf { p.isPage && it.isNotBlank() && !it.equals(kind, ignoreCase = true) },
                    kind.takeIf { it.isNotBlank() }?.let { "Verified ${it.lowercase()}" },
                ).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
            if (p.bio.isNotBlank()) RichText(p.bio, onMention = onOpenProfile, modifier = Modifier.padding(top = Space.sm), style = MaterialTheme.typography.bodyLarge)
            if (activity != null) {
                AssistChip(
                    onClick = {},
                    leadingIcon = { Icon(if (activity.kind == "music") Icons.Outlined.MusicNote else Icons.Outlined.SportsEsports, null) },
                    label = {
                        Text(
                            when (activity.kind) {
                                "music" -> "Listening to ${activity.title}" + if (activity.artist.isNotBlank()) " · ${activity.artist}" else ""
                                "game" -> "Playing ${activity.appName}"
                                else -> "Using ${activity.appName}"
                            },
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.padding(top = Space.sm),
                )
            }
            // "128 followers · 56 following": numbers bold, words grey
            Row(Modifier.padding(top = Space.md, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Stat(counts?.followers, if (counts?.followers == 1L) "follower" else "followers") { lists = PeopleTab.Followers }
                Text("  ·  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Stat(counts?.following, "following") { lists = PeopleTab.Following }
                if (!p.isPage) {
                    Text("  ·  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Friends", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { lists = PeopleTab.Friends }.padding(vertical = 4.dp, horizontal = 2.dp))
                }
            }
            ProfileBadges(p.id)
            p.createdAt?.let { dateText(it).ifBlank { it.take(10) } }?.takeIf { it.isNotBlank() }?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = Space.md)) {
                    Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text("Joined $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            actions()
        }
    }
}

/** Badges such as Founder and Early member, in small pills; tap one to see what it means. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProfileBadges(profileId: String) {
    val viewer = AppState.me?.id ?: return
    val version by AppState.version.collectAsState()
    var badges by remember(viewer, profileId) { mutableStateOf(ProfileMemory.badges(viewer, profileId)) }
    LaunchedEffect(viewer, profileId, version) {
        runCatching { Repo.profileBadges(profileId) }.onSuccess {
            if (AppState.me?.id == viewer) { badges = it; ProfileMemory.putBadges(viewer, profileId, it) }
        }
    }
    val canManage = viewer == profileId
    var manage by remember(viewer, profileId) { mutableStateOf(false) }
    if (canManage && manage) BadgeVisibility(profileId, badges) { manage = false }
    if (badges.isEmpty() && !canManage) return
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.padding(bottom = Space.sm),
    ) {
        badges.forEach { b ->
            androidx.compose.material3.Surface(
                onClick = { if (b.description.isNotBlank()) AppState.toast(b.description) },
                shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                // Fill more of the Surface's touch target so wrapped rows don't look far apart.
                Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(badgeIcon(b.icon), null, Modifier.size(15.dp), tint = badgeColor(b.icon))
                    Spacer(Modifier.width(5.dp))
                    Text(b.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        if (canManage) {
            // Put the edit affordance beside the badges, not on a separate full-height row.
            // With no visible badges keep the label so hidden badges are easy to restore.
            androidx.compose.material3.Surface(
                onClick = { manage = true },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                if (badges.isEmpty()) {
                    Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Manage badges", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Edit, "Manage badges", Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The same icon names the website uses for badges. */
private fun badgeIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector = when (name) {
    "crown" -> Icons.Outlined.WorkspacePremium
    "sprout" -> Icons.Outlined.Spa
    "bot" -> Icons.Outlined.SmartToy
    "award" -> Icons.Outlined.MilitaryTech
    "trophy" -> Icons.Outlined.EmojiEvents
    "zap" -> Icons.Outlined.Bolt
    "heart" -> Icons.Outlined.FavoriteBorder
    "camera" -> Icons.Outlined.PhotoCamera
    "pen" -> Icons.Outlined.Edit
    "music" -> Icons.Outlined.MusicNote
    "code" -> Icons.Outlined.Code
    "gamepad" -> Icons.Outlined.SportsEsports
    "sparkles" -> Icons.Outlined.AutoAwesome
    "flame" -> Icons.Outlined.LocalFireDepartment
    "rocket" -> Icons.Outlined.RocketLaunch
    "shield" -> Icons.Outlined.Shield
    "verified" -> Icons.Outlined.Verified
    else -> Icons.Outlined.StarOutline
}

@Composable
private fun Stat(n: Long?, label: String, onClick: () -> Unit) {
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                append(n?.let { com.porch.app.ui.components.compactCount(it) } ?: "–")
            }
            append(" $label")
        },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(vertical = 4.dp, horizontal = 2.dp),
    )
}

/** Someone's profile (or your own when it's you). */
@Composable
fun ProfileScreen(
    username: String,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onOpenChat: (String) -> Unit,
    onEditProfile: () -> Unit,
    onOpenSettings: (String) -> Unit,
) {
    val me = AppState.me ?: return
    // the last view of this profile (this session), shown at once while it is checked again
    val seen = remember(me.id, username) { ProfileMemory.get(me.id, username) }
    val ownedProfile = me.profiles.firstOrNull { it.username.equals(username, ignoreCase = true) }
    var profile by remember(me.id, username) { mutableStateOf(ownedProfile ?: seen?.profile) }
    var missing by remember(me.id, username) { mutableStateOf(false) }
    var error by remember(me.id, username) { mutableStateOf<String?>(null) }
    var counts by remember(me.id, username) { mutableStateOf(seen?.counts ?: if (ownedProfile?.id == me.id) ProfileMemory.ownCounts(me.id) else null) }
    var friend by remember(me.id, username) { mutableStateOf(seen?.friend) }   // none | requested | incoming | friends | self
    var following by remember(me.id, username) { mutableStateOf(seen?.following ?: false) }
    var messageAccess by remember(me.id, username) { mutableStateOf<String?>(null) }
    var actionsReadyFor by remember(me.id, username) { mutableStateOf<String?>(null) }
    var actionLoadFailed by remember(me.id, username) { mutableStateOf(false) }
    var canSee by remember(me.id, username) { mutableStateOf(seen?.canSee ?: (ownedProfile != null)) }   // false: a private profile you aren't let into
    var blocked by remember(me.id, username) { mutableStateOf(seen?.blocked ?: false) }
    var activity by remember(me.id, username) { mutableStateOf(seen?.activity) }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmUnfriend by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var editingBadges by remember { mutableStateOf(false) }
    var staffTools by remember { mutableStateOf(false) }
    var mutuals by remember(me.id, username) { mutableStateOf(seen?.mutuals ?: emptyList()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by AppState.version.collectAsState()

    suspend fun load() {
        attempt { Repo.profileByUsername(username) }
            .onSuccess { p ->
                if (profile?.id != p?.id || p == null) {
                    messageAccess = null
                    actionsReadyFor = null
                    actionLoadFailed = false
                    canSee = p?.let { it.id == me.id || !it.isPrivate } == true
                    counts = null
                    friend = null
                    following = false
                    blocked = false
                    activity = null
                    mutuals = emptyList()
                }
                profile = p; missing = p == null; error = null
                if (p != null) kotlinx.coroutines.coroutineScope {
                    // everything else about them at the same time (not one question after another)
                    val c = async { runCatching { Repo.followCounts(p.id) }.getOrNull() }
                    val act = async { runCatching { Repo.sharedActivity(p.id) }.getOrNull() }
                    if (p.id != me.id) {
                        val f = async { runCatching { Repo.friendState(p.id) }.getOrNull() }
                        val fol = async { runCatching { Repo.isFollowing(me.id, p.id) }.getOrNull() }
                        val see = async { runCatching { Repo.canSeePrivate(me.id, p.id) }.getOrDefault(!p.isPrivate) }
                        val reach = async { runCatching { Repo.canReach(me.id, p.id) }.getOrDefault(false) }
                        val bl = async { runCatching { Repo.isBlocked(me.id, p.id) }.getOrNull() }
                        val mu = async { runCatching { Repo.mutualConnections(p.id) }.getOrDefault(emptyList()) }
                        val loadedCounts = c.await()
                        val loadedFollow = fol.await()
                        val loadedBlock = bl.await()
                        val loadedReach = reach.await()
                        canSee = see.await()
                        loadedCounts?.let { counts = it }
                        f.await()?.let { friend = it }
                        if (loadedCounts != null && loadedFollow != null && loadedBlock != null) {
                            following = loadedFollow && !loadedCounts.requested
                            blocked = loadedBlock
                            messageAccess = if (loadedReach) p.id else null
                            actionsReadyFor = p.id
                            actionLoadFailed = false
                        } else {
                            // A failed read is not evidence that the viewer isn't following or blocked.
                            actionsReadyFor = null
                            actionLoadFailed = true
                        }
                        mutuals = mu.await()
                    } else {
                        c.await()?.let { counts = it }
                        friend = "self"; canSee = true
                    }
                    activity = act.await()
                    ProfileMemory.put(me.id, username, ProfileMemory.Seen(p, counts, friend, following, canSee, blocked, activity, mutuals))
                } else ProfileMemory.forget(me.id, username)
            }
            .onFailure {
                error = Errors.message(it)
                if (actionsReadyFor == null) actionLoadFailed = true
            }
    }
    LaunchedEffect(me.id, username, version, staffTools) { if (!staffTools) load() }

    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }
                load(); AppState.refreshCounters()
            } finally { busy = false }
        }
    }

    val p = profile
    val isMe = p?.id == me.id || me.profiles.any { it.id == p?.id }
    Scaffold(topBar = {
        PorchTopBar(
            title = { com.porch.app.ui.components.BarTitle(p?.displayName ?: "") },
            navigationIcon = { BackButton(onBack) },
            actions = {
                if (p != null) Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Share profile link") }, leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = { menu = false; shareProfile(context, p) })
                        if (listOf("verification.review", "badges.manage", "users.ban", "users.suspend").any { me.can(it) }) DropdownMenuItem(
                            text = { Text("Staff tools") }, leadingIcon = { Icon(Icons.Outlined.Verified, null) },
                            onClick = { menu = false; staffTools = true })
                        if (!isMe) DropdownMenuItem(text = { Text("Report profile") }, leadingIcon = { Icon(Icons.Outlined.Flag, null) },
                            onClick = { menu = false; reporting = true })
                        if (!isMe && friend == "friends") DropdownMenuItem(text = { Text("Unfollow") }, onClick = { menu = false; confirmUnfriend = true })
                        if (!isMe && actionsReadyFor == p.id) DropdownMenuItem(text = { Text(if (blocked) "Unblock" else "Block") }, onClick = {
                            menu = false
                            if (blocked) act { Repo.setBlocked(me.id, p.id, false) } else confirmBlock = true
                        })
                    }
                }
            },
        )
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && p == null -> ErrorState(error!!) { scope.launch { load() } }
                missing -> EmptyState(Icons.Outlined.PersonOff, "Profile not found", "This profile doesn't exist or isn't available.")
                p == null -> ProfileLoadingHeader()
                else -> {
                    val model = viewModel(key = "profile-${p.id}") { PostListModel(profileId = p.id) { before -> Repo.profilePostsWithReposts(p.id, before) } }
                    val requested = counts?.requested == true
                    PostList(model, onOpenProfile, onOpenPost,
                        if (canSee) "No posts yet" else "This profile is private",
                        when {
                            isMe -> "Share your first post from the Home tab."
                            !canSee && requested -> "Your request is waiting for ${p.displayName} to approve it."
                            !canSee -> "Follow ${p.displayName} to see their posts and stories."
                            else -> "When ${p.displayName} posts, it shows here."
                        },
                        header = {
                            ProfileHeader(if (canSee) p else p.copy(coverUrl = null), counts, activity, onOpenProfile = onOpenProfile,
                                mine = isMe && p.id == me.id, owned = isMe, canSee = canSee, isFriend = friend == "friends",
                                onCountsChanged = { scope.launch { runCatching { Repo.followCounts(p.id) }.onSuccess { counts = it } } },
                                actions = {
                                if (!isMe && mutuals.isNotEmpty()) MutualLine(mutuals, onOpenProfile)
                                Row(Modifier.fillMaxWidth().padding(bottom = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                                    val w = Modifier.weight(1f)
                                    if (isMe && p.id != me.id) {
                                        // Another profile or page of yours: switch to it first, then edit it there.
                                        ProfileButton(if (p.isPage) "Switch to this page" else "Switch to this profile",
                                            { AppState.switchProfile(p.id) }, w, primary = true)
                                        ProfileButton("Share", { shareProfile(context, p) }, w)
                                    } else if (isMe) {
                                        ProfileButton("Edit profile", onEditProfile, w)
                                        ProfileButton("Share profile", { shareProfile(context, p) }, w)
                                    } else if (actionsReadyFor != p.id) {
                                        if (actionLoadFailed) {
                                            ProfileButton("Retry profile actions", { act {} }, w, enabled = !busy)
                                        } else {
                                            repeat(if (p.isPage) 1 else 2) { ProfilePlaceholder(w.height(42.dp)) }
                                        }
                                    } else if (blocked) {
                                        ProfileButton("Unblock", { act { Repo.setBlocked(me.id, p.id, false) } }, w, enabled = !busy)
                                    } else {
                                        ProfileButton(
                                            when { requested -> "Requested"; following -> "Following"; else -> "Follow" },
                                            {
                                                act {
                                                    val start = !following && !requested
                                                    Repo.setFollowing(me.id, p.id, start)
                                                    if (start && p.isPrivate && friend != "friends") AppState.toast("Request sent")
                                                }
                                            }, w,
                                            primary = !following && !requested, enabled = !busy)
                                        if (!p.isPage && messageAccess == p.id) ProfileButton("Message", { act { onOpenChat(Repo.startDirectChat(p.id)) } }, w, enabled = !busy)
                                    }
                                }
                                if (isMe && p.id == me.id && p.verified == null) {
                                    ProfileButton("Get verified", { onOpenSettings("verification") }, Modifier.fillMaxWidth().padding(bottom = Space.md), icon = Icons.Outlined.Verified)
                                }
                                if (canSee && !blocked && !p.isPage) AboutCard(p.id, onOpenProfile)
                                if (canSee && !blocked) com.porch.app.ui.home.HighlightsRow(
                                    com.porch.app.data.MiniProfile(p.id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot),
                                    isMe = p.id == me.id, onOpenProfile = onOpenProfile)
                                if (p.id == me.id) ComposePrompt()
                            })
                        })
                }
            }
        }
    }
    if (staffTools && p != null) StaffProfileSheet(p, onBadges = { staffTools = false; editingBadges = true }) { staffTools = false; AppState.bump() }
    if (editingBadges && p != null) BadgeEditor(p) { editingBadges = false; AppState.bump() }
    if (reporting && p != null) ReportDialog(onDismiss = { reporting = false }) { category, reason ->
        attempt { Repo.report(me.id, profileId = p.id, category = category, reason = reason) }
    }
    if (confirmUnfriend && p != null) ConfirmDialog("Unfollow ${p.displayName}?", "You will no longer be friends.", "Unfollow", danger = true,
        onConfirm = { act { Repo.removeFriend(p.id) } }, onDismiss = { confirmUnfriend = false })
    if (confirmBlock && p != null) ConfirmDialog("Block ${p.displayName}?",
        "They won't be able to see your posts or message you, and you won't see theirs. They are not told.", "Block", danger = true,
        onConfirm = { act { Repo.setBlocked(me.id, p.id, true) } }, onDismiss = { confirmBlock = false })
}

@Composable
private fun ProfilePlaceholder(modifier: Modifier) {
    Spacer(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

@Composable
private fun ProfileLoadingHeader() {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(176.dp)) {
            ProfilePlaceholder(Modifier.fillMaxWidth().height(132.dp))
            Spacer(Modifier.align(Alignment.BottomStart).padding(start = Space.lg).size(88.dp)
                .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        }
        Column(Modifier.padding(horizontal = Space.lg, vertical = Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            ProfilePlaceholder(Modifier.width(180.dp).height(26.dp))
            ProfilePlaceholder(Modifier.width(112.dp).height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                repeat(2) { ProfilePlaceholder(Modifier.weight(1f).height(42.dp)) }
            }
        }
    }
}

/** The Profile tab: your profile, switching profiles, and links to settings. */
@Composable
fun MeScreen(
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onEditProfile: () -> Unit,
    onOpenSettings: (String?) -> Unit,
    onOpenGroups: () -> Unit,
    onOpenNotifications: () -> Unit,
) {
    val status by AppState.status.collectAsState()
    val me = AppState.me ?: return
    val unread by AppState.unreadNotifications.collectAsState()
    var switching by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var counts by remember(me.id) { mutableStateOf(ProfileMemory.ownCounts(me.id)) }
    val scope = rememberCoroutineScope()
    suspend fun refreshCounts() {
        runCatching { Repo.followCounts(me.id) }.onSuccess {
            if (AppState.me?.id == me.id) { counts = it; ProfileMemory.putOwnCounts(me.id, it) }
        }
    }
    LaunchedEffect(me.id, status) { refreshCounts() }
    val p = me.active
    Scaffold(topBar = {
        PorchTopBar(title = { com.porch.app.ui.components.BarTitle(p.username.ifBlank { "Profile" }) }, big = true, actions = {
            IconButton(onClick = onOpenNotifications) {
                Box { Icon(Icons.Outlined.Notifications, "Notifications"); if (unread > 0) com.porch.app.ui.components.CountBadge(unread, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp)) }
            }
            IconButton(onClick = { switching = true }) { Icon(Icons.Outlined.SwapHoriz, "Switch profile or sign out") }
            if (me.staffRole != null) IconButton(onClick = { onOpenSettings("staff") }) { Icon(Icons.Outlined.AdminPanelSettings, "Admin") }
            IconButton(onClick = { onOpenSettings(null) }) { Icon(Icons.Outlined.Settings, "Settings") }
        })
    }) { pad ->
        Box(Modifier.padding(pad)) {
            val model = viewModel(key = "me-${p.id}") { PostListModel(profileId = p.id) { before -> Repo.profilePostsWithReposts(p.id, before) } }
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(Unit) {
                com.porch.app.ui.TabReselect.events.collect { if (it == com.porch.app.ui.MeRoute) list.animateScrollToItem(0) }
            }
            PostList(model, onOpenProfile, onOpenPost, "No posts yet", "Share your first post from the Home tab.", state = list, header = {
                ProfileHeader(p, counts, null, onOpenProfile = onOpenProfile, mine = true,
                    onCountsChanged = { scope.launch { refreshCounts() } },
                    actions = {
                    val context = LocalContext.current
                    Row(Modifier.fillMaxWidth().padding(bottom = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        ProfileButton("Edit profile", onEditProfile, Modifier.weight(1f))
                        ProfileButton("Share profile", { shareProfile(context, p) }, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth().padding(bottom = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        ProfileButton("Groups", onOpenGroups, Modifier.weight(1f), icon = Icons.Outlined.Groups)
                        if (p.verified == null) ProfileButton("Get verified", { onOpenSettings("verification") }, Modifier.weight(1f), icon = Icons.Outlined.Verified)
                    }
                    // your About details, as others see them (fill them in from Edit profile)
                    if (!p.isPage) AboutCard(p.id, onOpenProfile)
                    com.porch.app.ui.home.HighlightsRow(
                        com.porch.app.data.MiniProfile(p.id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot),
                        isMe = true, onOpenProfile = onOpenProfile)
                    ComposePrompt()
                })
            })
        }
    }
    if (switching) AlertDialog(
        onDismissRequest = { switching = false },
        title = { Text(if (me.profiles.size > 1) "Switch profile" else "Your profile") },
        text = {
            Column {
                me.profiles.forEach { pr ->
                    ListItem(
                        leadingContent = { Avatar(pr.avatarUrl, pr.displayName, 40.dp) },
                        headlineContent = { Text(pr.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text("@${pr.username}" + if (pr.isPage) " · Page" else "", maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { RadioButton(pr.id == me.id, null) },
                        modifier = Modifier.clickable { switching = false; if (pr.id != me.id) AppState.switchProfile(pr.id) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { switching = false }) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = { switching = false; confirmSignOut = true }) {
                Text("Sign out", color = MaterialTheme.colorScheme.error)
            }
        },
    )
    if (confirmSignOut) {
        val context = LocalContext.current
        ConfirmDialog("Sign out?", "You'll stop getting notifications on this phone.", "Sign out",
            onConfirm = { AppState.signOut { com.porch.app.notify.PushTokens.unregister(context) } }, onDismiss = { confirmSignOut = false })
    }
}

/** Change name, @username, bio, picture and cover photo. */
@Composable
fun EditProfileScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    val p = me.active
    val context = LocalContext.current
    var name by remember { mutableStateOf(p.displayName) }
    var username by remember { mutableStateOf(p.username) }
    var bio by remember { mutableStateOf(p.bio) }
    var avatar by remember { mutableStateOf<Uri?>(null) }
    var cover by remember { mutableStateOf<Uri?>(null) }
    var removeAvatar by remember { mutableStateOf(false) }
    var removeCover by remember { mutableStateOf(false) }
    var usernameNote by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // City, work, birthday…: saved together with the rest by the one Save button (pages have none).
    val about = rememberAboutForm(p.id)
    // a new picture is positioned in the circle first (GIFs stay as they are so they keep moving)
    var cropping by remember { mutableStateOf<Uri?>(null) }
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it == null) return@rememberLauncherForActivityResult
        if (com.porch.app.ui.components.isGif(context, it)) { avatar = it; removeAvatar = false } else cropping = it
    }
    cropping?.let { u ->
        com.porch.app.ui.components.PhotoCropDialog(u, onDone = { avatar = it; removeAvatar = false; cropping = null }, onCancel = { cropping = null })
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) { cover = it; removeCover = false } }
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    LaunchedEffect(username) {
        usernameNote = when {
            username == p.username -> null
            !validUsername(username) -> "3–20 letters, numbers, dots, dashes or underscores. Can't end in \"bot\"."
            else -> {
                kotlinx.coroutines.delay(400)
                when (runCatching { Repo.usernameStatus(username) }.getOrNull()) {
                    "taken" -> "That username is taken."
                    "ok", "available" -> null
                    null -> null
                    else -> "That username can't be used."
                }
            }
        }
    }

    val profileChanged = name != p.displayName || username != p.username || bio != p.bio ||
        avatar != null || cover != null || removeAvatar || removeCover
    val aboutChanged = !p.isPage && about.changed

    fun save() {
        if (aboutChanged) about.problem()?.let { error = it; AppState.toast(it); return }
        busy = true; error = null
        scope.launch {
            attempt {
                if (aboutChanged) about.save()
                if (!profileChanged) return@attempt
                val fields = buildJsonObject {
                    put("display_name", name.trim())
                    put("bio", bio.trim())
                    if (username != p.username) put("username", username)
                    if (avatar != null) {
                        val (b, gif) = withContext(Dispatchers.IO) { readPhoto(context, avatar!!, 800) }
                        put("avatar_url", Repo.uploadPhoto(p.id, b, gif))
                    } else if (removeAvatar) put("avatar_url", null as String?)
                    if (cover != null) {
                        val (b, gif) = withContext(Dispatchers.IO) { readPhoto(context, cover!!) }
                        put("cover_url", Repo.uploadPhoto(p.id, b, gif))
                    } else if (removeCover) put("cover_url", null as String?)
                }
                Repo.updateProfile(p.id, fields)
            }.onSuccess { AppState.reload(); AppState.bump(); AppState.toast("Profile saved"); onBack() }
                .onFailure { error = Errors.message(it); AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    val changed = profileChanged || aboutChanged
    var askDiscard by remember { mutableStateOf(false) }
    val leave = { if (changed && !busy) askDiscard = true else onBack() }
    androidx.activity.compose.BackHandler(enabled = changed && !busy) { askDiscard = true }
    val canSave = !busy && changed && name.isNotBlank() && usernameNote == null
    val fieldShape = RoundedCornerShape(14.dp)

    Scaffold(topBar = {
        PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Edit profile") }, navigationIcon = { BackButton(leave) },
            actions = {
                androidx.compose.material3.Button(
                    onClick = { save() }, enabled = canSave,
                    modifier = Modifier.padding(end = Space.sm).height(36.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                ) {
                    if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text("Save", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                }
            })
    }) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState())) {
            val tint = avatarColor(name.ifBlank { p.displayName })
            Box(Modifier.fillMaxWidth().height(190.dp)) {
                Box(
                    Modifier.padding(horizontal = Space.md).fillMaxWidth().height(150.dp).clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f))))
                        .clickable(onClickLabel = "Change cover photo") { pickCover.launch(image) },
                ) {
                    val c: Any? = cover ?: if (removeCover) null else p.coverUrl
                    if (c != null) AsyncImage(c, "Cover photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Row(
                        Modifier.align(Alignment.BottomEnd).padding(Space.sm)
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.CameraAlt, null, Modifier.size(16.dp), tint = androidx.compose.ui.graphics.Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(if (c != null) "Change cover" else "Add cover", color = androidx.compose.ui.graphics.Color.White,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                Box(Modifier.align(Alignment.BottomStart).offset(x = Space.lg + Space.md)
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Change profile picture") { pickAvatar.launch(image) }) {
                    if (avatar != null) AsyncImage(avatar, "Profile picture", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(CircleShape).border(4.dp, MaterialTheme.colorScheme.background, CircleShape))
                    else Avatar(if (removeAvatar) null else p.avatarUrl, name, 96.dp, Modifier.border(4.dp, MaterialTheme.colorScheme.background, CircleShape))
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(30.dp).background(MaterialTheme.colorScheme.onSurface, CircleShape)
                            .border(3.dp, MaterialTheme.colorScheme.background, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.CameraAlt, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.surface) }
                }
            }
            if (!p.isPage && about.loaded) {
                val (done, next) = profileCompletion(
                    hasAvatar = avatar != null || (p.avatarUrl != null && !removeAvatar),
                    hasCover = cover != null || (p.coverUrl != null && !removeCover), bio = bio, f = about)
                if (next != null) Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(16.dp)).padding(Space.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Profile ${(done * 100).toInt()}% complete", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.material3.LinearProgressIndicator(progress = { done }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                    Spacer(Modifier.height(6.dp))
                    Text("Next: $next", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                if ((p.avatarUrl != null && !removeAvatar) || avatar != null) TextButton(onClick = { avatar = null; removeAvatar = true }) { Text("Remove picture") }
                if ((p.coverUrl != null && !removeCover) || cover != null) TextButton(onClick = { cover = null; removeCover = true }) { Text("Remove cover") }
            }
            Column(Modifier.padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, shape = fieldShape,
                    supportingText = { Text("${name.length}/40", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(username, { username = cleanUsername(it) }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true,
                    shape = fieldShape, isError = usernameNote != null,
                    supportingText = { Text(usernameNote ?: BuildConfig.SITE_URL.trimEnd('/').takeIf { it.startsWith("http") && username.isNotBlank() }
                        ?.let { "${it.substringAfter("://")}/#/u/$username" } ?: "") },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(bio, { bio = it.take(160) }, label = { Text("Bio") }, minLines = 3, maxLines = 6, shape = fieldShape,
                    placeholder = { Text("A few words about you") },
                    supportingText = { Text("${bio.length}/160", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End) },
                    modifier = Modifier.fillMaxWidth())
                androidx.compose.animation.AnimatedVisibility(error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                }
            }
            if (!p.isPage) AboutEditor(about)
            Spacer(Modifier.height(Space.xl))
        }
    }
    if (askDiscard) androidx.compose.material3.AlertDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text("Discard changes?") },
        text = { Text("Your edits to your profile and About won't be saved.") },
        confirmButton = { TextButton(onClick = { askDiscard = false; onBack() }) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep editing") } },
    )
}

// ------------------------------------------------------------------ groups

@Composable
fun GroupsScreen(onBack: () -> Unit, onOpenGroup: (String) -> Unit, onCreate: () -> Unit) {
    var mine by remember { mutableStateOf<List<MyCommunity>?>(null) }
    var discover by remember { mutableStateOf<List<Community>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var joining by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        attempt { Repo.myCommunities() to Repo.discoverCommunities() }
            .onSuccess { (m, d) -> mine = m; discover = d.filter { c -> m.none { it.id == c.id } }; error = null }
            .onFailure { error = Errors.message(it) }
    }
    LaunchedEffect(Unit) { load() }
    Scaffold(
        topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Groups") }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onCreate, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("New group") },
                containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(20.dp))
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && mine == null -> ErrorState(error!!) { scope.launch { load() } }
                mine == null -> Column { repeat(6) { GroupRowSkeleton() } }
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    item { SectionTitle("Your groups") }
                    if (mine!!.isEmpty()) item {
                        Column(
                            Modifier.padding(horizontal = Space.lg, vertical = Space.sm).fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp)).padding(Space.lg),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Outlined.Groups, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(Space.sm))
                            Text("No groups yet", fontWeight = FontWeight.Bold)
                            Text("Join one below, or start your own.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    items(mine!!, key = { "m" + it.id }) { c ->
                        GroupRow(c.coverUrl, c.name,
                            "${compactCount(c.members)} members · " + (if (c.status == "pending") "Waiting for approval" else if (c.role == "admin") "Admin" else "Member"),
                            onClick = { onOpenGroup(c.slug) }, modifier = Modifier.animateItem())
                    }
                    if (discover.isNotEmpty()) {
                        item { SectionTitle("Discover") }
                        items(discover, key = { "d" + it.id }) { c ->
                            GroupRow(c.coverUrl, c.name,
                                c.description.ifBlank { if (c.privacy == "private") "Private group" else "Public group" },
                                onClick = { onOpenGroup(c.slug) }, modifier = Modifier.animateItem(),
                                private = c.privacy == "private",
                            ) {
                                ProfileButton(if (c.privacy == "private") "Ask" else "Join", enabled = joining == null, primary = true, onClick = {
                                    joining = c.id
                                    scope.launch {
                                        attempt { Repo.joinCommunity(c.id) }
                                            .onSuccess { AppState.toast(if (c.privacy == "private") "Request sent" else "Joined ${c.name}") }
                                            .onFailure { AppState.toast(Errors.message(it)) }
                                        load(); joining = null
                                    }
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A group's picture: a rounded square (people are circles, groups are squares). */
@Composable
fun GroupIcon(url: String?, name: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val tint = avatarColor(name)
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.28f))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.7f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.trim().firstOrNull()?.uppercase() ?: "#", color = androidx.compose.ui.graphics.Color.White,
            fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
        if (!url.isNullOrBlank()) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun GroupRow(
    cover: String?, name: String, line: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    private: Boolean = false, trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GroupIcon(cover, name, 52.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (private) Icon(Icons.Outlined.Lock, "Private", Modifier.padding(start = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(line, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(Space.sm)); trailing() }
    }
}

@Composable
private fun GroupRowSkeleton() {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).shimmer())
        Spacer(Modifier.width(Space.md))
        Column {
            Box(Modifier.size(140.dp, 13.dp).clip(RoundedCornerShape(6.dp)).shimmer())
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(200.dp, 11.dp).clip(RoundedCornerShape(6.dp)).shimmer())
        }
    }
}

@Composable
fun GroupScreen(slug: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onCompose: (String) -> Unit) {
    var group by remember { mutableStateOf<Community?>(null) }
    var missing by remember { mutableStateOf(false) }
    var membership by remember { mutableStateOf<MyCommunity?>(null) }
    var count by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        attempt { Repo.communityBySlug(slug) }
            .onSuccess { c ->
                group = c; missing = c == null; error = null
                if (c != null) {
                    membership = runCatching { Repo.myCommunities().firstOrNull { it.id == c.id } }.getOrNull()
                    count = runCatching { Repo.communityMemberCount(c.id) }.getOrDefault(0)
                }
            }.onFailure { error = Errors.message(it) }
    }
    LaunchedEffect(slug) { load() }
    fun act(block: suspend () -> Unit) {
        busy = true
        scope.launch { attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }; load(); busy = false }
    }
    val g = group
    val member = membership?.status == "member"
    val context = LocalContext.current
    Scaffold(
        topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle(g?.name ?: "Group") }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = {
            if (member && g != null) ExtendedFloatingActionButton(onClick = { onCompose(g.id) }, icon = { Icon(Icons.Outlined.Edit, null) }, text = { Text("Post") },
                containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(20.dp))
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && g == null -> ErrorState(error!!) { scope.launch { load() } }
                missing -> EmptyState(Icons.Outlined.Groups, "Group not found", "It may have been deleted.")
                g == null -> Loading()
                else -> {
                    val canSee = g.privacy == "public" || member
                    val header = @Composable {
                        Column {
                            val tint = avatarColor(g.name)
                            Box(Modifier.fillMaxWidth().height(170.dp)) {
                                Box(
                                    Modifier.padding(horizontal = Space.md).fillMaxWidth().height(140.dp).clip(RoundedCornerShape(20.dp))
                                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.5f), tint.copy(alpha = 0.12f)))),
                                ) {
                                    if (g.coverUrl != null) AsyncImage(g.coverUrl, "Group cover", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                                GroupIcon(g.coverUrl, g.name, 64.dp,
                                    Modifier.align(Alignment.BottomStart).offset(x = Space.lg + Space.md)
                                        .border(3.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(18.dp)))
                            }
                            Column(Modifier.padding(horizontal = Space.lg, vertical = Space.md)) {
                                Text(g.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                    Icon(if (g.privacy == "private") Icons.Outlined.Lock else Icons.Outlined.Public, null,
                                        Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(4.dp))
                                    Text("${if (g.privacy == "private") "Private" else "Public"} group · ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(compactCount(count), fontWeight = FontWeight.Bold)
                                    Text(if (count == 1L) " member" else " members", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (g.description.isNotBlank()) Text(g.description, Modifier.padding(top = Space.sm))
                                if (g.rules.isNotBlank()) GroupRulesCard(g.rules, Modifier.padding(top = Space.md))
                                Spacer(Modifier.height(Space.md))
                                when {
                                    membership == null -> ProfileButton(if (g.privacy == "private") "Ask to join" else "Join group",
                                        { if (g.privacy == "private" && (g.joinQuestion.isNotBlank() || g.rules.isNotBlank())) joining = true else act { Repo.joinCommunity(g.id) } },
                                        Modifier.fillMaxWidth(), primary = true, enabled = !busy, icon = Icons.Outlined.Add)
                                    membership?.status == "pending" -> ProfileButton("Requested · Cancel",
                                        { act { Repo.leaveCommunity(g.id) } }, Modifier.fillMaxWidth(), enabled = !busy)
                                    else -> Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                                        ProfileButton("Joined", { confirmLeave = true }, Modifier.weight(1f), enabled = !busy, icon = Icons.Outlined.Check)
                                        if (membership?.role == "admin" || membership?.role == "moderator")
                                            ProfileButton("Manage", { managing = true }, Modifier.weight(1f), primary = true)
                                        ProfileButton("Share", { shareGroup(context, g) }, Modifier.weight(1f), icon = Icons.Outlined.Share)
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                    if (canSee) {
                        val model = viewModel(key = "group-${g.id}") { PostListModel(load = { before -> Repo.groupPosts(g.id, before) }, showGroups = false) }
                        PostList(model, onOpenProfile, onOpenPost, "No posts yet", "Be the first to post in this group.", header = header,
                            canModerate = membership?.role == "admin" || membership?.role == "moderator")
                    } else Column { header(); EmptyState(Icons.Outlined.Groups, "This group is private", "Join to see its posts.") }
                }
            }
        }
    }
    if (managing && g != null) GroupManageSheet(g, membership?.role ?: "member", onDismiss = { managing = false },
        onChanged = { scope.launch { load() } }, onOpenProfile = { managing = false; onOpenProfile(it) })
    if (confirmLeave && g != null) ConfirmDialog("Leave ${g.name}?", "You can ask to join again later.", "Leave", danger = true,
        onConfirm = { act { Repo.leaveCommunity(g.id) } }, onDismiss = { confirmLeave = false })
    if (joining && g != null) {
        var answer by remember { mutableStateOf("") }
        val needAnswer = g.joinQuestion.isNotBlank()
        AlertDialog(
            onDismissRequest = { joining = false },
            title = { Text("Ask to join ${g.name}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    if (g.rules.isNotBlank()) {
                        Text("Group rules", fontWeight = FontWeight.Bold)
                        Text(g.rules, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (needAnswer) {
                        Text(g.joinQuestion, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(answer, { answer = it.take(500) }, Modifier.fillMaxWidth(), placeholder = { Text("Your answer") },
                            minLines = 2, shape = RoundedCornerShape(14.dp),
                            supportingText = { Text("Only the group's admins and moderators see it.") })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { joining = false; act { Repo.joinCommunity(g.id, answer.trim()) } },
                    enabled = !needAnswer || answer.isNotBlank()) { Text(if (g.rules.isNotBlank()) "Agree and ask" else "Ask to join") }
            },
            dismissButton = { TextButton(onClick = { joining = false }) { Text("Cancel") } },
        )
    }
}

/** The group's rules, numbered, folded after three. */
@Composable
private fun GroupRulesCard(rules: String, modifier: Modifier = Modifier) {
    val lines = rules.lines().map { it.trim() }.filter { it.isNotEmpty() }
    var open by remember(rules) { mutableStateOf(false) }
    androidx.compose.material3.Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(Space.md)) {
            Text("Group rules", fontWeight = FontWeight.Bold)
            (if (open) lines else lines.take(3)).forEachIndexed { i, l ->
                Row(Modifier.padding(top = 4.dp)) {
                    Text("${i + 1}.", fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                    Text(l, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (lines.size > 3) TextButton(onClick = { open = !open }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text(if (open) "Show less" else "See all ${lines.size} rules")
            }
        }
    }
}

@Composable
fun CreateGroupScreen(onBack: () -> Unit, onCreated: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var slug by remember { mutableStateOf("") }
    var slugTouched by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf("public") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val autoSlug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30)
    val finalSlug = if (slugTouched) slug else autoSlug
    val slugOk = Regex("^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$").matches(finalSlug)
    val canCreate = !busy && name.isNotBlank() && slugOk
    val fieldShape = RoundedCornerShape(14.dp)
    fun create() {
        busy = true; error = null
        scope.launch {
            attempt { Repo.createCommunity(finalSlug, name.trim(), description.trim(), privacy) }
                .onSuccess { onCreated(finalSlug) }
                .onFailure { error = Errors.message(it) }
            busy = false
        }
    }
    Scaffold(topBar = {
        PorchTopBar(title = { com.porch.app.ui.components.BarTitle("New group") }, navigationIcon = { BackButton(onBack) }, actions = {
            androidx.compose.material3.Button(
                onClick = { create() }, enabled = canCreate,
                modifier = Modifier.padding(end = Space.sm).height(36.dp),
                contentPadding = PaddingValues(horizontal = 18.dp),
            ) {
                if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text("Create", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
            }
        })
    }) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GroupIcon(null, name.ifBlank { "#" }, 64.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(name.ifBlank { "Your new group" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (name.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    Text("g/${finalSlug.ifBlank { "…" }}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Group name") }, singleLine = true, shape = fieldShape, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(finalSlug, { slug = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(30); slugTouched = true },
                label = { Text("Web address") }, prefix = { Text("g/") }, singleLine = true, shape = fieldShape, isError = finalSlug.isNotEmpty() && !slugOk,
                supportingText = { Text("3–30 lowercase letters, numbers or dashes") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, { description = it.take(300) }, label = { Text("What is it about?") }, minLines = 3, shape = fieldShape, modifier = Modifier.fillMaxWidth())
            Text("Who can see posts?", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = Space.sm))
            PrivacyOption(Icons.Outlined.Public, "Public", "Anyone can see posts. Anyone can join.", privacy == "public") { privacy = "public" }
            PrivacyOption(Icons.Outlined.Lock, "Private", "Only members see posts. You approve who joins.", privacy == "private") { privacy = "private" }
            androidx.compose.animation.AnimatedVisibility(error != null) { Text(error.orEmpty(), color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun PrivacyOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, selected: Boolean, onClick: () -> Unit) {
    val border by androidx.compose.animation.animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, label = "border")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(16.dp))
            .selectable(selected, onClick = onClick, role = androidx.compose.ui.semantics.Role.RadioButton)
            .padding(Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp))
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(line, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        androidx.compose.material3.RadioButton(selected, null)
    }
}

/** Opens the share sheet with a link to this group. */
private fun shareGroup(context: android.content.Context, g: Community) {
    val site = BuildConfig.SITE_URL.trimEnd('/')
    val link = if (site.startsWith("http")) "$site/#/g/${g.slug}" else g.name
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, link) }
    context.startActivity(Intent.createChooser(send, "Share ${g.name}"))
}

/** Opens the share sheet with a link to this profile. */
private fun profileUrl(p: Profile): String = "${BuildConfig.SITE_URL.trimEnd('/')}/#/u/${p.username}"

private fun shareProfile(context: android.content.Context, p: Profile) {
    val site = BuildConfig.SITE_URL.trimEnd('/')
    val link = if (site.startsWith("http")) profileUrl(p) else "porch://u/${p.username}"
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, link) }
    context.startActivity(Intent.createChooser(send, "Share ${p.displayName}"))
}

/** "What's on your mind?" on your own profile, so you can post from there. */
@Composable
private fun ComposePrompt() {
    val me = AppState.me ?: return
    Card(
        onClick = { AppState.compose() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().padding(bottom = Space.md),
    ) {
        Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
            Avatar(me.active.avatarUrl, me.active.displayName, 32.dp)
            Spacer(Modifier.width(Space.md))
            Text("What's on your mind?", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Friends with Rina, Sami and 12 others". Tap for everyone. */
@Composable
private fun MutualLine(rows: List<MutualRow>, onOpenProfile: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val friends = rows.filter { it.relation == "friends" }
    val lead = friends.ifEmpty { rows }
    val names = lead.take(2).map { it.displayName }
    val rest = rows.size - names.size
    val list = if (rest > 0) names.joinToString(", ") + " and $rest others" else names.joinToString(" and ")
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { open = true }.padding(bottom = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width((20 + 14 * (rows.take(3).size - 1)).dp)) {
            rows.take(3).forEachIndexed { i, r -> Avatar(r.avatarUrl, r.displayName, 22.dp, Modifier.padding(start = (14 * i).dp)) }
        }
        Spacer(Modifier.width(Space.sm))
        Text(
            (if (friends.isNotEmpty()) "Friends with " else "Followed by ") + list,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("People you know · ${rows.size}") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(rows, key = { it.id }) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { open = false; onOpenProfile(r.username) }.padding(vertical = Space.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(r.avatarUrl, r.displayName, 36.dp)
                        Spacer(Modifier.width(Space.md))
                        Column(Modifier.weight(1f)) {
                            NameLine(r.displayName, r.verified, style = MaterialTheme.typography.bodyLarge)
                            Text("@${r.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (r.relation == "friends") Text("Friends", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    )
}

/**
 * "Your badges": every badge you've earned as a card (its colour, what it means, a switch to
 * show it on your name), a live preview of your name, and the badges you can still earn.
 * Hiding a badge only hides it: it stays earned, and verification is never touched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BadgeVisibility(id: String, visible: List<com.porch.app.data.BadgeInfo>, close: () -> Unit) {
    var shown by remember(visible) { mutableStateOf(visible.map { it.key }.toSet()) }
    var earned by remember { mutableStateOf<List<com.porch.app.data.BadgeInfo>?>(null) }
    var locked by remember { mutableStateOf<List<com.porch.app.data.BadgeInfo>>(emptyList()) }
    var busy by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()
    val me = AppState.me?.active
    LaunchedEffect(id) {
        attempt {
            val keys = Repo.badgeKeys(id)
            val all = Repo.allBadges()
            all.filter { it.key in keys } to all.filter { it.key !in keys && it.automatic }
        }.onSuccess { (e, l) -> earned = e; locked = l }.onFailure { AppState.toast(Errors.message(it)); close() }
    }
    fun set(badge: com.porch.app.data.BadgeInfo, show: Boolean) {
        if (badge.key in busy || (badge.key in shown) == show) return
        busy = busy + badge.key
        shown = if (show) shown + badge.key else shown - badge.key   // at once; put back if it fails
        scope.launch {
            attempt { Repo.displayBadge(id, badge.key, show) }
                .onSuccess { com.porch.app.ui.components.BadgeCache.refresh(id); AppState.bump() }
                .onFailure { shown = if (show) shown - badge.key else shown + badge.key; AppState.toast(Errors.message(it)) }
            busy = busy - badge.key
        }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(start = Space.lg, end = Space.lg, bottom = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            item {
                Text("Your badges", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                Text("Choose which badges show next to your name. Hidden badges stay yours.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = Space.sm))
            }
            // how your name looks with these choices
            if (me != null) item {
                androidx.compose.material3.Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(me.avatarUrl, me.displayName, 44.dp)
                        Spacer(Modifier.width(Space.md))
                        Column(Modifier.weight(1f)) {
                            Text("Preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(me.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                earned.orEmpty().filter { it.key in shown }.take(4).forEach { b ->
                                    Icon(badgeIcon(b.icon), b.name, Modifier.padding(start = 4.dp).size(16.dp), tint = badgeColor(b.icon))
                                }
                            }
                        }
                    }
                }
            }
            when {
                earned == null -> item { Loading(Modifier.fillMaxWidth().height(120.dp)) }
                earned!!.isEmpty() -> item {
                    Text("You haven’t earned any badges yet. Keep using Porch: some come by themselves.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = Space.md))
                }
                else -> {
                    item {
                        Row(Modifier.fillMaxWidth().padding(top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                            Text("Earned · ${earned!!.size}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            val allOn = earned!!.all { it.key in shown }
                            TextButton(onClick = { earned!!.forEach { set(it, !allOn) } }) { Text(if (allOn) "Hide all" else "Show all") }
                        }
                    }
                    items(earned!!, key = { it.key }) { b -> BadgeCard(b, on = b.key in shown, enabled = b.key !in busy) { set(b, it) } }
                }
            }
            if (locked.isNotEmpty()) {
                item {
                    Text("Still to earn · ${locked.size}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = Space.md))
                }
                items(locked, key = { "l-" + it.key }) { b -> BadgeCard(b, on = null, enabled = false) {} }
            }
        }
    }
}

/** One badge: a round coloured icon, its name and meaning, and a switch (none for badges not yet earned). */
@Composable
private fun BadgeCard(b: com.porch.app.data.BadgeInfo, on: Boolean?, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val tint = badgeColor(b.icon)
    val dim = on == null
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().then(if (on != null) Modifier.clickable(enabled = enabled) { onToggle(!on) } else Modifier),
    ) {
        Row(Modifier.padding(horizontal = Space.md, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = if (dim) 0.08f else 0.18f)), contentAlignment = Alignment.Center) {
                Icon(if (dim) Icons.Outlined.Lock else badgeIcon(b.icon), null, Modifier.size(22.dp), tint = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else tint)
            }
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(b.name, fontWeight = FontWeight.SemiBold, color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (b.description.isNotBlank()) Text(b.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    when { dim -> "Comes by itself when you get there"; b.automatic -> "Earned by using Porch"; else -> "Given by the Porch team" },
                    style = MaterialTheme.typography.labelSmall, color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant else tint,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (on != null) androidx.compose.material3.Switch(on, onCheckedChange = { onToggle(it) }, enabled = enabled)
        }
    }
}

@Composable
private fun BadgeEditor(p: Profile, onDone: () -> Unit) {
    var all by remember { mutableStateOf<List<com.porch.app.data.BadgeInfo>?>(null) }
    var has by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(p.id) {
        attempt { Repo.allBadges() to Repo.badgeKeys(p.id) }
            .onSuccess { (a, h) -> all = a; has = h }
            .onFailure { AppState.toast(Errors.message(it)); onDone() }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Badges for ${p.displayName}") },
        text = {
            val list = all
            if (list == null) Loading(Modifier.fillMaxWidth().height(80.dp))
            else Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                val manual = list.filter { !it.automatic }
                if (manual.isEmpty()) Text("No badges yet. Create them on the website: Admin → Badges.")
                manual.forEach { b ->
                    val on = b.key in has
                    ListItem(
                        headlineContent = { Text(b.name) },
                        supportingContent = { if (b.description.isNotBlank()) Text(b.description) },
                        trailingContent = {
                            androidx.compose.material3.Switch(on, enabled = busy == null, onCheckedChange = { give ->
                                busy = b.key
                                scope.launch {
                                    attempt { Repo.giveBadge(p.id, b.key, give) }
                                        .onSuccess { has = if (give) has + b.key else has - b.key }
                                        .onFailure { AppState.toast(Errors.message(it)) }
                                    busy = null
                                }
                            })
                        },
                    )
                }
                val auto = list.filter { it.automatic && it.key in has }
                if (auto.isNotEmpty()) Text("Automatic: " + auto.joinToString { it.name },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
}

/** The last view of each profile you opened (memory only, this session), so going back is instant. */
object ProfileMemory {
    data class Seen(
        val profile: Profile, val counts: FollowCounts?, val friend: String?, val following: Boolean,
        val canSee: Boolean, val blocked: Boolean, val activity: SharedActivity?, val mutuals: List<MutualRow>,
    )
    private val seen = object : LinkedHashMap<String, Seen>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Seen>?) = size > 40
    }
    // keyed by the profile in use too: what one of your profiles sees is never shown to another
    @Synchronized fun get(viewer: String, username: String) = seen["$viewer/${username.lowercase()}"]
    @Synchronized fun put(viewer: String, username: String, s: Seen) { seen["$viewer/${username.lowercase()}"] = s }
    @Synchronized fun forget(viewer: String, username: String) { seen.remove("$viewer/${username.lowercase()}") }
    private val badgeCache = object : LinkedHashMap<Pair<String, String>, List<com.porch.app.data.BadgeInfo>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, String>, List<com.porch.app.data.BadgeInfo>>?) = size > 40
    }
    private val countCache = object : LinkedHashMap<String, FollowCounts>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FollowCounts>?) = size > 8
    }
    @Synchronized fun badges(viewer: String, target: String) = badgeCache[viewer to target].orEmpty()
    @Synchronized fun putBadges(viewer: String, target: String, badges: List<com.porch.app.data.BadgeInfo>) { badgeCache[viewer to target] = badges }
    @Synchronized fun ownCounts(viewer: String) = countCache[viewer]
    @Synchronized fun putOwnCounts(viewer: String, counts: FollowCounts) { countCache[viewer] = counts }
    @Synchronized fun clear() { seen.clear(); badgeCache.clear(); countCache.clear() }
}
