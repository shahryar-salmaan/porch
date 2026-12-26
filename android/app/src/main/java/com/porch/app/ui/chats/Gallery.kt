package com.porch.app.ui.chats

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.porch.app.data.Videos
import com.porch.app.ui.components.PhotoViewer
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** One photo or video on the phone. */
internal class OnPhone(val uri: Uri, val video: Boolean, val seconds: Int, val album: String, val albumName: String)

/** An album of the phone: its newest picture stands for it. */
internal class Album(val id: String, val name: String, val cover: OnPhone, val count: Int)

/** The albums of [all] (newest first), the one with the newest picture first. */
internal fun albumsOf(all: List<OnPhone>): List<Album> = all.groupBy { it.album }.map { (id, list) -> Album(id, list.first().albumName, list.first(), list.size) }

/** What the phone lets us see. */
internal enum class Sight { None, Some, All }

private fun has(context: Context, p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

internal fun sight(context: Context): Sight = when {
    Build.VERSION.SDK_INT < 33 -> if (has(context, Manifest.permission.READ_EXTERNAL_STORAGE)) Sight.All else Sight.None
    has(context, Manifest.permission.READ_MEDIA_IMAGES) || has(context, Manifest.permission.READ_MEDIA_VIDEO) -> Sight.All
    Build.VERSION.SDK_INT >= 34 && has(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Sight.Some
    else -> Sight.None
}

private val ASK = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** Opens the gallery in the chat, asking the phone first. Without a yes the phone's own picker opens, which needs none. */
@Composable
internal fun rememberGallery(onOpen: () -> Unit, onSystem: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (sight(context) == Sight.None) onSystem() else onOpen() }
    return { if (sight(context) == Sight.None) ask.launch(ASK) else onOpen() }
}

/** The phone's photos and videos, newest first. Read on the phone only: nothing leaves it until you send it. */
internal suspend fun onPhone(context: Context, most: Int): List<OnPhone> = withContext(Dispatchers.IO) {
    val table = MediaStore.Files.getContentUri("external")
    val out = ArrayList<OnPhone>()
    context.contentResolver.query(
        table, arrayOf("_id", "media_type", "duration", "bucket_id", "bucket_display_name"),
        "media_type IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}) AND _size > 0", null, "date_added DESC, _id DESC",
    )?.use { c ->
        while (out.size < most && c.moveToNext()) {
            val video = c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
            val home = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            out += OnPhone(ContentUris.withAppendedId(home, c.getLong(0)), video, if (video) ((c.getLong(2) + 500) / 1000).toInt() else 0, c.getString(3) ?: "", c.getString(4) ?: "Other")
        }
    }
    out
}

/** Small pictures of the phone's photos, four made at a time; the newest hundreds are kept while Porch is open. */
private object Small {
    private val kept = object : LruCache<Uri, ImageBitmap>(24_000) { override fun sizeOf(key: Uri, value: ImageBitmap) = (value.width * value.height * 4 / 1024).coerceAtLeast(1) }
    private val hands = Dispatchers.IO.limitedParallelism(4)
    fun now(uri: Uri): ImageBitmap? = kept[uri]
    suspend fun make(context: Context, one: OnPhone, px: Int): ImageBitmap? = now(one.uri) ?: withContext(hands) {
        runCatching { if (Build.VERSION.SDK_INT >= 29) read(context, one.uri, px) else old(context, one) }.getOrNull()?.asImageBitmap()
    }?.also { kept.put(one.uri, it) }

    @androidx.annotation.RequiresApi(29)
    private suspend fun read(context: Context, uri: Uri, px: Int): Bitmap = suspendCancellableCoroutine { on ->
        val stop = CancellationSignal()
        on.invokeOnCancellation { stop.cancel() }   // scrolled past: don't finish it
        on.resumeWith(runCatching { context.contentResolver.loadThumbnail(uri, Size(px, px), stop) })
    }

    @Suppress("DEPRECATION")
    private fun old(context: Context, one: OnPhone): Bitmap? = ContentUris.parseId(one.uri).let { id ->
        if (one.video) MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        else MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    }
}

@Composable
private fun SmallPicture(one: OnPhone, modifier: Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 128.dp.roundToPx() }
    val picture by produceState(Small.now(one.uri), one.uri) { if (value == null) value = Small.make(context, one, px) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) { picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

/**
 * The phone's photos in the keyboard's place, like Messenger. Pull it up to see more, down to put it away. A tap puts a
 * photo above the message box ([chosen]) or takes it back; a video opens its editor. The heights are read while
 * measuring, never while composing (see [StickerPanel]).
 */
@Composable
internal fun GalleryPanel(open: Boolean, chosen: List<Uri>, onPhoto: (Uri) -> Unit, onVideo: (Uri) -> Unit, onSystem: () -> Unit, onClose: () -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val ime = WindowInsets.ime.exclude(WindowInsets.navigationBars)
    val screen = LocalWindowInfo.current.containerSize.height
    val usual = with(density) { maxOf(keyboardPx, 300.dp.roundToPx()) }.let { if (screen > 0) it.coerceAtMost(screen / 2) else it }
    val part = remember { Animatable(0f) }    // 0 away, 1 open
    val tall = remember { Animatable(0f) }    // 0 as high as the keyboard, 1 as high as the chat
    val room = remember { intArrayOf(1) }     // how much higher it can get
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(open) {
        if (open) tall.snapTo(0f)
        if (ime.getBottom(density) > 0) part.snapTo(if (open) 1f else 0f) else part.animateTo(if (open) 1f else 0f, tween(PANEL_MS))
    }
    val settled = remember(open) { booleanArrayOf(false) }
    LaunchedEffect(open, ime, density) {
        if (open) snapshotFlow { ime.getBottom(density) }.collectLatest { if (it == 0) settled[0] = true else if (settled[0]) { delay(250); close() } }
    }
    val pull = remember { Pull(tall, part, room, usual) }
    fun let(speed: Float) { scope.launch { if (!pull.settle(speed)) close() } }
    BackHandler(open) { if (tall.value > 0f) scope.launch { tall.animateTo(0f) } else onClose() }
    // sent: back to the usual height, so the chat is seen again
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(chosen.isEmpty()) { if (chosen.isEmpty() && !touched) tall.animateTo(0f); touched = false }
    val shown by remember(open) { derivedStateOf { open || part.value > 0f } }
    if (!shown) return
    Box(Modifier.fillMaxWidth().clipToBounds().layout { m, limits ->
        val most = if (limits.hasBoundedHeight) limits.maxHeight else screen * 3 / 4
        room[0] = (most - usual).coerceAtLeast(1)
        val full = (usual + room[0] * tall.value).toInt().coerceAtMost(maxOf(most, 1))
        val height = ((full * part.value).toInt() - ime.getBottom(this)).coerceIn(0, full)
        val placed = m.measure(limits.copy(minHeight = full, maxHeight = full))
        layout(placed.width, height) { placed.place(0, 0) }
    }) {
        val context = LocalContext.current
        var all by remember { mutableStateOf<List<OnPhone>?>(null) }
        var sees by remember { mutableStateOf(sight(context)) }
        var again by remember { mutableIntStateOf(0) }
        LaunchedEffect(again) {
            sees = sight(context)
            if (all == null) all = runCatching { onPhone(context, 120) }.getOrDefault(emptyList())   // what is seen first, at once
            all = runCatching { onPhone(context, 20_000) }.getOrDefault(all.orEmpty())
        }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { again++ }
        val more = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { again++ }
        GalleryPage(all, chosen, onPhoto = { touched = true; onPhoto(it) }, onVideo, onSystem, onMore = if (sees == Sight.Some) ({ more.launch(ASK) }) else null, pull, onLet = ::let)
    }
}

/** Moves the panel with the finger, from the bar on top or on from the photos when they reach their end. */
internal class Pull(private val tall: Animatable<Float, *>, private val part: Animatable<Float, *>, private val room: IntArray, private val usual: Int) {
    /** Takes what it can of [dy] (down is plus), and says how much. */
    suspend fun by(dy: Float): Float {
        val up = tall.value - dy / room[0]
        if (part.value >= 1f && up in 0f..1f) { tall.snapTo(up); return dy }
        if (part.value >= 1f && up > 1f) { val took = (tall.value - 1f) * room[0]; tall.snapTo(1f); return took }
        tall.snapTo(0f); part.snapTo((part.value - dy / usual).coerceIn(0f, 1f)); return dy
    }
    val between get() = part.value < 1f || tall.value > 0f && tall.value < 1f
    val lowest get() = tall.value <= 0f
    val highest get() = tall.value >= 1f
    /** Let go: on to the nearest place. False when it was put away. */
    suspend fun settle(speed: Float): Boolean {
        if (part.value < 1f) {
            if (speed > 900f || speed > -300f && part.value < 0.7f) return false
            part.animateTo(1f, tween(140)); return true
        }
        tall.animateTo(if (speed < -500f) 1f else if (speed > 500f) 0f else if (tall.value > 0.4f) 1f else 0f, tween(200)); return true
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GalleryPage(
    all: List<OnPhone>?, chosen: List<Uri>, onPhoto: (Uri) -> Unit, onVideo: (Uri) -> Unit, onSystem: () -> Unit, onMore: (() -> Unit)?, pull: Pull?, onLet: (Float) -> Unit, startAlbums: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var albums by remember { mutableStateOf(startAlbums) }
    var album by remember { mutableStateOf<String?>(null) }
    var look by remember { mutableStateOf<Uri?>(null) }
    val drag = if (pull == null) Modifier else Modifier.draggable(rememberDraggableState { dy -> scope.launch { pull.by(dy) } }, Orientation.Vertical, onDragStopped = { onLet(it) })
    // the photos and the panel move as one: up makes it higher first, down at the first photo makes it lower
    val joined = remember(pull) { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (pull == null || source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
            if (available.y < 0 && !pull.highest || pull.between) { scope.launch { pull.by(available.y) }; return Offset(0f, available.y) }
            return Offset.Zero
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (pull == null || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            scope.launch { pull.by(available.y) }; return Offset(0f, available.y)
        }
        override suspend fun onPreFling(available: Velocity): Velocity { if (pull == null || !pull.between) return Velocity.Zero; onLet(available.y); return available }
    } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().then(drag), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 6.dp).size(36.dp, 4.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Choose an album") { albums = !albums }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (albums) "Choose an album" else all?.firstOrNull { it.album == album }?.albumName ?: "All photos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(4.dp)); Icon(if (albums) PorchIcons.Less else PorchIcons.Down, null, Modifier.size(18.dp))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSystem) { Text("Other apps") }
            }
        }
        if (onMore != null) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = Space.lg, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
            Text("Porch sees only the photos you picked for it.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onMore) { Text("Change") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().nestedScroll(joined)) {
            when {
                all == null -> CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(top = 48.dp).size(28.dp))
                all.isEmpty() -> Text("No photos or videos here yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.TopCenter).padding(top = 48.dp))
                albums -> LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(Space.md), horizontalArrangement = Arrangement.spacedBy(Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    val list = listOf(Album("", "All photos", all.first(), all.size)) + albumsOf(all)
                    items(list, key = { it.id }) { a ->
                        Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { album = a.id.ifEmpty { null }; albums = false }) {
                            SmallPicture(a.cover, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)))
                            Text(a.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 2.dp))
                            Text("%,d".format(a.count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, bottom = 4.dp))
                        }
                    }
                }
                else -> {
                    val seen = remember(all, album) { if (album == null) all else all.filter { it.album == album } }
                    val at = remember(album) { androidx.compose.foundation.lazy.grid.LazyGridState() }
                    LazyVerticalGrid(GridCells.Fixed(3), state = at, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(seen, key = { it.uri.toString() }, contentType = { 0 }) { one -> Cell(one, chosen.indexOf(one.uri), onTap = { if (one.video) onVideo(one.uri) else onPhoto(one.uri) }, onHold = { if (!one.video) look = one.uri }) }
                    }
                }
            }
        }
    }
    look?.let { PhotoViewer(it.toString(), onDismiss = { look = null }) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Cell(one: OnPhone, number: Int, onTap: () -> Unit, onHold: () -> Unit) {
    Box(Modifier.aspectRatio(1f).combinedClickable(role = Role.Button, onLongClick = onHold, onClick = onTap).semantics { contentDescription = if (one.video) "Video" else "Photo"; selected = number >= 0 }) {
        SmallPicture(one, Modifier.fillMaxSize())
        if (one.video) Text(Videos.clock(one.seconds), color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp))
        if (number >= 0) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primary, CircleShape).border(2.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Text("${number + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}
