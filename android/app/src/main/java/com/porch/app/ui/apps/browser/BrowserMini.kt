package com.porch.app.ui.apps.browser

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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.ViewAs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text

/**
 * The Browser made small: a bubble over the rest of Porch that goes back to the page, exactly as it was left. It comes
 * with "Minimize", and also when something else took you away from a page (a message you tapped), never after Back.
 */
internal object BrowserMini {
    var now by mutableStateOf<BrowserTabs?>(null); private set
    var place by mutableStateOf<Offset?>(null)
    fun left(b: BrowserTabs, byBack: Boolean) { now = b.takeIf { waits(it.now, byBack) } }
    fun gone() { now = null }
    /** Is there a page to go back to? */
    fun waits(tab: Tab, byBack: Boolean) = !byBack && tab.url.isNotEmpty()
}

@Composable
internal fun BrowserBubble(onOpen: () -> Unit) {
    val b = BrowserMini.now ?: return
    val view by ViewAs.now.collectAsState()
    if (view != null || b.store.closed || b.profile != AppState.me?.id) return
    val tab = b.now
    DragPiece(BrowserMini.place, { BrowserMini.place = it }) { CompositionLocalProvider(LocalSiteIcons provides b.store.icons) { MiniPill(tab, onOpen, BrowserMini::gone) } }
}
@Composable
private fun DragPiece(place: Offset?, onPlace: (Offset) -> Unit, content: @Composable () -> Unit) = com.porch.app.ui.apps.DragPiece(place, onPlace, 0.24f, content)

/** A private page says only that it is one: everybody beside you can read this. */
@Composable
internal fun MiniPill(tab: Tab, onOpen: () -> Unit, onClose: () -> Unit) = Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 6.dp) {
    Row(Modifier.clickable(onClickLabel = "Go back to the page", role = Role.Button, onClick = onOpen).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (tab.private) Icon(PorchIcons.Hide, null, Modifier.size(30.dp).padding(3.dp)) else SiteLetter(Mark(tab.url, siteOf(tab.url, true)), 30, round = true)
        Text(if (tab.private) "Private tab" else siteOf(tab.url, true), Modifier.padding(start = 8.dp).widthIn(max = 110.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) { Icon(PorchIcons.Close, "Hide the bubble", Modifier.size(17.dp)) }
    }
}
