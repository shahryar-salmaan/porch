package com.porch.app.ui.apps.browser

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.floatColor
import com.porch.app.ui.apps.floatEdge
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text

/** The room the bar takes at the bottom. The page ends above it, so nothing of a page is ever hidden under it. */
internal val BAR_ROOM = 72.dp

/**
 * When the bar becomes a small label with the site's name, and when it is a bar again. Going down a page makes it small,
 * going up (or reaching the end) brings it back. Numbers are in dp. Nothing here is drawn.
 */
internal class BarMove {
    var small by mutableStateOf(false); private set
    private var way = 0f
    private var deafUntil = 0L

    /** The page went from [old] to [y], and has [left] below the screen. */
    fun moved(old: Float, y: Float, left: Float, now: Long) {
        val by = y - old
        // the page's own height changes with the bar, and moves it a little: that isn't the person
        if (by == 0f || now < deafUntil) return
        way = if ((by > 0) == (way > 0)) way + by else by
        when {
            small && (y <= 8f || way < -24f || left < 4f) -> turn(false, now)
            !small && way > 40f && y > 60f && left > 200f -> turn(true, now)
        }
    }
    fun full() { small = false; way = 0f }
    private fun turn(to: Boolean, now: Long) { small = to; way = 0f; deafUntil = now + 350 }
}

/** Where the bar is: 1 is all there, 0 is the small label. The page makes room only once the bar stands still. */
internal class BarPlace(shown: Boolean) {
    val at = Animatable(if (shown) 1f else 0f)
    val stands by derivedStateOf { at.value == 1f }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun barPlace(small: Boolean): BarPlace {
    // while someone writes in a page the keyboard needs the room; the label still says where they write
    val shown = !(small || WindowInsets.isImeVisible)
    val place = remember { BarPlace(shown) }
    LaunchedEffect(shown) { place.at.animateTo(if (shown) 1f else 0f, tween(180)) }
    return place
}

/** At the bottom, near the thumb: to Porch, where you are, the tabs, and one button for everything else. */
@Composable
internal fun BoxScope.BottomBar(look: BarLook, tabs: Int, start: Boolean, place: BarPlace, onSmall: () -> Unit, onLeave: () -> Unit, onType: () -> Unit, onAbout: () -> Unit, onReload: () -> Unit, onScan: () -> Unit, onTabs: () -> Unit, onNew: () -> Unit, onAll: () -> Unit, onFull: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val mine = if (look.private) PrivateInk else ink
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(BAR_ROOM).graphicsLayer { translationY = (1f - place.at.value) * size.height; alpha = if (place.at.value == 0f) 0f else 1f }.background(MaterialTheme.colorScheme.background)) {
        if (look.loading && !start) Box(Modifier.fillMaxWidth(look.progress.coerceIn(8, 100) / 100f).height(2.dp).background(if (look.private) PrivateInk else MaterialTheme.colorScheme.primary))
        Row(Modifier.align(Alignment.Center).padding(horizontal = 10.dp).fillMaxWidth().height(60.dp).clip(CircleShape).background(floatColor).border(floatEdge, CircleShape).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // always the first one: to Porch, and the page waits in its bubble
            if (start) BarSign(onLeave) { Icon(PorchIcons.Back, "Leave the Browser") }
            else BarSign(onSmall) { Icon(PorchIcons.Shrink, "Minimize", Modifier.size(21.dp)) }
            Row(Modifier.weight(1f).height(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).then(if (look.private) Modifier.border(1.5.dp, PrivateInk, CircleShape) else Modifier)
                .clickable(role = Role.Button, onClickLabel = "Search or type an address", onClick = onType), verticalAlignment = Alignment.CenterVertically) {
                if (start) {
                    Icon(PorchIcons.Search, null, Modifier.padding(start = 15.dp).size(20.dp), tint = if (look.private) PrivateInk else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Search or address", Modifier.weight(1f).padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PillSign(onScan) { Icon(PorchIcons.Scan, "Scan QR code", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    // Porch's own sign and never the site's picture: a site could draw a lock there
                    PillSign(onAbout) { Icon(signOf(look), signWords(look), Modifier.size(17.dp), tint = if (look.private) PrivateInk else MaterialTheme.colorScheme.onSurfaceVariant) }
                    // a long address is cut at the front: the end of a site's name says whose it is
                    Text(look.site.removePrefix("www."), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.StartEllipsis, color = ink)
                    PillSign(onReload) { Icon(if (look.loading) PorchIcons.Close else PorchIcons.Refresh, if (look.loading) "Stop" else "Load again", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            Spacer(Modifier.size(2.dp))
            BarSign(onTabs, long = onNew, longLabel = if (look.private) "New private tab" else "New tab") {
                Box(Modifier.size(24.dp).border(2.dp, mine, RoundedCornerShape(8.dp)).semantics { contentDescription = if (tabs == 1) "1 tab" else "$tabs tabs" }, contentAlignment = Alignment.Center) {
                    Text(if (tabs > 99) "∞" else "$tabs", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = mine)
                }
            }
            BarSign(onAll) { Icon(PorchIcons.Apps, "Browser menu", Modifier.size(22.dp)) }
        }
    }
    if (!start) SmallLabel(look, place, onFull)
}

/** While the bar is away the site's name stays: you always see where you are. */
@Composable
private fun BoxScope.SmallLabel(look: BarLook, place: BarPlace, onFull: () -> Unit) {
    val there by remember(place) { derivedStateOf { place.at.value < 0.5f } }
    if (there) Row(Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = 1f - place.at.value * 2 }.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Show the Browser's buttons", onClick = onFull).padding(horizontal = 16.dp, vertical = 8.dp)
        .heightIn(min = 32.dp).widthIn(max = 260.dp).clip(CircleShape).background(floatColor).border(floatEdge, CircleShape).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(signOf(look), signWords(look), Modifier.size(13.dp), tint = if (look.private) PrivateInk else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(look.site.removePrefix("www."), Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.StartEllipsis, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun signOf(look: BarLook) = if (look.private) PorchIcons.Hide else if (look.secure) PorchIcons.Lock else PorchIcons.Globe
private fun signWords(look: BarLook) = if (look.private) "Private tab" else if (look.secure) "Secure connection" else "Page on its way"

/** A little narrower than the usual button, so the address has room on a small phone. */
@Composable
internal fun BarSign(onClick: () -> Unit, long: (() -> Unit)? = null, longLabel: String? = null, picture: @Composable () -> Unit) =
    Box(Modifier.size(width = 44.dp, height = 48.dp).clip(CircleShape).combinedClickable(role = Role.Button, onLongClickLabel = longLabel, onLongClick = long, onClick = onClick), contentAlignment = Alignment.Center) { picture() }
@Composable
private fun PillSign(onClick: () -> Unit, picture: @Composable () -> Unit) = Box(Modifier.size(width = 40.dp, height = 46.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { picture() }
