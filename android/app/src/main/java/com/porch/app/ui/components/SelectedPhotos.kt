package com.porch.app.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

internal const val MAX_PHOTOS = 10

@Composable
internal fun SelectedPhotos(photos: List<Uri>, onRemove: (Uri) -> Unit, modifier: Modifier = Modifier, onEdited: (Uri, Uri) -> Unit = { _, _ -> }) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        photos.forEachIndexed { index, uri ->
            key(uri) {
                Box {
                    AsyncImage(
                        uri, "Selected photo ${index + 1}", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(MaterialTheme.shapes.medium),
                    )
                    IconButton(onClick = { onRemove(uri) }, modifier = Modifier.align(Alignment.TopEnd)) {
                        Box(Modifier.size(28.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(PorchIcons.Close, "Remove photo ${index + 1}", Modifier.size(18.dp), tint = Color.White)
                        }
                    }
                    EditPhotoButton(uri, index + 1, Modifier.align(Alignment.BottomEnd)) { onEdited(uri, it) }
                }
            }
        }
    }
}
