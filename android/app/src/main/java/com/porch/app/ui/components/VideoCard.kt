package com.porch.app.ui.components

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

/**
 * A video in a post or chat: its cover ([picture], which gets what a tap should do), a play sign and how long it is.
 * Nothing is downloaded before you press it. [until]: also say until when it stays.
 */
@Composable
fun VideoCard(video: VideoRef, cover: String?, until: Boolean = false, picture: @Composable (open: () -> Unit) -> Unit) {
    var playing by remember(video.name) { mutableStateOf(false) }
    val ended = remember(video) { video.ended() }
    Box(contentAlignment = Alignment.Center) {
        picture { if (ended) AppState.toast("This video has ended. Porch keeps videos for a limited time.") else playing = true }
        if (!ended) Box(Modifier.size(58.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(PorchIcons.Play, "Play video", Modifier.padding(start = 3.dp).size(26.dp), tint = Color.White)
        }
        val day = if (until && !ended) lastDay(video.until) else null
        Row(Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp)) {
            Text(if (ended) "Video ended" else Videos.clock(video.seconds) + (day?.let { "  ·  until $it" } ?: ""), color = Color.White, fontSize = 12.sp, maxLines = 1)
        }
    }
    if (playing) FullVideo(video, cover) { playing = false }
}

/** A video on a black screen. It stops when you leave Porch or close it. */
@Composable
fun FullVideo(video: VideoRef, cover: String?, onDismiss: () -> Unit) {
    DisposableEffect(Unit) {
        com.porch.app.notify.ChatHeadService.current?.setCovered(true)
        onDispose { com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PlayerPage(video, cover, onDismiss)
    }
}

@Composable
private fun PlayerPage(video: VideoRef, cover: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val player = remember {
        ExoPlayer.Builder(context)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true).build()
    }
    var ratio by remember { mutableFloatStateOf(if (video.w > 0 && video.h > 0) video.w.toFloat() / video.h else 1f) }
    var started by remember { mutableStateOf(false) }     // the first picture is there: the cover can go
    var waiting by remember { mutableStateOf(true) }
    var on by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var at by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var tries by remember { mutableStateOf(0) }
    val drop = remember { Pulled() }
    DisposableEffect(player) {
        val hear = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                waiting = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) { player.pause(); player.seekTo(0); controls = true }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { view.keepScreenOn = isPlaying }
            override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) { on = ready }
            override fun onRenderedFirstFrame() { started = true }
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) { if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height }
            override fun onPlayerError(error: PlaybackException) {
                waiting = false; controls = true
                problem = if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) "This video is not here any more." else "Couldn't play this video. Check your internet and try again."
            }
        }
        player.addListener(hear)
        onDispose { view.keepScreenOn = false; player.removeListener(hear); player.release() }
    }
    LaunchedEffect(tries) {
        problem = null; waiting = true
        attempt { Videos.address(video) }.onSuccess { player.setMediaItem(MediaItem.fromUri(it)); player.prepare(); player.play() }
            .onFailure { waiting = false; problem = com.porch.app.data.Errors.message(it) }
    }
    LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { player.pause() }
    LaunchedEffect(on, dragging) {
        while (true) { if (!dragging && player.duration > 0) at = player.currentPosition.toFloat() / player.duration; delay(if (on) 100 else 400) }
    }
    LaunchedEffect(controls, on, dragging) { if (controls && on && !dragging) { delay(2600); controls = false } }
    val shown by animateFloatAsState(if (controls || !on || problem != null) 1f else 0f, label = "controls")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - abs(drop.value) / 900f).coerceIn(0.3f, 1f)))
        .pointerInput(Unit) { detectTapGestures { controls = !controls } }
        .pointerInput(Unit) {
            detectVerticalDragGestures(onDragEnd = { if (abs(drop.value) > 220f) onDismiss() else drop.glide(scope, 0f) }, onDragCancel = { drop.glide(scope, 0f) }) { change, by -> change.consume(); drop.put(drop.value + by) }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { translationY = drop.value }.aspectRatio(ratio.coerceIn(0.3f, 3.4f), matchHeightConstraintsFirst = false), contentAlignment = Alignment.Center) {
            AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize())
            if (!started && cover != null) AsyncImage(cover, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
        if (waiting && problem == null) CircularProgressIndicator(Modifier.size(40.dp), color = Color.White, strokeWidth = 3.dp)
        else if (shown > 0f && problem == null) Box(
            Modifier.alpha(shown).size(68.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).clickable(enabled = shown > 0.5f) { if (player.playWhenReady) player.pause() else player.play() },
            contentAlignment = Alignment.Center,
        ) { Icon(if (on) PorchIcons.Pause else PorchIcons.Play, if (on) "Pause" else "Play", Modifier.size(30.dp), tint = Color.White) }
        problem?.let { why ->
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp).background(Color.Black.copy(alpha = 0.7f), androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).padding(20.dp)) {
                Text(why, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                androidx.compose.material3.TextButton(onClick = { tries++ }) { Text("Try again", color = Color.White) }
            }
        }
        IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White)) { Icon(PorchIcons.Close, "Close", tint = Color.White) }
        if (shown > 0f && problem == null) Row(
            Modifier.alpha(shown).align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(Videos.clock((at * video.seconds).toInt()), color = Color.White, fontSize = 13.sp)
            Slider(at.coerceIn(0f, 1f), { dragging = true; at = it }, Modifier.weight(1f).padding(horizontal = 10.dp),
                onValueChangeFinished = { if (player.duration > 0) player.seekTo((at * player.duration).toLong()); dragging = false },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)))
            Text(Videos.clock(video.seconds), color = Color.White, fontSize = 13.sp)
        }
    }
}
