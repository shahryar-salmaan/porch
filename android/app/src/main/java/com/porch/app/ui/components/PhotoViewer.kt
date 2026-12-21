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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import com.porch.app.ui.theme.LikeRed
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A photo on a black screen. Pinch or double-tap to zoom, drag to look
 * around, and swipe down (or tap X) to close.
 */
@Composable
fun PhotoViewer(url: String, onDismiss: () -> Unit, footer: (@Composable () -> Unit)? = null) {
    // Floating chat heads sit above every window: move them out of the way while the photo is open.
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.porch.app.notify.ChatHeadService.current?.setCovered(true)
        onDispose { com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val drop = remember { Animatable(0f) }   // how far it's been pulled down to close
        val scope = rememberCoroutineScope()
        val fade = (1f - abs(drop.value) / 900f).coerceIn(0.3f, 1f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade))) {
            AsyncImage(
                url, "Photo", contentScale = ContentScale.Fit,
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
                                    pulled += pan.y
                                    if (!pulling && abs(pulled) > slop) pulling = true
                                    if (pulling) {
                                        scope.launch { drop.snapTo(drop.value + pan.y) }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            if (pulling) {
                                if (abs(drop.value) > 220f) onDismiss()
                                else scope.launch { drop.animateTo(0f, spring()) }
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y + drop.value
                    },
            )
            // Dark circles behind the buttons, so they show on bright photos too (a white
            // screenshot hid the Save button completely).
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
                colors = androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f), contentColor = Color.White)) {
                Icon(Icons.Filled.Close, "Close", tint = Color.White)
            }
            // Save the photo to the phone's gallery (Pictures/Porch), like Messenger's download button.
            val context = androidx.compose.ui.platform.LocalContext.current
            var saving by remember { mutableStateOf(false) }
            fun save() {
                if (saving) return
                saving = true
                scope.launch {
                    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { savePhoto(context, url) } }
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
                    Icon(androidx.compose.material.icons.Icons.Outlined.FileDownload, "Save photo", tint = Color.White)
                }
            }
            // e.g. a post's love button, on a soft dark fade at the bottom
            if (footer != null && scale == 1f) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            ) { footer() }
        }
    }
}

/** The big heart that pops over a photo when you double-tap it. [key] goes up by one each time. */
@Composable
fun BigHeart(key: Int, modifier: Modifier = Modifier) {
    val s = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == 0) return@LaunchedEffect
        s.snapTo(0f)
        s.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f))
        kotlinx.coroutines.delay(350)
        s.animateTo(0f, spring(stiffness = 600f))
    }
    if (s.value <= 0.01f) return
    val m = modifier.graphicsLayer { scaleX = s.value; scaleY = s.value; alpha = s.value.coerceIn(0f, 1f) }
    // your quick reaction pops up (a heart unless you chose another in Settings)
    if (com.porch.app.data.MyReactions.quickKind == "love") Icon(Icons.Filled.Favorite, null, tint = LikeRed, modifier = m.size(96.dp))
    else Text(com.porch.app.data.MyReactions.quickEmoji, fontSize = 80.sp, modifier = m)
}


/** Downloads the photo and adds it to the phone's gallery, in an album called Porch. */
fun savePhoto(context: android.content.Context, url: String) {
    val bytes = java.net.URL(url).openStream().use { it.readBytes() }
    val ext = url.substringAfterLast('.').substringBefore('?').lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "gif", "webp") } ?: "jpg"
    val mime = when (ext) { "png" -> "image/png"; "gif" -> "image/gif"; "webp" -> "image/webp"; else -> "image/jpeg" }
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
