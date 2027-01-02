package com.porch.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.porch.app.data.AppState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** The part of a photo that stays, each side from 0 to 1. `src/lib/photoEdit.js` counts the same way (same examples in both tests). */
internal data class CropBox(val l: Float = 0f, val t: Float = 0f, val r: Float = 1f, val b: Float = 1f) {
    /** After a finger moved by [dx], [dy]: the sides in [part] go with it, or the whole box; never out of the photo or smaller than [least]. */
    fun moved(part: Int, dx: Float, dy: Float, least: Float = LEAST): CropBox {
        if (part == WHOLE) {
            val x = dx.coerceIn(-l, 1f - r); val y = dy.coerceIn(-t, 1f - b)
            return CropBox(l + x, t + y, r + x, b + y)
        }
        return CropBox(
            if (part and LEFT != 0) (l + dx).coerceIn(0f, r - least) else l,
            if (part and TOP != 0) (t + dy).coerceIn(0f, b - least) else t,
            if (part and RIGHT != 0) (r + dx).coerceIn(l + least, 1f) else r,
            if (part and BOTTOM != 0) (b + dy).coerceIn(t + least, 1f) else b,
        )
    }

    /** The same part once the photo is turned a quarter to the right. */
    fun turned() = CropBox(1f - b, l, 1f - t, r)

    /** Left, top, width and height in a photo of [w] × [h]. */
    fun pixels(w: Int, h: Int): List<Int> {
        val x = (l * w).roundToInt().coerceIn(0, w - 1); val y = (t * h).roundToInt().coerceIn(0, h - 1)
        return listOf(x, y, ((r * w).roundToInt() - x).coerceIn(1, w - x), ((b * h).roundToInt() - y).coerceIn(1, h - y))
    }

    /** What a finger at [x], [y] takes hold of on a photo shown [w] × [h] big: sides within [near], else the whole box. */
    fun partAt(x: Float, y: Float, w: Float, h: Float, near: Float): Int {
        val left = abs(x - l * w); val right = abs(x - r * w); val top = abs(y - t * h); val bottom = abs(y - b * h)
        var part = 0
        if (min(left, right) <= near) part = part or (if (left < right) LEFT else RIGHT)
        if (min(top, bottom) <= near) part = part or (if (top < bottom) TOP else BOTTOM)
        return part
    }

    companion object { const val WHOLE = 0; const val LEFT = 1; const val TOP = 2; const val RIGHT = 4; const val BOTTOM = 8; const val LEAST = 0.1f }
}

/** What was done to the photos waiting to be sent, so one can be changed again from the whole picture. Only in memory. */
internal object PhotoEdits {
    data class Edit(val from: Uri, val box: CropBox, val turns: Int)
    private val made = HashMap<Uri, Edit>()
    fun of(photo: Uri) = made[photo] ?: Edit(photo, CropBox(), 0)
    fun from(photo: Uri) = of(photo).from
    fun keep(photo: Uri, edit: Edit) { made[photo] = edit }
}

/** This list with [old] changed for [new], in the same place. */
internal fun List<Uri>.changed(old: Uri, new: Uri) = map { if (it == old) new else it }.distinct()

/** The small button on a waiting photo that opens the editor; not on a GIF, which would stop moving. */
@Composable
internal fun EditPhotoButton(photo: Uri, number: Int, modifier: Modifier = Modifier, onEdited: (Uri) -> Unit) {
    val context = LocalContext.current
    val can by produceState(false, photo) { value = withContext(Dispatchers.IO) { runCatching { typeOf(context, photo) != "image/gif" }.getOrDefault(false) } }
    var open by remember(photo) { mutableStateOf(false) }
    if (can) Box(
        modifier.size(36.dp).clip(CircleShape).clickable { open = true }.padding(5.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(PorchIcons.Crop, "Crop or rotate photo $number", Modifier.size(15.dp), tint = Color.White) }
    if (open) PhotoEditDialog(photo, { open = false; onEdited(it) }) { open = false }
}

/** Crop and rotate before sending: pull the corners or sides, move the frame, turn it by quarters. Gives back a new file, or the first photo if nothing is changed. */
@Composable
internal fun PhotoEditDialog(photo: Uri, onDone: (Uri) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val before = remember { PhotoEdits.of(photo) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MessagesHere()
        LaunchedEffect(Unit) {
            val b = withContext(Dispatchers.IO) { runCatching { wholePhoto(context, before.from) }.getOrNull() }
            if (b == null) { AppState.toast("Couldn't open that photo."); onCancel() } else bitmap = b
        }
        PhotoEditPage(bitmap, before.box, before.turns, busy, onCancel) { box, turns ->
            val b = bitmap
            if (b == null || busy) return@PhotoEditPage
            if (box == CropBox() && turns == 0) return@PhotoEditPage onDone(before.from)
            busy = true
            scope.launch {
                val out = withContext(Dispatchers.IO) { runCatching { savePart(context, b, box, turns) }.getOrNull() }
                busy = false
                if (out == null) AppState.toast("Couldn't save that photo.")
                else { PhotoEdits.keep(out, PhotoEdits.Edit(before.from, box, turns)); onDone(out) }
            }
        }
    }
}

@Composable
internal fun PhotoEditPage(photo: Bitmap?, startBox: CropBox, startTurns: Int, busy: Boolean, onCancel: () -> Unit, onDone: (CropBox, Int) -> Unit) {
    var box by remember { mutableStateOf(startBox) }
    var turns by remember { mutableIntStateOf(startTurns) }
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        // room around the photo: its sides can be pulled without the phone taking it for Back
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (photo == null) CircularProgressIndicator(color = Color.White)
            else CropCanvas(remember(photo, turns) { turnedBy(photo, turns) }, { box }) { box = it }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center) {
            TextButton(enabled = photo != null, onClick = { turns = (turns + 1) % 4; box = box.turned() }, colors = onBlack()) {
                Icon(PorchIcons.Undo, null, Modifier.size(20.dp).scale(-1f, 1f)); Text("  Rotate")
            }
            TextButton(enabled = turns != 0 || box != CropBox(), onClick = { turns = 0; box = CropBox() }, colors = onBlack()) { Text("Reset") }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onCancel, colors = onBlack()) { Text("Cancel") }
            Button(enabled = photo != null && !busy, onClick = { onDone(box, turns) },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color.White.copy(alpha = 0.3f), disabledContentColor = Color.Black)) { Text("Done") }
        }
    }
}

@Composable
private fun onBlack() = ButtonDefaults.textButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.35f))

@Composable
private fun CropCanvas(photo: Bitmap, box: () -> CropBox, onBox: (CropBox) -> Unit) {
    val image = remember(photo) { photo.asImageBitmap() }
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = "Photo. Pull the corners to crop it." }
            .pointerInput(photo) {
                val at = placeOf(photo, Size(size.width.toFloat(), size.height.toFloat()), 24.dp.toPx())
                var part = CropBox.WHOLE
                detectDragGestures(onDragStart = { p -> part = box().partAt(p.x - at.left, p.y - at.top, at.width, at.height, 28.dp.toPx()) }) { change, by ->
                    change.consume()
                    onBox(box().moved(part, by.x / at.width, by.y / at.height))
                }
            },
    ) {
        val at = placeOf(photo, size, 24.dp.toPx())
        drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(photo.width, photo.height),
            dstOffset = IntOffset(at.left.roundToInt(), at.top.roundToInt()), dstSize = IntSize(at.width.roundToInt(), at.height.roundToInt()))
        val c = box()
        val frame = Rect(at.left + c.l * at.width, at.top + c.t * at.height, at.left + c.r * at.width, at.top + c.b * at.height)
        drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(at); addRect(frame) }, Color.Black.copy(alpha = 0.6f))
        val thin = Color.White.copy(alpha = 0.35f)
        for (i in 1..2) {
            val x = frame.left + frame.width * i / 3; val y = frame.top + frame.height * i / 3
            drawLine(thin, Offset(x, frame.top), Offset(x, frame.bottom), 1.dp.toPx())
            drawLine(thin, Offset(frame.left, y), Offset(frame.right, y), 1.dp.toPx())
        }
        drawRect(Color.White, frame.topLeft, frame.size, style = Stroke(1.5.dp.toPx()))
        val arm = min(22.dp.toPx(), min(frame.width, frame.height) / 3); val thick = 4.dp.toPx()
        for ((x, sx) in listOf(frame.left to 1f, frame.right to -1f)) for ((y, sy) in listOf(frame.top to 1f, frame.bottom to -1f)) {
            drawLine(Color.White, Offset(x, y), Offset(x + arm * sx, y), thick, StrokeCap.Round)
            drawLine(Color.White, Offset(x, y), Offset(x, y + arm * sy), thick, StrokeCap.Round)
        }
    }
}

/** Where a photo stands on the screen: whole, in the middle, with [edge] free around it. */
private fun placeOf(photo: Bitmap, room: Size, edge: Float): Rect {
    val s = min((room.width - 2 * edge) / photo.width, (room.height - 2 * edge) / photo.height).coerceAtLeast(0.001f)
    val w = photo.width * s; val h = photo.height * s
    return Rect(Offset((room.width - w) / 2, (room.height - h) / 2), Size(w, h))
}

private fun wholePhoto(context: Context, uri: Uri): Bitmap {
    // as big as it would be sent, and the right way up
    val (bytes, _) = readPhoto(context, uri, 2048)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("bad photo")
}

internal fun turnedBy(b: Bitmap, turns: Int): Bitmap =
    if (turns == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f * turns) }, true)

internal fun savePart(context: Context, photo: Bitmap, box: CropBox, turns: Int): Uri {
    val whole = turnedBy(photo, turns)
    val (x, y, w, h) = box.pixels(whole.width, whole.height)
    val file = File(context.cacheDir, "edited-${System.nanoTime()}.jpg")
    file.outputStream().use { Bitmap.createBitmap(whole, x, y, w, h).compress(Bitmap.CompressFormat.JPEG, 92, it) }
    return Uri.fromFile(file)
}
