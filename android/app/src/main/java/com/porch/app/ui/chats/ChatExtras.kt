package com.porch.app.ui.chats

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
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
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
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

/** A voice clip inside a chat bubble: play/pause, progress and length. */
@Composable
fun VoicePlayer(url: String, ms: Long, color: Color, onLongPress: (() -> Unit)? = null) {
    var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }
    var preparing by remember(url) { mutableStateOf(false) }
    var playing by remember(url) { mutableStateOf(false) }
    var progress by remember(url) { mutableFloatStateOf(0f) }
    var pos by remember(url) { mutableStateOf(0L) }
    DisposableEffect(url) { onDispose { player?.release(); player = null } }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { p -> runCatching { pos = p.currentPosition.toLong(); progress = if (p.duration > 0) p.currentPosition / p.duration.toFloat() else 0f } }
            delay(100)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(min = 180.dp).padding(vertical = 2.dp)) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(color).combinedClickable(
                // holding the play button opens reactions, like the rest of the bubble
                onLongClick = onLongPress,
                onLongClickLabel = if (onLongPress != null) "More options" else null,
            ) {
                val p = player
                if (preparing) return@combinedClickable
                if (p == null) {
                    preparing = true
                    val mp = MediaPlayer()
                    runCatching {
                        mp.setDataSource(url)
                        mp.setOnPreparedListener { preparing = false; it.start(); playing = true }
                        mp.setOnErrorListener { _, _, _ -> preparing = false; playing = false; player = null; mp.release(); AppState.toast("Couldn't play this voice message."); true }
                        mp.setOnCompletionListener { playing = false; progress = 0f; pos = 0 }
                        mp.prepareAsync()
                        player = mp
                    }.onFailure { preparing = false; mp.release(); AppState.toast("Couldn't play this voice message.") }
                } else if (p.isPlaying) { p.pause(); playing = false } else { p.start(); playing = true }
            },
            contentAlignment = Alignment.Center,
        ) {
            if (preparing) CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.surface, strokeWidth = 2.dp)
            else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play voice message",
                tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Space.sm))
        Slider(value = progress.coerceIn(0f, 1f), onValueChange = { value ->
            val p = player
            if (p != null && !preparing) runCatching {
                p.seekTo((p.duration * value).toInt())
                progress = value
                pos = (p.duration * value).toLong()
            }
        }, enabled = player != null && !preparing, modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color,
                inactiveTrackColor = color.copy(alpha = 0.25f), disabledThumbColor = color,
                disabledInactiveTrackColor = color.copy(alpha = 0.25f)))
        Spacer(Modifier.width(Space.sm))
        Text(voiceTime(if (playing || pos > 0) (ms - pos).coerceAtLeast(0) else ms), style = MaterialTheme.typography.labelMedium, color = color)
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
