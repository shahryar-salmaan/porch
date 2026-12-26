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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.porch.app.data.Errors
import com.porch.app.data.ReadyVideo
import com.porch.app.data.VideoRoom
import com.porch.app.data.Videos
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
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
 * [onReady] gets the small video; when it returns, the editor closes. It may take its time and tell its [progress]
 * (sending), and what it throws is shown here, so you can try again.
 */
@Composable
fun VideoEditor(uri: Uri, room: VideoRoom, chat: Boolean, onDismiss: () -> Unit, onReady: suspend (ReadyVideo, progress: (Float) -> Unit) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var about by remember { mutableStateOf<PickedVideo?>(null) }
    var cut by remember { mutableStateOf<Cut?>(null) }
    var picking by remember { mutableStateOf(false) }        // choosing the cover
    val strip = remember { mutableStateListOf<Bitmap?>() }
    var problem by remember { mutableStateOf<String?>(null) }
    var work by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) {
        com.porch.app.notify.ChatHeadService.current?.setCovered(true)
        onDispose { player.release(); com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
    }
    fun stop() { job?.cancel(); job = null; work = null }
    Dialog(onDismissRequest = { if (work != null) stop() else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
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
        // the part you chose plays round and round
        LaunchedEffect(picking, work != null) {
            if (picking || work != null) { player.pause(); return@LaunchedEffect }
            player.play()
            while (true) { cut?.let { c -> val p = player.currentPosition; if (p >= c.to || p < c.from - 300 || player.playbackState == Player.STATE_ENDED) player.seekTo(c.from) }; delay(60) }
        }
        LaunchedEffect(Unit) {
            androidx.compose.runtime.snapshotFlow { cut?.cover?.takeIf { picking } }.collectLatest { c -> if (c != null) { delay(60); player.seekTo(c) } }
        }
        LaunchedEffect(cut?.sound) { player.volume = if (cut?.sound == false) 0f else 1f }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { player.pause() }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { if (!picking && work == null) player.play() }
        VideoEditorPage(about, cut, picking, strip, problem, work, room, chat,
            onCut = { cut = it }, onPicking = { picking = it }, onCancel = { if (work != null) stop() else onDismiss() },
            onUse = {
                val v = about; val c = cut
                if (v != null && c != null && work == null) {
                    problem = null; work = "Making it small…" to 0f
                    job = scope.launch {
                        attempt {
                            val ready = shrinkVideo(context, uri, v, c.from, c.to, c.sound, c.cover) { work = "Making it small…" to it }
                            work = "Sending…" to 0f
                            onReady(ready) { p -> scope.launch { if (work != null) work = "Sending…" to p } }
                        }.onSuccess { onDismiss() }.onFailure {
                            work = null
                            problem = if (it is androidx.media3.transformer.ExportException) "Your phone couldn't make this video small. Try a shorter part, or another video." else Errors.message(it)
                        }
                    }
                }
            }) { AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize()) }
    }
}

private const val STRIP = 8

@Composable
internal fun VideoEditorPage(
    v: PickedVideo?, cut: Cut?, picking: Boolean, strip: List<Bitmap?>, problem: String?, work: Pair<String, Float>?, room: VideoRoom, chat: Boolean,
    onCut: (Cut) -> Unit, onPicking: (Boolean) -> Unit, onCancel: () -> Unit, onUse: () -> Unit, picture: @Composable () -> Unit,
) {
    val soft = Color.White.copy(alpha = 0.7f)
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel) { Text("Cancel", color = Color.White) }
            Spacer(Modifier.weight(1f))
            Button(onClick = onUse, enabled = cut != null && work == null,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color.White.copy(alpha = 0.3f), disabledContentColor = Color.Black)) { Text(if (chat) "Send video" else "Use video") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = Space.md), contentAlignment = Alignment.Center) {
            if (v == null) { if (problem == null) CircularProgressIndicator(color = Color.White) }
            else Box(Modifier.aspectRatio((v.w.toFloat() / v.h).coerceIn(0.3f, 3.4f), matchHeightConstraintsFirst = v.h > v.w).clip(RoundedCornerShape(14.dp))) { picture() }
            if (work != null) Column(Modifier.background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(18.dp)).padding(horizontal = 28.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${work.first} ${(work.second * 100).toInt()}%", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { work.second }, modifier = Modifier.fillMaxWidth(0.7f), color = Color.White, trackColor = Color.White.copy(alpha = 0.25f))
            }
        }
        if (problem != null) Text(problem, color = Color(0xFFFFB4AB), textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = Space.md))
        if (v != null && cut != null && work == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Trim", !picking, null) { onPicking(false) }
                Choice("Cover", picking, null) { onPicking(true) }
                if (v.hasSound) Choice(if (cut.sound) "Sound on" else "Sound off", false, if (cut.sound) PorchIcons.Sound else PorchIcons.Mute) { onCut(cut.copy(sound = !cut.sound)) }
            }
            Spacer(Modifier.height(Space.md))
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(48.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.12f))) {
                val inside = strip.indices.map { n -> val here = v.ms * (n + 0.5f) / strip.size; here >= cut.from && here <= cut.to }
                // for the cover only the part you keep is shown, over the whole width, as the slider below runs over that part
                val some = strip.indices.filter { inside[it] || !picking }.ifEmpty { listOf((cut.cover * strip.size / v.ms).toInt().coerceIn(strip.indices)) }
                some.forEach { n ->
                    val b = strip[n]
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (picking || inside[n]) 1f else 0.3f)
                    }
                }
            }
            val colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f), activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent)
            if (picking) Slider(cut.cover.toFloat(), { onCut(cut.copy(cover = it.toLong())) }, valueRange = cut.from.toFloat()..cut.to.toFloat(), colors = colors)
            else RangeSlider(cut.from.toFloat()..cut.to.toFloat(), { r -> onCut(cut.moved(r.start.toLong(), r.endInclusive.toLong(), v.ms)) }, valueRange = 0f..v.ms.toFloat(), colors = colors)
            Text(
                if (picking) "Slide to choose the picture people see first."
                else "${Videos.clock(((cut.ms + 999) / 1000).toInt())} chosen" + (if (v.ms > Cut.MOST) " · one minute at most" else ""),
                color = Color.White, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            val left = if (chat) room.chatsLeft else room.postsLeft
            Text("Deleted by itself after ${if (chat) room.chatDays else room.postDays} days · $left left today", color = soft, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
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

/**
 * The way to a video, for the post page and the chat: first asks what is left today, then opens the phone's gallery,
 * then the editor. Returns what the button does.
 */
@Composable
fun rememberVideoPick(chat: Boolean, onReady: suspend (ReadyVideo, (Float) -> Unit) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    var room by remember { mutableStateOf<VideoRoom?>(null) }
    var picked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { it?.let { u -> picked = u.toString() } }
    picked?.let { VideoEditor(Uri.parse(it), room ?: VideoRoom(postsLeft = 1, chatsLeft = 1), chat, onDismiss = { picked = null }, onReady = onReady) }
    return {
        if (!asking) {
            asking = true
            scope.launch {
                attempt { com.porch.app.data.Repo.videoRoom() }.onSuccess { r ->
                    room = r
                    when {
                        !r.allowed -> com.porch.app.data.AppState.toast("Porch has no room for new videos right now. Please try again later.")
                        (if (chat) r.chatsLeft else r.postsLeft) <= 0 -> com.porch.app.data.AppState.toast("You have shared all your videos for today. You can share more tomorrow.")
                        else -> pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                }.onFailure { com.porch.app.data.AppState.toast(Errors.message(it)) }
                asking = false
            }
        }
    }
}

/** The chosen video in the post you are writing. */
@Composable
fun ChosenVideo(v: ReadyVideo, onRemove: () -> Unit) {
    val cover = remember(v) { android.graphics.BitmapFactory.decodeByteArray(v.cover, 0, v.cover.size)?.asImageBitmap() }
    Box {
        if (cover != null) Image(cover, "Selected video", Modifier.height(180.dp).aspectRatio((v.w.toFloat() / v.h).coerceIn(0.5f, 1.8f)).clip(MaterialTheme.shapes.medium)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
        Row(Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Play, null, Modifier.size(11.dp), tint = Color.White)
            Text("  ${Videos.clock(v.seconds)}", color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
        androidx.compose.material3.IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd)) {
            Box(Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Close, "Remove video", Modifier.size(18.dp), tint = Color.White) }
        }
    }
}
