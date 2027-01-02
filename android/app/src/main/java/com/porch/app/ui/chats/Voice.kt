package com.porch.app.ui.chats

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Message
import com.porch.app.data.Repo
import com.porch.app.data.ViewAs
import com.porch.app.data.parseInstant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

fun voiceTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** A recording, ready to send: the sound, how long it is, and its shape. */
class VoiceClip(val bytes: ByteArray, val ms: Long, val wave: String?)

/** Music and other sounds wait while a voice message is recorded or played. */
internal class Quiet(private val gain: Int, private val lost: () -> Unit) {
    private val audio = PorchApp.instance.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val ask = AudioFocusRequest.Builder(gain)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) lost() }.build()
    fun start() { runCatching { audio?.requestAudioFocus(ask) } }
    fun end() { runCatching { audio?.abandonAudioFocusRequest(ask) } }
}

/**
 * Records a voice message (AAC in .m4a). Pausing closes the part recorded so far, so it can be listened to,
 * and carrying on starts a new part; the parts are put together, unchanged, when it is sent.
 */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var part: File? = null
    private var partStart = 0L
    private var before = 0L                       // length of the finished parts
    private val parts = mutableListOf<File>()
    private var joined: File? = null
    private var saving = false
    private val quiet by lazy { Quiet(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE) { pause() } }

    /** True from the start until it is sent or thrown away, also while paused. */
    var active by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    var ms by mutableLongStateOf(0L); private set
    /** How loud it was, many times a second: the moving wave, and later the message's shape. */
    val levels = mutableStateListOf<Float>()

    fun start() {
        if (active || saving) return
        VoicePlayback.stop()
        clear()
        quiet.start()
        runCatching { open() }.onFailure { quiet.end(); clear(); throw it }
        active = true
    }

    private fun open() {
        val f = File(context.cacheDir, "voice-${System.nanoTime()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            // 32 kbps is plenty for a voice (what most messaging apps use): half the data and upload time.
            r.setAudioEncodingBitRate(32000)
            r.setAudioSamplingRate(RATE)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) { r.release(); f.delete(); throw e }
        recorder = r; part = f; partStart = SystemClock.elapsedRealtime()
        runCatching { r.maxAmplitude }   // the first answer is always 0
    }

    /** Called again and again while recording: the time and how loud it is now. */
    fun listen() {
        val r = recorder ?: return
        ms = before + SystemClock.elapsedRealtime() - partStart
        levels += (runCatching { r.maxAmplitude }.getOrDefault(0) / 32767f).coerceIn(0f, 1f)
        if (ms >= MAX_MS) { pause(); AppState.toast("That's the longest a voice message can be. You can send it now.") }
    }

    private fun closePart() {
        val r = recorder ?: return
        val f = part
        val length = SystemClock.elapsedRealtime() - partStart
        recorder = null; part = null
        val ok = runCatching { r.stop() }.isSuccess   // fails when it was stopped at once: nothing in it
        r.release()
        if (ok && f != null) { parts += f; before += length } else f?.delete()
        ms = before
    }

    fun pause() {
        if (!active || paused) return
        closePart()
        joined = null
        paused = true
        quiet.end()
    }

    fun carryOn() {
        if (!active || !paused || ms >= MAX_MS) return
        VoicePlayback.stop()
        quiet.start()
        runCatching { open() }.onSuccess { paused = false }.onFailure { quiet.end(); AppState.toast("Couldn't start recording.") }
    }

    /** What was recorded so far, to listen to before sending. Only while paused. */
    suspend fun soFar(): File? {
        if (!paused || parts.isEmpty()) return null
        joined?.let { return it }
        val all = parts.toList()
        return withContext(Dispatchers.IO) { join(all, File(context.cacheDir, "voice-all-${System.nanoTime()}.m4a")) }.also { joined = it }
    }

    /** Ends it and gives what was recorded, or null when it was too short. */
    suspend fun finish(): VoiceClip? {
        if (!active) return null
        pause()
        active = false   // the message box comes back at once
        saving = true
        VoicePlayback.stop()
        try {
            val clip = if (ms < SHORTEST_MS) null else soFar()?.let { f -> VoiceClip(withContext(Dispatchers.IO) { f.readBytes() }, ms, waveOf(levels.toList())) }
            clear()
            return clip
        } catch (e: Exception) { active = true; throw e } finally { saving = false }   // it didn't work: nothing is lost, it can be tried again
    }

    /** Throws it away. */
    fun discard() {
        closePart()
        quiet.end()
        clear()
    }

    private fun clear() {
        (parts + listOfNotNull(joined)).forEach { it.delete() }
        parts.clear(); joined = null; before = 0; ms = 0; levels.clear()
        active = false; paused = false
    }

    companion object {
        const val MAX_MS = 10 * 60 * 1000L
        const val SHORTEST_MS = 700L
        private const val RATE = 32000

        /** One file from several, without recording them again (they all have the same format). */
        private fun join(parts: List<File>, out: File): File {
            if (parts.size == 1) return parts[0]
            val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val buffer = ByteBuffer.allocate(256 * 1024)
                val info = MediaCodec.BufferInfo()
                var track = -1
                var at = 0L
                for (p in parts) {
                    val ex = MediaExtractor()
                    try {
                        ex.setDataSource(p.absolutePath)
                        val n = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: continue
                        ex.selectTrack(n)
                        if (track < 0) { track = muxer.addTrack(ex.getTrackFormat(n)); muxer.start() }
                        val first = ex.sampleTime
                        var last = at
                        while (true) {
                            val size = ex.readSampleData(buffer, 0)
                            if (size < 0) break
                            last = at + ex.sampleTime - first
                            info.set(0, size, last, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                            muxer.writeSampleData(track, buffer, info)
                            ex.advance()
                        }
                        at = last + 1024L * 1_000_000 / RATE   // one AAC frame further
                    } finally { ex.release() }
                }
                muxer.stop()
            } catch (e: Exception) { out.delete(); throw e } finally { runCatching { muxer.release() } }
            return out
        }
    }
}

/** Voice messages already heard or sent stay on the phone for a while, so listening again uses no internet. */
object VoiceFiles {
    private const val MOST_BYTES = 40L * 1024 * 1024
    private val dir get() = File(PorchApp.instance.cacheDir, "voice")
    private fun file(ref: String) = File(dir, ref.removePrefix("chat-media/").replace(Regex("[^A-Za-z0-9.-]"), "_"))

    fun keep(ref: String, bytes: ByteArray) {
        runCatching {
            dir.mkdirs()
            val f = file(ref)
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeBytes(bytes); tmp.renameTo(f)
            var room = MOST_BYTES
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { room -= it.length(); if (room < 0) it.delete() }
        }
    }

    suspend fun bytes(ref: String): ByteArray = withContext(Dispatchers.IO) {
        file(ref).takeIf { it.exists() }?.let { return@withContext it.readBytes() }
        Repo.chatFile(ref).also { keep(ref, it) }
    }

    /** The clip on this phone, downloaded the first time. */
    suspend fun local(ref: String): File? = withContext(Dispatchers.IO) {
        val f = file(ref)
        if (f.exists()) f.setLastModified(System.currentTimeMillis()) else keep(ref, Repo.chatFile(ref))
        f.takeIf { it.exists() }
    }

    fun clear() { runCatching { dir.deleteRecursively() }; heardStore.edit().clear().apply(); heard.clear(); heardRead = false }

    // Which ones were listened to: known only on this phone, told to nobody.
    private val heardStore get() = PorchApp.instance.getSharedPreferences("voice_heard", Context.MODE_PRIVATE)
    private val heard = mutableStateListOf<Long>()
    private var heardRead = false
    private var since = 0L
    private fun read() {
        if (heardRead) return
        heardRead = true
        since = heardStore.getLong("since", 0L)
        // messages from before this was there don't all get a dot
        if (since == 0L) { since = System.currentTimeMillis(); heardStore.edit().putLong("since", since).apply() }
        heard.addAll(heardStore.getString("ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() })
    }
    fun isNew(m: Message): Boolean {
        read()
        return m.id > 0 && m.id !in heard && (parseInstant(m.createdAt)?.toEpochMilli() ?: 0L) > since
    }
    fun markHeard(id: Long) {
        read()
        if (id <= 0 || id in heard || ViewAs.on) return
        heard += id
        if (heard.size > 400) heard.removeRange(0, heard.size - 400)
        heardStore.edit().putString("ids", heard.joinToString(",")).apply()
    }
}

/**
 * Plays voice messages, one at a time. It belongs to the app and not to the message on screen, so it goes on
 * while you scroll. The chosen speed (1x, 1.5x, 2x) is kept for every clip until Porch closes.
 */
object VoicePlayback {
    val speeds = listOf(1f, 1.5f, 2f)
    var speed by mutableFloatStateOf(1f); private set
    fun label(s: Float) = if (s == 1.5f) "1.5×" else "${s.toInt()}×"

    /** The clip that is playing, paused or loading; null when none is. */
    var ref by mutableStateOf<String?>(null); private set
    var loading by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    /** The open chat says which clip comes after this one, or null. */
    var next: ((String) -> Message?)? = null

    private var player: MediaPlayer? = null
    private var job: Job? = null
    private val scope = MainScope()
    private val quiet by lazy { Quiet(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) { pause() } }

    /** Where the sound is: a place on the phone, or an address. [keep]: save it here so it isn't downloaded again. */
    private suspend fun source(ref: String, keep: Boolean): String = when {
        ref.startsWith("file:") -> android.net.Uri.parse(ref).path.orEmpty()
        !ref.startsWith("chat-media/") -> ref
        // the owner looking into something: nothing stays on the phone
        !keep || ViewAs.on -> Repo.chatLink(ref)
        else -> VoiceFiles.local(ref)?.absolutePath ?: Repo.chatLink(ref)
    }

    fun toggle(ref: String, keep: Boolean = true, id: Long = 0) {
        if (this.ref == ref) { if (loading) stop() else if (playing) pause() else go() } else play(ref, keep, id)
    }

    private fun play(ref: String, keep: Boolean, id: Long) {
        stop()
        this.ref = ref; loading = true
        job = scope.launch {
            try {
                val from = source(ref, keep)
                val p = MediaPlayer()
                player = p
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                p.setDataSource(from)
                p.setOnErrorListener { it, _, _ -> if (player === it) failed(); true }
                p.setOnPreparedListener {
                    if (player === it) { loading = false; if (it.duration > 0) duration = it.duration.toLong(); go(); VoiceFiles.markHeard(id) }
                }
                p.setOnCompletionListener { if (player === it) ended(ref, keep) }
                p.prepareAsync()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (this@VoicePlayback.ref == ref) { stop(); AppState.toast(if (Errors.isOffline(e)) Errors.message(e) else "Couldn't play this voice message.") }
            }
        }
    }

    private fun failed() { stop(); AppState.toast("Couldn't play this voice message.") }

    private fun ended(ref: String, keep: Boolean) {
        val after = next?.invoke(ref)
        stop()
        after?.audioUrl?.let { play(it, keep, after.id) }
    }

    private fun go() {
        val p = player ?: return
        quiet.start()
        runCatching { p.start(); p.playbackParams = p.playbackParams.setSpeed(speed) }.onSuccess { playing = true }.onFailure { failed() }
    }

    fun pause() {
        if (loading) return stop()
        player?.let { runCatching { if (it.isPlaying) it.pause() } }
        tick()
        playing = false
        quiet.end()
    }

    fun stop() {
        job?.cancel(); job = null
        player?.release(); player = null
        if (playing) quiet.end()
        ref = null; loading = false; playing = false; position = 0; duration = 0
    }

    /** Your voice message was sent while you listened to it: it goes on under its new address. */
    fun renamed(from: String, to: String) { if (ref == from) ref = to }

    fun tick() { player?.let { p -> if (!loading) runCatching { position = p.currentPosition.toLong() } } }

    /** [part]: 0 is the start, 1 the end. */
    fun seek(part: Float) {
        val p = player ?: return
        if (loading || duration <= 0) return
        val to = (part.coerceIn(0f, 1f) * duration).toLong()
        runCatching { p.seekTo(to, MediaPlayer.SEEK_CLOSEST) }
        position = to
    }

    fun nextSpeed() {
        speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
        // setting it on a paused clip would start it: then it waits for the next start
        if (playing) player?.let { p -> runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) } }
    }
}

/** The voice message right after [ref], when the same person sent it and you haven't heard it. */
internal fun voiceAfter(messages: List<Message>, ref: String, me: String, isNew: (Message) -> Boolean): Message? {
    val i = messages.indexOfFirst { it.audioUrl == ref }
    val now = messages.getOrNull(i) ?: return null
    return messages.getOrNull(i + 1)?.takeIf { it.audioUrl != null && it.deletedAt == null && it.senderId == now.senderId && it.senderId != me && isNew(it) }
}
