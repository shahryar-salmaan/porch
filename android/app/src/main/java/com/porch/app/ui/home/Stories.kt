package com.porch.app.ui.home

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.Story
import com.porch.app.data.StoryGroup
import com.porch.app.data.StoryView
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.shimmer
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val STORY_MS = 5000
private val STORY_COLORS = listOf("#d9692b", "#335577", "#2e9e5b", "#7b5cd6", "#c8412f", "#1f1d1a")

/** The orange-to-pink ring around someone with a story you haven't seen. */
private val UnseenRing = Brush.linearGradient(listOf(Color(0xFFFFB347), Color(0xFFFF6B35), Color(0xFFE1306C)))

private fun hexColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFFD9692B))

/** The row of story circles at the top of the feed. */
@Composable
fun StoriesRow(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val version by AppState.version.collectAsState()
    var groups by com.porch.app.ui.components.rememberLast<List<StoryGroup>?>("stories", null)
    var viewing by remember { mutableStateOf<Int?>(null) }
    var making by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load() { attempt { Repo.storyGroups(me.id) }.onSuccess { groups = it }.onFailure { if (groups == null) groups = emptyList() } }
    LaunchedEffect(version, me.id) { load() }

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
                name = "Your story", avatarUrl = me.active.avatarUrl, avatarName = me.active.displayName,
                ring = if (mine != null) RingKind.Seen else RingKind.None,
                showAdd = canPost,
                onClick = { if (mine != null) viewing = list!!.indexOf(mine) else if (canPost) making = true },
                onAdd = { making = true },
            )
        }
        if (list == null) items(4) { StoryCircleSkeleton() }
        items(others, key = { it.profile.id }) { g ->
            StoryCircle(
                name = g.profile.displayName.substringBefore(' '), avatarUrl = g.profile.avatarUrl, avatarName = g.profile.displayName,
                ring = if (g.unseenClose) RingKind.Close else if (g.unseen) RingKind.Unseen else RingKind.Seen,
                onClick = { viewing = list!!.indexOf(g) },
                modifier = Modifier.animateItem(),
            )
        }
    }

    viewing?.let { start ->
        StoryViewer(list!!, start, onOpenProfile, onClose = { viewing = null; scope.launch { load() } })
    }
    if (making) StoryMaker(onClose = { making = false }, onPosted = { scope.launch { load() } })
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
    Box(
        modifier.clip(CircleShape).background(MaterialTheme.colorScheme.background).then(ring)
            .then(if (g != null) Modifier.clickable(onClickLabel = "Open story") { open = true } else Modifier),
    ) { Avatar(url, name, size) }
    if (open && g != null) StoryViewer(listOf(g), 0, onOpenProfile, onClose = {
        open = false
        scope.launch { me?.let { m -> attempt { Repo.storyGroupFor(m.id, profileId) }.onSuccess { group = it } } }
    })
}

private enum class RingKind { None, Seen, Unseen, Close }

/** Green, for a Close friends story you haven't seen. */
private val CloseRing = Color(0xFF1FBF4F)

@Composable
private fun StoryCircle(
    name: String, avatarUrl: String?, avatarName: String, ring: RingKind, onClick: () -> Unit,
    modifier: Modifier = Modifier, showAdd: Boolean = false, onAdd: () -> Unit = {},
) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = com.porch.app.ui.components.pressedScale(src, 0.92f)
    Column(modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { scaleX = press; scaleY = press }) {
            val ringMod = when (ring) {
                RingKind.Unseen -> Modifier.border(BorderStroke(2.5.dp, UnseenRing), CircleShape)
                RingKind.Close -> Modifier.border(2.5.dp, CloseRing, CircleShape)
                RingKind.Seen -> Modifier.border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                RingKind.None -> Modifier
            }
            Box(
                Modifier.size(68.dp).then(ringMod).padding(4.dp).clip(CircleShape)
                    .clickable(interactionSource = src, indication = null, onClickLabel = "Open story", onClick = onClick),
            ) { Avatar(avatarUrl, avatarName, 60.dp) }
            if (showAdd) Box(
                Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background).padding(2.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onBackground).clickable(onClickLabel = "Add to your story", onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Add, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.background) }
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
    Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(4.dp).size(60.dp).clip(CircleShape).shimmer())
        Spacer(Modifier.height(6.dp))
        Box(Modifier.size(44.dp, 10.dp).clip(RoundedCornerShape(5.dp)).shimmer())
    }
}

/** Full-screen stories: tap right for next, left for back, hold to pause, swipe down to close. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoryViewer(groups: List<StoryGroup>, start: Int, onOpenProfile: (String) -> Unit, onClose: () -> Unit, startStory: Long? = null) {
    val me = AppState.me ?: return
    var gi by remember { mutableIntStateOf(start) }
    // a given story (opened from a chat reply), else the first one not seen yet
    var si by remember { mutableIntStateOf(
        (startStory?.let { id -> groups[start].stories.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
            ?: groups[start].stories.indexOfFirst { it.id !in groups[start].seen }).coerceAtLeast(0)) }
    var forward by remember { mutableStateOf(true) }
    var holding by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var viewers by remember { mutableStateOf<List<StoryView>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var staffRemoving by remember { mutableStateOf(false) }
    val seenNow = remember { mutableSetOf<Long>() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val dragY = remember { Animatable(0f) }
    val density = LocalDensity.current

    val group = groups.getOrNull(gi)
    val story = group?.stories?.getOrNull(si)
    val mine = group?.profile?.id == me.id

    fun next() {
        val g = groups.getOrNull(gi) ?: return onClose()
        if (si + 1 < g.stories.size) si++
        else if (gi + 1 < groups.size) { forward = true; gi++; si = 0 }
        else onClose()
    }
    fun prev() {
        if (si > 0) si--
        else if (gi > 0) { forward = false; gi--; si = 0 }
    }

    // Each story gets its own timer; holding, typing or looking at viewers pauses it.
    val progress = remember(gi, si) { Animatable(0f) }
    LaunchedEffect(gi, si) {
        val s = story ?: return@LaunchedEffect
        if (!mine && s.id !in group!!.seen && seenNow.add(s.id)) Repo.markStorySeen(s.id, me.id)
    }
    val paused = holding || dragging || typing || viewers != null || confirmDelete
    LaunchedEffect(gi, si, paused) {
        if (paused || story == null) return@LaunchedEffect
        val left = ((1f - progress.value) * STORY_MS).roundToInt()
        progress.animateTo(1f, tween(left, easing = LinearEasing))
        next()
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val fade = 1f - (dragY.value / with(density) { 600.dp.toPx() }).coerceIn(0f, 0.6f)
        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade)).navigationBarsPadding().imePadding()) {
            AnimatedContent(
                targetState = gi,
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(320)) { it * dir } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(320)) { -it * dir / 3 } + fadeOut(tween(200)))
                },
                label = "storyGroup",
                // Measure the dynamic controls first; the story gets only the space left above them.
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .offset { IntOffset(0, dragY.value.roundToInt()) }
                    .graphicsLayer { val k = 1f - (dragY.value / 4000f).coerceIn(0f, 0.12f); scaleX = k; scaleY = k }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = true },
                            onDragEnd = {
                                dragging = false
                                if (dragY.value > 140.dp.toPx()) onClose()
                                else scope.launch { dragY.animateTo(0f, spring(dampingRatio = 0.8f)) }
                            },
                            onDragCancel = { dragging = false; scope.launch { dragY.animateTo(0f) } },
                        ) { _, dy -> scope.launch { dragY.snapTo((dragY.value + dy).coerceAtLeast(0f)) } }
                    },
            ) { g ->
                val grp = groups.getOrNull(g) ?: return@AnimatedContent
                val st = grp.stories.getOrNull(if (g == gi) si else 0) ?: return@AnimatedContent
                Box(Modifier.fillMaxSize()) {
                    // the picture or coloured text
                    Box(
                        Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (st.imageUrl != null) Color(0xFF111111) else hexColor(st.bg))
                            .pointerInput(gi, si) {
                                detectTapGestures(
                                    onPress = { holding = true; tryAwaitRelease(); holding = false },
                                    onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onTap = { o -> if (o.x < size.width * 0.3f) prev() else next() },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (st.imageUrl != null) {
                            AsyncImage(st.imageUrl, "Story photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            if (st.textBody.isNotBlank()) Text(
                                st.textBody, color = Color.White, textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(Space.lg)
                                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        } else Text(
                            st.textBody, color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                            fontSize = if (st.textBody.length < 60) 30.sp else 22.sp, lineHeight = if (st.textBody.length < 60) 38.sp else 30.sp,
                            modifier = Modifier.padding(Space.xl),
                        )
                        // a soft shade at the top so the bars and name stay readable on bright photos
                        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(110.dp)
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))))
                    }
                    // progress bars, name and time
                    Column(Modifier.statusBarsPadding().padding(top = 16.dp, start = 10.dp, end = 10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            grp.stories.forEachIndexed { i, _ ->
                                val fill = when {
                                    g != gi -> 0f
                                    i < si -> 1f
                                    i == si -> progress.value
                                    else -> 0f
                                }
                                Box(Modifier.weight(1f).height(2.5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f))) {
                                    Box(Modifier.fillMaxWidth(fill).height(2.5.dp).background(Color.White))
                                }
                            }
                        }
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onClose(); onOpenProfile(grp.profile.username) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(grp.profile.avatarUrl, grp.profile.displayName, 32.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(if (grp.profile.id == me.id) "Your story" else grp.profile.displayName,
                                    color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false))
                                Spacer(Modifier.width(8.dp))
                                Text(timeAgo(st.createdAt), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.width(4.dp))
                                Icon(audienceIcon(st.audience), if (st.audience == "close_friends") "Close friends" else null,
                                    Modifier.size(13.dp), tint = if (st.audience == "close_friends") CloseRing else Color.White.copy(alpha = 0.75f))
                            }
                            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                        }
                    }
                }
            }

            // bottom: your own story shows who saw it; someone else's lets you reply in a chat
            Box(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 12.dp)) {
                if (story != null && mine) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scope.launch { attempt { Repo.storyViewers(story.id) }.onSuccess { viewers = it }.onFailure { AppState.toast(Errors.message(it)) } } }) {
                        Icon(Icons.Outlined.Visibility, null, tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        var seen by com.porch.app.ui.components.rememberLast<Int?>("story-seen/${story.id}", null)
                        LaunchedEffect(story.id, viewers) { viewers?.let { seen = it.size } ?: attempt { Repo.storyViewers(story.id) }.onSuccess { seen = it.size } }
                        Text(seen?.let { "Seen by $it" } ?: "Seen by", color = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete story", tint = Color.White) }
                } else if (story != null && group != null) Column {
                    StoryReply(group.profile.displayName.substringBefore(' '),
                        onFocus = { typing = it },
                        onSend = { text ->
                            val quote = story.textBody.ifBlank { "Photo" }.take(60)
                            attempt {
                                val chat = Repo.startDirectChat(group.profile.id)
                                Repo.sendStoryReply(chat, me.id, text, story.id, "Re your story \"$quote\": $text")
                            }.onSuccess { AppState.bumpChats() }.map { null }.getOrElse { Errors.message(it) }
                        })
                    if (me.can("content.remove")) TextButton(onClick = { staffRemoving = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Remove story (staff)", color = Color(0xFFFF8A80))
                    }
                }
            }
        }

        viewers?.let { list ->
            ModalBottomSheet(onDismissRequest = { viewers = null }) {
                Text(if (list.size == 1) "1 view" else "${list.size} views", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = Space.lg))
                if (list.isEmpty()) Text("No one has seen it yet.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(Space.lg))
                list.forEach { v ->
                    val p = v.viewer ?: return@forEach
                    Row(
                        Modifier.fillMaxWidth().clickable { viewers = null; onClose(); onOpenProfile(p.username) }
                            .padding(horizontal = Space.lg, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(p.avatarUrl, p.displayName, 40.dp)
                        Spacer(Modifier.width(Space.md))
                        Text(p.displayName, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(timeAgo(v.viewedAt), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(Space.xl))
            }
        }
        if (staffRemoving && story != null) {
            var reason by remember { mutableStateOf("") }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { staffRemoving = false },
                title = { Text("Remove this story?") },
                text = {
                    Column {
                        Text("They get a \"We removed your story\" notice with your reason. This is logged.")
                        Spacer(Modifier.height(Space.sm))
                        androidx.compose.material3.OutlinedTextField(reason, { reason = it.take(300) },
                            label = { Text("Reason (they see it)") }, modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        staffRemoving = false
                        scope.launch {
                            attempt { Repo.modRemoveStory(story.id, reason.trim()) }
                                .onSuccess { AppState.toast("Story removed"); onClose() }
                                .onFailure { AppState.toast(Errors.message(it)) }
                        }
                    }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { staffRemoving = false }) { Text("Cancel") } },
            )
        }
        if (confirmDelete && story != null) com.porch.app.ui.components.ConfirmDialog(
            "Delete this story?", "It will be gone for everyone.", "Delete", danger = true,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    attempt { Repo.deleteStory(story.id) }.onSuccess { AppState.toast("Story deleted"); onClose() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun StoryReply(name: String, onFocus: (Boolean) -> Unit, onSend: suspend (String) -> String?) {
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    // shown in place of the hint for a moment (the app's usual messages sit behind this full-screen view)
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) { if (note != null) { kotlinx.coroutines.delay(2500); note = null } }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    fun send(body: String, done: String) {
        if (sending) return
        sending = true
        scope.launch {
            val err = onSend(body)
            if (err == null) { if (body == text.trim()) { text = ""; focus.clearFocus() }; note = done } else note = err
            sending = false
        }
    }
    Column {
        androidx.compose.animation.AnimatedVisibility(note != null, Modifier.align(Alignment.CenterHorizontally)) {
            Text(note.orEmpty(), color = Color.Black, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(bottom = 8.dp).background(Color.White, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
        // Quick reactions, like Instagram: one tap sends it to their messages.
        androidx.compose.animation.AnimatedVisibility(text.isBlank() && !focused) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                STORY_REACTIONS.forEach { e ->
                    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = !sending, onClickLabel = "Send $e reaction") {
                        scope.launch { pop.snapTo(1.5f); pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f)) }
                        send(e, "Sent $e")
                    }, contentAlignment = Alignment.Center) {
                        com.porch.app.ui.components.Emoji(e, 30.dp, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
                    }
                }
            }
        }
        // A dark see-through pill, so the words stay readable on bright photos.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                text, { text = it.take(500) }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.weight(1f).padding(vertical = 14.dp).onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) },
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("Reply to $name…", color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                },
            )
            androidx.compose.animation.AnimatedVisibility(text.isNotBlank()) {
                Box(Modifier.padding(4.dp).size(40.dp).clip(CircleShape).background(Color.White)
                    .clickable(enabled = !sending) { send(text.trim(), "Reply sent ✓") }, contentAlignment = Alignment.Center) {
                    if (sending) CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                    else Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Color.Black, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** Quick reactions under someone's story. */
private val STORY_REACTIONS = listOf("❤️", "😂", "😮", "😢", "😡", "🔥", "👏", "😍")

/** Make a story: a photo with an optional caption, or a line of text on a colour. */
@Composable
private fun StoryMaker(onClose: () -> Unit, onPosted: () -> Unit) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    var photoMode by remember { mutableStateOf(true) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var text by remember { mutableStateOf("") }
    var bg by remember { mutableStateOf(STORY_COLORS[0]) }
    var audience by remember { mutableStateOf(if (me.active.isPage) "everyone" else "friends") }
    var editingList by remember { mutableStateOf(false) }
    if (editingList) CloseFriendsSheet(onDismiss = { editingList = false })
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) photo = it }
    val ready = !busy && if (photoMode) photo != null else text.isNotBlank()

    fun share() {
        busy = true
        scope.launch {
            attempt {
                val url = if (photoMode) photo?.let { u ->
                    val (b, gif) = withContext(Dispatchers.IO) { readPhoto(context, u, 1280) }
                    Repo.uploadPhoto(me.id, b, gif)
                } else null
                Repo.postStory(me.id, url, text, bg, audience)
            }.onSuccess { AppState.toast("Added to your story"); onPosted(); onClose() }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                // Photo / Text switch
                Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(3.dp)) {
                    listOf(true to "Photo", false to "Text").forEach { (isPhoto, label) ->
                        val on = photoMode == isPhoto
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                                .clickable { photoMode = isPhoto }.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (isPhoto) Icons.Outlined.Image else Icons.Outlined.TextFields, null, Modifier.size(16.dp),
                                tint = if (on) Color.Black else Color.White)
                            Spacer(Modifier.width(6.dp))
                            Text(label, color = if (on) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.sm, vertical = Space.sm).clip(RoundedCornerShape(16.dp))
                    .background(if (photoMode) Color(0xFF1A1A1A) else hexColor(bg)),
                contentAlignment = Alignment.Center,
            ) {
                if (photoMode) {
                    if (photo != null) {
                        AsyncImage(photo, "Chosen photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
                            .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        StoryCaption(text, { text = it }, Modifier.align(Alignment.BottomCenter).padding(Space.lg))
                    } else Column(
                        Modifier.clip(RoundedCornerShape(16.dp))
                            .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                            .padding(Space.xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(64.dp).background(Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Image, null, Modifier.size(30.dp), tint = Color.White)
                        }
                        Spacer(Modifier.height(Space.md))
                        Text("Choose a photo", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    BasicTextField(
                        text, { text = it.take(200) },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth().padding(Space.xl),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (text.isEmpty()) Text("Type something…", color = Color.White.copy(alpha = 0.6f),
                                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                inner()
                            }
                        },
                    )
                    Row(Modifier.align(Alignment.BottomCenter).padding(Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        STORY_COLORS.forEach { c ->
                            val on = c == bg
                            Box(
                                Modifier.size(if (on) 32.dp else 28.dp).clip(CircleShape).background(hexColor(c))
                                    .border(if (on) 3.dp else 2.dp, Color.White, CircleShape).clickable(onClickLabel = "Colour") { bg = c },
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                if (!me.active.isPage) Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                        // Friends → Close friends → Everyone
                        .clickable { audience = when (audience) { "friends" -> "close_friends"; "close_friends" -> "everyone"; else -> "friends" } }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(audienceIcon(audience), null, Modifier.size(18.dp), tint = if (audience == "close_friends") CloseRing else Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(when (audience) { "everyone" -> "Everyone"; "close_friends" -> "Close friends"; else -> "Friends" },
                        color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                if (audience == "close_friends") androidx.compose.material3.TextButton(onClick = { editingList = true }) {
                    Text("Edit list", color = Color.White)
                }
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.Button(
                    onClick = { share() }, enabled = ready,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black,
                        disabledContainerColor = Color.White.copy(alpha = 0.25f), disabledContentColor = Color.White.copy(alpha = 0.6f)),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
                    else Text("Share to story", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StoryCaption(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(
        value, { onChange(it.take(200)) },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(Color.White),
        modifier = modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.Center) {
                if (value.isEmpty()) Text("Add a caption", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyLarge)
                inner()
            }
        },
    )
}

private fun audienceIcon(a: String) = when (a) {
    "everyone" -> Icons.Outlined.Public
    "close_friends" -> Icons.Filled.Star
    else -> Icons.Outlined.Group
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
        attempt { Repo.closeFriendIds(me.id) to Repo.friendLists().filter { it.relation == "friends" && !it.isBot } }
            .onSuccess { (ids, people) -> chosen = ids.toSet(); friends = people }
            .onFailure { problem = com.porch.app.data.Errors.message(it) }
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss,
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
                                com.porch.app.ui.components.Avatar(f.avatarUrl, f.displayName, 40.dp)
                                Spacer(Modifier.width(Space.md))
                                Text(f.displayName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.Add, if (on) "On the list" else "Add",
                                    tint = if (on) CloseRing else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
