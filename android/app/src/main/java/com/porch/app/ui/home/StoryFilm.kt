package com.porch.app.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.ExoPlayer
import com.porch.app.data.ReadyVideo
import com.porch.app.data.Story
import com.porch.app.data.Videos
import com.porch.app.data.attempt
import com.porch.app.ui.components.Cut
import com.porch.app.ui.components.PickedVideo
import com.porch.app.ui.components.VideoFrames
import com.porch.app.ui.components.shrinkVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A story's video is this big, words and background included. */
internal const val FILM_W = 720
internal const val FILM_H = 1280

/** Where the video sits: how it is zoomed, turned and moved, for a picture of [w] × [h] seen from its middle. */
internal fun placing(zoom: Float, turn: Float, at: Offset, w: Float, h: Float) = Matrix().apply { postScale(zoom, zoom); postRotate(turn); postTranslate(at.x * w, at.y * h) }

/** The same for the phone's video part, which counts from -1 to 1 with up as plus. */
internal fun placingForVideo(zoom: Float, turn: Float, at: Offset): Matrix = Matrix().apply {
    postScale(FILM_W / 2f, -FILM_H / 2f); postConcat(placing(zoom, turn, at, FILM_W.toFloat(), FILM_H.toFloat())); postScale(2f / FILM_W, -2f / FILM_H)
}

/** The video's own place when it is not moved: as big as fits. */
internal fun filmBox(w: Int, h: Int): RectF {
    val s = minOf(FILM_W.toFloat() / w, FILM_H.toFloat() / h)
    return RectF(-w * s / 2, -h * s / 2, w * s / 2, h * s / 2)
}

/** The picture that lies over the video: the background with a hole where the video is, and [things] (words, stickers, drawing) on top. */
internal fun filmCover(v: PickedVideo, zoom: Float, turn: Float, at: Offset, ground: List<Color>, things: Bitmap?): Bitmap {
    val out = Bitmap.createBitmap(FILM_W, FILM_H, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val two = if (ground.size > 1) ground else ground + ground
    c.drawRect(0f, 0f, FILM_W.toFloat(), FILM_H.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, FILM_H.toFloat(), two.map { it.toArgb() }.toIntArray(), null, Shader.TileMode.CLAMP) })
    c.save(); c.translate(FILM_W / 2f, FILM_H / 2f); c.concat(placing(zoom, turn, at, FILM_W.toFloat(), FILM_H.toFloat()))
    // a hair smaller than the video, so no dark line shows at its edge
    c.drawRect(filmBox(v.w, v.h).apply { inset(1f, 1f) }, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }); c.restore()
    if (things != null) c.drawBitmap(things, null, RectF(0f, 0f, FILM_W.toFloat(), FILM_H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    return out
}

/** Makes the story's video: cut, placed, with everything on it, small. Its cover shows its first moment. */
@OptIn(UnstableApi::class)
internal suspend fun storyFilm(context: Context, uri: Uri, v: PickedVideo, cut: Cut, zoom: Float, turn: Float, at: Offset, ground: List<Color>, things: Bitmap?, progress: (Float) -> Unit): ReadyVideo {
    val over = withContext(Dispatchers.Default) { filmCover(v, zoom, turn, at, ground, things) }
    val effects = listOf(Presentation.createForWidthAndHeight(FILM_W, FILM_H, Presentation.LAYOUT_SCALE_TO_FIT), MatrixTransformation { placingForVideo(zoom, turn, at) },
        OverlayEffect(listOf(BitmapOverlay.createStaticBitmapOverlay(over))))
    val ready = shrinkVideo(context, uri, v, cut.from, cut.to, cut.sound, cut.from, FILM_W to FILM_H, effects, progress)
    val cover = withContext(Dispatchers.IO) {
        val first = VideoFrames(context, uri).use { it.at(cut.from, v.w, v.h, 1280, exact = true) ?: it.at(cut.from, v.w, v.h, 1280, exact = false) }
        val out = Bitmap.createBitmap(FILM_W, FILM_H, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(android.graphics.Color.BLACK)
            save(); translate(FILM_W / 2f, FILM_H / 2f); concat(placing(zoom, turn, at, FILM_W.toFloat(), FILM_H.toFloat()))
            if (first != null) drawBitmap(first, null, filmBox(v.w, v.h), Paint(Paint.FILTER_BITMAP_FLAG)); restore()
            drawBitmap(over, 0f, 0f, null)
        }
        java.io.ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray()
    }
    return ReadyVideo(ready.file, cover, ready.seconds, FILM_W, FILM_H)
}

/** The chosen part of the video, round and round, while you make the story. */
@OptIn(UnstableApi::class)
@Composable
internal fun FilmPreview(uri: Uri, v: PickedVideo?, cut: Cut?, playing: Boolean, peek: Long? = null, onAt: (Long) -> Unit = {}) {
    val context = LocalContext.current
    val part by rememberUpdatedState(cut)
    val player = remember(uri) { ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(uri)); prepare() } }
    DisposableEffect(player) { onDispose { player.release() } }
    val shown by rememberUpdatedState(onAt)
    LaunchedEffect(player, playing, peek) {
        if (peek != null) { player.pause(); player.setScrubbingModeEnabled(true); player.seekTo(peek); shown(peek); return@LaunchedEffect }
        player.setScrubbingModeEnabled(false)
        if (!playing) { player.pause(); return@LaunchedEffect }
        // after moving the end you see how it ends
        part?.let { c -> if (player.currentPosition >= c.to - 100) player.seekTo(maxOf(c.from, c.to - 1500)) }
        player.play()
        while (true) { part?.let { c -> val p = player.currentPosition; if (p >= c.to || p < c.from - 300 || player.playbackState == Player.STATE_ENDED) player.seekTo(c.from); shown(player.currentPosition.coerceIn(c.from, c.to)) }; delay(33) }
    }
    LaunchedEffect(player, cut?.sound) { player.volume = if (cut?.sound == false) 0f else 1f }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (playing && peek == null) player.play() }
    if (v != null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(v.w.toFloat() / v.h, matchHeightConstraintsFirst = v.w.toFloat() / v.h < 9f / 16f)) { AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize()) }
    }
}

/**
 * A story's video while it is watched. [onReady] false while it waits for the internet (the story's time stands still),
 * true while it plays, and also when it can't be played: then its cover stays.
 */
@Composable
internal fun StoryFilm(story: Story, playing: Boolean, onReady: (Boolean) -> Unit) {
    val video = story.video ?: return
    val context = LocalContext.current
    val ready by rememberUpdatedState(onReady)
    val player = remember(story.id) {
        ExoPlayer.Builder(context).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).build()
    }
    DisposableEffect(player) {
        val hear = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_BUFFERING) ready(false) else if (state != Player.STATE_IDLE) ready(true) }
            override fun onPlayerError(error: PlaybackException) = ready(true)
        }
        player.addListener(hear)
        onDispose { player.removeListener(hear); player.release() }
    }
    LaunchedEffect(player) { attempt { Videos.address(video) }.onSuccess { player.setMediaItem(MediaItem.fromUri(it)); player.prepare() }.onFailure { ready(true) } }
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { player.playWhenReady = playing }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(if (video.w > 0 && video.h > 0) video.w.toFloat() / video.h else 9f / 16f)) { AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize()) }
    }
}
