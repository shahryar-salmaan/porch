package com.porch.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** True for an animated GIF: those are not cropped, so they keep moving. */
fun isGif(context: Context, uri: Uri) = context.contentResolver.getType(uri) == "image/gif"

/**
 * "Position your photo", like Facebook: drag the picture and pinch (or use the slider)
 * so the right part sits in the circle. Gives back a square 512×512 JPEG as a file Uri,
 * which the usual upload code reads like any picked photo.
 */
@Composable
fun PhotoCropDialog(uri: Uri, onDone: (Uri) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    // how far the photo's centre is moved from the circle's centre, in screen pixels
    var pan by remember { mutableStateOf(Offset.Zero) }
    var side by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(uri) {
        val b = withContext(Dispatchers.IO) { runCatching { decodeForCrop(context, uri) }.getOrNull() }
        if (b == null) failed = true else bitmap = b
    }
    LaunchedEffect(failed) { if (failed) { com.porch.app.data.AppState.toast("Couldn't open that photo."); onCancel() } }

    // keep the photo covering the whole circle
    fun clamp(p: Offset, z: Float): Offset {
        val b = bitmap ?: return p
        if (side <= 0f) return p
        val s = side / min(b.width, b.height) * z
        val mx = max(0f, (b.width * s - side) / 2)
        val my = max(0f, (b.height * s - side) / 2)
        return Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
    }
    fun zoomTo(z: Float) {
        val next = z.coerceIn(1f, 4f)
        pan = clamp(pan * (next / zoom), next)
        zoom = next
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(Space.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Position your photo", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(4.dp))
            Text("Drag to move it. Pinch to zoom.", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val sideDp = min(maxWidth.value, 360f).dp
                side = with(LocalDensity.current) { sideDp.toPx() }
                val b = bitmap
                if (b == null) {
                    Box(Modifier.size(sideDp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
                } else {
                    val image = remember(b) { b.asImageBitmap() }
                    Canvas(
                        Modifier.size(sideDp)
                            .semantics { contentDescription = "Photo. Drag to move it, pinch to zoom." }
                            .pointerInput(b) {
                                detectTransformGestures { _, move, gestureZoom, _ ->
                                    val z = (zoom * gestureZoom).coerceIn(1f, 4f)
                                    pan = clamp((pan + move) * (z / zoom), z)
                                    zoom = z
                                }
                            },
                    ) {
                        val s = size.width / min(b.width, b.height) * zoom
                        val dw = b.width * s
                        val dh = b.height * s
                        drawImage(
                            image,
                            srcOffset = IntOffset.Zero, srcSize = IntSize(b.width, b.height),
                            dstOffset = IntOffset((size.width / 2 - dw / 2 + pan.x).toInt(), (size.height / 2 - dh / 2 + pan.y).toInt()),
                            dstSize = IntSize(dw.toInt(), dh.toInt()),
                        )
                        // darken everything outside the circle
                        val hole = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
                            addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
                        }
                        drawPath(hole, Color.Black.copy(alpha = 0.55f))
                        drawCircle(Color.White.copy(alpha = 0.85f), radius = size.width / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                    }
                }
            }
            Spacer(Modifier.height(Space.lg))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Zoom", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.size(Space.md))
                Slider(value = zoom, valueRange = 1f..4f, onValueChange = ::zoomTo, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel) { Text("Cancel", color = Color.White) }
                Spacer(Modifier.size(Space.sm))
                Button(enabled = bitmap != null && !busy && side > 0f, onClick = {
                    val b = bitmap ?: return@Button
                    busy = true
                    val z = zoom; val p = pan; val v = side
                    scope.launch {
                        val out = withContext(Dispatchers.IO) { runCatching { saveCrop(context, b, z, p, v) }.getOrNull() }
                        busy = false
                        if (out != null) onDone(out) else { com.porch.app.data.AppState.toast("Couldn't save that photo."); onCancel() }
                    }
                }) { Text("Use photo") }
            }
        }
    }
}

private fun decodeForCrop(context: Context, uri: Uri): Bitmap {
    // the same shrinking as uploads, then decoded again so it can be drawn and cut
    val (bytes, _) = readPhoto(context, uri, 1600)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("bad photo")
}

/**
 * Cuts out what the circle shows and saves it as a 512×512 JPEG in the app's cache.
 * On screen the photo's short side filled [viewSide] px at zoom 1; [pan] is in those screen pixels.
 */
internal fun cropRect(w: Int, h: Int, zoom: Float, pan: Offset, viewSide: Float): Rect {
    val s = viewSide / min(w, h) * zoom          // screen px per photo px
    val crop = viewSide / s                      // the circle's size in photo px
    val cx = w / 2f - pan.x / s
    val cy = h / 2f - pan.y / s
    val left = (cx - crop / 2).coerceIn(0f, w - crop)
    val top = (cy - crop / 2).coerceIn(0f, h - crop)
    return Rect(left.toInt(), top.toInt(), (left + crop).toInt().coerceAtMost(w), (top + crop).toInt().coerceAtMost(h))
}

private fun saveCrop(context: Context, b: Bitmap, zoom: Float, pan: Offset, viewSide: Float): Uri {
    val src = cropRect(b.width, b.height, zoom, pan, viewSide)
    val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).apply {
        drawColor(android.graphics.Color.WHITE) // see-through PNGs get white, not black
        drawBitmap(b, src, Rect(0, 0, 512, 512), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    }
    val file = File(context.cacheDir, "crop-${System.currentTimeMillis()}.jpg")
    file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    return Uri.fromFile(file)
}
