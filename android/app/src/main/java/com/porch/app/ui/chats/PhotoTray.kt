package com.porch.app.ui.chats

import com.porch.app.ui.components.PorchIcons
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import coil3.compose.AsyncImage
import com.porch.app.ui.components.MAX_PHOTOS
import com.porch.app.ui.components.PhotoViewer

/**
 * Photos waiting to be sent, above the message box: big enough to see, tap one to look at it
 * full screen, x to drop it, and tiles to add more from the gallery or the camera.
 */
@Composable
fun ChatPhotoTray(
    photos: List<Uri>,
    onRemove: (Uri) -> Unit,
    onClear: () -> Unit,
    onAddMore: () -> Unit,
    onCamera: () -> Unit,
    modifier: Modifier = Modifier,
    onEdited: (Uri, Uri) -> Unit = { _, _ -> },
) {
    var viewing by remember { mutableStateOf<Uri?>(null) }
    val line = MaterialTheme.colorScheme.outlineVariant
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
    val (header, tile) = trayFits(maxHeight.value)
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        if (header) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (photos.size == 1) "1 photo" else "${photos.size} photos",
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            )
            Text("  ·  add a message or send", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f))
            TextButton(onClick = onClear) { Text("Clear") }
        }
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(photos, key = { _, u -> u.toString() }) { i, uri ->
                Box(Modifier.animateItem()) {
                    AsyncImage(
                        uri, "Photo ${i + 1} of ${photos.size}, tap to look", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(tile.dp).clip(RoundedCornerShape(16.dp)).clickable { viewing = uri },
                    )
                    // which one it is, in the order they'll be sent
                    if (photos.size > 1) Box(
                        Modifier.align(Alignment.BottomStart).padding(6.dp).size(22.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(5.dp).size(26.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f)).clickable { onRemove(uri) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(PorchIcons.Close, "Remove photo ${i + 1}", Modifier.size(16.dp), tint = Color.White) }
                    if (tile >= 72) com.porch.app.ui.components.EditPhotoButton(uri, i + 1, Modifier.align(Alignment.BottomEnd)) { onEdited(uri, it) }
                }
            }
            if (photos.size < MAX_PHOTOS) {
                item(key = "add") { AddTile(PorchIcons.AddPhoto, "Add more", line, tile, onAddMore) }
                item(key = "camera") { AddTile(PorchIcons.Camera, "Camera", line, tile, onCamera) }
            }
        }
    }
    }
    viewing?.let { u -> PhotoViewer(photos.map { it.toString() }, photos.indexOf(u), onDismiss = { viewing = null }) }
}

/** What fits in [room] (dp): with the line of words above or not, and how big the pictures are. */
internal fun trayFits(room: Float): Pair<Boolean, Float> {
    val header = room >= 130f
    return header to (room - 8f - (if (header) 48f else 0f)).coerceIn(44f, 112f)
}

/** What the keyboard gave: a GIF or sticker is sent at once (copied first, the keyboard only lends it), a photo waits above the box. */
internal fun sendOrKeep(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope, uri: Uri, allowed: Boolean, keep: (Uri) -> Unit, send: (Uri) -> Unit) {
    if (!allowed) return keep(uri)     // it tells why
    scope.launch {
        com.porch.app.data.attempt { withContext(Dispatchers.IO) {
            val copy = com.porch.app.ui.components.keepKeyboardImage(context, uri)
            copy to java.io.File(copy.path!!).inputStream().use { s -> ByteArray(12).also { s.read(it) } }
        } }.onSuccess { (copy, head) -> if (isGifOrSticker(head)) send(copy) else keep(copy) }
            .onFailure { com.porch.app.data.AppState.toast(it.message?.takeIf { m -> "too big" in m } ?: "Couldn't add that. Please try again.") }
    }
}

/** GIFs, and the WebP pictures keyboards use for stickers. */
internal fun isGifOrSticker(head: ByteArray): Boolean {
    val s = String(head, Charsets.ISO_8859_1)
    return s.startsWith("GIF8") || (s.startsWith("RIFF") && s.startsWith("WEBP", 8))
}

@Composable
private fun AddTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, line: Color, tile: Float, onClick: () -> Unit) {
    Column(
        Modifier.size(width = 80.dp, height = tile.dp).clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, line, RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, if (tile >= 72) null else label, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        if (tile >= 72) Spacer(Modifier.size(4.dp))
        if (tile >= 72) Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}
