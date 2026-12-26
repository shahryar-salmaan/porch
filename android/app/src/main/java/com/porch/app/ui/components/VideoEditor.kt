package com.porch.app.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.porch.app.data.VideoRoom
import com.porch.app.data.Videos
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** What the editor shows and what you chose. Kept apart from the player, so it can be tried without one. */
internal data class Cut(val from: Long, val to: Long, val cover: Long, val sound: Boolean = true) {
    val ms get() = to - from
    companion object {
        const val LEAST = 1000L
        const val MOST = Videos.MOST_SECONDS * 1000L
        fun first(ms: Long) = Cut(0, minOf(ms, MOST), 0)
    }
    /** Moves the ends. Never shorter than a second or longer than a minute: the other end comes along. */
    fun moved(a: Long, b: Long, whole: Long): Cut {
        val least = minOf(LEAST, whole)
        var from = a.coerceIn(0, whole); var to = b.coerceIn(0, whole)
        if (from != this.from) { from = from.coerceAtMost(whole - least); to = to.coerceIn(from + least, minOf(from + MOST, whole)) }
        else { to = to.coerceAtLeast(least); from = from.coerceIn(maxOf(0, to - MOST), to - least) }
        return copy(from = from, to = to, cover = cover.coerceIn(from, to))
    }
}

/**
 * Cutting a video before it is shared: the part you want (up to a minute), with or without sound, and its cover.
 * [onUse] gets what you chose and the editor closes at once: making it small and sending go on in the background.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoEditor(uri: Uri, room: VideoRoom, chat: Boolean, onDismiss: () -> Unit, onUse: (FilmCut) -> Unit) {
    val context = LocalContext.current
    var about by remember { mutableStateOf<PickedVideo?>(null) }
    var cut by remember { mutableStateOf<Cut?>(null) }
    var picking by remember { mutableStateOf(false) }        // choosing the cover
    val strip = remember { mutableStateListOf<Bitmap?>() }
    var peek by remember { mutableStateOf<Long?>(null) }     // the moment under the finger
    var at by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var still by remember { mutableStateOf(false) }          // paused by a tap on the picture
    var problem by remember { mutableStateOf<String?>(null) }
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) {
        com.porch.app.notify.ChatHeadService.current?.setCovered(true)
        onDispose { player.release(); com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        com.porch.app.ui.components.MessagesHere()
        LaunchedEffect(uri) {
            attempt {
                withContext(Dispatchers.IO) { VideoFrames(context, uri).use { frames ->
                    val v = frames.about()
                    withContext(Dispatchers.Main) {
                        about = v; cut = Cut.first(v.ms); repeat(STRIP) { strip.add(null) }
                        player.setMediaItem(MediaItem.fromUri(uri)); player.prepare(); player.play()
                    }
                    for (n in 0 until STRIP) { val f = frames.at(v.ms * n / STRIP, v.w, v.h, 180, exact = false); withContext(Dispatchers.Main) { strip[n] = f } }
                } }
            }.onFailure { if (about == null) problem = "This video can't be opened. Try another one." }
        }
        // while a finger is on the bar the picture shows that very moment
        LaunchedEffect(Unit) {
            androidx.compose.runtime.snapshotFlow { peek }.collectLatest { p ->
                if (p == null) return@collectLatest
                player.pause(); player.setScrubbingModeEnabled(true); player.seekTo(p); at = p
            }
        }
        // otherwise the part you chose plays round and round
        LaunchedEffect(picking, peek != null, still) {
            if (peek != null) return@LaunchedEffect
            player.setScrubbingModeEnabled(false)
            if (picking) cut?.let { player.seekTo(it.cover); at = it.cover }
            if (picking || still) { player.pause(); return@LaunchedEffect }
            // after moving the end you hear how it ends, not the whole part again
            cut?.let { c -> if (at >= c.to - 100) player.seekTo(maxOf(c.from, c.to - 1500)) }
            player.play()
            while (true) {
                cut?.let { c ->
                    val p = player.currentPosition
                    if (p >= c.to || p < c.from - 300 || player.playbackState == Player.STATE_ENDED) player.seekTo(c.from)
                    at = player.currentPosition.coerceIn(c.from, c.to)
                }
                androidx.compose.runtime.withFrameMillis { }
            }
        }
        LaunchedEffect(cut?.sound) { player.volume = if (cut?.sound == false) 0f else 1f }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { player.pause() }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { if (!picking && !still && peek == null) player.play() }
        VideoEditorPage(about, cut, picking, strip, problem, room, chat, at = at, still = still && peek == null,
            onCut = { cut = it }, onPicking = { picking = it; still = false }, onPeek = { peek = it }, onStill = { still = !still }, onCancel = onDismiss,
            onUse = { val v = about; val c = cut; if (v != null && c != null) { onDismiss(); onUse(FilmCut(uri, v, c)) } }) { AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize()) }
    }
}

private const val STRIP = 10

@Composable
internal fun VideoEditorPage(
    v: PickedVideo?, cut: Cut?, picking: Boolean, strip: List<Bitmap?>, problem: String?, room: VideoRoom, chat: Boolean,
    onCut: (Cut) -> Unit, onPicking: (Boolean) -> Unit, onCancel: () -> Unit, onUse: () -> Unit, at: Long = cut?.from ?: 0L, still: Boolean = false,
    onPeek: (Long?) -> Unit = {}, onStill: () -> Unit = {}, picture: @Composable () -> Unit,
) {
    val soft = Color.White.copy(alpha = 0.7f)
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text("Cancel", color = Color.White) }
            Spacer(Modifier.weight(1f))
            Button(onClick = onUse, enabled = cut != null,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color.White.copy(alpha = 0.3f), disabledContentColor = Color.Black)) { Text(if (chat) "Send video" else "Use video") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = Space.md), contentAlignment = Alignment.Center) {
            if (v == null) { if (problem == null) CircularProgressIndicator(color = Color.White) }
            else Box(Modifier.aspectRatio((v.w.toFloat() / v.h).coerceIn(0.3f, 3.4f), matchHeightConstraintsFirst = v.h > v.w).clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !picking, onClickLabel = if (still) "Play" else "Pause", onClick = onStill), contentAlignment = Alignment.Center) {
                picture()
                if (still && !picking) Box(Modifier.size(64.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(PorchIcons.Play, null, Modifier.padding(start = 3.dp).size(28.dp), tint = Color.White)
                }
            }
        }
        if (problem != null) Text(problem, color = Color(0xFFFFB4AB), textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = Space.md))
        if (v != null && cut != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (picking) "Cover" else cutWords(cut), color = soft, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${Videos.clock(((cut.ms + 999) / 1000).toInt())} chosen", color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            }
            TrimBar(v.ms, cut, strip, at, picking, onCut, onPeek)
            Text(
                if (picking) "Slide to choose the picture people see first."
                else "Drag the ends to cut, slide to look" + (if (v.ms > Cut.MOST) " · 1 minute at most" else ""),
                color = soft, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, bottom = Space.md),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Trim", !picking, null) { onPicking(false) }
                Choice("Cover", picking, null) { onPicking(true) }
                if (v.hasSound) Choice(if (cut.sound) "Sound on" else "Sound off", false, if (cut.sound) PorchIcons.Sound else PorchIcons.Mute) { onCut(cut.copy(sound = !cut.sound)) }
            }
            val left = if (chat) room.chatsLeft else room.postsLeft
            Text("Deleted by itself after ${if (chat) room.chatDays else room.postDays} days · $left left today", color = soft, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Space.md))
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    Row(Modifier.clip(CircleShape).background(if (on) Color.White else Color.White.copy(alpha = 0.16f)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
        Text(label, color = if (on) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** The chosen video in the post you are writing. It is made small meanwhile; you needn't wait for it. */
@Composable
fun ChosenVideo(v: com.porch.app.data.FilmMaking, onRemove: () -> Unit) = ChosenVideo(v.cover, v.film.about.w.toFloat() / v.film.about.h, v.film.seconds, v.far.takeIf { v.problem == null && it < 1f }, onRemove)

@Composable
internal fun ChosenVideo(picture: Bitmap?, ratio: Float, seconds: Int, far: Float?, onRemove: () -> Unit) {
    val cover = remember(picture) { picture?.asImageBitmap() }
    val shape = Modifier.height(180.dp).aspectRatio(ratio.coerceIn(0.5f, 1.8f)).clip(MaterialTheme.shapes.medium).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
    Box {
        if (cover != null) Image(cover, "Selected video", shape, contentScale = ContentScale.Crop) else Box(shape.background(MaterialTheme.colorScheme.surfaceContainerHigh))
        Row(Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (far != null) Box(Modifier.size(13.dp).sendRing(far, Color.White, Color.White.copy(alpha = 0.3f), 2.dp)) else Icon(PorchIcons.Play, null, Modifier.size(11.dp), tint = Color.White)
            Text("  ${Videos.clock(seconds)}", color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
        androidx.compose.material3.IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Close, "Remove video", Modifier.size(18.dp), tint = Color.White) }
        }
    }
}
