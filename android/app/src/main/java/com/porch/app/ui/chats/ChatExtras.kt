package com.porch.app.ui.chats

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.ChatMember
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

fun voiceTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Records a voice message into a temporary file (AAC in .m4a). */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    var startedAt = 0L
        private set

    fun start() {
        val f = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        // 32 kbps is plenty for a voice (what most messaging apps use): half the data and upload time.
        r.setAudioEncodingBitRate(32000)
        r.setAudioSamplingRate(32000)
        r.setMaxDuration(10 * 60 * 1000)
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        recorder = r; file = f; startedAt = System.currentTimeMillis()
    }

    /** Stops; returns the clip and its length, or null when cancelled or too short. */
    fun stop(keep: Boolean): Pair<ByteArray, Long>? {
        val r = recorder ?: return null
        val f = file
        val ms = System.currentTimeMillis() - startedAt
        recorder = null; file = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val result = if (keep && ok && ms >= 700 && f != null) f.readBytes() to ms else null
        f?.delete()
        return result
    }
}

/**
 * Voice messages: one plays at a time (starting another pauses it), and the chosen speed
 * (1x, 1.5x, 2x) is kept for every clip until Porch closes, like WhatsApp.
 */
object VoicePlayback {
    val speeds = listOf(1f, 1.5f, 2f)
    var speed by androidx.compose.runtime.mutableFloatStateOf(1f)
    /** Pauses whichever clip was playing before. */
    var stopOther: (() -> Unit)? = null
    fun label(s: Float) = if (s == 1.5f) "1.5×" else "${s.toInt()}×"
    fun apply(p: MediaPlayer) {
        runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }
    }
}

/** A voice clip inside a chat bubble: play/pause, progress, length and speed. */
@Composable
fun VoicePlayer(url: String?, ms: Long, color: Color, onLongPress: (() -> Unit)? = null) {
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var preparing by remember(url) { mutableStateOf(false) }
    var playing by remember(url) { mutableStateOf(false) }
    var duration by remember(url, ms) { mutableLongStateOf(ms.coerceAtLeast(0)) }
    var position by remember(url) { mutableLongStateOf(0) }
    var scrub by remember(url) { mutableStateOf<Float?>(null) }
    DisposableEffect(url) { onDispose { player?.release(); player = null } }
    LaunchedEffect(url, playing) {
        while (playing) {
            player?.let { p -> runCatching { position = p.currentPosition.toLong() } }
            delay(150)
        }
    }

    fun playbackFailed(p: MediaPlayer) {
        if (player !== p) return
        player = null
        preparing = false
        playing = false
        position = 0
        scrub = null
        p.release()
        AppState.toast("Couldn't play this voice message.")
    }

    // Lets another clip pause this one when it starts.
    val pause: () -> Unit = remember(url) { { player?.let { runCatching { if (it.isPlaying) it.pause() } }; playing = false } }
    DisposableEffect(url) { onDispose { if (VoicePlayback.stopOther === pause) VoicePlayback.stopOther = null } }
    // Changing the speed while a clip plays changes it straight away.
    LaunchedEffect(url, VoicePlayback.speed) { player?.let { if (playing) VoicePlayback.apply(it) } }

    val progress = scrub ?: if (duration > 0) (position / duration.toFloat()).coerceIn(0f, 1f) else 0f
    val sliderState = remember(url) { SliderState(value = 0f) }
    SideEffect { sliderState.value = progress }
    val previewPosition = scrub?.let { (it * duration).toLong() } ?: position
    val time = if (playing || previewPosition > 0) (duration - previewPosition).coerceAtLeast(0) else duration
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(min = 200.dp, max = 280.dp)) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).combinedClickable(
                role = Role.Button,
                // holding the play button opens reactions, like the rest of the bubble
                onLongClick = onLongPress,
                onLongClickLabel = if (onLongPress != null) "More options" else null,
            ) {
                val source = url ?: return@combinedClickable
                val p = player
                if (preparing) return@combinedClickable
                if (p == null) {
                    preparing = true
                    val mp = MediaPlayer()
                    player = mp
                    runCatching {
                        mp.setDataSource(source)
                        mp.setOnPreparedListener {
                            if (player === it) runCatching {
                                preparing = false
                                if (it.duration > 0) duration = it.duration.toLong()
                                VoicePlayback.stopOther?.invoke()
                                it.start()
                                VoicePlayback.apply(it)
                                playing = true
                                VoicePlayback.stopOther = pause
                            }.onFailure { playbackFailed(mp) }
                        }
                        mp.setOnErrorListener { current, _, _ -> playbackFailed(current); true }
                        mp.setOnCompletionListener {
                            if (player === it) {
                                playing = false
                                position = 0
                                scrub = null
                            }
                        }
                        mp.prepareAsync()
                    }.onFailure { playbackFailed(mp) }
                } else runCatching {
                    if (playing) p.pause() else {
                        VoicePlayback.stopOther?.invoke()
                        p.start()
                        VoicePlayback.apply(p)
                        VoicePlayback.stopOther = pause
                    }
                    playing = !playing
                }.onFailure { playbackFailed(p) }
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(38.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                if (preparing || url == null) {
                    CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = "Loading voice message" }, color = color, strokeWidth = 2.dp)
                } else {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (playing) "Pause voice message" else "Play voice message", tint = color, modifier = Modifier.size(22.dp))
                }
            }
        }
        Slider(
            state = sliderState,
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                val p = player
                val target = scrub?.let { (it * duration).toLong() }
                if (p != null && target != null) runCatching { p.seekTo(target.toInt()); position = target }
                    .onFailure { playbackFailed(p) }
                scrub = null
            },
            enabled = player != null && !preparing && duration > 0,
            modifier = Modifier.weight(1f).semantics { contentDescription = "Voice message position" },
            thumb = { Spacer(Modifier.size(8.dp)) },
            track = { slider ->
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    val from = Offset(if (layoutDirection == LayoutDirection.Ltr) 0f else size.width, center.y)
                    val to = Offset(size.width - from.x, center.y)
                    val end = Offset(from.x + (to.x - from.x) * slider.value, center.y)
                    drawLine(color.copy(alpha = 0.24f), from, to, strokeWidth = size.height, cap = StrokeCap.Round)
                    if (slider.value > 0) drawLine(color, from, end, strokeWidth = size.height, cap = StrokeCap.Round)
                    drawCircle(color, radius = 4.dp.toPx(), center = end)
                }
            },
        )
        Spacer(Modifier.width(Space.sm))
        Text(if (duration > 0) voiceTime(time) else "–", Modifier.widthIn(min = 32.dp),
            style = MaterialTheme.typography.labelMedium, color = color, textAlign = TextAlign.End)
        // speed: shown once the clip has started, like WhatsApp; tap to go 1x → 1.5x → 2x
        if (player != null) {
            val s = VoicePlayback.speed
            Box(
                Modifier.padding(start = 6.dp).clip(CircleShape).background(color.copy(alpha = 0.14f))
                    .clickable(onClickLabel = "Change speed") {
                        val list = VoicePlayback.speeds
                        VoicePlayback.speed = list[(list.indexOf(s) + 1) % list.size]
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .semantics { contentDescription = "Playback speed ${VoicePlayback.label(s)}" },
            ) { Text(VoicePlayback.label(s), style = MaterialTheme.typography.labelSmall, color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
        }
    }
}

/** Grey centred line such as "Ann added Bob". */
@Composable
fun ChatEventLine(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm))
}

/** Lists everyone in the chat; tap a person to give or clear their nickname. */
@Composable
fun NicknamesDialog(chatId: String, members: List<ChatMember>, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<ChatMember?>(null) }
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nicknames") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        text = {
            Column {
                members.forEach { m ->
                    val real = m.profile?.displayName ?: "Someone"
                    ListItem(
                        leadingContent = { Avatar(m.profile?.avatarUrl, real, 36.dp) },
                        headlineContent = { Text(m.nickname ?: real) },
                        supportingContent = { Text(if (m.nickname != null) real else "Set nickname") },
                        trailingContent = { Icon(Icons.Outlined.Edit, null) },
                        modifier = Modifier.clickable { editing = m; value = m.nickname ?: "" },
                    )
                }
            }
        },
    )
    editing?.let { m ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Nickname for ${m.profile?.displayName ?: "them"}") },
            text = {
                OutlinedTextField(value, { if (it.length <= 40) value = it }, singleLine = true,
                    placeholder = { Text("Leave empty to remove") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = {
                    val nick = value.trim().ifEmpty { null }
                    editing = null
                    scope.launch {
                        attempt { Repo.setNickname(chatId, m.profileId, nick) }
                            .onSuccess { onChanged() }
                            .onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}
