package com.porch.app.ui.apps.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.ViewAs
import com.porch.app.ui.apps.Side
import com.porch.app.ui.apps.SidePiece
import com.porch.app.ui.apps.floatColor
import com.porch.app.ui.apps.floatEdge
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.delay

/**
 * The Browser made small: a bubble over the rest of Porch that goes back to the page, exactly as it was left. It comes
 * with "Minimize", and also when something else took you away from a page (a message you tapped), never after Back.
 * It says which page for a moment and then rests at the side as a small circle, so it covers as little as possible.
 */
internal object BrowserMini {
    var now by mutableStateOf<BrowserTabs?>(null); private set
    var side by mutableStateOf(Side(right = true, down = 0.24f))
    /** Still saying which page it is. */
    var wide by mutableStateOf(false)
    fun left(b: BrowserTabs, byBack: Boolean) { now = b.takeIf { waits(it.now, byBack) }; wide = now != null }
    fun gone() { now = null }
    /** Is there a page to go back to? */
    fun waits(tab: Tab, byBack: Boolean) = !byBack && tab.url.isNotEmpty()
}
private const val SAYS_MS = 4_000L

@Composable
internal fun BrowserBubble(onOpen: () -> Unit) {
    val b = BrowserMini.now ?: return
    val view by ViewAs.now.collectAsState()
    if (view != null || b.store.closed || b.profile != AppState.me?.id) return
    LaunchedEffect(BrowserMini.wide) { if (BrowserMini.wide) { delay(SAYS_MS); BrowserMini.wide = false } }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(b) { BrowserOutside.offer(context) }
    val tab = b.now
    SidePiece(BrowserMini.side, { BrowserMini.side = it }, onHeld = { BrowserMini.wide = false }, onClose = BrowserMini::gone) {
        CompositionLocalProvider(LocalSiteIcons provides b.store.icons) { MiniPill(tab, BrowserMini.wide, onOpen, BrowserMini::gone) }
    }
}

/** A private page says only that it is one: everybody beside you can read this. */
@Composable
internal fun MiniPill(tab: Tab, wide: Boolean, onOpen: () -> Unit, onClose: () -> Unit) = Surface(shape = CircleShape, color = floatColor, contentColor = MaterialTheme.colorScheme.onSurface, border = floatEdge, shadowElevation = 6.dp) {
    val name = if (tab.private) "Private tab" else siteOf(tab.url, true)
    Row(Modifier.clickable(onClickLabel = "Go back to the page", role = Role.Button, onClick = onOpen).semantics {
        contentDescription = "Back to $name"
        customActions = listOf(CustomAccessibilityAction("Hide the bubble") { onClose(); true })
    }, verticalAlignment = Alignment.CenterVertically) {
        if (tab.private) Icon(PorchIcons.Hide, null, Modifier.padding(8.dp).size(32.dp).padding(4.dp)) else androidx.compose.foundation.layout.Box(Modifier.padding(8.dp)) { SiteLetter(Mark(tab.url, siteOf(tab.url, true)), 32, round = true) }
        AnimatedVisibility(wide, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.widthIn(max = 110.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) { Icon(PorchIcons.Close, "Hide the bubble", Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
