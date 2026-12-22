package com.porch.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.porch.app.data.LinkPreview
import com.porch.app.data.LinkPreviews

/**
 * A card for the first web link in [text]: the page's picture, title and site, like Messenger and
 * Facebook. Nothing shows until the preview is ready, or when the page has none.
 * [compact] is the small side-by-side card for chat bubbles.
 */
@Composable
fun LinkPreviewCard(text: String, modifier: Modifier = Modifier, compact: Boolean = false, contentColor: Color? = null) {
    val url = remember(text) { LinkPreviews.firstLink(text) } ?: return
    var preview by remember(url) { mutableStateOf<LinkPreview?>(LinkPreviews.cached(url)) }
    LaunchedEffect(url) { if (preview == null) preview = LinkPreviews.get(url) }
    val p = preview ?: return
    val uri = LocalUriHandler.current
    val shape = RoundedCornerShape(12.dp)
    val color = contentColor ?: MaterialTheme.colorScheme.onSurface
    val open = Modifier.clickable(onClickLabel = "Open link") { runCatching { uri.openUri(url) } }
    if (compact) {
        Row(
            modifier.padding(top = 6.dp).widthIn(max = 260.dp).clip(shape)
                .border(1.dp, color.copy(alpha = 0.25f), shape).then(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (p.image != null) AsyncImage(p.image, null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp))
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                p.site?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = color.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(p.title.orEmpty(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Column(
            modifier.fillMaxWidth().padding(top = 8.dp).clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).then(open),
        ) {
            if (p.image != null) AsyncImage(p.image, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.91f).heightIn(max = 260.dp))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                p.site?.let { Text(it.lowercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                Text(p.title.orEmpty(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                p.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
