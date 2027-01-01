package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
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
 * A page that only shows a sign-in screen gets no card in a post.
 */
@Composable
fun LinkPreviewCard(text: String, modifier: Modifier = Modifier) {
    val group = remember(text) { firstGroupLink(text) }
    if (group != null) return GroupLinkCard(group, modifier.fillMaxWidth().padding(top = 8.dp))
    val url = remember(text) { LinkPreviews.firstLink(text) } ?: return
    var preview by remember(url) { mutableStateOf<LinkPreview?>(LinkPreviews.cached(url)) }
    LaunchedEffect(url) { if (preview == null) preview = LinkPreviews.get(url) }
    val p = preview ?: return
    val title = LinkPreviews.usefulTitle(p) ?: return
    val uri = LocalUriHandler.current
    val shape = RoundedCornerShape(12.dp)
    val open = Modifier.clickable(onClickLabel = "Open link") { runCatching { uri.openUri(url) } }
    Column(
        modifier.fillMaxWidth().padding(top = 8.dp).clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).then(open),
    ) {
        if (p.image != null) AsyncImage(p.image, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.91f).heightIn(max = 260.dp))
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            p.site?.let { Text(it.lowercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            p.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/**
 * A link in a chat, like Messenger's: the page's picture across the whole card, then its title, a
 * line about it and the site. It is there from the first moment with the site and address, so the
 * chat doesn't jump when the title arrives, and pages that only show a sign-in screen keep the address.
 */
@Composable
fun ChatLinkCard(url: String, contentColor: Color, onLongPress: () -> Unit, onTwice: () -> Unit, modifier: Modifier = Modifier) {
    var preview by remember(url) { mutableStateOf(LinkPreviews.cached(url)) }
    LaunchedEffect(url) { if (preview == null) preview = LinkPreviews.get(url) }
    val uri = LocalUriHandler.current
    val title = LinkPreviews.usefulTitle(preview)
    val site = remember(url) { LinkPreviews.siteOf(url) }
    var noPicture by remember(url) { mutableStateOf(false) }
    val picture = preview?.image?.takeIf { title != null && !noPicture }
    val quiet = contentColor.copy(alpha = 0.72f)
    Column(
        modifier.width(ChatLinkWidth).clip(RoundedCornerShape(14.dp)).background(contentColor.copy(alpha = 0.09f))
            .combinedClickable(onClickLabel = "Open link", onLongClickLabel = "More options", onLongClick = onLongPress, onDoubleClick = onTwice) {
                runCatching { uri.openUri(url) }.onFailure { com.porch.app.data.AppState.toast("No app on this phone can open that link.") }
            },
    ) {
        if (picture != null) AsyncImage(picture, null, contentScale = ContentScale.Crop, onError = { noPicture = true },
            modifier = Modifier.fillMaxWidth().aspectRatio(1.91f).background(contentColor.copy(alpha = 0.08f)))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (picture == null) {
                // no picture: a tile, so the card still reads as a link
                Box(Modifier.padding(end = 10.dp).size(38.dp).clip(RoundedCornerShape(11.dp)).background(contentColor.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(PorchIcons.Globe, null, Modifier.size(20.dp), tint = contentColor)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title ?: remember(url) { LinkPreviews.shortLink(url, 60) }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = contentColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (picture != null) preview?.description?.takeIf { it.isNotBlank() && it != title }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                Text(if (title == null) "Tap to open" else site, style = MaterialTheme.typography.labelSmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

private val ChatLinkWidth = 252.dp
