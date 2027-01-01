package com.porch.app.ui.apps.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.launch

/** What the panel can do. */
internal class PanelActs(
    val back: () -> Unit, val forward: () -> Unit, val home: () -> Unit, val mark: () -> Unit, val shareOut: () -> Unit,
    val shield: () -> Unit, val stopAds: (Boolean) -> Unit, val tool: (Tool) -> Unit, val choose: (List<Tool>) -> Unit,
    val newTab: () -> Unit, val newPrivate: () -> Unit, val marks: () -> Unit, val history: () -> Unit, val downloads: () -> Unit, val settings: () -> Unit,
)
/** What it shows. [page]: a page is open; [blocking]: ads are stopped on this site; [blocker]: and at all. */
internal data class PanelLook(val page: Boolean, val title: String = "", val url: String = "", val secure: Boolean = true, val marked: Boolean = false, val back: Boolean = false, val forward: Boolean = false, val stopped: Int = 0,
    val blocking: Boolean = true, val blocker: Boolean = true, val apart: Boolean = true, val private: Boolean = false, val first: List<Tool> = emptyList(), val on: Set<Tool> = emptySet())

/** The tools that stand there before "More": the person's own choice, or on the start page the ones that need no page. */
internal fun firstTools(look: PanelLook): List<Tool> = (if (look.page) look.first else Tool.entries.filter { !it.page }).filter { it.inPanel && !(look.private && it.kept) }

/** One panel for everything: the page, its ads, what can be done with it, and the Browser itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserPanel(look: PanelLook, act: PanelActs, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismiss, sheetState = state, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        PanelBody(look, act) { what -> scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); what() } }
    }
}

@Composable
internal fun PanelBody(look: PanelLook, act: PanelActs, more: Boolean = false, choose: Boolean = false, close: (() -> Unit) -> Unit) = Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 14.dp)) {
    var all by remember { mutableStateOf(more) }
    var choosing by remember { mutableStateOf(choose) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    if (look.page) {
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            SiteLetter(Mark(look.url, siteOf(look.url, true)), 44)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(look.title.ifBlank { siteOf(look.url, true) }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (look.private) PorchIcons.Hide else if (look.secure) PorchIcons.Lock else PorchIcons.Globe, null, Modifier.size(13.dp), tint = if (look.private) PrivateInk else soft)
                    Text(siteOf(look.url, true), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 14.dp)) {
            Quick(PorchIcons.Back, "Back", look.back) { close(act.back) }
            Quick(PorchIcons.Back, "Forward", look.forward, turned = true) { close(act.forward) }
            Quick(PorchIcons.Home, "Start") { close(act.home) }
            Quick(if (look.marked) PorchIcons.BookmarkFull else PorchIcons.Bookmark, if (look.marked) "Saved" else "Save", lit = look.marked) { close(act.mark) }
            Quick(PorchIcons.Share, "Share") { close(act.shareOut) }
        }
        AdsCard(look, { close(act.shield) }) { yes -> close { act.stopAds(yes) } }
    } else if (look.forward) Row(Modifier.fillMaxWidth()) { Quick(PorchIcons.Back, "Forward", turned = true) { close(act.forward) }; repeat(4) { Spacer(Modifier.weight(1f)) } }

    val can = Tool.entries.filter { it.inPanel && (look.page || !it.page) && !(look.private && it.kept) }
    fun tap(t: Tool) = when {
        !choosing -> close { act.tool(t) }
        t in look.first -> act.choose(look.first - t)
        look.first.size < Tool.MOST -> act.choose(look.first + t)
        else -> AppState.toast("${Tool.MOST} at most. Take one out first.")
    }
    if (!all) {
        Title("Tools")
        val first = firstTools(look)
        // "More" only where it has something more to show
        Tiles(first.size + if (look.page) 1 else 0) { i ->
            if (i < first.size) ToolTile(first[i], first[i] in look.on, false) { tap(first[i]) }
            else Tile(PorchIcons.Down, "More") { all = true }
        }
    } else {
        if (choosing) Text("Tap the tools you want to see first, ${Tool.MOST} at most.", Modifier.padding(start = 4.dp, end = 4.dp, top = 16.dp), style = MaterialTheme.typography.bodyMedium, color = soft)
        ToolGroup.entries.forEach { g ->
            val of = (if (choosing) Tool.entries.filter { it.inPanel } else can).filter { it.group == g }
            if (of.isNotEmpty()) { Title(g.label); Tiles(of.size) { i -> ToolTile(of[i], if (choosing) of[i] in look.first else of[i] in look.on, choosing) { tap(of[i]) } } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Line(if (choosing) PorchIcons.Check else PorchIcons.Edit, if (choosing) "Done" else "Choose") { choosing = !choosing }
            if (!choosing) Line(PorchIcons.Up, "Fewer") { all = false }
        }
    }

    if (!choosing) {
        Title("Browser")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Line(PorchIcons.Plus, "New tab") { close(act.newTab) }
                Line(PorchIcons.Hide, "Private tab", look.apart) { if (look.apart) close(act.newPrivate) else AppState.toast("Private tabs need a newer Android System WebView. Update it in Google Play.") } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Line(PorchIcons.Bookmark, "Bookmarks") { close(act.marks) }; Line(PorchIcons.History, "History") { close(act.history) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Line(PorchIcons.Download, "Downloads") { close(act.downloads) }; Line(PorchIcons.Settings, "Settings") { close(act.settings) } }
        }
    }
}

@Composable
private fun Title(words: String) = Text(words, Modifier.padding(start = 4.dp, top = 15.dp, bottom = 9.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun RowScope.Quick(icon: ImageVector, name: String, on: Boolean = true, turned: Boolean = false, lit: Boolean = false, onClick: () -> Unit) = Column(
    Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(enabled = on, role = Role.Button, onClick = onClick).alpha(if (on) 1f else 0.35f).padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(50.dp).clip(CircleShape).background(if (lit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp).rotate(if (turned) 180f else 0f), tint = if (lit) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface) }
    Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

/** How many ads were stopped here, and the switch for this site. Tapping the words says more. */
@Composable
private fun AdsCard(look: PanelLook, onMore: () -> Unit, onStop: (Boolean) -> Unit) {
    val green = look.blocker && look.blocking
    val ink = if (!green) MaterialTheme.colorScheme.onSurface else if (MaterialTheme.colorScheme.background.isDark()) androidx.compose.ui.graphics.Color(0xFFA6E6BB) else androidx.compose.ui.graphics.Color(0xFF14532D)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (green) androidx.compose.ui.graphics.Color(0xFF37B364).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClickLabel = "About this page", onClick = onMore).heightIn(min = 60.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (green) PorchIcons.ShieldCheck else PorchIcons.Shield, null, Modifier.size(22.dp), tint = ink)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(if (!look.blocker) "The ad blocker is off" else if (!look.blocking) "Ads are let through" else if (look.stopped == 0) "Ad blocker is on" else if (look.stopped == 1) "1 ad stopped" else "${look.stopped} ads stopped", fontWeight = FontWeight.Bold, color = ink, maxLines = 1)
            Text(if (!look.blocker) "For every site, in Settings" else if (!look.blocking) "on this site" else "on this page", style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.8f), maxLines = 1)
        }
        if (look.blocker) Switch(look.blocking, onStop, Modifier.semantics { contentDescription = "Stop ads on this site" })
    }
}

/** Four beside each other. */
@Composable
private fun Tiles(n: Int, tile: @Composable RowScope.(Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    (0 until n).chunked(4).forEach { four -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { four.forEach { tile(it) }; repeat(4 - four.size) { Spacer(Modifier.weight(1f)) } } }
}
@Composable
private fun RowScope.ToolTile(t: Tool, lit: Boolean, choosing: Boolean, onClick: () -> Unit) = Tile(t.icon, t.label, lit, if (!lit) null else if (choosing) "Chosen" else "On", onClick)
@Composable
private fun RowScope.Tile(icon: ImageVector, name: String, lit: Boolean = false, state: String? = null, onClick: () -> Unit) {
    val ink = if (lit) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (lit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick).semantics { if (state != null) stateDescription = state }
        .heightIn(min = 72.dp).padding(horizontal = 3.dp, vertical = 8.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(23.dp), tint = ink)
        Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = ink, fontWeight = if (lit) FontWeight.Bold else null, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
@Composable
private fun RowScope.Line(icon: ImageVector, name: String, on: Boolean = true, onClick: () -> Unit) = Row(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick).alpha(if (on) 1f else 0.45f)
    .heightIn(min = 50.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(20.dp)); Text(name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
private fun androidx.compose.ui.graphics.Color.isDark() = red * 0.3f + green * 0.59f + blue * 0.11f < 0.5f
