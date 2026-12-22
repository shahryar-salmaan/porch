package com.porch.app.ui.chats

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
) {
    var viewing by remember { mutableStateOf<Uri?>(null) }
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.fillMaxWidth().animateContentSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
                        modifier = Modifier.size(112.dp).clip(RoundedCornerShape(16.dp)).clickable { viewing = uri },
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
                    ) { Icon(Icons.Filled.Close, "Remove photo ${i + 1}", Modifier.size(16.dp), tint = Color.White) }
                }
            }
            if (photos.size < MAX_PHOTOS) {
                item(key = "add") { AddTile(Icons.Outlined.AddPhotoAlternate, "Add more", line, onAddMore) }
                item(key = "camera") { AddTile(Icons.Outlined.PhotoCamera, "Camera", line, onCamera) }
            }
        }
    }
    viewing?.let { u -> PhotoViewer(u.toString(), onDismiss = { viewing = null }) }
}

@Composable
private fun AddTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, line: Color, onClick: () -> Unit) {
    Column(
        Modifier.size(width = 80.dp, height = 112.dp).clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, line, RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}
