package com.porch.app.ui.components

import android.content.Context
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.VideoRef
import com.porch.app.data.Videos
import com.porch.app.data.attempt
import com.porch.app.data.parseInstant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay

private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
internal fun lastDay(until: String?): String? = until?.let(::parseInstant)?.atZone(ZoneId.systemDefault())?.format(DAY)

/** The one video that plays among posts or messages: starting another stops it. */
internal var playingNow by mutableStateOf<VideoPlayer?>(null)

/**
 * A video in a post or chat: its cover ([picture], which gets what a tap should do), a play sign and how long it is.
 * The first tap plays it right there, the next one opens it full screen, from the same moment.
 * [until]: also say until when it stays. [auto]: when its [autoPlayTurn] comes it plays by itself, without sound and once;
 * everywhere else nothing is downloaded before you press it.
 */
@Composable
fun VideoCard(video: VideoRef, cover: String?, until: Boolean = false, shape: Shape = RectangleShape, auto: Boolean = false, picture: @Composable (open: () -> Unit) -> Unit) {
    var player by remember(video.name) { mutableStateOf<VideoPlayer?>(null) }
    var full by remember(video.name) { mutableStateOf(false) }
    val context = LocalContext.current
    val ended = remember(video) { video.ended() }
    fun stop() { player?.let { if (playingNow === it) playingNow = null; it.release() }; player = null; full = false }
    DisposableEffect(video.name) { onDispose { stop() } }     // scrolled away
    val turn = if (auto && !ended) autoPlayTurn() else null
    var played by remember(video.name) { mutableStateOf(false) }     // by itself, to the end: not again and again
    val one = player
    if (turn != null) LaunchedEffect(turn.now, playingNow?.on, one) {
        val other = playingNow
        if (turn.now && one == null && !played && (other == null || other.auto || !other.on)) VideoPlayer(context.applicationContext, video, auto = true).let { player = it; playingNow = it }
        else if (!turn.now && one?.auto == true) stop()
    }
    if (one != null) {
        if (one.auto) LaunchedEffect(one, one.over, one.problem) { if (one.over || one.problem != null) { played = true; stop() } }
        LaunchedEffect(playingNow) { if (playingNow !== one) stop() }
        LaunchedEffect(one, one.over, full) { if (one.over && !full) stop() }   // at the end the cover comes back
        LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { if (one.auto) stop() else one.exo.pause() }
        LaunchedEffect(one, one.tries) { one.load() }
        Ticks(one)
    }
    Box(turn?.spot ?: Modifier, contentAlignment = Alignment.Center) {
        // the video lies under the picture, which turns (almost) clear, never quite: screen readers skip what is at 0: so holding, double-tapping and everything else goes on working
        if (one != null) Box(Modifier.matchParentSize().clip(shape).background(Color.Black).clipToBounds(), contentAlignment = Alignment.Center) {
            if (!full) AndroidView({ TextureView(it).also(one.exo::setVideoTextureView) }, Modifier.covering(one.ratio))
        }
        Box(Modifier.alpha(if (one != null && one.started) 0.004f else 1f), contentAlignment = Alignment.Center) {
            picture {
                if (ended) AppState.toast("This video has ended. Porch keeps videos for a limited time.")
                else if (player == null) VideoPlayer(context.applicationContext, video).let { player = it; playingNow = it }
                else { player?.mine(); full = true }
            }
        }
        if (one == null) {
            if (!ended) PlaySign("Play video")
            val day = if (until && !ended) lastDay(video.until) else null
            Label(Modifier.align(Alignment.BottomStart), if (ended) "Video ended" else Videos.clock(video.seconds) + (day?.let { "  ·  until $it" } ?: ""))
        } else if (!full) {
            if (one.auto && (one.waiting || !one.started)) Unit     // it comes by itself: the cover is enough
            else if (one.problem != null) Label(Modifier.align(Alignment.Center).clickable { one.tries++ }, "Couldn't play · Try again")
            else if (one.waiting) CircularProgressIndicator(Modifier.size(34.dp), color = Color.White, strokeWidth = 3.dp)
            else if (!one.on) PlaySign(null)
            Label(Modifier.align(Alignment.BottomStart), Videos.clock((video.seconds * (1 - one.at)).toInt().coerceAtLeast(0)))
            Box(Modifier.align(Alignment.BottomEnd).clip(CircleShape).clickable(onClickLabel = if (one.quiet) "Sound on" else "Sound off") { one.mine(); one.hush(!one.quiet) }.padding(8.dp)
                .size(30.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (one.quiet) PorchIcons.Mute else PorchIcons.Sound, if (one.quiet) "Sound on" else "Sound off", Modifier.size(16.dp), tint = Color.White)
            }
            Box(Modifier.align(Alignment.BottomCenter).matchParentSize().clip(shape), contentAlignment = Alignment.BottomStart) {
                Box(Modifier.fillMaxWidth(one.at.coerceIn(0f, 1f)).height(3.dp).background(Color.White))
            }
        }
    }
    if (full && one != null) FullVideo(video, cover, one) { full = false }
}

@Composable
private fun PlaySign(words: String?) = Box(Modifier.size(54.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
    Icon(PorchIcons.Play, words, Modifier.padding(start = 3.dp).size(24.dp), tint = Color.White)
}

@Composable
private fun Label(modifier: Modifier, words: String) = Row(modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp)) {
    Text(words, color = Color.White, fontSize = 12.sp, maxLines = 1)
}

/** As big as needed to leave no bars, the rest is cut off: the way covers are shown. */
private fun Modifier.covering(ratio: Float) = layout { m, c ->
    val w = c.maxWidth.toFloat(); val h = c.maxHeight.toFloat()
    val (a, b) = if (w / h > ratio) w to w / ratio else h * ratio to h
    val p = m.measure(Constraints.fixed(a.toInt().coerceAtLeast(1), b.toInt().coerceAtLeast(1)))
    layout(c.maxWidth, c.maxHeight) { p.place((c.maxWidth - p.width) / 2, (c.maxHeight - p.height) / 2) }
}

/** A video that plays, in its card or full screen: both use the same one, so it goes on from the same moment and is downloaded once. */
@Stable
class VideoPlayer(context: Context, internal val video: VideoRef, auto: Boolean = false) {
    private val sound = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    /** Started by itself, and nobody touched it yet. */
    var auto by mutableStateOf(auto)
        private set
    // By itself: it must not stop the music somebody is listening to, and it fetches only a little ahead (their data).
    val exo = ExoPlayer.Builder(context).setAudioAttributes(sound, !auto).setHandleAudioBecomingNoisy(true)
        .apply { if (auto) setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 12_000, 1_000, 2_000).build()) }.build()
    var ratio by mutableFloatStateOf(if (video.w > 0 && video.h > 0) video.w.toFloat() / video.h else 1f)
    var started by mutableStateOf(false)     // the first picture is there: the cover can go
    var waiting by mutableStateOf(true)
    var on by mutableStateOf(true)
    var problem by mutableStateOf<String?>(null)
    var at by mutableFloatStateOf(0f)
    var over by mutableStateOf(false)
    var quiet by mutableStateOf(auto)
    var tries by mutableIntStateOf(0)
    private var released = false
    init {
        if (auto) exo.volume = 0f
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                waiting = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) { exo.pause(); exo.seekTo(0); over = true } else if (exo.playWhenReady) over = false
            }
            override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) { on = ready; if (ready) over = false }
            override fun onRenderedFirstFrame() { started = true }
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) { if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height }
            override fun onPlayerError(error: PlaybackException) {
                waiting = false
                problem = if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) "This video is not here any more." else "Couldn't play this video. Check your internet and try again."
            }
        })
    }
    suspend fun load() {
        if (exo.mediaItemCount > 0 && problem == null) return
        val from = exo.currentPosition
        problem = null; waiting = true
        attempt { Videos.address(video) }.onSuccess { if (!released) { exo.setMediaItem(MediaItem.fromUri(it), from); exo.prepare(); exo.play() } }
            .onFailure { waiting = false; problem = com.porch.app.data.Errors.message(it) }
    }
    /** Somebody pressed it: from now on it is like one they started. */
    fun mine() { if (auto) { auto = false; exo.setAudioAttributes(sound, true) } }
    fun hush(yes: Boolean) { quiet = yes; exo.volume = if (yes) 0f else 1f }
    fun release() { released = true; exo.release() }
}

/** Keeps the time and the screen awake while it plays. */
@Composable
private fun Ticks(one: VideoPlayer) {
    val view = LocalView.current
    DisposableEffect(one, one.on, one.auto) { view.keepScreenOn = one.on && !one.auto; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(one, one.on) { while (true) { if (one.exo.duration > 0) one.at = one.exo.currentPosition.toFloat() / one.exo.duration; if (!one.on) break; delay(100) } }
}

/** A video on a black screen. It stops when you leave Porch; closing it goes back to the chat, where it goes on. */
@Composable
private fun FullVideo(video: VideoRef, cover: String?, one: VideoPlayer, onDismiss: () -> Unit) {
    DisposableEffect(Unit) {
        com.porch.app.notify.ChatHeadService.current?.setCovered(true)
        onDispose { com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.porch.app.ui.components.MessagesHere()
        PlayerPage(video, cover, one, onDismiss)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PlayerPage(video: VideoRef, cover: String?, one: VideoPlayer, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val player = one.exo
    var at by remember { mutableFloatStateOf(one.at) }
    var dragging by remember { mutableStateOf(false) }
    var went by remember { mutableStateOf(false) }        // it played when the finger came down
    var controls by remember { mutableStateOf(true) }
    val drop = remember { Pulled() }
    LaunchedEffect(Unit) { if (one.quiet) one.hush(false) }      // opened big: you want to hear it
    LaunchedEffect(one.over) { if (one.over) controls = true }
    LaunchedEffect(one.at, dragging) { if (!dragging) at = one.at }
    LaunchedEffect(controls, one.on, dragging) { if (controls && one.on && !dragging) { delay(2600); controls = false } }
    val shown by animateFloatAsState(if (controls || !one.on || one.problem != null) 1f else 0f, label = "controls")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - abs(drop.value) / 900f).coerceIn(0.3f, 1f)))
        .pointerInput(Unit) { detectTapGestures { controls = !controls } }
        .pointerInput(Unit) {
            detectVerticalDragGestures(onDragEnd = { if (abs(drop.value) > 220f) onDismiss() else drop.glide(scope, 0f) }, onDragCancel = { drop.glide(scope, 0f) }) { change, by -> change.consume(); drop.put(drop.value + by) }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { translationY = drop.value }.aspectRatio(one.ratio.coerceIn(0.3f, 3.4f), matchHeightConstraintsFirst = false), contentAlignment = Alignment.Center) {
            AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize())
            if (!one.started && cover != null) AsyncImage(cover, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        if (one.waiting && one.problem == null) CircularProgressIndicator(Modifier.size(40.dp), color = Color.White, strokeWidth = 3.dp)
        else if (shown > 0f && one.problem == null) Box(
            Modifier.alpha(shown).size(68.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).clickable(enabled = shown > 0.5f) { if (player.playWhenReady) player.pause() else player.play() },
            contentAlignment = Alignment.Center,
        ) { Icon(if (one.on) PorchIcons.Pause else PorchIcons.Play, if (one.on) "Pause" else "Play", Modifier.size(30.dp), tint = Color.White) }
        one.problem?.let { why ->
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp).background(Color.Black.copy(alpha = 0.7f), androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).padding(20.dp)) {
                Text(why, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                androidx.compose.material3.TextButton(onClick = { one.tries++ }) { Text("Try again", color = Color.White) }
            }
        }
        IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White)) { Icon(PorchIcons.Close, "Close", tint = Color.White) }
        if (shown > 0f && one.problem == null) Row(
            Modifier.alpha(shown).align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Videos.clock((at * video.seconds).toInt()), color = Color.White, fontSize = 13.sp)
            Slider(at.coerceIn(0f, 1f), { if (!dragging) { dragging = true; went = player.playWhenReady; player.pause(); player.setScrubbingModeEnabled(true) }; at = it; if (player.duration > 0) player.seekTo((it * player.duration).toLong()) }, Modifier.weight(1f).padding(horizontal = 10.dp),
                onValueChangeFinished = { player.setScrubbingModeEnabled(false); if (went) player.play(); dragging = false },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)))
            Text(Videos.clock(video.seconds), color = Color.White, fontSize = 13.sp)
        }
    }
}
