package com.porch.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.porch.app.data.ReadyVideo
import com.porch.app.data.Videos
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a picked video is: its size as you see it (turned upright), and how long. */
class PickedVideo(val ms: Long, val w: Int, val h: Int, val hasSound: Boolean)

/** A video and the part of it you chose. */
class FilmCut internal constructor(val uri: Uri, val about: PickedVideo, internal val cut: Cut) {
    val seconds: Int get() = secondsOf(cut.from, cut.to)
    /** Its cover, or null when the video can't be opened. */
    suspend fun picture(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { VideoFrames(context, uri).use { it.at(cut.cover, about.w, about.h, 1280, exact = true) ?: it.at(cut.from, about.w, about.h, 1280, exact = false) } }.getOrNull()
    }
}
private fun secondsOf(from: Long, to: Long) = ((to - from + 999) / 1000).toInt().coerceIn(1, Videos.MOST_SECONDS)
internal suspend fun shrinkVideo(context: Context, f: FilmCut, progress: (Float) -> Unit) = shrinkVideo(context, f.uri, f.about, f.cut.from, f.cut.to, f.cut.sound, f.cut.cover, progress = progress)

/** Reads a picked video. Everything here can fail on a broken file: then the editor says so. */
internal class VideoFrames(context: Context, uri: Uri) : AutoCloseable {
    private val reader = MediaMetadataRetriever().apply { setDataSource(context, uri) }
    private fun number(key: Int) = reader.extractMetadata(key)?.toLongOrNull() ?: 0L
    fun about(): PickedVideo {
        val turned = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0L
        val w = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(); val h = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
        val ms = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
        require(w > 0 && h > 0 && ms > 0) { "not a video" }
        return PickedVideo(ms, if (turned) h else w, if (turned) w else h, reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null)
    }
    /** The picture at this moment, about [longest] pixels long. [exact] is slower. */
    fun at(ms: Long, w: Int, h: Int, longest: Int, exact: Boolean): Bitmap? {
        val scale = minOf(1f, longest.toFloat() / maxOf(w, h))
        val wide = (w * scale).toInt().coerceAtLeast(2); val high = (h * scale).toInt().coerceAtLeast(2)
        val how = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        val frame = if (Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(ms * 1000, how, wide, high) else reader.getFrameAtTime(ms * 1000, how)
        return frame?.let { if (it.width > wide * 1.2f) Bitmap.createScaledBitmap(it, wide, high, true) else it }
    }
    override fun close() { runCatching { reader.release() } }
}

/** One at a time: they go on in the background, and a phone's video part doesn't do two well. */
private val turn = Mutex()

/** Cuts and shrinks a video on the phone, and takes its cover. [progress] runs from 0 to 1. Cancelling the coroutine stops it and leaves no file. */
internal suspend fun shrinkVideo(context: Context, uri: Uri, v: PickedVideo, from: Long, to: Long, sound: Boolean, coverAt: Long,
    size: Pair<Int, Int>? = null, effects: List<androidx.media3.common.Effect>? = null, progress: (Float) -> Unit): ReadyVideo =
    turn.withLock { shrinkNow(context, uri, v, from, to, sound, coverAt, size, effects, progress) }

private suspend fun shrinkNow(context: Context, uri: Uri, v: PickedVideo, from: Long, to: Long, sound: Boolean, coverAt: Long,
    size: Pair<Int, Int>?, effects: List<androidx.media3.common.Effect>?, progress: (Float) -> Unit): ReadyVideo {
    val seconds = secondsOf(from, to)
    val (w, h, rate) = Videos.shrunk(size?.first ?: v.w, size?.second ?: v.h, seconds)
    val dir = File(context.cacheDir, "videos").apply { mkdirs() }
    // what an earlier try left behind
    withContext(Dispatchers.IO) { dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3 * 3600_000L }?.forEach { it.delete() } }
    // Some phones make a video much bigger than asked for, above all a dark, grainy one (26 Dec 2026: "too big" for one minute).
    // A smaller picture always helps there, so it is tried again and again, smaller each time; the phone remembers what worked.
    val memory = context.getSharedPreferences("videos", Context.MODE_PRIVATE)
    var file = File(dir, "v${System.nanoTime()}.mp4")
    try {
        var step = if (seconds > 20) memory.getInt("step", 0).coerceIn(0, Videos.STEPS.lastIndex) else 0
        while (true) {
            val s = Videos.STEPS[step]
            val (sw, sh) = s.size(w, h)
            try {
                export(context, uri, from, to, sw, sh, (rate * s.rate).toInt(), s, sound && v.hasSound, file, progress, effects)
                if (file.length() <= MOST_BYTES) break
            } catch (_: TooBig) { }
            file.delete()
            if (++step > Videos.STEPS.lastIndex) throw IllegalStateException("file_too_big")
            file = File(dir, "v${System.nanoTime()}.mp4")
        }
        if (seconds > 20) memory.edit().putInt("step", step).apply()
        val (fw, fh) = Videos.STEPS[step].size(w, h)
        val cover = withContext(Dispatchers.IO) {
            val picture = VideoFrames(context, uri).use { it.at(coverAt, v.w, v.h, 1280, exact = true) ?: it.at(from, v.w, v.h, 1280, exact = false) } ?: throw IllegalStateException("video_bad")
            ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
        }
        return ReadyVideo(file, cover, seconds, fw, fh)
    } catch (e: Throwable) { file.delete(); throw e }
}

private const val MOST_BYTES = 10L * 1024 * 1024
/** Clearly going to be too big: no need to finish it. */
private class TooBig : Exception()

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun export(context: Context, uri: Uri, from: Long, to: Long, w: Int, h: Int, rate: Int, step: Videos.Step, sound: Boolean, out: File, progress: (Float) -> Unit,
    effects: List<androidx.media3.common.Effect>? = null) = withContext(Dispatchers.Main) {
    val part = MediaItem.Builder().setUri(uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(to).build()).build()
    val item = EditedMediaItem.Builder(part).setRemoveAudio(!sound)
        .setEffects(Effects(emptyList(), listOf(FrameDropEffect.createDefaultFrameDropEffect(step.frames)) + effects.orEmpty() +
            (if (effects != null && step.scale == 1.0) emptyList() else listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))))).build()
    // the bright (HDR) videos of newer phones become normal ones, or they look grey on others
    val whole = Composition.Builder(EditedMediaItemSequence.Builder(item).build()).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
    val maker = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
        .setEncoderFactory(DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(rate).build())
            .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(96_000).build()).setEnableFallback(true).build()).build()
    coroutineScope {
        var giveUp: () -> Unit = {}
        val watch = launch {
            val p = ProgressHolder()
            while (true) {
                if (maker.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    progress(p.progress / 100f)
                    if (Videos.tooBigSoon(p.progress, out.length(), MOST_BYTES)) giveUp()
                }
                delay(150)
            }
        }
        try {
            suspendCancellableCoroutine { done ->
                giveUp = { if (done.isActive) { maker.cancel(); done.resumeWithException(TooBig()) } }
                maker.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (done.isActive) done.resume(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (done.isActive) done.resumeWithException(exportException) }
                })
                done.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { maker.cancel(); out.delete() } }
                maker.start(whole, out.path)
            }
        } finally { watch.cancel() }
    }
}
