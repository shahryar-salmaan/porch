package com.porch.app.ui.home

import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.sendRing
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.StoryGroup
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.pictureTap
import com.porch.app.ui.components.shimmer
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

internal val STORY_COLORS = listOf("#d9692b", "#335577", "#2e9e5b", "#7b5cd6", "#c8412f", "#1f1d1a", "#0a7ea4", "#c2417c", "#b7791f", "#3f51b5")

/** The orange-to-pink ring around someone with a story you haven't seen. */
internal val UnseenRing = Brush.linearGradient(listOf(Color(0xFFFFB347), Color(0xFFFF6B35), Color(0xFFE1306C), Color(0xFF9B4DFF)))

internal fun hexColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFFD9692B))

/** The row of story circles at the top of the feed. */
@Composable
fun StoriesRow(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val version by AppState.version.collectAsState()
    var groups by com.porch.app.ui.components.rememberLast<List<StoryGroup>?>("stories", null)
    var viewing by remember { mutableStateOf<Int?>(null) }
    var making by remember { mutableStateOf(false) }
    val going = com.porch.app.data.BackSends.of(com.porch.app.data.BackSend.STORY, me.id)
    var asking by remember { mutableStateOf(false) }   // one didn't go: again, or not
    val places = remember { StoryPlaces() }
    val scope = rememberCoroutineScope()
    suspend fun load() { StoryTray.load(me.id, evenIfFresh = true); if (groups == null && StoryTray.all(me.id) == null) groups = emptyList() }
    LaunchedEffect(version, me.id) { load() }
    // watched one from a chat: the circle here changes too
    val shared = StoryTray.all(me.id)
    LaunchedEffect(shared, viewing == null) { if (shared != null && viewing == null) groups = shared }

    val list = groups
    val mine = list?.firstOrNull { it.profile.id == me.id }
    val others = list?.filter { it.profile.id != me.id }.orEmpty()
    val canPost = me.ban == null

    LazyRow(
        contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        item(key = "me") {
            StoryCircle(
                name = if (going == null) "Your story" else if (going.problem != null) "Not shared" else "Sharing…", avatarUrl = me.active.avatarUrl, avatarName = me.active.displayName,
                ring = if (mine != null) RingKind.Seen else RingKind.None,
                showAdd = canPost,
                going = going?.far, wrong = going?.problem != null,
                onClick = { if (going?.problem != null) asking = true else if (mine != null) viewing = list!!.indexOf(mine) else if (going != null) AppState.toast("Your story is on its way.") else if (canPost) making = true },
                onAdd = { making = true },
                place = places.of(me.id),
            )
        }
        if (list == null) items(4) { StoryCircleSkeleton() }
        items(others, key = { it.profile.id }) { g ->
            StoryCircle(
                name = g.profile.displayName.substringBefore(' '), avatarUrl = g.profile.avatarUrl, avatarName = g.profile.displayName,
                ring = if (g.unseenClose) RingKind.Close else if (g.unseen) RingKind.Unseen else RingKind.Seen,
                onClick = { viewing = list!!.indexOf(g) },
                modifier = Modifier.animateItem(),
                place = places.of(g.profile.id),
            )
        }
    }

    viewing?.let { start ->
        StoryViewer(list!!, start, onOpenProfile, onClose = { viewing = null; scope.launch { load() } }, places = places)
    }
    if (making) StoryMaker(onClose = { making = false })
    val wrong = going?.problem
    if (asking && wrong != null) com.porch.app.ui.components.PorchDialog(
        onDismissRequest = { asking = false }, title = { Text("Your story wasn't shared") }, text = { Text(wrong) },
        confirmButton = { com.porch.app.ui.components.DialogConfirm({ asking = false; going.again() }) { Text("Try again") } },
        dismissButton = { com.porch.app.ui.components.DialogCancel({ asking = false; going.drop() }) { Text("Delete it") } },
    )
}

/**
 * A profile picture with a story ring when that person has a live story; tapping it opens the story.
 * Without a story it is just the picture.
 */
@Composable
fun StoryAvatar(profileId: String, url: String?, name: String, size: androidx.compose.ui.unit.Dp, onOpenProfile: (String) -> Unit, modifier: Modifier = Modifier) {
    val me = AppState.me
    val version by AppState.version.collectAsState()
    var group by com.porch.app.ui.components.rememberLast<StoryGroup?>("story/$profileId", null)
    var open by remember { mutableStateOf(false) }
    val places = remember { StoryPlaces() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(profileId, version) {
        if (me != null) attempt { Repo.storyGroupFor(me.id, profileId) }.onSuccess { group = it }
    }
    val g = group
    // Every case keeps the same 3 dp gap, so the picture never changes size when the story ring
    // appears after loading (it used to grow a little each time a profile opened).
    val ring = when {
        g == null -> Modifier.border(3.dp, MaterialTheme.colorScheme.background, CircleShape).padding(3.dp)
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
        g.unseenClose -> Modifier.border(3.dp, CloseRing, CircleShape).padding(3.dp)
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
        g.unseen -> Modifier.border(BorderStroke(3.dp, UnseenRing), CircleShape).padding(3.dp)
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
        else -> Modifier.border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(3.dp)
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
    }
    // A frame from the shop has its own shape: a dark disc behind it would show all round it. Only a story's ring stays.
    val framed = com.porch.app.ui.components.wornBy(profileId)["frame"] != null
    val tap = if (g != null) Modifier.pictureTap(size + 6.dp, "Open story") { open = true } else Modifier
    // The ring is behind the picture and nothing is cut round, so a hat or ears from the shop can stick out over it.
    Box(modifier.then(places.of(profileId)).then(tap), contentAlignment = Alignment.Center) {
        if (!framed) Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background, CircleShape).then(ring))
        else if (g != null) Box(Modifier.matchParentSize().then(when {
            g.unseenClose -> Modifier.border(3.dp, CloseRing, CircleShape)
            g.unseen -> Modifier.border(BorderStroke(3.dp, UnseenRing), CircleShape)
            else -> Modifier.border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        }))
        Avatar(url, name, size, Modifier.padding(3.dp), id = profileId)
        // without a frame the picture fills the circle, and a thin line keeps it off the ring
        if (!framed) Box(Modifier.matchParentSize().padding(3.dp).border(2.dp, MaterialTheme.colorScheme.background, CircleShape))
    }
    if (open && g != null) StoryViewer(listOf(g), 0, onOpenProfile, onClose = {
        open = false
        scope.launch { me?.let { m -> attempt { Repo.storyGroupFor(m.id, profileId) }.onSuccess { group = it } } }
    }, places = places)
}

internal enum class RingKind { None, Seen, Unseen, Close }

/** Green, for a Close friends story you haven't seen. */
internal val CloseRing = Color(0xFF1FBF4F)

@Composable
internal fun StoryCircle(
    name: String, avatarUrl: String?, avatarName: String, ring: RingKind, onClick: () -> Unit,
    modifier: Modifier = Modifier, showAdd: Boolean = false, onAdd: () -> Unit = {}, place: Modifier = Modifier,
    going: Float? = null, wrong: Boolean = false,
) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = com.porch.app.ui.components.pressedScale(src, 0.92f)
    Column(modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { scaleX = press; scaleY = press }) {
            val ringMod = if (wrong) Modifier.border(3.dp, MaterialTheme.colorScheme.error, CircleShape)
            else if (going != null) Modifier.sendRing(going, Color(0xFFFF6B35), MaterialTheme.colorScheme.outlineVariant)
            else when (ring) {
                RingKind.Unseen -> Modifier.border(BorderStroke(3.dp, UnseenRing), CircleShape)
                RingKind.Close -> Modifier.border(3.dp, CloseRing, CircleShape)
                RingKind.Seen -> Modifier.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                RingKind.None -> Modifier
            }
            Box(
                place.size(80.dp).then(ringMod).padding(5.dp).clip(CircleShape)
                    .clickable(interactionSource = src, indication = null, onClickLabel = "Open story", onClick = onClick),
            ) { Avatar(avatarUrl, avatarName, 70.dp) }
            if (showAdd) Box(
                Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background).padding(2.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onBackground).clickable(onClickLabel = "Add to your story", onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) { Icon(PorchIcons.Plus, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.background) }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (ring == RingKind.Unseen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StoryCircleSkeleton() {
    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(5.dp).size(70.dp).clip(CircleShape).shimmer())
        Spacer(Modifier.height(6.dp))
        Box(Modifier.size(44.dp, 10.dp).clip(RoundedCornerShape(5.dp)).shimmer())
    }
}

internal fun audienceIcon(a: String) = when (a) {
    "everyone" -> PorchIcons.Globe
    "close_friends" -> PorchIcons.StarFull
    else -> PorchIcons.People
}

/** Your Close friends list: stories shared with "Close friends" go only to them. Only you see it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CloseFriendsSheet(onDismiss: () -> Unit) {
    val me = AppState.me ?: return
    var friends by remember { mutableStateOf<List<com.porch.app.data.FriendRow>?>(null) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    var q by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(me.id, tries) {
        problem = null
        // both or nothing: a list that didn't load must not look like an empty one
        attempt { com.porch.app.data.together({ Repo.closeFriendIds(me.id) }, { Repo.friendLists().filter { it.relation == "friends" && !it.isBot } }) }
            .onSuccess { (ids, people) -> chosen = ids.toSet(); friends = people }
            .onFailure { problem = com.porch.app.data.Errors.message(it) }
    }
    com.porch.app.ui.components.ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
            Text("Close friends" + if (chosen.isNotEmpty()) " · ${chosen.size}" else "",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Text("Stories you share with Close friends go only to the people here. Only you can see this list.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.sm))
            androidx.compose.material3.OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search friends") },
                singleLine = true, shape = RoundedCornerShape(14.dp))
            val list = friends
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 420.dp)) {
                when {
                    list == null && problem != null -> com.porch.app.ui.components.ErrorState(problem!!) { tries++ }
                    list == null -> com.porch.app.ui.components.Loading(Modifier.fillMaxWidth().heightIn(min = 120.dp))
                    list.isEmpty() -> Text("No friends yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = Space.lg))
                    else -> androidx.compose.foundation.lazy.LazyColumn {
                        val shown = list.filter { q.isBlank() || it.displayName.contains(q, true) || it.username.contains(q, true) }
                        items(shown.size, key = { shown[it].id }) { i ->
                            val f = shown[i]
                            val on = f.id in chosen
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                chosen = if (on) chosen - f.id else chosen + f.id
                                scope.launch {
                                    attempt { Repo.setCloseFriend(me.id, f.id, !on) }.onFailure {
                                        chosen = if (on) chosen + f.id else chosen - f.id
                                        AppState.toast(com.porch.app.data.Errors.message(it))
                                    }
                                }
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                com.porch.app.ui.components.Avatar(f.avatarUrl, f.displayName, 40.dp, id = f.id)
                                Spacer(Modifier.width(Space.md))
                                Text(f.displayName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(if (on) Icons.Filled.CheckCircle else PorchIcons.Plus, if (on) "On the list" else "Add",
                                    tint = if (on) CloseRing else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
