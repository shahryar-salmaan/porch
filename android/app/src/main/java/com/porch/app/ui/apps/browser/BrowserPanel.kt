package com.porch.app.ui.apps.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the panel can do. */
internal class PanelActs(
    val back: () -> Unit, val forward: () -> Unit, val home: () -> Unit, val mark: () -> Unit, val shareOut: () -> Unit,
    val shield: () -> Unit, val stopAds: (Boolean) -> Unit, val tool: (Tool) -> Unit, val choose: (List<Tool>) -> Unit,
    val newTab: () -> Unit, val newPrivate: () -> Unit, val marks: () -> Unit, val history: () -> Unit, val downloads: () -> Unit, val settings: () -> Unit,
    /** After the ad switch was changed and the panel is gone. */
    val reload: () -> Unit = {},
)
/** What it shows. [page]: a page is open; [blocking]: ads are stopped on this site; [blocker]: and at all. */
internal data class PanelLook(val page: Boolean, val title: String = "", val url: String = "", val secure: Boolean = true, val marked: Boolean = false, val back: Boolean = false, val forward: Boolean = false, val stopped: Int = 0,
    val blocking: Boolean = true, val blocker: Boolean = true, val apart: Boolean = true, val private: Boolean = false, val first: List<Tool> = emptyList(), val on: Set<Tool> = emptySet())

/** The tools that stand there before "More": the person's own choice, or on the start page the ones that need no page. What is switched on is always there, to be switched off. */
internal fun firstTools(look: PanelLook): List<Tool> = (if (look.page) look.first + (look.on - look.first.toSet()) else Tool.entries.filter { !it.page }).filter { it.inPanel && !(look.private && it.kept) }

/** One panel for everything: the page, its ads, what can be done with it, and the Browser itself. */
@Composable
internal fun BrowserPanel(open: Boolean, look: PanelLook, act: PanelActs, onDismiss: () -> Unit) {
    val then = remember { arrayOfNulls<() -> Unit>(1) }
    // the page is loaded again only once, when the panel is gone: the switch moves first, and can be moved back
    val before = remember { booleanArrayOf(look.blocking) }
    val blocking = rememberUpdatedState(look.blocking)
    LaunchedEffect(open) { if (open) before[0] = blocking.value }
    ReadyPanel(open, onDismiss, onGone = { val what = then[0]; then[0] = null; if (blocking.value != before[0]) act.reload(); what?.invoke() }) { PanelBody(look, act) { what -> then[0] = what; onDismiss() } }
}

/**
 * A panel that is built and measured before it is needed, so opening it only moves it: made at the moment of the tap it
 * stood still halfway up (the owner saw it, 1 Jan 2027). It lies in the Browser's own window, and takes taps only while open.
 */
@Composable
internal fun ReadyPanel(open: Boolean, onDismiss: () -> Unit, onGone: () -> Unit, content: @Composable () -> Unit) {
    var built by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }          // after closing it is built anew: "More" closes too
    val at = remember { Animatable(0f) }                    // 0: out of sight, 1: up
    val tall = remember { mutableIntStateOf(1) }
    val dismiss by rememberUpdatedState(onDismiss); val gone by rememberUpdatedState(onGone)
    val scope = rememberCoroutineScope()
    val up = remember { booleanArrayOf(false) }   // it was opened: a finger can pull it down to the very end by itself
    LaunchedEffect(Unit) { delay(700); built = true }
    LaunchedEffect(open) {
        if (open) { built = true; up[0] = true; at.animateTo(1f, spring(stiffness = 520f, dampingRatio = 1f, visibilityThreshold = 0.0005f)) }
        else if (up[0]) { up[0] = false; at.animateTo(0f, tween(170, easing = FastOutLinearInEasing)); gone(); round++ }
    }
    val showing by remember { derivedStateOf { at.value > 0f } }
    BackHandler(open) { dismiss() }
    fun pull(by: Float): Float { val was = at.value; val to = (was - by / tall.intValue).coerceIn(0f, 1f); scope.launch { at.snapTo(to) }; return (was - to) * tall.intValue }
    fun letGo(speed: Float) { if (at.value < 1f) { if (speed > 1200f || at.value < 0.7f) dismiss() else scope.launch { at.animateTo(1f) } } }
    val follow = remember { object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (available.y < 0 && at.value < 1f) Offset(0f, pull(available.y)) else Offset.Zero
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y > 0 && source == NestedScrollSource.UserInput) Offset(0f, pull(available.y)) else Offset.Zero
        override suspend fun onPreFling(available: Velocity): Velocity { if (at.value >= 1f) return Velocity.Zero; letGo(available.y); return available }
    } }
    if (open || showing) Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.4f * at.value)) }
        .semantics { contentDescription = "Close the panel"; onClick { dismiss(); true } }.pointerInput(Unit) { detectTapGestures { dismiss() } })
    if (built || open) Box(Modifier.fillMaxSize().layout { inside, room ->
        // measured all the time, placed only when it can be seen
        val p = inside.measure(room)
        layout(p.width, p.height) { if (open || showing) p.place(0, 0) }
    }, contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.statusBarsPadding().widthIn(max = 640.dp).fillMaxWidth().onSizeChanged { tall.intValue = it.height.coerceAtLeast(1) }
            .graphicsLayer { translationY = size.height * (1f - at.value); shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp); clip = true }
            .background(MaterialTheme.colorScheme.surfaceContainerLow).pointerInput(Unit) { detectTapGestures { } }.nestedScroll(follow).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().draggable(rememberDraggableState { pull(it) }, Orientation.Vertical, onDragStopped = { letGo(it) }).padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)))
            }
            key(round) { content() }
        }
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
        AdsCard(look, { close(act.shield) }) { yes -> act.stopAds(yes) }
    } else if (look.forward) Row(Modifier.fillMaxWidth()) { Quick(PorchIcons.Back, "Forward", turned = true) { close(act.forward) }; repeat(4) { Spacer(Modifier.weight(1f)) } }
    if (!all) Spacer(Modifier.size(GAP))

    val can = Tool.entries.filter { it.inPanel && (look.page || !it.page) && !(look.private && it.kept) }
    fun tap(t: Tool) = when {
        !choosing -> close { act.tool(t) }
        t in look.first -> act.choose(look.first - t)
        look.first.size < Tool.MOST -> act.choose(look.first + t)
        else -> AppState.toast("${Tool.MOST} at most. Take one out first.")
    }
    if (!all) {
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
        Row(Modifier.fillMaxWidth().padding(top = GAP), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            Line(if (choosing) PorchIcons.Check else PorchIcons.Edit, if (choosing) "Done" else "Choose") { choosing = !choosing }
            if (!choosing) Line(PorchIcons.Up, "Fewer") { all = false }
        }
    }

    if (!choosing) {
        Column(Modifier.padding(top = GAP), verticalArrangement = Arrangement.spacedBy(GAP)) {
            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) { Line(PorchIcons.Plus, "New tab") { close(act.newTab) }
                Line(PorchIcons.Hide, "Private tab", look.apart) { if (look.apart) close(act.newPrivate) else AppState.toast("Private tabs need a newer Android System WebView. Update it in Google Play.") } }
            Tiles(4) { i -> when (i) {
                0 -> Tile(PorchIcons.Bookmark, "Bookmarks") { close(act.marks) }
                1 -> Tile(PorchIcons.History, "History") { close(act.history) }
                2 -> Tile(PorchIcons.Download, "Downloads") { close(act.downloads) }
                else -> Tile(PorchIcons.Settings, "Settings") { close(act.settings) }
            } }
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

private val GAP = 10.dp

/** Four beside each other on one card: a box around each of them made the panel a wall of boxes (the owner saw it, 1 Jan 2027). */
@Composable
private fun Tiles(n: Int, tile: @Composable RowScope.(Int) -> Unit) = Column(Modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    (0 until n).chunked(4).forEach { four -> Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { four.forEach { tile(it) }; repeat(4 - four.size) { Spacer(Modifier.weight(1f)) } } }
}
@Composable
private fun RowScope.ToolTile(t: Tool, lit: Boolean, choosing: Boolean, onClick: () -> Unit) = Tile(t.icon, t.label, lit, if (!lit) null else if (choosing) "Chosen" else "On", onClick)
@Composable
private fun RowScope.Tile(icon: ImageVector, name: String, lit: Boolean = false, state: String? = null, onClick: () -> Unit) {
    val ink = if (lit) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (lit) MaterialTheme.colorScheme.onSurface else Color.Transparent).clickable(role = Role.Button, onClick = onClick).semantics { if (state != null) stateDescription = state }
        .heightIn(min = 68.dp).padding(horizontal = 2.dp, vertical = 7.dp), Arrangement.Center, Alignment.CenterHorizontally) {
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
