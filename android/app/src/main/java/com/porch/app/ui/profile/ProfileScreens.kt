package com.porch.app.ui.profile

import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.settings.ItemRow
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.BadgeMark
import com.porch.app.ui.components.badgeIcon
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.rememberModalBottomSheetState
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.porch.app.ui.components.avatarColor
import com.porch.app.ui.components.ProfileButton
import android.content.Intent
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.compactCount
import com.porch.app.ui.components.shimmer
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
import com.porch.app.ui.components.Text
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
import androidx.compose.ui.focus.focusRequester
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
    /** Beside the picture, under the cover: your own Edit and Share. */
    corner: (@Composable () -> Unit)? = null,
    /** "View as": your own profile, without what only you see. */
    preview: Boolean = false,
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
    val look = com.porch.app.ui.components.wornBy(p.id)   // from the coin shop
    com.porch.app.ui.components.OnWash(look["profile"]) { Column(com.porch.app.ui.components.profileWash(look["profile"])) {
        Box(Modifier.fillMaxWidth().height(192.dp)) {
            // A cover photo, or a soft wash of the person's colour when there isn't one.
            val tint = look["profile"]?.shades?.firstOrNull() ?: avatarColor(p.displayName)
            Box(
                Modifier.fillMaxWidth().height(144.dp)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f)))),
            ) {
                if (p.coverUrl != null) com.porch.app.ui.components.CoverImage(p.coverUrl, "Cover photo")
                look["effect"]?.let { com.porch.app.ui.components.CoverEffect(it, fall = 440.dp) }
            }
            val active by AppState.activeNow.collectAsState()
            Box(Modifier.align(Alignment.BottomStart).offset(x = Space.lg)) {
                com.porch.app.ui.home.StoryAvatar(p.id, p.avatarUrl, p.displayName, 88.dp, onOpenProfile)
                if (p.id != AppState.me?.id) active[p.id]?.let {
                    com.porch.app.ui.components.ActiveDot(it, 20.dp, Modifier.align(Alignment.BottomEnd).offset((-4).dp, (-4).dp))
                }
            }
            if (corner != null) Row(Modifier.align(Alignment.BottomEnd).padding(end = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) { corner() }
        }
        Column(Modifier.padding(horizontal = Space.lg)) {
            Spacer(Modifier.height(Space.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.porch.app.ui.components.BigName(p.displayName, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp), look, Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(Space.xs))
                NameBadges(p.verified, p.isBot, 20.dp)
                if (p.isPrivate) Icon(PorchIcons.Lock, "Private profile", Modifier.padding(start = 4.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val kind = p.verified?.let { verifiedLabel(it) }.orEmpty()
            Text(
                listOfNotNull(
                    "@${p.username}",
                    // "Business · Verified business" says it twice: keep only the second.
                    p.pageCategory.takeIf { p.isPage && it.isNotBlank() && !it.equals(kind, ignoreCase = true) },
                    // staff: Porch's logo beside the name says it, and the "Porch Staff" pill below
                    p.verified?.takeIf { kind.isNotBlank() && it != "staff" }?.let { com.porch.app.ui.components.verifiedWords(it) },
                ).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
            if (p.bio.isNotBlank()) RichText(p.bio, onMention = onOpenProfile, modifier = Modifier.padding(top = Space.sm), style = MaterialTheme.typography.bodyLarge)
            if (activity != null) {
                AssistChip(
                    onClick = {},
                    leadingIcon = { Icon(if (activity.kind == "music") PorchIcons.Music else PorchIcons.Game, null) },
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
                if (!p.isPage && !p.isBot) {   // bots have no friends, only followers
                    Text("  ·  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Friends", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { lists = PeopleTab.Friends }.padding(vertical = 4.dp, horizontal = 2.dp))
                }
            }
            ProfileBadges(p.id, preview)
            p.createdAt?.let { dateText(it).ifBlank { it.take(10) } }?.takeIf { it.isNotBlank() }?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = Space.md)) {
                    Icon(PorchIcons.Calendar, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text("Joined $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            actions()
        }
    } }
}

/** Badges such as Founder and Early member, in small pills; tap one to see what it means. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ProfileBadges(profileId: String, preview: Boolean = false) {
    val viewer = AppState.me?.id ?: return
    val version by AppState.version.collectAsState()
    var badges by remember(viewer, profileId) { mutableStateOf(ProfileMemory.badges(viewer, profileId)) }
    LaunchedEffect(viewer, profileId, version) {
        if (ProfileMemory.takeAsked("$viewer/badges/$profileId")) return@LaunchedEffect
        runCatching { Repo.profileBadges(profileId) }.onSuccess {
            if (AppState.me?.id == viewer) { badges = it; ProfileMemory.putBadges(viewer, profileId, it) }
        }
    }
    val canManage = viewer == profileId && !preview
    var manage by remember(viewer, profileId) { mutableStateOf(false) }
    if (canManage && manage) BadgeVisibility(profileId, badges) { manage = false }
    // Your own badges may all be hidden: then the button stays, so you can show them again.
    var hidden by com.porch.app.ui.components.rememberLast("hidden-badges/$profileId", false)
    LaunchedEffect(viewer, profileId, badges.isEmpty()) {
        if (canManage && badges.isEmpty()) runCatching { Repo.badgeKeys(profileId) }.onSuccess { hidden = it.isNotEmpty() }
    }
    if (badges.isEmpty() && !(canManage && hidden) && !manage) return
    // All hidden: one quiet line, like "Joined" under it.
    if (badges.isEmpty()) {
        Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable { manage = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Hide, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("Your badges are hidden · ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Manage", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        return
    }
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
                    Icon(badgeIcon(b.icon), null, Modifier.size(16.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(b.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        if (canManage) {
            // Put the edit affordance beside the badges, not on a separate full-height row.
            androidx.compose.material3.Surface(
                onClick = { manage = true },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(PorchIcons.Edit, "Manage badges", Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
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
    onOpenShop: () -> Unit,
    onOpenSettings: (String) -> Unit,
    onPreview: () -> Unit = {},
    onEditAbout: () -> Unit = onEditProfile,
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
    var followsMe by remember(me.id, username) { mutableStateOf(seen?.followsMe ?: false) }
    var messageAccess by remember(me.id, username) { mutableStateOf(seen?.profile?.id?.takeIf { seen.canMessage }) }
    var actionsReadyFor by remember(me.id, username) { mutableStateOf(seen?.profile?.id?.takeIf { seen.actionsReady }) }
    // Never opened before, but their name and picture were just on the screen you came from.
    val known = remember(me.id, username) { com.porch.app.data.KnownPeople.get(me.id, username) }
    var actionLoadFailed by remember(me.id, username) { mutableStateOf(false) }
    var canSee by remember(me.id, username) { mutableStateOf(seen?.canSee ?: (ownedProfile != null)) }   // false: a private profile you aren't let into
    var blocked by remember(me.id, username) { mutableStateOf(seen?.blocked ?: false) }
    var activity by remember(me.id, username) { mutableStateOf(seen?.activity) }
    var busy by remember { mutableStateOf(false) }
    var openingChat by remember { mutableStateOf(false) }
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
        attempt {
            kotlinx.coroutines.coroutineScope {
                val first = profile == null
                // Who it is, and everything else about them, asked at the same time when we know who they are.
                val guess = profile?.id ?: known?.id
                val person = async { Repo.profileByUsername(username) }
                var rest = guess?.let { async { profileExtras(me.id, it, first) } }
                val p = person.await()
                if (rest != null && p?.id != guess) { rest.cancel(); rest = null }
                if (p == null) {
                    profile = null; missing = true; error = null
                    ProfileMemory.forget(me.id, username); com.porch.app.data.KnownPeople.forget(me.id, username)
                    return@coroutineScope
                }
                val asked = rest ?: async { profileExtras(me.id, p.id, first) }
                // the cover starts downloading now, so it is there with the page instead of popping in after it
                if (first && !p.isPrivate && !p.coverUrl.isNullOrBlank()) coil3.SingletonImageLoader.get(context).enqueue(coil3.request.ImageRequest.Builder(context)
                    .data(com.porch.app.data.CoverPlace.plain(p.coverUrl)).memoryCachePolicy(coil3.request.CachePolicy.DISABLED).size(64).build())
                // Opening it for the first time: wait a moment so the page appears whole, instead of piece by piece.
                if (first) kotlinx.coroutines.withTimeoutOrNull(2_000) { asked.join() }
                if (profile?.id != p.id) {
                    messageAccess = null; actionsReadyFor = null; actionLoadFailed = false
                    canSee = p.id == me.id || !p.isPrivate
                    counts = null; friend = null; following = false; followsMe = false; blocked = false; activity = null; mutuals = emptyList()
                }
                if (!asked.isCompleted) { profile = p; missing = false; error = null }
                val x = asked.await()
                x.counts?.let { counts = it }
                if (p.id == me.id) { friend = "self"; canSee = true }
                else {
                    canSee = x.canSee ?: !p.isPrivate
                    x.friend?.let { friend = it }
                    x.followsMe?.let { followsMe = it }
                    if (x.counts != null && x.following != null && x.blocked != null) {
                        following = x.following && !x.counts.requested
                        blocked = x.blocked
                        messageAccess = p.id.takeIf { x.canMessage }
                        actionsReadyFor = p.id
                        actionLoadFailed = false
                    } else if (actionsReadyFor != p.id) actionLoadFailed = true
                    // (else: a failed read is not evidence that anything changed, so the buttons stay)
                    mutuals = x.mutuals
                }
                activity = x.activity
                profile = p; missing = false; error = null
                ProfileMemory.put(me.id, username, ProfileMemory.Seen(p, counts, friend, following, canSee, blocked, activity, mutuals,
                    actionsReady = actionsReadyFor == p.id, canMessage = messageAccess == p.id, followsMe = followsMe))
            }
        }.onFailure {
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
            title = { com.porch.app.ui.components.BarTitle(p?.displayName ?: known?.displayName?.takeIf { !missing && error == null } ?: "") },
            navigationIcon = { BackButton(onBack) },
            actions = {
                if (p != null) Box {
                    IconButton(onClick = { menu = true }) { Icon(PorchIcons.More, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Share profile link") }, leadingIcon = { Icon(PorchIcons.Share, null) },
                            onClick = { menu = false; shareProfile(context, p) })
                        if (p.id == me.id && !com.porch.app.data.ViewAs.on) DropdownMenuItem(text = { Text("View as") }, leadingIcon = { Icon(PorchIcons.Eye, null) },
                            onClick = { menu = false; onPreview() })
                        if (listOf("verification.review", "badges.manage", "users.ban", "users.suspend", "notice.send").any { me.can(it) }) DropdownMenuItem(
                            text = { Text("Staff tools") }, leadingIcon = { Icon(PorchIcons.Verified, null) },
                            onClick = { menu = false; staffTools = true })
                        if (!isMe) DropdownMenuItem(text = { Text("Report profile") }, leadingIcon = { Icon(PorchIcons.Flag, null) },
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
            // Their posts start loading together with the profile, not after it.
            if (p == null && known != null && !missing && error == null) profileModel(known.id)
            when {
                error != null && p == null -> ErrorState(error!!) { scope.launch { load() } }
                missing -> EmptyState(PorchIcons.RemovePerson, "Profile not found", "This profile doesn't exist or isn't available.")
                p == null -> ProfileLoadingHeader(known)
                else -> {
                    val model = profileModel(p.id)
                    val requested = counts?.requested == true
                    var tab by rememberSaveable(p.id) { mutableStateOf(false) }
                    val reposts = tab && canSee && !blocked
                    PostList(if (reposts) repostsModel(p.id) else model, onOpenProfile, onOpenPost,
                        if (reposts) "No reposts yet" else if (canSee) "No posts yet" else "This profile is private",
                        when {
                            reposts -> "Posts ${if (isMe) "you repost" else "${p.displayName} reposts"} show here."
                            isMe -> "Share your first post from the Home tab."
                            !canSee && requested -> "Your request is waiting for ${p.displayName} to approve it."
                            !canSee -> "Follow ${p.displayName} to see their posts and stories."
                            else -> "When ${p.displayName} posts, it shows here."
                        },
                        header = {
                            ProfileHeader(if (canSee) p else p.copy(coverUrl = null), counts, activity, onOpenProfile = onOpenProfile,
                                mine = isMe && p.id == me.id, owned = isMe, canSee = canSee, isFriend = friend == "friends",
                                onCountsChanged = { scope.launch { runCatching { Repo.followCounts(p.id) }.onSuccess { counts = it } } },
                                corner = if (p.id == me.id) ({ OwnProfileButtons(onEditProfile, rememberStyle(onOpenShop)) { shareProfile(context, p) } }) else null,
                                actions = {
                                if (me.staffRole == "owner" && !isMe && !p.isBot && !p.isPage) OwnerGlance(p) { staffTools = true }
                                if (!isMe && mutuals.isNotEmpty()) MutualLine(mutuals, onOpenProfile)
                                if (p.id != me.id) Row(Modifier.fillMaxWidth().padding(bottom = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                                    val w = Modifier.weight(1f)
                                    if (isMe && p.id != me.id) {
                                        // Another profile or page of yours: switch to it first, then edit it there.
                                        ProfileButton(if (p.isPage) "Switch to this page" else "Switch to this profile",
                                            { AppState.switchProfile(p.id) }, w, primary = true)
                                        ProfileButton("Share", { shareProfile(context, p) }, w)
                                    } else if (actionsReadyFor != p.id) {
                                        if (actionLoadFailed) {
                                            ProfileButton("Retry profile actions", { act {} }, w, enabled = !busy)
                                        } else {
                                            repeat(if (p.isPage) 1 else 2) { ProfilePlaceholder(w.height(38.dp)) }
                                        }
                                    } else if (blocked) {
                                        ProfileButton("Unblock", { act { Repo.setBlocked(me.id, p.id, false) } }, w, enabled = !busy)
                                    } else {
                                        ProfileButton(
                                            when { requested -> "Requested"; following -> "Following"; followsMe -> "Follow back"; else -> "Follow" },
                                            {
                                                act {
                                                    val start = !following && !requested
                                                    Repo.setFollowing(me.id, p.id, start)
                                                    if (start && p.isPrivate && friend != "friends") AppState.toast("Request sent")
                                                }
                                            }, w,
                                            primary = !following && !requested, enabled = !busy)
                                        if (!p.isPage && messageAccess == p.id) ProfileButton("Message", {
                                            if (!openingChat) { openingChat = true; scope.launch {
                                                attempt { com.porch.app.ui.chats.ChatCache.withPerson(me.id, com.porch.app.ui.chats.PickedPerson(p.id, p.displayName, p.avatarUrl, p.username, p.verified)) }
                                                    .onSuccess(onOpenChat).onFailure { AppState.toast(Errors.message(it)) }
                                                openingChat = false
                                            } }
                                        }, w, waiting = openingChat)
                                    }
                                }
                                if (isMe && p.id == me.id && p.verified == null) {
                                    ProfileButton("Get verified", { onOpenSettings("verification") }, Modifier.fillMaxWidth().padding(bottom = Space.md), icon = PorchIcons.Verified)
                                }
                                if (canSee && !blocked && !p.isPage) AboutCard(p.id, onOpenProfile, onEdit = onEditAbout.takeIf { p.id == me.id })
                                if (canSee && !blocked) com.porch.app.ui.home.HighlightsRow(
                                    com.porch.app.data.MiniProfile(p.id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot),
                                    isMe = p.id == me.id, onOpenProfile = onOpenProfile)
                                if (p.id == me.id) ComposePrompt()
                            })
                            if (canSee && !blocked && !p.isBot) PostsOrReposts(reposts) { tab = it }   // a bot can't repost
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
        onConfirm = { act { Repo.setBlocked(me.id, p.id, true); ProfileMemory.forgetPosts(me.id, p.id) } }, onDismiss = { confirmBlock = false })
}

@Composable
private fun ProfilePlaceholder(modifier: Modifier) {
    Spacer(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

@Composable
private fun profileModel(id: String): PostListModel =
    viewModel(key = "profile-$id") { PostListModel(profileId = id) { before -> Repo.profilePosts(id, before) } }

/** Reposts, in their own tab beside the posts: asked for only when somebody opens it. */
@Composable
private fun repostsModel(id: String): PostListModel =
    viewModel(key = "reposts-$id") { PostListModel { before -> if (before == null) Repo.profileReposts(id) else emptyList() } }

@Composable
internal fun PostsOrReposts(reposts: Boolean, onPick: (Boolean) -> Unit) =
    com.porch.app.ui.components.PillTabs(listOf("Posts", "Reposts"), if (reposts) 1 else 0, { onPick(it == 1) })

/** Everything about a profile besides the profile itself; null = couldn't be read. */
private class ProfileExtras(
    val counts: FollowCounts?, val activity: SharedActivity?, val friend: String?, val following: Boolean?, val followsMe: Boolean?,
    val canSee: Boolean?, val canMessage: Boolean, val blocked: Boolean?, val mutuals: List<MutualRow>,
)

/** Asks for all of it at once. [whole]: also About, badges and highlights, so the page can appear in one go. */
private suspend fun profileExtras(me: String, id: String, whole: Boolean): ProfileExtras = kotlinx.coroutines.coroutineScope {
    val counts = async { attempt { Repo.followCounts(id) }.getOrNull() }
    val activity = async { attempt { Repo.sharedActivity(id) }.getOrNull() }
    val other = id != me
    val friend = if (other) async { attempt { Repo.friendState(id) }.getOrNull() } else null
    val following = if (other) async { attempt { Repo.isFollowing(me, id) }.getOrNull() } else null
    val followsMe = if (other) async { attempt { id in Repo.followersAmong(me, listOf(id)) }.getOrNull() } else null
    val see = if (other) async { attempt { Repo.canSeePrivate(me, id) }.getOrNull() } else null
    val reach = if (other) async { attempt { Repo.canReach(me, id) }.getOrDefault(false) } else null
    val blocked = if (other) async { attempt { Repo.isBlocked(me, id) }.getOrNull() } else null
    val mutuals = if (other) async { attempt { Repo.mutualConnections(id) }.getOrDefault(emptyList()) } else null
    if (whole) {
        // Kept where each part of the page looks for what it showed last time. One that fails is asked again there.
        launch { attempt { Repo.profileBadges(id) }.onSuccess { ProfileMemory.putBadges(me, id, it); ProfileMemory.asked("$me/badges/$id") } }
        launch {
            attempt { Repo.profileHighlights(id) }.onSuccess {
                com.porch.app.ui.components.LastSeen.put("$me/highlights/$id", it); ProfileMemory.asked("$me/highlights/$id")
            }
        }
        launch {
            attempt { Repo.profileDetails(id) }.onSuccess { d ->
                val partner = d?.partner?.let { attempt { Repo.profileById(it) }.getOrNull() }
                keepAbout(me, id, d)
                com.porch.app.ui.components.LastSeen.put("$me/partner/$id", partner)
                if (d?.partner == null || partner != null) ProfileMemory.asked("$me/about/$id")
            }
        }
    }
    ProfileExtras(counts.await(), activity.await(), friend?.await(), following?.await(), followsMe?.await(), see?.await(), reach?.await() == true, blocked?.await(), mutuals?.await().orEmpty())
}

/** The page while it loads: with their picture and name when we already have them, laid out like the real one. */
@Composable
internal fun ProfileLoadingHeader(known: com.porch.app.data.MiniProfile? = null) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(192.dp)) {
            val cover = Modifier.fillMaxWidth().height(144.dp)
            if (known == null) Spacer(cover.background(MaterialTheme.colorScheme.surfaceContainerHigh))
            else {
                val tint = avatarColor(known.displayName)
                Spacer(cover.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f)))))
            }
            Box(Modifier.align(Alignment.BottomStart).offset(x = Space.lg)) {
                if (known != null) com.porch.app.ui.home.StoryAvatar(known.id, known.avatarUrl, known.displayName, 88.dp, onOpenProfile = {})
                else Spacer(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
            }
        }
        Column(Modifier.padding(horizontal = Space.lg)) {
            Spacer(Modifier.height(Space.sm))
            if (known != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.porch.app.ui.components.BigName(known.displayName, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp), com.porch.app.ui.components.wornBy(known.id), Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(Space.xs))
                    NameBadges(known.verified, known.isBot, 20.dp)
                }
                Text("@${known.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            } else {
                ProfilePlaceholder(Modifier.width(180.dp).height(26.dp))
                Spacer(Modifier.height(Space.sm))
                ProfilePlaceholder(Modifier.width(112.dp).height(16.dp))
            }
            Spacer(Modifier.height(Space.lg))
            ProfilePlaceholder(Modifier.width(220.dp).height(16.dp))
            Spacer(Modifier.height(Space.lg))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                repeat(2) { ProfilePlaceholder(Modifier.weight(1f).height(38.dp)) }
            }
            // About, as it will stand here
            Spacer(Modifier.height(Space.md))
            androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(Space.lg), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ProfilePlaceholder(Modifier.width(64.dp).height(16.dp))
                    listOf(0.35f, 0.5f, 0.6f, 0.45f).forEach { w -> Row(verticalAlignment = Alignment.CenterVertically) {
                        ProfilePlaceholder(Modifier.size(18.dp)); Spacer(Modifier.width(Space.md)); ProfilePlaceholder(Modifier.fillMaxWidth(w).height(14.dp))
                    } }
                }
            }
        }
    }
}

/** Opens "Your style" when the button is tapped; null in the owner's read-only view, where nothing can change. */
@Composable
private fun rememberStyle(onShop: () -> Unit): (() -> Unit)? {
    val viewing by com.porch.app.data.ViewAs.now.collectAsState()
    var open by remember { mutableStateOf(false) }
    if (viewing != null) return null
    if (open) com.porch.app.ui.apps.MyStyleSheet(onShop) { open = false }
    return { open = true }
}

/** "Edit profile", your style and a share button, beside your own picture. */
@Composable
internal fun OwnProfileButtons(onEdit: () -> Unit, onStyle: (() -> Unit)? = null, onShare: () -> Unit) {
    ProfileButton("Edit profile", onEdit, icon = PorchIcons.Edit)
    // what you wear from the shop: on and off from here, without going there
    if (onStyle != null) Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Your style", onClick = onStyle), contentAlignment = Alignment.Center) {
        Icon(PorchIcons.Palette, "Your style", Modifier.size(18.dp))
    }
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Share profile", onClick = onShare), contentAlignment = Alignment.Center) {
        Icon(PorchIcons.Share, "Share profile", Modifier.size(18.dp))
    }
}

/** The Profile tab: your profile, switching profiles, and links to settings. */
@Composable
fun MeScreen(
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onEditProfile: () -> Unit,
    onOpenShop: () -> Unit,
    onOpenSettings: (String?) -> Unit,
    onOpenGroups: () -> Unit,
    onOpenNotifications: () -> Unit,
    onPreview: () -> Unit = {},
    onEditAbout: () -> Unit = onEditProfile,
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
                Box { Icon(PorchIcons.Bell, "Notifications"); if (unread > 0) com.porch.app.ui.components.CountBadge(unread, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp)) }
            }
            IconButton(onClick = { switching = true }) { Icon(PorchIcons.Swap, "Switch profile or sign out") }
            if (me.staffRole != null) IconButton(onClick = { onOpenSettings("staff") }) { Icon(PorchIcons.Admin, "Admin") }
            IconButton(onClick = { onOpenSettings(null) }) { Icon(PorchIcons.Settings, "Settings") }
        })
    }) { pad ->
        Box(Modifier.padding(pad)) {
            val model = viewModel(key = "me-${p.id}") { PostListModel(profileId = p.id) { before -> Repo.profilePosts(p.id, before) } }
            var reposts by rememberSaveable(p.id) { mutableStateOf(false) }
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(Unit) {
                com.porch.app.ui.TabReselect.events.collect { if (it == com.porch.app.ui.MeRoute) list.animateScrollToItem(0) }
            }
            PostList(if (reposts) repostsModel(p.id) else model, onOpenProfile, onOpenPost, if (reposts) "No reposts yet" else "No posts yet",
                if (reposts) "Posts you repost show here." else "Share your first post from the Home tab.", state = list, header = {
                ProfileHeader(p, counts, null, onOpenProfile = onOpenProfile, mine = true,
                    onCountsChanged = { scope.launch { refreshCounts() } },
                    corner = { val context = LocalContext.current; OwnProfileButtons(onEditProfile, rememberStyle(onOpenShop)) { shareProfile(context, p) } },
                    actions = {
                    Row(Modifier.fillMaxWidth().padding(bottom = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        ProfileButton("Groups", onOpenGroups, Modifier.weight(1f), icon = PorchIcons.People)
                        // (not in the owner's read-only view)
                        if (!com.porch.app.data.ViewAs.on) ProfileButton("View as", onPreview, Modifier.weight(1f), icon = PorchIcons.Eye)
                    }
                    if (p.verified == null) ProfileButton("Get verified", { onOpenSettings("verification") }, Modifier.fillMaxWidth().padding(bottom = Space.md), icon = PorchIcons.Verified)
                    // your About details, as others see them (fill them in from Edit profile)
                    if (!p.isPage) AboutCard(p.id, onOpenProfile, onEdit = onEditAbout)
                    com.porch.app.ui.home.HighlightsRow(
                        com.porch.app.data.MiniProfile(p.id, p.username, p.displayName, p.avatarUrl, p.verified, p.isBot),
                        isMe = true, onOpenProfile = onOpenProfile)
                    ComposePrompt()
                })
                PostsOrReposts(reposts) { reposts = it }
            })
        }
    }
    if (switching) PorchSheet(if (me.profiles.size > 1) "Switch profile" else "Your profile", onDismiss = { switching = false }) { close ->
        ProfileChoices(me.profiles, me.id, onPick = { id -> close { if (id != me.id) AppState.switchProfile(id) } },
            onAdd = { close { onOpenSettings("profile") } },
            accounts = { if (!com.porch.app.data.ViewAs.on) com.porch.app.ui.auth.KeptAccounts(removable = false) },
            onAddAccount = { close { com.porch.app.data.Accounts.adding.value = true } }.takeIf { !com.porch.app.data.ViewAs.on }, onSignOut = { close { confirmSignOut = true } })
    }
    if (confirmSignOut) {
        val context = LocalContext.current
        ConfirmDialog("Sign out?", com.porch.app.ui.auth.signOutWords(), "Sign out",
            onConfirm = { AppState.signOut { com.porch.app.notify.PushTokens.unregister(context) } }, onDismiss = { confirmSignOut = false })
    }
}

/** Your profiles and pages with the one in use ticked, then adding another and signing out. */
@Composable
internal fun ProfileChoices(profiles: List<Profile>, current: String, onPick: (String) -> Unit, onAdd: () -> Unit, onSignOut: () -> Unit,
    accounts: @Composable () -> Unit = {}, onAddAccount: (() -> Unit)? = null) {
    Column(Modifier.padding(horizontal = Space.sm)) {
        profiles.forEach { pr ->
            val on = pr.id == current
            ItemRow(pr.displayName, "@${pr.username}" + if (pr.isPage) " · Page" else "", leading = { Avatar(pr.avatarUrl, pr.displayName, 48.dp, id = pr.id) },
                trailing = { com.porch.app.ui.components.PickMark(on) }, modifier = Modifier.semantics { selected = on }, onClick = { onPick(pr.id) })
        }
        accounts()   // other accounts kept on this phone
        androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        if (onAddAccount != null) ItemRow("Add another account", icon = PorchIcons.AddPeople, onClick = onAddAccount)
        ItemRow("Add a profile or page", icon = PorchIcons.Plus, onClick = onAdd)
        ItemRow("Sign out", icon = PorchIcons.Leave, danger = true, onClick = onSignOut)
    }
}

/** Change name, @username, bio, picture and cover photo. */
@Composable
fun EditProfileScreen(onBack: () -> Unit, onOpenShop: () -> Unit, atAbout: Boolean = false) {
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
    // a new cover is positioned in its wide frame, and the one you have can be positioned again
    var croppingCover by remember { mutableStateOf<Uri?>(null) }
    var coverFrom by remember { mutableStateOf<Uri?>(null) }   // the whole photo behind a new cover
    // a moving one isn't cut (it would stop), only placed: true for a new one, false for the one you have
    var placing by remember { mutableStateOf<Pair<Uri, Boolean>?>(null) }
    var coverPlace by remember { mutableStateOf(com.porch.app.data.CoverPlace.of(p.coverUrl)) }
    placing?.let { (u, new) ->
        com.porch.app.ui.components.PhotoCropDialog(u, cover = true, place = if (new) null else coverPlace,
            onPlace = { coverPlace = it; if (new) { cover = u; coverFrom = null; removeCover = false }; placing = null }, onCancel = { placing = null })
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it == null) return@rememberLauncherForActivityResult
        if (com.porch.app.ui.components.typeOf(context, it) == "image/gif") placing = it to true else croppingCover = it
    }
    croppingCover?.let { u ->
        com.porch.app.ui.components.PhotoCropDialog(u, cover = true, onDone = { cover = it; coverFrom = u; removeCover = false; croppingCover = null }, onCancel = { croppingCover = null })
    }
    // moving pictures stay whole: cutting one would stop it
    val coverMoves = coverFrom == null && (cover != null || com.porch.app.data.CoverPlace.moves(p.coverUrl))
    fun adjustCover() {
        val from = coverFrom
        val new = cover
        val now = p.coverUrl
        if (from != null) croppingCover = from
        else if (new != null) placing = new to false
        else if (now != null) scope.launch {
            attempt { com.porch.app.ui.components.photoAsFile(context, com.porch.app.data.CoverPlace.plain(now)) }.onSuccess { if (coverMoves) placing = it to false else croppingCover = it }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    val coverMoved = cover == null && !removeCover && coverMoves && coverPlace != com.porch.app.data.CoverPlace.of(p.coverUrl)
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    var rules by remember(p.id) { mutableStateOf(com.porch.app.data.NameRules()) }
    LaunchedEffect(p.id) { attempt { com.porch.app.data.NameRules.mine() }.onSuccess { rules = it } }
    val nameWait = rules.nameWait().takeIf { name.trim() != p.displayName }
    LaunchedEffect(username, rules) {
        usernameNote = when {
            username == p.username -> null
            rules.usernameFrom != null -> rules.usernameWait()
            !validUsername(username) -> "3–20 letters, numbers, dots, dashes or underscores. Can't end in \"bot\"."
            else -> {
                kotlinx.coroutines.delay(400)
                when (runCatching { Repo.usernameStatus(username) }.getOrNull()) {
                    "taken" -> "That username isn't available."
                    "ok", "available" -> null
                    null -> null
                    else -> "That username can't be used."
                }
            }
        }
    }

    val profileChanged = name != p.displayName || username != p.username || bio != p.bio ||
        avatar != null || cover != null || removeAvatar || removeCover || coverMoved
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
                        put("cover_url", Repo.uploadPhoto(p.id, b, gif) + if (gif) coverPlace.words else "")
                    } else if (removeCover) put("cover_url", null as String?)
                    else if (coverMoved) put("cover_url", com.porch.app.data.CoverPlace.plain(p.coverUrl!!) + coverPlace.words)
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
    val canSave = !busy && changed && name.isNotBlank() && usernameNote == null && nameWait == null
    // "name", "username", "bio", "picture" or "cover": its sheet is open
    var part by remember { mutableStateOf<String?>(null) }
    var styling by remember { mutableStateOf(false) }
    val viewing by com.porch.app.data.ViewAs.now.collectAsState()
    // not to the shop with unsaved changes: they would be lost
    if (styling) com.porch.app.ui.apps.MyStyleSheet(onOpenShop.takeIf { !changed }) { styling = false }
    val hasAvatar = avatar != null || (p.avatarUrl != null && !removeAvatar)
    val hasCover = cover != null || (p.coverUrl != null && !removeCover)
    // Nothing there yet: straight to your photos. Otherwise choose between a new one and none.
    fun openPart(key: String) {
        when {
            key == "picture" && !hasAvatar -> pickAvatar.launch(image)
            key == "cover" && !hasCover -> pickCover.launch(image)
            else -> { val a = AboutPart.entries.firstOrNull { it.name == key }; if (a != null) about.editing = a else part = key }
        }
    }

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
        val place = rememberScrollState()
        var aboutTop by remember { mutableStateOf(0) }
        // from "Edit" in the About box: straight to that part, once
        var arrived by rememberSaveable { mutableStateOf(!atAbout) }
        LaunchedEffect(aboutTop, about.loaded) { if (!arrived && about.loaded && aboutTop > 0) { place.scrollTo(aboutTop); arrived = true } }
        Column(Modifier.padding(pad).consumeWindowInsets(pad).verticalScroll(place)) {
            val tint = avatarColor(name.ifBlank { p.displayName })
            Box(Modifier.fillMaxWidth().height(190.dp)) {
                Box(
                    Modifier.padding(horizontal = Space.md).fillMaxWidth().height(150.dp).clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f))))
                        .clickable(onClickLabel = "Change cover photo") { openPart("cover") },
                ) {
                    val c: Any? = cover ?: if (removeCover) null else p.coverUrl
                    if (c != null) com.porch.app.ui.components.CoverImage(c, "Cover photo", coverPlace)
                    Row(
                        Modifier.align(Alignment.BottomEnd).padding(Space.sm)
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(PorchIcons.Camera, null, Modifier.size(16.dp), tint = androidx.compose.ui.graphics.Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(if (c != null) "Change cover" else "Add cover", color = androidx.compose.ui.graphics.Color.White,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                Box(Modifier.align(Alignment.BottomStart).offset(x = Space.lg + Space.md)
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Change profile picture") { openPart("picture") }) {
                    // with the frame they wear, as others see it
                    Box((if (com.porch.app.ui.components.wornBy(p.id)["frame"] == null) Modifier.background(MaterialTheme.colorScheme.background, CircleShape) else Modifier).padding(4.dp)) {
                        Avatar(avatar?.toString() ?: if (removeAvatar) null else p.avatarUrl, name, 88.dp, id = p.id)
                    }
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(30.dp).background(MaterialTheme.colorScheme.onSurface, CircleShape)
                            .border(3.dp, MaterialTheme.colorScheme.background, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(PorchIcons.Camera, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.surface) }
                }
            }
            if (!p.isPage && about.loaded) CompletionCard(profileSteps(hasAvatar, hasCover, bio, about), ::openPart)
            // still loading (only the very first time): its room is kept, so nothing below is pushed down when it comes
            else if (!p.isPage && !about.failed) Box(Modifier.alpha(0f).clearAndSetSemantics {}) { CompletionCard(profileSteps(false, false, "", about)) {} }
            com.porch.app.ui.settings.SettingsCard("Profile") {
                ItemRow("Name", nameWait ?: name.ifBlank { "Add your name" }, PorchIcons.IdCard, danger = name.isBlank() || nameWait != null, onClick = { part = "name" })
                ItemRow("Username", usernameNote ?: "@$username", PorchIcons.At, danger = usernameNote != null, onClick = { part = "username" })
                ItemRow("Bio", bio.trim().ifEmpty { "A few words about you" }, PorchIcons.NotePen, onClick = { part = "bio" })
                if (viewing == null) ItemRow("Your style", com.porch.app.ui.components.wornBy(p.id).values.joinToString { it.name }.ifEmpty { "Frame, font, colours and effects" }, PorchIcons.Palette, onClick = { styling = true })
            }
            com.porch.app.ui.components.GrowIn(error) {
                Text(it, Modifier.padding(horizontal = Space.xl, vertical = Space.sm), color = MaterialTheme.colorScheme.error)
            }
            if (!p.isPage) Column(Modifier.onPlaced { aboutTop = it.positionInParent().y.toInt() }) { AboutEditor(about) }
            Spacer(Modifier.height(Space.xl))
        }
    }
    when (val k = part) {
        "picture", "cover" -> PorchSheet(if (k == "picture") "Profile picture" else "Cover photo", onDismiss = { part = null }) { close ->
            Column(Modifier.padding(horizontal = Space.sm)) {
                ItemRow("Choose a new photo", icon = PorchIcons.Photo, onClick = { close { if (k == "picture") pickAvatar.launch(image) else pickCover.launch(image) } })
                if (k == "cover") ItemRow("Adjust position", icon = PorchIcons.Crop, onClick = { close { adjustCover() } })
                ItemRow(if (k == "picture") "Remove picture" else "Remove cover", icon = PorchIcons.Trash, danger = true, onClick = {
                    close { if (k == "picture") { avatar = null; removeAvatar = true } else { cover = null; coverFrom = null; removeCover = true } }
                })
            }
        }
        "name" -> FieldSheet("Name", name, { name = it.take(40) }, onDismiss = { part = null }, note = "${name.length}/40. ${rules.nameWait() ?: rules.nameNote}".trimEnd(' ', '.'), error = nameWait, capitals = true)
        "username" -> FieldSheet("Username", username, { username = cleanUsername(it) }, onDismiss = { part = null }, prefix = "@", error = usernameNote,
            note = BuildConfig.SITE_URL.trimEnd('/').takeIf { it.startsWith("http") && username.isNotBlank() }?.let { "${it.substringAfter("://")}/#/u/$username" }.orEmpty() + (rules.usernameWait() ?: rules.usernameNote).let { if (it.isEmpty()) "" else "\n$it" })
        "bio" -> FieldSheet("Bio", bio, { bio = it.take(160) }, onDismiss = { part = null }, note = "${bio.length}/160", hint = "A few words about you", lines = 4)
    }
    if (askDiscard) PorchDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text("Discard changes?") },
        text = { Text("Your edits to your profile and About won't be saved.") },
        confirmButton = { DialogConfirm(danger = true, onClick = { askDiscard = false; onBack() }) { Text("Discard") } },
        dismissButton = { DialogCancel(onClick = { askDiscard = false }) { Text("Keep editing") } },
    )
}

/** How far along the profile is: one piece of the bar for each thing. Tap it to add the next one. */
@Composable
internal fun CompletionCard(steps: List<ProfileStep>, onNext: (String) -> Unit) {
    val next = steps.firstOrNull { !it.done } ?: return
    val done = steps.count { it.done }
    Column(
        Modifier.padding(horizontal = Space.lg).padding(top = Space.md).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClickLabel = next.next) { onNext(next.key) }.padding(Space.lg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Complete your profile", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("$done of ${steps.size}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(steps.size) { i ->
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape)
                    .background(if (i < done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(next.next, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Icon(PorchIcons.Right, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** One text box in a sheet, with the keyboard ready. */
@Composable
private fun FieldSheet(
    title: String, value: String, onChange: (String) -> Unit, onDismiss: () -> Unit, note: String = "", error: String? = null,
    prefix: String? = null, hint: String? = null, lines: Int = 1, capitals: Boolean = false,
) = PorchSheet(title, onDismiss = onDismiss) { close ->
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // at once: the keyboard and the sheet come up together, not one after the other
    LaunchedEffect(Unit) { repeat(2) { androidx.compose.runtime.withFrameNanos { } }; runCatching { focus.requestFocus() } }
    // typing goes on after the last letter, not before the first
    var box by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
    if (box.text != value) box = box.copy(text = value, selection = androidx.compose.ui.text.TextRange(minOf(box.selection.end, value.length)))
    Column(Modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        OutlinedTextField(box, { box = it; if (it.text != value) onChange(it.text) }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 6, shape = RoundedCornerShape(14.dp),
            prefix = prefix?.let { { Text(it) } }, placeholder = hint?.let { { Text(it) } }, isError = error != null,
            supportingText = { Text(error ?: note) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                capitalization = when { capitals -> androidx.compose.ui.text.input.KeyboardCapitalization.Words
                    lines > 1 -> androidx.compose.ui.text.input.KeyboardCapitalization.Sentences
                    else -> androidx.compose.ui.text.input.KeyboardCapitalization.None },
                imeAction = if (lines == 1) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Default),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { close {} }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus))
        DialogConfirm(onClick = { close {} }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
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
            ExtendedFloatingActionButton(onClick = onCreate, icon = { Icon(PorchIcons.Plus, null) }, text = { Text("New group") },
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
                            Icon(PorchIcons.People, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Text(com.porch.app.data.initialsOf(name, 1), color = androidx.compose.ui.graphics.Color.White,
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
                if (private) Icon(PorchIcons.Lock, "Private", Modifier.padding(start = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
    var ownerEditing by remember { mutableStateOf(false) }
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
            if (member && g != null) ExtendedFloatingActionButton(onClick = { onCompose(g.id) }, icon = { Icon(PorchIcons.Edit, null) }, text = { Text("Post") },
                containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(20.dp))
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && g == null -> ErrorState(error!!) { scope.launch { load() } }
                missing -> EmptyState(PorchIcons.People, "Group not found", "It may have been deleted.")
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
                                    Icon(if (g.privacy == "private") PorchIcons.Lock else PorchIcons.Globe, null,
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
                                        Modifier.fillMaxWidth(), primary = true, enabled = !busy, icon = PorchIcons.Plus)
                                    membership?.status == "pending" -> ProfileButton("Requested · Cancel",
                                        { act { Repo.leaveCommunity(g.id) } }, Modifier.fillMaxWidth(), enabled = !busy)
                                    else -> Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                                        ProfileButton("Joined", { confirmLeave = true }, Modifier.weight(1f), enabled = !busy, icon = PorchIcons.Check)
                                        if (membership?.role == "admin" || membership?.role == "moderator")
                                            ProfileButton("Manage", { managing = true }, Modifier.weight(1f), primary = true)
                                        ProfileButton("Share", { shareGroup(context, g) }, Modifier.weight(1f), icon = PorchIcons.Share)
                                    }
                                }
                            }
                            if (AppState.me?.staffRole == "owner" && membership?.role != "admin") TextButton(onClick = { ownerEditing = true }, modifier = Modifier.padding(horizontal = Space.sm)) { Text("Edit as Porch (owner)") }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                    if (canSee) {
                        val model = viewModel(key = "group-${g.id}") { PostListModel(load = { before -> Repo.groupPosts(g.id, before) }, showGroups = false) }
                        PostList(model, onOpenProfile, onOpenPost, "No posts yet", "Be the first to post in this group.", header = header,
                            canModerate = membership?.role == "admin" || membership?.role == "moderator")
                    } else Column { header(); EmptyState(PorchIcons.People, "This group is private", "Join to see its posts.") }
                }
            }
        }
    }
    if (ownerEditing && g != null) com.porch.app.ui.components.OwnerGroupEdit(g, onDismiss = { ownerEditing = false }) { scope.launch { load() } }
    if (managing && g != null) GroupManageSheet(g, membership?.role ?: "member", onDismiss = { managing = false },
        onChanged = { scope.launch { load() } }, onOpenProfile = { managing = false; onOpenProfile(it) })
    if (confirmLeave && g != null) ConfirmDialog("Leave ${g.name}?", "You can ask to join again later.", "Leave", danger = true,
        onConfirm = { act { Repo.leaveCommunity(g.id) } }, onDismiss = { confirmLeave = false })
    if (joining && g != null) {
        var answer by remember { mutableStateOf("") }
        val needAnswer = g.joinQuestion.isNotBlank()
        PorchDialog(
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
                DialogConfirm(onClick = { joining = false; act { Repo.joinCommunity(g.id, answer.trim()) } },
                    enabled = !needAnswer || answer.isNotBlank()) { Text(if (g.rules.isNotBlank()) "Agree and ask" else "Ask to join") }
            },
            dismissButton = { DialogCancel(onClick = { joining = false }) { Text("Cancel") } },
        )
    }
}

/** The group's rules, numbered, folded after three. */
@Composable
private fun GroupRulesCard(rules: String, modifier: Modifier = Modifier) {
    // the list numbers them, so a number someone typed ("1. Be kind") goes
    val lines = rules.lines().map { it.trim().replace(Regex("""^\d{1,2}[.)]\s+"""), "") }.filter { it.isNotEmpty() }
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
        Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().verticalScroll(rememberScrollState()).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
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
            PrivacyOption(PorchIcons.Globe, "Public", "Anyone can see posts. Anyone can join.", privacy == "public") { privacy = "public" }
            PrivacyOption(PorchIcons.Lock, "Private", "Only members see posts. You approve who joins.", privacy == "private") { privacy = "private" }
            com.porch.app.ui.components.GrowIn(error) { Text(it, color = MaterialTheme.colorScheme.error) }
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
            Avatar(me.active.avatarUrl, me.active.displayName, 32.dp, id = me.active.id)
            Spacer(Modifier.width(Space.md))
            Text("What's on your mind?", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Icon(PorchIcons.Photo, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val list = if (rest > 0) names.joinToString(", ") + " and $rest " + (if (rest == 1) "other" else "others") else names.joinToString(" and ")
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
    if (open) PorchSheet("People you know · ${rows.size}", scroll = false, onDismiss = { open = false }) { close ->
        LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = Space.sm)) {
            items(rows, key = { it.id }) { r ->
                com.porch.app.ui.components.PersonRow(r.avatarUrl, r.displayName, r.username, r.verified,
                    trailing = if (r.relation == "friends") ({ Text("Friends", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }) else null) {
                    close { onOpenProfile(r.username) }
                }
            }
        }
    }
}

/**
 * "Your badges": every badge you have as a card (what it means, a switch to show it on
 * your name) and a live preview of your name. Badges are given, not chased: never list ones the
 * person doesn't have. Hiding a badge only hides it: it stays theirs, and verification is never touched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BadgeVisibility(id: String, visible: List<com.porch.app.data.BadgeInfo>, close: () -> Unit) {
    var shown by remember(visible) { mutableStateOf(visible.map { it.key }.toSet()) }
    var earned by remember { mutableStateOf<List<com.porch.app.data.BadgeInfo>?>(null) }
    var busy by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()
    val me = AppState.me?.active
    LaunchedEffect(id) {
        attempt {
            val keys = Repo.badgeKeys(id)
            Repo.allBadges().filter { it.key in keys }
        }.onSuccess { earned = it }.onFailure { AppState.toast(Errors.message(it)); close() }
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
                        Avatar(me.avatarUrl, me.displayName, 44.dp, id = me.id)
                        Spacer(Modifier.width(Space.md))
                        Column(Modifier.weight(1f)) {
                            Text("Preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(me.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                earned.orEmpty().filter { it.key in shown }.take(4).forEach { b ->
                                    Icon(badgeIcon(b.icon), b.name, Modifier.padding(start = 4.dp).size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            when {
                earned == null -> item { Loading(Modifier.fillMaxWidth().height(120.dp)) }
                earned!!.isEmpty() -> item {
                    Text("You don’t have any badges.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = Space.md))
                }
                else -> {
                    item {
                        Row(Modifier.fillMaxWidth().padding(top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            val allOn = earned!!.all { it.key in shown }
                            TextButton(onClick = { earned!!.forEach { set(it, !allOn) } }) { Text(if (allOn) "Hide all" else "Show all") }
                        }
                    }
                    items(earned!!, key = { it.key }) { b -> BadgeCard(b, on = b.key in shown, enabled = b.key !in busy) { set(b, it) } }
                }
            }
        }
    }
}

/** One badge: its icon, name and meaning, and a switch. */
@Composable
private fun BadgeCard(b: com.porch.app.data.BadgeInfo, on: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onToggle(!on) },
    ) {
        Row(Modifier.padding(horizontal = Space.md, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BadgeMark(b.icon)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(b.name, fontWeight = FontWeight.SemiBold)
                if (b.description.isNotBlank()) Text(b.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(on, onCheckedChange = { onToggle(it) }, enabled = enabled)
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
    PorchSheet("Badges for ${p.displayName}", onDismiss = onDone) {
        val list = all
        if (list == null) Loading(Modifier.fillMaxWidth().height(120.dp))
        else Column(Modifier.padding(horizontal = Space.sm)) {
            val manual = list.filter { !it.automatic }
            if (manual.isEmpty()) com.porch.app.ui.components.SheetNote("No badges yet. Create them on the website: Admin → Badges.")
            manual.forEach { b ->
                com.porch.app.ui.settings.ToggleRow(b.name, b.key in has, b.description.ifBlank { null }, enabled = busy == null) { give ->
                    busy = b.key
                    scope.launch {
                        attempt { Repo.giveBadge(p.id, b.key, give) }
                            .onSuccess { has = if (give) has + b.key else has - b.key }
                            .onFailure { AppState.toast(Errors.message(it)) }
                        busy = null
                    }
                }
            }
            val auto = list.filter { it.automatic && it.key in has }
            if (auto.isNotEmpty()) com.porch.app.ui.components.SheetNote("Automatic: " + auto.joinToString { it.name })
        }
    }
}

/** The last view of each profile you opened (memory only, this session), so going back is instant. */
object ProfileMemory {
    data class Seen(
        val profile: Profile, val counts: FollowCounts?, val friend: String?, val following: Boolean,
        val canSee: Boolean, val blocked: Boolean, val activity: SharedActivity?, val mutuals: List<MutualRow>,
        /** Follow, Message and so on were known, so they can be shown again at once. */
        val actionsReady: Boolean = false, val canMessage: Boolean = false, val followsMe: Boolean = false,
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
    private val postCache = object : LinkedHashMap<String, Pair<List<com.porch.app.data.FeedPost>, com.porch.app.data.FeedPost?>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<List<com.porch.app.data.FeedPost>, com.porch.app.data.FeedPost?>>?) = size > 30
    }
    /** The first posts of a profile and the pinned one, as last seen. */
    @Synchronized fun posts(viewer: String, target: String) = postCache["$viewer/$target"]
    @Synchronized fun putPosts(viewer: String, target: String, posts: List<com.porch.app.data.FeedPost>, pinned: com.porch.app.data.FeedPost?) { postCache["$viewer/$target"] = posts to pinned }
    @Synchronized fun forgetPosts(viewer: String, target: String) { postCache.remove("$viewer/$target") }

    // Parts the profile page already asked for while it opened: the part itself then doesn't ask a second time.
    private val justAsked = HashMap<String, Long>()
    @Synchronized fun asked(what: String) { justAsked[what] = System.nanoTime() }
    @Synchronized fun takeAsked(what: String): Boolean = justAsked.remove(what)?.let { System.nanoTime() - it < 10_000_000_000L } == true
    @Synchronized fun badges(viewer: String, target: String) = badgeCache[viewer to target].orEmpty()
    @Synchronized fun putBadges(viewer: String, target: String, badges: List<com.porch.app.data.BadgeInfo>) { badgeCache[viewer to target] = badges }
    @Synchronized fun ownCounts(viewer: String) = countCache[viewer]
    @Synchronized fun putOwnCounts(viewer: String, counts: FollowCounts) { countCache[viewer] = counts }
    @Synchronized fun clear() { seen.clear(); badgeCache.clear(); countCache.clear(); postCache.clear(); justAsked.clear() }
}
