package com.porch.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.Story
import com.porch.app.data.StoryGroup
import com.porch.app.data.StoryView
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.Emoji
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Pulled
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val STORY_MS = 5000
private const val SONG_MS = 15000

/** How long a story stays: a video as long as it is, with a song fifteen seconds, everything else five. */
internal fun storyTime(s: Story): Int = s.video?.takeIf { !it.ended() && it.seconds > 0 }?.let { it.seconds * 1000 } ?: if (s.song != null) SONG_MS else STORY_MS

/** What holding the heart gives: the one whose story it is sees that it was more than a like. */
internal const val SUPER_HEART = "💖"

/** Quick reactions, shown above the keyboard when you tap the message box. */
private val STORY_REACTIONS = listOf("😂", "😮", "😍", "😢", "👏", "🔥", "😡", "❤️")

/** Where people's story circles are on the screen: a story grows out of its circle and goes back into it. */
internal class StoryPlaces {
    private val at = HashMap<String, Rect>()
    operator fun get(profileId: String): Rect? = at[profileId]
    fun of(profileId: String): Modifier = Modifier.composed {
        DisposableEffect(profileId) { onDispose { at.remove(profileId) } }
        onGloballyPositioned { val b = it.boundsInWindow(); if (b.width > 0 && b.height > 0) at[profileId] = b else at.remove(profileId) }
    }
}

/** A side of the turning cube: [away] is how many pages it is from the front (-1 to 1). Degrees round the shared edge. */
internal fun cubeTurn(away: Float): Float = 90f * away.coerceIn(-1f, 1f)

/** Where a person's stories start: the first one you haven't seen, or the first of all. */
internal fun firstUnseen(g: StoryGroup): Int = g.stories.indexOfFirst { it.id !in g.seen }.coerceAtLeast(0)

/** Between a circle ([k] = 0) and the whole screen ([k] = 1). */
private class Growing(val k: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val h = lerp(minOf(size.width, size.height), size.height, k)
        val top = (size.height - h) / 2
        return Outline.Rounded(RoundRect(0f, top, size.width, top + h, CornerRadius(lerp(size.width / 2, corner, k))))
    }
}

/** What the pages of the viewer share. */
private class Viewing(val groups: List<StoryGroup>, start: Int, startStory: Long?) {
    /** Which story of each person is open. */
    val at = mutableStateListOf<Int>().apply {
        groups.forEachIndexed { i, g -> add(if (i == start) startStory?.let { id -> g.stories.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: firstUnseen(g) else firstUnseen(g)) }
    }
    /** What you already reacted with. */
    val reacted = mutableStateMapOf<Long, String>()
    /** Photos that are on the screen, or that can't be loaded: the time only runs from then. */
    val ready = mutableStateMapOf<Long, Boolean>()
    var holding by mutableStateOf(false)
    var typing by mutableStateOf(false)
    var dragging by mutableStateOf(false)
    var menu by mutableStateOf(false)
    var viewers by mutableStateOf<List<StoryView>?>(null)
    var confirmDelete by mutableStateOf(false)
    var staffRemoving by mutableStateOf(false)
    var song by mutableStateOf(false)
    val hearts = StoryHearts()
    val burst = EmojiBurst()
    val paused get() = holding || dragging || typing || menu || viewers != null || confirmDelete || staffRemoving || song
}

/**
 * Full-screen stories, like Instagram's: tap right for next and left for back, hold to pause (everything over the photo
 * steps aside), slide sideways to turn to the next person, pull down to close, slide up to write.
 */
@Composable
internal fun StoryViewer(groups: List<StoryGroup>, start: Int, onOpenProfile: (String) -> Unit, onClose: () -> Unit, startStory: Long? = null, places: StoryPlaces? = null) {
    val me = AppState.me ?: return
    com.porch.app.ui.components.HideChatHeads()
    val v = remember { Viewing(groups, start, startStory) }
    LaunchedEffect(Unit) {
        val ids = groups.filter { it.profile.id != me.id }.flatMap { g -> g.stories.map { it.id } }
        attempt { Repo.myStoryReactions(me.id, ids) }.onSuccess { found -> found.forEach { (k, r) -> v.reacted.putIfAbsent(k, r) } }
    }
    val pager = rememberPagerState(initialPage = start) { groups.size }
    val scope = rememberCoroutineScope()
    val grow = remember { Animatable(0f) }
    val pull = remember { Pulled() }
    var closing by remember { mutableStateOf(false) }
    val gi = pager.settledPage.coerceIn(groups.indices)
    val group = groups[gi]
    val si = v.at[gi].coerceIn(group.stories.indices)
    val story = group.stories[si]
    val mine = group.profile.id == me.id

    fun close() { if (closing) return; closing = true; scope.launch { grow.animateTo(0f, tween(240, easing = FastOutSlowInEasing)); onClose() } }
    fun turnTo(page: Int) { scope.launch { pager.animateScrollToPage(page, animationSpec = tween(420, easing = FastOutSlowInEasing)) } }
    fun next(page: Int) {
        if (v.at[page] + 1 < groups[page].stories.size) v.at[page]++ else if (page + 1 < groups.size) turnTo(page + 1) else close()
    }
    fun prev(page: Int) { if (v.at[page] > 0) v.at[page]-- else if (page > 0) turnTo(page - 1) }

    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 420f)) }
    val seenNow = remember { mutableSetOf<Long>() }
    LaunchedEffect(story.id) { if (!mine && story.id !in group.seen && seenNow.add(story.id)) Repo.markStorySeen(story.id, me.id) }
    // the next photo is fetched while you look at this one
    val context = LocalContext.current
    LaunchedEffect(story.id) {
        group.stories.getOrNull(si + 1)?.imageUrl?.let { coil3.SingletonImageLoader.get(context).enqueue(coil3.request.ImageRequest.Builder(context).data(it).build()) }
    }
    // each story has its own time, which stands still while you hold, write, turn, or wait for the photo
    val progress = remember(gi, si) { Animatable(0f) }
    val paused = v.paused || closing || pager.isScrollInProgress || (story.imageUrl != null && v.ready[story.id] != true)
    com.porch.app.ui.components.StorySong(story.id, story.song, paused)
    LaunchedEffect(gi, si, paused) {
        if (paused) return@LaunchedEffect
        progress.animateTo(1f, tween(((1f - progress.value) * storyTime(story)).roundToInt(), easing = LinearEasing))
        next(gi)
    }

    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.porch.app.ui.components.MessagesHere()
        // the shade is ours, so it goes away together with the story
        val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        LaunchedEffect(window) { window?.setDimAmount(0f) }
        Box(Modifier.fillMaxSize().drawWithContent {
            drawRect(Color.Black, alpha = (grow.value.coerceIn(0f, 1f) * (1f - (pull.value / size.height).coerceIn(0f, 0.6f))))
            drawContent()
        }) {
            HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer {
                val k = grow.value.coerceIn(0f, 1f)
                val from = places?.get(group.profile.id)
                val open = 1f - (pull.value / size.height * 0.45f).coerceIn(0f, 0.3f)
                scaleX = lerp(if (from != null) from.width / size.width else 0.88f, open, k); scaleY = scaleX
                translationX = if (from != null) lerp(from.center.x - size.width / 2, 0f, k) else 0f
                translationY = lerp(if (from != null) from.center.y - size.height / 2 else pull.value, pull.value, k)
                alpha = if (from != null) (k * 4).coerceAtMost(1f) else k
                val whole = k == 1f && pull.value == 0f
                clip = !whole
                if (!whole) shape = Growing(if (from != null) k else 1f, 28.dp.toPx())
            }, beyondViewportPageCount = 1, userScrollEnabled = groups.size > 1 && !v.typing && !closing, overscrollEffect = null) { page ->
                StoryPage(v, pager, page, me.id, { if (page == gi) progress.value else 0f }, pull, Modifier.cubeSide(pager, page),
                    onNext = { next(page) }, onPrev = { prev(page) }, onClose = { close() },
                    onProfile = { onClose(); onOpenProfile(it) })
            }
            EmojiBurstLayer(v.burst, Modifier.matchParentSize())
            HeartsLayer(v.hearts, Modifier.matchParentSize())
        }
        StoryQuestions(v, story, onGone = onClose, onProfile = { onClose(); onOpenProfile(it) })
    }
}

/** Each person is a side of a cube that turns with your finger. */
private fun Modifier.cubeSide(pager: PagerState, page: Int): Modifier = graphicsLayer {
    val away = pager.getOffsetDistanceInPages(page)
    if (away == 0f) return@graphicsLayer
    cameraDistance = 34f
    transformOrigin = TransformOrigin(if (away < 0) 1f else 0f, 0.5f)
    rotationY = cubeTurn(away)
    if (abs(away) >= 1f) alpha = 0f
}.drawWithContent {
    drawContent()
    val away = abs(pager.getOffsetDistanceInPages(page))
    if (away > 0f) drawRect(Color.Black, alpha = (away * 0.6f).coerceAtMost(0.6f))
}

@Composable
private fun StoryPage(
    v: Viewing, pager: PagerState, page: Int, meId: String, progress: () -> Float, pull: Pulled, modifier: Modifier,
    onNext: () -> Unit, onPrev: () -> Unit, onClose: () -> Unit, onProfile: (String) -> Unit,
) {
    val group = v.groups[page]
    val si = v.at[page].coerceIn(group.stories.indices)
    val story = group.stories[si]
    val mine = group.profile.id == meId
    val scope = rememberCoroutineScope()
    val write = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    // Holding a moment clears everything off the photo; a quick tap doesn't make it blink.
    var bare by remember { mutableStateOf(false) }
    val touched = v.holding && pager.settledPage == page
    LaunchedEffect(touched) { if (touched) { delay(220); bare = true } else bare = false }
    val over by animateFloatAsState(if (bare) 0f else 1f, tween(160), label = "over")
    var heartHeld by remember { mutableStateOf(false) }

    var seen by com.porch.app.ui.components.rememberLast<List<StoryView>?>("story-views/${story.id}", null)
    if (mine) LaunchedEffect(story.id) { attempt { Repo.storyViewers(story.id) }.onSuccess { seen = it } }
    fun openViewers() {
        seen?.let { v.viewers = it }
        scope.launch { attempt { Repo.storyViewers(story.id) }.onSuccess { seen = it; v.viewers = it }.onFailure { if (seen == null) AppState.toast(Errors.message(it)) } }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 4.dp)) {
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .pointerInput(page) {
                        var up = 0f
                        detectVerticalDragGestures(
                            onDragStart = { up = 0f; v.dragging = true },
                            onDragEnd = {
                                v.dragging = false
                                if (pull.value > 110.dp.toPx()) onClose()
                                else {
                                    if (pull.value == 0f && up < -50.dp.toPx()) { if (mine) openViewers() else runCatching { write.requestFocus() } }
                                    pull.glide(scope, 0f, spring(dampingRatio = 0.8f))
                                }
                            },
                            onDragCancel = { v.dragging = false; pull.glide(scope, 0f) },
                        ) { _, dy -> up += dy; pull.put((pull.value + dy).coerceAtLeast(0f)) }
                    }
                    .pointerInput(page) {
                        detectTapGestures(
                            onPress = { v.holding = true; try { tryAwaitRelease() } finally { v.holding = false } },
                            onLongPress = {},
                            onTap = { o -> if (o.x < size.width * 0.3f) onPrev() else onNext() },
                        )
                    },
            ) {
                StoryPicture(story, v.ready[story.id], playing = pager.settledPage == page && !v.paused && !pager.isScrollInProgress, near = pager.settledPage == page, onProfile = onProfile) { v.ready[story.id] = it }
                // a soft shade at the top so the bars and name stay readable on bright photos
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(110.dp).graphicsLayer { alpha = over }
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))))
                StoryTop(v, group, story, si, mine, progress, Modifier.graphicsLayer { alpha = over }, onClose, onProfile)
                story.postId?.let { id -> ViewPostButton(id, Modifier.align(Alignment.BottomCenter).padding(bottom = if (story.textBody.isBlank()) 18.dp else 84.dp).graphicsLayer { alpha = over }, onClose) }
            }
            // the bar below stands here
            Spacer(Modifier.height(68.dp))
        }
        // While you write, the story steps back; a tap on it puts the keyboard away.
        val writing = v.typing && pager.settledPage == page
        AnimatedVisibility(writing, enter = fadeIn(tween(160)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) { focus.clearFocus() })
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding().graphicsLayer { alpha = if (heartHeld) 1f else over }
            .padding(horizontal = 10.dp, vertical = 10.dp)) {
            if (mine) StorySeenBar(seen, onOpen = { openViewers() }, onDelete = { if (ViewAs.on) v.staffRemoving = true else v.confirmDelete = true })
            else StoryReply(v.reacted[story.id], v.hearts, v.burst, write,
                onReact = { react(v, story, meId, it) },
                onFocus = { v.typing = it },
                onHeld = { heartHeld = it; v.holding = it },
                onSend = { text ->
                    val quote = story.textBody.ifBlank { "Photo" }.take(60)
                    attempt {
                        val chat = Repo.startDirectChat(group.profile.id)
                        Repo.sendStoryReply(chat, meId, text, story.id, "Re your story \"$quote\": $text")
                    }.onSuccess { AppState.bumpChats() }.map { null }.getOrElse { Errors.message(it) }
                })
        }
    }
}

/** Keeps [emoji] as your reaction (null takes it back). They get a notification from the database (161), never a message in the chat. Gives back what went wrong. */
private suspend fun react(v: Viewing, story: Story, meId: String, emoji: String?): String? {
    val before = v.reacted[story.id]
    if (emoji == before) return null
    if (emoji == null) v.reacted.remove(story.id) else v.reacted[story.id] = emoji
    // kept on the story, so "Seen by" shows it
    val saved = attempt { Repo.setStoryReaction(story.id, meId, emoji) }
    if (saved.isSuccess) return null
    if (before == null) v.reacted.remove(story.id) else v.reacted[story.id] = before
    return Errors.message(saved.exceptionOrNull()!!)
}

@Composable
private fun StoryPicture(story: Story, ready: Boolean?, playing: Boolean, near: Boolean, onProfile: (String) -> Unit, onReady: (Boolean) -> Unit) {
    Box(Modifier.fillMaxSize().background(if (story.imageUrl != null) Color(0xFF111111) else hexColor(story.bg)), contentAlignment = Alignment.Center) {
        if (story.imageUrl != null) {
            var broken by remember(story.id) { mutableStateOf(false) }
            val film = story.video?.takeIf { !it.ended() }
            StoryBackdrop(story.imageUrl)
            AsyncImage(story.imageUrl, "Story photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                onSuccess = { if (film == null) onReady(true) }, onError = { broken = film == null; if (film == null) onReady(true) })
            // only the story in front of you plays, and only that one is downloaded
            if (film != null && near) androidx.compose.runtime.key(story.id) { StoryFilm(story, playing, onReady) }
            var slow by remember(story.id) { mutableStateOf(false) }
            LaunchedEffect(story.id) { delay(600); slow = true }
            if (broken) Text("This photo didn't load", color = Color.White.copy(alpha = 0.7f))
            else if (slow && ready != true) CircularProgressIndicator(Modifier.size(34.dp), color = Color.White, strokeWidth = 3.dp)
            if (story.textBody.isNotBlank()) com.porch.app.ui.components.RichText(
                story.textBody, onProfile, linkColor = Color.White, mentionColor = Color.White, style = MaterialTheme.typography.bodyLarge.copy(color = Color.White, textAlign = TextAlign.Center),
                modifier = Modifier.align(Alignment.BottomCenter).padding(Space.lg)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        } else Text(
            story.textBody, color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            fontSize = if (story.textBody.length < 60) 30.sp else 22.sp, lineHeight = if (story.textBody.length < 60) 38.sp else 30.sp,
            modifier = Modifier.padding(Space.xl),
        )
    }
}

/** Progress bars, who and when, the ⋯ menu for staff, and close. */
@Composable
private fun StoryTop(v: Viewing, group: StoryGroup, story: Story, si: Int, mine: Boolean, progress: () -> Float, modifier: Modifier, onClose: () -> Unit, onProfile: (String) -> Unit) {
    Column(modifier.padding(top = 8.dp, start = 10.dp, end = 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            group.stories.forEachIndexed { i, _ ->
                Box(Modifier.weight(1f).height(2.5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f)).drawWithContent {
                    val full = if (i < si) 1f else if (i == si) progress() else 0f
                    drawRect(Color.White, size = Size(size.width * full, size.height))
                })
            }
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onProfile(group.profile.username) }, verticalAlignment = Alignment.CenterVertically) {
                Avatar(group.profile.avatarUrl, group.profile.displayName, 32.dp, id = group.profile.id)
                Spacer(Modifier.width(8.dp))
                Text(if (mine) "Your story" else group.profile.displayName, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Text(timeAgo(story.createdAt), color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.width(4.dp))
                Icon(audienceIcon(story.audience), if (story.audience == "close_friends") "Close friends" else null,
                    Modifier.size(13.dp), tint = if (story.audience == "close_friends") CloseRing else Color.White.copy(alpha = 0.75f))
            }
            if (!mine && (AppState.me?.can("stories.remove") == true || ViewAs.on)) {
                var open by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { open = true; v.menu = true }) { Icon(PorchIcons.MoreRow, "More", tint = Color.White) }
                    if (open) DropdownMenu(true, onDismissRequest = { open = false; v.menu = false }, shape = RoundedCornerShape(16.dp)) {
                        DropdownMenuItem(text = { Text("Remove story (staff)", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(PorchIcons.Trash, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { open = false; v.menu = false; v.staffRemoving = true })
                    }
                }
            }
            IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close", tint = Color.White) }
        }
        story.song?.let { s -> com.porch.app.ui.components.SongSign(s, { v.song = true }, Modifier.padding(top = 8.dp)) }
    }
}

/** The message box and the heart. Quick emojis come up above the keyboard when you tap the box. */
@Composable
internal fun StoryReply(
    reaction: String?, hearts: StoryHearts, burst: EmojiBurst, write: FocusRequester,
    onReact: suspend (String?) -> String?, onFocus: (Boolean) -> Unit, onHeld: (Boolean) -> Unit, onSend: suspend (String) -> String?, startFocused: Boolean = false,
) {
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(startFocused) }
    // shown for a moment above the box (the app's usual messages sit behind this full-screen view)
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) { if (note != null) { delay(2500); note = null } }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    fun send() {
        if (sending) return
        sending = true
        scope.launch {
            val err = onSend(text.trim())
            if (err == null) { text = ""; focus.clearFocus(); note = "Reply sent ✓" } else note = err
            sending = false
        }
    }
    var busy by remember { mutableStateOf(false) }
    fun react(e: String?) {
        if (busy) return
        busy = true
        scope.launch { onReact(e)?.let { note = it }; busy = false }
    }
    Column {
        AnimatedVisibility(note != null, Modifier.align(Alignment.CenterHorizontally)) {
            Text(note.orEmpty(), color = Color.Black, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(bottom = 8.dp).background(Color.White, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
        com.porch.app.ui.components.GrowIn(focused && text.isBlank()) {
            Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                STORY_REACTIONS.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { e ->
                            Box(Modifier.size(62.dp).clip(CircleShape).background(if (e == reaction) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                                .clickable(onClickLabel = "React with $e") {
                                    focus.clearFocus()
                                    if (e == "❤️") hearts.burst() else burst.send(e)
                                    react(e)
                                }, contentAlignment = Alignment.Center) { Emoji(e, 44.dp) }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    text, { text = it.take(500) }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White), cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp).focusRequester(write).onFocusChanged { if (it.isFocused != focused && !(startFocused && !it.isFocused && text.isEmpty())) { focused = it.isFocused; onFocus(it.isFocused) } },
                    decorationBox = { inner ->
                        if (text.isEmpty()) Text("Send message…", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    },
                )
                AnimatedVisibility(text.isNotBlank()) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White).clickable(enabled = !sending) { send() }, contentAlignment = Alignment.Center) {
                        if (sending) CircularProgressIndicator(Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                        else Icon(PorchIcons.Send, "Send", tint = Color.Black, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (!focused) StoryHeart(reaction, hearts,
                onTap = { if (reaction == null) { hearts.burst(); react("❤️") } else react(null) },
                onBig = { react(SUPER_HEART) }, onHolding = onHeld)
        }
    }
}

/** What comes up over a story: who saw it, and the questions before removing one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoryQuestions(v: Viewing, story: Story, onGone: () -> Unit, onProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    story.song?.takeIf { v.song }?.let { s -> com.porch.app.ui.components.PorchSheet("Song", "A short part of it, provided courtesy of iTunes", onDismiss = { v.song = false }) {
        com.porch.app.ui.components.SongCard(s, "about/${story.id}", Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg))
    } }
    v.viewers?.let { list -> ModalBottomSheet(onDismissRequest = { v.viewers = null }) { StoryViewers(list) { p -> v.viewers = null; onProfile(p) } } }
    if (v.staffRemoving) {
        var reason by remember { mutableStateOf("") }
        PorchDialog(
            onDismissRequest = { v.staffRemoving = false },
            title = { Text("Remove this story?") },
            text = {
                Column {
                    Text("They get a \"We removed your story\" notice" + (if (ViewAs.on) "" else " with your reason") + ". This is logged.")
                    if (ViewAs.on) return@Column
                    Spacer(Modifier.height(Space.sm))
                    androidx.compose.material3.OutlinedTextField(reason, { reason = it.take(300) }, label = { Text("Reason (they see it)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                DialogConfirm(danger = true, onClick = {
                    v.staffRemoving = false
                    scope.launch {
                        attempt { Repo.modRemoveStory(story.id, reason.trim()) }.onSuccess { AppState.toast("Story removed"); onGone() }.onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Remove") }
            },
            dismissButton = { DialogCancel(onClick = { v.staffRemoving = false }) { Text("Cancel") } },
        )
    }
    if (v.confirmDelete) com.porch.app.ui.components.ConfirmDialog(
        "Delete this story?", "It will be gone for everyone.", "Delete", danger = true,
        onConfirm = {
            v.confirmDelete = false
            scope.launch { attempt { Repo.deleteStory(story.id); story.video?.let { com.porch.app.data.FileHost.videosEnded(listOf(it.name)) } }.onSuccess { AppState.toast("Story deleted"); onGone() }.onFailure { AppState.toast(Errors.message(it)) } }
        },
        onDismiss = { v.confirmDelete = false },
    )
}

/** Under your own story: the last few people who saw it, how many, and what they reacted with. */
@Composable
internal fun StorySeenBar(seen: List<StoryView>?, onOpen: () -> Unit, onDelete: () -> Unit) {
    val hearts = seen.orEmpty().mapNotNull { it.reaction }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(CircleShape).clickable(onClick = onOpen).background(Color.White.copy(alpha = 0.12f)).padding(start = 8.dp, end = 16.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            val faces = seen.orEmpty().mapNotNull { it.viewer }.take(3)
            if (faces.isEmpty()) Icon(PorchIcons.Eye, null, Modifier.padding(start = 6.dp), tint = Color.White)
            else Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                faces.forEach { p -> Box(Modifier.border(2.dp, Color(0xFF1F1F1F), CircleShape).padding(2.dp)) { Avatar(p.avatarUrl, p.displayName, 30.dp, id = p.id) } }
            }
            Spacer(Modifier.width(8.dp))
            Text(when { seen == null -> "Seen by"; seen.isEmpty() -> "No views yet"; seen.size == 1 -> "1 view"; else -> "${seen.size} views" },
                color = Color.White, style = MaterialTheme.typography.labelLarge)
            if (hearts.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                hearts.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).forEach { com.porch.app.ui.components.Emoji(it.key, 20.dp, Modifier.padding(end = 2.dp)) }
                Text(" ${hearts.size}", color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onDelete) { Icon(PorchIcons.Trash, "Delete story", tint = Color.White) }
    }
}

/** Everyone who saw your story: people who reacted first, then the newest. */
@Composable
internal fun StoryViewers(list: List<StoryView>, onOpen: (String) -> Unit) {
    val reacted = list.count { it.reaction != null }
    Row(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.sm), verticalAlignment = Alignment.Bottom) {
        Text(if (list.size == 1) "1 view" else "${list.size} views", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        if (reacted > 0) Text("  ·  " + if (reacted == 1) "1 reaction" else "$reacted reactions", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (list.isEmpty()) Text("No one has seen it yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.md))
    val sorted = remember(list) { list.filter { it.viewer != null }.sortedBy { it.reaction == null } }
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(bottom = Space.xxl)) {
        items(sorted, key = { it.viewer!!.id }) { v ->
            val p = v.viewer!!
            Row(Modifier.fillMaxWidth().clickable { onOpen(p.username) }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.avatarUrl, p.displayName, 48.dp, id = p.id)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(p.displayName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${p.username} · ${timeAgo(v.viewedAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                v.reaction?.let { com.porch.app.ui.components.Emoji(it, 28.dp) }
            }
        }
    }
}
