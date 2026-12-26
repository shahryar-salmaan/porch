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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
 *
 * With [cover] the same for a cover photo: a wide frame in its shape on a profile, with the rest of the
 * photo dimmed above and below it, and a ring where the profile picture will sit.
 *
 * With [onPlace] nothing is cut (a GIF would stop moving): it gives back where the picture sits, starting from [place].
 */
@Composable
fun PhotoCropDialog(
    uri: Uri, cover: Boolean = false, place: com.porch.app.data.CoverPlace? = null, onPlace: ((com.porch.app.data.CoverPlace) -> Unit)? = null,
    onDone: (Uri) -> Unit = {}, onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    // how far the photo's centre is moved from the circle's centre, in screen pixels
    var pan by remember { mutableStateOf(Offset.Zero) }
    var side by remember { mutableFloatStateOf(0f) }
    val tall = if (cover) 1f / COVER_RATIO else 1f   // the frame's height, for a width of 1

    LaunchedEffect(failed) { if (failed) { com.porch.app.data.AppState.toast("Couldn't open that photo."); onCancel() } }

    // keep the photo covering the whole circle
    fun clamp(p: Offset, z: Float): Offset {
        val b = bitmap ?: return p
        if (side <= 0f) return p
        val s = max(side / b.width, side * tall / b.height) * z
        val mx = max(0f, (b.width * s - side) / 2)
        val my = max(0f, (b.height * s - side * tall) / 2)
        return Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
    }
    LaunchedEffect(bitmap, side > 0f) {
        val b = bitmap
        if (place != null && b != null && side > 0f) { zoom = place.zoom; pan = place.pan(b.width, b.height, side, side * tall).let { (x, y) -> clamp(Offset(x, y), place.zoom) } }
    }
    fun zoomTo(z: Float) {
        val next = z.coerceIn(1f, 4f)
        pan = clamp(pan * (next / zoom), next)
        zoom = next
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        com.porch.app.ui.components.MessagesHere()
        // (in here, so the photo can't be ready before the screen that waits for it)
        LaunchedEffect(uri) {
            val b = withContext(Dispatchers.IO) { runCatching { decodeForCrop(context, uri, if (cover) 2000 else 1600) }.getOrNull() }
            if (b == null) failed = true else bitmap = b
        }
        Column(
            Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(Space.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (cover) "Position your cover" else "Position your photo", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(4.dp))
            Text("Drag to move it. Pinch to zoom.", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val sideDp = min(maxWidth.value, if (cover) 560f else 360f).dp
                side = with(LocalDensity.current) { sideDp.toPx() }
                val b = bitmap
                if (b == null) {
                    Box(Modifier.size(sideDp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
                } else {
                    val image = remember(b) { b.asImageBitmap() }
                    Canvas(
                        Modifier.size(sideDp).clipToBounds()
                            .semantics { contentDescription = "Photo. Drag to move it, pinch to zoom." }
                            .pointerInput(b) {
                                detectTransformGestures { _, move, gestureZoom, _ ->
                                    val z = (zoom * gestureZoom).coerceIn(1f, 4f)
                                    pan = clamp((pan + move) * (z / zoom), z)
                                    zoom = z
                                }
                            },
                    ) {
                        val frame = androidx.compose.ui.geometry.Rect(Offset(0f, (size.height - size.width * tall) / 2), androidx.compose.ui.geometry.Size(size.width, size.width * tall))
                        val s = max(frame.width / b.width, frame.height / b.height) * zoom
                        val dw = b.width * s
                        val dh = b.height * s
                        drawImage(
                            image,
                            srcOffset = IntOffset.Zero, srcSize = IntSize(b.width, b.height),
                            dstOffset = IntOffset((size.width / 2 - dw / 2 + pan.x).toInt(), (size.height / 2 - dh / 2 + pan.y).toInt()),
                            dstSize = IntSize(dw.toInt(), dh.toInt()),
                        )
                        // darken everything outside the circle, or outside the cover's frame
                        val hole = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
                            if (cover) addRect(frame) else addOval(frame)
                        }
                        drawPath(hole, Color.Black.copy(alpha = if (cover) 0.65f else 0.55f))
                        if (cover) {
                            val line = 2.dp.toPx()
                            drawRect(Color.White.copy(alpha = 0.85f), frame.topLeft + Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(frame.width - line, frame.height - line), style = Stroke(line))
                            // the profile picture covers this corner
                            val r = frame.height * 0.305f
                            clipRect(frame.left, frame.top, frame.right, frame.bottom) {
                                val c = Offset(frame.height * 0.11f + r, frame.bottom - frame.height * 0.278f + r)
                                drawCircle(Color.Black.copy(alpha = 0.35f), r, c)
                                drawCircle(Color.White.copy(alpha = 0.7f), r, c, style = Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 10f))))
                            }
                        } else drawCircle(Color.White.copy(alpha = 0.85f), radius = size.width / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                    }
                }
            }
            Spacer(Modifier.height(Space.lg))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Zoom", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.size(Space.md))
                Slider(value = zoom, valueRange = 1f..4f, onValueChange = ::zoomTo, modifier = Modifier.weight(1f),
                    // this screen is black in the light theme too
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f)))
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel) { Text("Cancel", color = Color.White) }
                Spacer(Modifier.size(Space.sm))
                Button(enabled = bitmap != null && !busy, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color.White.copy(alpha = 0.3f), disabledContentColor = Color.Black), onClick = {
                    val b = bitmap?.takeIf { side > 0f } ?: return@Button
                    if (onPlace != null) { onPlace(com.porch.app.data.CoverPlace.from(b.width, b.height, zoom, pan.x, pan.y, side, side * tall)); return@Button }
                    busy = true
                    val z = zoom; val p = pan; val v = side
                    scope.launch {
                        val out = withContext(Dispatchers.IO) { runCatching { saveCrop(context, b, z, p, v, v * tall) }.getOrNull() }
                        busy = false
                        if (out != null) onDone(out) else { com.porch.app.data.AppState.toast("Couldn't save that photo."); onCancel() }
                    }
                }) { Text(if (cover) "Use cover" else "Use photo") }
            }
        }
    }
}

private fun decodeForCrop(context: Context, uri: Uri, longest: Int): Bitmap {
    // the same shrinking as uploads, then decoded again so it can be drawn and cut
    val (bytes, _) = readPhoto(context, uri, longest)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("bad photo")
}

/** A cover's width for a height of 1, as it shows on a phone. The website uses the same (`COVER_RATIO` in PhotoCrop.jsx). */
internal const val COVER_RATIO = 2.7f

/**
 * Cuts out what the circle (or a cover's frame) shows and saves it as a JPEG in the app's cache: 512×512, or a wide cover.
 * On screen the photo just filled the frame of [viewSide] × [viewHeight] px at zoom 1; [pan] is in those screen pixels.
 */
internal fun cropRect(w: Int, h: Int, zoom: Float, pan: Offset, viewSide: Float, viewHeight: Float = viewSide): Rect {
    val s = max(viewSide / w, viewHeight / h) * zoom          // screen px per photo px
    val cropW = min(viewSide / s, w.toFloat())                // the frame's size in photo px
    val cropH = min(viewHeight / s, h.toFloat())
    val cx = w / 2f - pan.x / s
    val cy = h / 2f - pan.y / s
    val left = (cx - cropW / 2).coerceIn(0f, w - cropW)
    val top = (cy - cropH / 2).coerceIn(0f, h - cropH)
    return Rect(left.toInt(), top.toInt(), (left + cropW).toInt().coerceAtMost(w), (top + cropH).toInt().coerceAtMost(h))
}

private fun saveCrop(context: Context, b: Bitmap, zoom: Float, pan: Offset, viewSide: Float, viewHeight: Float): Uri {
    val src = cropRect(b.width, b.height, zoom, pan, viewSide, viewHeight)
    // a cover is never made bigger than the part of the photo it shows
    val outW = if (viewHeight == viewSide) 512 else src.width().coerceIn(540, 1600)
    val outH = (outW * viewHeight / viewSide).toInt()
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).apply {
        drawColor(android.graphics.Color.WHITE) // see-through PNGs get white, not black
        drawBitmap(b, src, Rect(0, 0, outW, outH), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    }
    val file = File(context.cacheDir, "crop-${System.currentTimeMillis()}.jpg")
    file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    return Uri.fromFile(file)
}

/** The photo at [url] (your present cover) as a file, so it can be positioned again. */
internal suspend fun photoAsFile(context: Context, url: String): Uri = withContext(Dispatchers.IO) {
    fun load(from: String) = java.net.URL(from).openStream().use { it.readBytes() }
    val near = com.porch.app.data.PhotoHost.fast(url)
    val bytes = if (near == null) load(url) else runCatching { load(near) }.getOrElse { load(url) }
    Uri.fromFile(File(context.cacheDir, "crop-now.jpg").apply { writeBytes(bytes) })
}
