package com.porch.app.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Song
import com.porch.app.data.Songs
import com.porch.app.data.attempt
import com.porch.app.ui.chats.Quiet
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay

/** Plays one song's preview at a time, straight from Apple; nothing of it stays on the phone. */
object SongPlayer {
    /** Whose song is playing, paused or loading: a name for the place it was pressed ("post/12"). */
    var key by mutableStateOf<String?>(null); private set
    var playing by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    /** 0 is the start, 1 the end. */
    var part by mutableFloatStateOf(0f); private set
    private var player: MediaPlayer? = null
    private val quiet by lazy { Quiet(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) { pause() } }
    private val prefs by lazy { PorchApp.instance.getSharedPreferences("songs", Context.MODE_PRIVATE) }
    /** Songs in stories play by themselves, unless somebody turned that off (kept on this phone). */
    var inStories by mutableStateOf(runCatching { prefs.getBoolean("stories", true) }.getOrDefault(true)); private set
    fun storySound(on: Boolean) { inStories = on; runCatching { prefs.edit().putBoolean("stories", on).apply() } }

    fun toggle(key: String, song: Song) { if (this.key == key) { if (loading) stop() else if (playing) pause() else go() } else play(key, song) }

    /** [loud] false: says nothing when it can't be played (a story goes on without it). */
    fun play(key: String, song: Song, loud: Boolean = true) {
        if (this.key == key) { if (!loading && !playing) go(); return }
        stop()
        this.key = key; loading = true
        runCatching {
            MediaPlayer().also { p ->
                player = p
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                p.setDataSource(song.clip)
                p.setOnErrorListener { it, _, _ -> if (player === it) failed(loud); true }
                p.setOnPreparedListener { if (player === it) { loading = false; go() } }
                p.setOnCompletionListener { if (player === it) stop() }
                p.prepareAsync()
            }
        }.onFailure { failed(loud) }
    }

    private fun failed(loud: Boolean) { stop(); if (loud) AppState.toast("Couldn't play this song.") }
    private fun go() { val p = player ?: return; quiet.start(); runCatching { p.start() }.onSuccess { playing = true }.onFailure { stop() } }
    fun pause() {
        if (loading) return stop()
        runCatching { player?.pause() }
        if (playing) quiet.end()
        playing = false
    }
    fun stop() {
        player?.release(); player = null
        if (playing) quiet.end()
        key = null; playing = false; loading = false; part = 0f
    }
    fun stop(key: String) { if (this.key == key) stop() }
    fun tick() { val p = player ?: return; if (!loading) runCatching { part = (p.currentPosition / 30_000f).coerceIn(0f, 1f) } }
}

/** What was playing here ends when this leaves the screen, or Porch does. */
@Composable
private fun EndsWithScreen(key: String) {
    DisposableEffect(key) { onDispose { SongPlayer.stop(key) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { SongPlayer.stop(key) }
}

/** The cover with a play button on it, and a ring that shows how far it is. */
@Composable
private fun SongCover(key: String, song: Song, size: Int) {
    val mine = SongPlayer.key == key
    if (mine && SongPlayer.playing) LaunchedEffect(key) { while (true) { SongPlayer.tick(); delay(200) } }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(role = Role.Button, onClickLabel = if (mine && SongPlayer.playing) "Pause ${song.title}" else "Play ${song.title}") { SongPlayer.toggle(key, song) }, contentAlignment = Alignment.Center) {
        AsyncImage(song.cover, null, Modifier.matchParentSize())
        Box(Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
            if (mine && SongPlayer.loading) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
            else {
                if (mine) CircularProgressIndicator({ SongPlayer.part }, Modifier.size(28.dp), color = Color.White, trackColor = Color.Transparent, strokeWidth = 2.dp)
                Icon(if (mine && SongPlayer.playing) PorchIcons.Pause else PorchIcons.Play, null, Modifier.size(13.dp), tint = Color.White)
            }
        }
    }
}

/** A song: its cover plays it, "Apple Music" opens it there (Apple asks for that link). With [onRemove] a cross takes its place. */
@Composable
fun SongCard(song: Song, key: String, modifier: Modifier = Modifier, onRemove: (() -> Unit)? = null) {
    val context = LocalContext.current
    EndsWithScreen(key)
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SongCover(key, song, 48)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
            Text(song.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onRemove != null) Icon(PorchIcons.Close, "Remove the song", Modifier.clip(CircleShape).clickable(onClick = onRemove).padding(12.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else Text("Apple Music", Modifier.clip(RoundedCornerShape(50)).clickable(onClickLabel = "Open on Apple Music") { openSong(context, song) }.padding(horizontal = 8.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun openSong(context: Context, song: Song) {
    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(song.link)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { AppState.toast("No app on this phone can open it.") }
}

/** Which song is on a story: a tap opens its card, the speaker turns songs in stories off and on. */
@Composable
fun SongSign(song: Song, onOpen: () -> Unit, modifier: Modifier = Modifier, sound: Boolean = true) {
    Row(modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clickable(onClickLabel = "About this song", onClick = onOpen).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = if (sound) 4.dp else 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(PorchIcons.Music, null, Modifier.size(14.dp), tint = Color.White)
            Text("${song.title} · ${song.artist}", Modifier.widthIn(max = if (sound) 210.dp else 150.dp), color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (sound) Icon(if (SongPlayer.inStories) PorchIcons.Sound else PorchIcons.Mute, if (SongPlayer.inStories) "Turn the song off" else "Turn the song on",
            Modifier.clickable { SongPlayer.storySound(!SongPlayer.inStories) }.padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp).size(16.dp), tint = Color.White)
    }
}

/** The story in front plays its song: from the start when it opens, and it waits while the story does. */
@Composable
fun StorySong(id: Long, song: Song?, paused: Boolean) {
    val key = "story/$id"
    val call by com.porch.app.calls.Calls.now.collectAsState()
    val on = song != null && SongPlayer.inStories && call == null
    LaunchedEffect(key, paused, on) { if (on && !paused) SongPlayer.play(key, song!!, loud = false) else if (SongPlayer.key == key) SongPlayer.pause() }
    EndsWithScreen(key)
}

/** Looks for a song at Apple. The cover plays a bit of it, the rest of the row takes it. */
@Composable
fun SongPicker(onPick: (Song) -> Unit, onDismiss: () -> Unit) = PorchSheet("Add a song", scroll = false, onDismiss = onDismiss) { close ->
    var typed by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Song>?>(null) }
    var trouble by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val words = typed.trim()
    LaunchedEffect(words) {
        trouble = null
        if (words.length < 2) { found = null; busy = false; return@LaunchedEffect }
        busy = true
        delay(600)   // not for every letter: Apple answers about 20 times a minute
        attempt { Songs.find(words) }.onSuccess { found = it }
            .onFailure { found = null; trouble = if (it is Songs.Busy) "That was a lot of searching. Try again in a minute." else Errors.message(it) }
        busy = false
    }
    SheetSearch(typed, { typed = it }, "Song or artist")
    SongList(found, trouble, busy, words, Modifier.weight(1f, false)) { s -> SongPlayer.stop(); close { onPick(s) } }
}

@Composable
internal fun SongList(found: List<Song>?, trouble: String?, busy: Boolean, words: String, modifier: Modifier = Modifier, onPick: (Song) -> Unit) {
    val list = found
    LazyColumn(modifier.heightIn(min = 340.dp)) {
        if (trouble != null) item { SheetNote(trouble) }
        else if (list == null) item { SheetNote(if (busy) "Searching…" else "People hear a short part of it. They tap to play it; in a story it plays by itself.") }
        else if (list.isEmpty()) item { SheetNote("Nothing found for \"$words\". Try the artist's name, or English letters.") }
        else {
            items(list, key = { it.id }) { s ->
                val key = "pick/${s.id}"
                EndsWithScreen(key)
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Add ${s.title}") { onPick(s) }.padding(horizontal = Space.lg, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    SongCover(key, s, 50)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(s.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item { Text("Previews provided courtesy of iTunes", Modifier.fillMaxWidth().padding(Space.lg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        }
    }
}
