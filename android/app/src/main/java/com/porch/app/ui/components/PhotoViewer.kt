package com.porch.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import com.porch.app.ui.components.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.crossfade
import com.porch.app.ui.theme.LikeRed
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One photo on a black screen. */
@Composable
fun PhotoViewer(url: String, onDismiss: () -> Unit, footer: (@Composable () -> Unit)? = null) =
    PhotoViewer(listOf(url), 0, onDismiss, footer = footer?.let { f -> { f() } })

/**
 * Photos on a black screen, starting with number [start]: slide sideways for the next one, pinch or
 * double-tap to zoom, drag to look around, and swipe down (or tap X) to close.
 * [link] turns what is in [photos] into an address (private chat photos need a fresh link); null while it is on its way.
 */
@Composable
fun PhotoViewer(
    photos: List<String>, start: Int, onDismiss: () -> Unit,
    link: @Composable (String) -> String? = { it }, onPage: (Int) -> Unit = {}, footer: (@Composable (Int) -> Unit)? = null,
) {
    // Floating chat heads sit above every window: move them out of the way while the photo is open.
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.porch.app.notify.ChatHeadService.current?.setCovered(true)
        onDispose { com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.porch.app.ui.components.MessagesHere()
        PhotoPages(photos, start, onDismiss, link, onPage, footer)
    }
}

@Composable
internal fun PhotoPages(
    photos: List<String>, start: Int, onDismiss: () -> Unit,
    link: @Composable (String) -> String? = { it }, onPage: (Int) -> Unit = {}, footer: (@Composable (Int) -> Unit)? = null,
) {
        val pager = rememberPagerState(start.coerceIn(0, photos.lastIndex)) { photos.size }
        val at = pager.currentPage
        LaunchedEffect(pager.settledPage) { onPage(pager.settledPage) }
        var zoomed by remember { mutableStateOf(false) }   // the photo on screen: then a finger moves it, not the page
        var url by remember { mutableStateOf<String?>(null) }   // its address, for Save
        val drop = remember { Pulled() }   // how far it's been pulled down to close
        val scope = rememberCoroutineScope()
        val fade = (1f - abs(drop.value) / 900f).coerceIn(0.3f, 1f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade))) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = photos.size > 1 && !zoomed, pageSpacing = 16.dp,
                beyondViewportPageCount = if (photos.size > 1) 1 else 0) { page ->
                val address = link(photos[page])
                if (page == at) androidx.compose.runtime.SideEffect { url = address }
                PhotoPage(address, page == at, drop, onZoom = { if (page == at) zoomed = it }, onDismiss)
            }
            if (photos.size > 1) Text("${at + 1} of ${photos.size}", color = Color.White, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 16.dp)
                    .background(Color.Black.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape).padding(horizontal = 12.dp, vertical = 6.dp))
            // Dark circles behind the buttons, so they show on bright photos too (a white
            // screenshot hid the Save button completely).
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
                colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White)) {
                Icon(PorchIcons.Close, "Close", tint = Color.White)
            }
            // Save the photo to the phone's gallery (Pictures/Porch), like Messenger's download button.
            val context = androidx.compose.ui.platform.LocalContext.current
            var saving by remember { mutableStateOf(false) }
            fun save() {
                val now = url
                if (saving || now == null) return
                saving = true
                scope.launch {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { savePhoto(context, now) } }
                    saving = false
                    com.porch.app.data.AppState.toast(if (ok.isSuccess) "Saved to your photos" else "Couldn't save the photo. Please try again.")
                }
            }
            val askStorage = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted -> if (granted) save() else com.porch.app.data.AppState.toast("Allow storage to save photos.") }
            IconButton(
                onClick = {
                    // Android 10 and newer need no permission to add a photo to the gallery.
                    if (android.os.Build.VERSION.SDK_INT >= 29 || androidx.core.content.ContextCompat.checkSelfPermission(context,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED) save()
                    else askStorage.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                },
                enabled = !saving,
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
                colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White),
            ) {
                if (saving) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp,
                    )
                } else {
                    Icon(PorchIcons.Download, "Save photo", tint = Color.White)
                }
            }
            // e.g. a post's love button, on a soft dark fade at the bottom
            if (footer != null && !zoomed) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            ) { footer(at) }
        }
}

/** The photo for the whole screen: what is in memory already is shown meanwhile, without fading. */
@Composable
private fun fullPhoto(url: String?): coil3.request.ImageRequest? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context, url) {
        if (url == null) null else coil3.request.ImageRequest.Builder(context).data(url).crossfade(false)
            .placeholderMemoryCacheKey(com.porch.app.ui.chats.ChatPhotoCache.key(url, com.porch.app.data.AppState.me?.id) ?: com.porch.app.data.PhotoHost.fast(url) ?: url)
            .build()
    }
}

/** One of the photos. Its zoom goes back to normal once you slide away from it. */
@Composable
private fun PhotoPage(url: String?, now: Boolean, drop: Pulled, onZoom: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var shown by remember(url) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(now) { if (!now) { scale = 1f; offset = Offset.Zero } }
    LaunchedEffect(now, scale > 1f) { if (now) onZoom(scale > 1f) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // the copy the chat or the feed just showed stands here at once; a circle only when nothing comes for a while
        var slow by remember(url) { mutableStateOf(false) }
        LaunchedEffect(url) { kotlinx.coroutines.delay(2000); slow = true }
        if (!shown && slow) androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.5.dp)
        AsyncImage(
            fullPhoto(url), "Photo", contentScale = ContentScale.Fit,
            onState = { if (it is coil3.compose.AsyncImagePainter.State.Success || it is coil3.compose.AsyncImagePainter.State.Error) shown = true },
            modifier = Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { tap ->
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero }
                        else { scale = 2.5f; offset = (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f }
                    })
                }
                // One handler for everything, so pinching, panning and pulling down to close
                // never fight: two fingers zoom around the point between them; one finger moves
                // a zoomed photo (kept on screen) or, when not zoomed, pulls it down to close.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var pinched = false
                        var pulling = false
                        var pulled = 0f
                        var across = 0f   // sideways: that is for the next photo
                        val slop = viewConfiguration.touchSlop
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (fingers >= 2) pinched = true
                            if (fingers >= 2 || (scale > 1f && !pulling)) {
                                if (zoom != 1f || pan != Offset.Zero) {
                                    val middle = Offset(size.width / 2f, size.height / 2f)
                                    val focus = event.calculateCentroid(useCurrent = true).let { if (it.isSpecified) it - middle else Offset.Zero }
                                    val next = (scale * zoom).coerceIn(1f, 5f)
                                    var o = focus - (focus - offset) * (next / scale) + pan
                                    val maxX = size.width * (next - 1f) / 2f
                                    val maxY = size.height * (next - 1f) / 2f
                                    o = Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
                                    scale = next
                                    offset = if (next == 1f) Offset.Zero else o
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } else if (fingers == 1 && !pinched && scale == 1f) {
                                pulled += pan.y; across += pan.x
                                if (!pulling && abs(pulled) > slop && abs(pulled) > abs(across) && abs(across) < slop) pulling = true
                                if (pulling) {
                                    drop.put(drop.value + pan.y)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        if (pulling) {
                            if (abs(drop.value) > 220f) onDismiss()
                            else drop.glide(scope, 0f)
                        }
                    }
                }
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = offset.x; translationY = offset.y + if (now) drop.value else 0f
                },
        )
    }
}

/** The big heart that pops over a photo when you double-tap it. [key] goes up by one each time. */
@Composable
fun BigHeart(key: Int, modifier: Modifier = Modifier) {
    if (key == 0) return
    val s = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == 0) return@LaunchedEffect
        s.snapTo(0f)
        s.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f))
        kotlinx.coroutines.delay(350)
        s.animateTo(0f, spring(stiffness = 600f))
    }
    if (s.value <= 0.01f) return
    val m = modifier.graphicsLayer {
        val v = s.value.coerceAtLeast(0f)
        // Stretch on the way in and squash at the spring's overshoot.
        val stretch = ((1f - v) * .65f).coerceIn(-.17f, .24f)
        scaleX = v * (1f - stretch)
        scaleY = v * (1f + stretch)
        alpha = v.coerceAtMost(1f)
    }
    Icon(PorchIcons.HeartFull, null, tint = LikeRed, modifier = m.size(96.dp))
}


/** Downloads the photo and adds it to the phone's gallery, in an album called Porch. */
fun savePhoto(context: android.content.Context, url: String) {
    fun load(from: String) = java.net.URL(from).openStream().use { it.readBytes() }
    val near = com.porch.app.data.PhotoHost.fast(url)
    val bytes = if (near == null) load(url) else runCatching { load(near) }.getOrElse { load(url) }
    val ext = url.substringAfterLast('.').substringBefore('?').lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "gif", "webp") } ?: "jpg"
    val mime = when (ext) { "png" -> "image/png"; "gif" -> "image/gif"; "webp" -> "image/webp"; else -> "image/jpeg" }
    keepInGallery(context, bytes, ext, mime)
}

/** Puts a picture into the phone's gallery, in an album called Porch. */
fun keepInGallery(context: android.content.Context, bytes: ByteArray, ext: String = "jpg", mime: String = "image/jpeg") {
    val name = "Porch_${System.currentTimeMillis()}.$ext"
    val resolver = context.contentResolver
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, mime)
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Porch")
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no gallery")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("can't write")
            values.clear(); values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) { resolver.delete(uri, null, null); throw e }
    } else {
        @Suppress("DEPRECATION")
        val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "Porch").apply { mkdirs() }
        val file = java.io.File(dir, name).apply { writeBytes(bytes) }
        android.media.MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(mime), null)
    }
}
