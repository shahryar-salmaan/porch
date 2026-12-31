package com.porch.app.ui.apps.browser

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.porch.app.data.AppState
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.HideChatHeads
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

internal enum class ToolGroup(val label: String) { Page("This page"), Look("How it looks"), Behind("Behind the page"), Browser("Browser") }

/** Everything that can be done here. [page]: only with a page open; [kept]: leaves something on the phone, so not in a private tab. */
internal enum class Tool(val label: String, val icon: ImageVector, val group: ToolGroup, val page: Boolean = true, val kept: Boolean = false) {
    Share("Send in Porch", PorchIcons.Message, ToolGroup.Page), Note("Save to Notes", PorchIcons.Note, ToolGroup.Page), Read("Reading view", PorchIcons.Article, ToolGroup.Page), Listen("Read aloud", PorchIcons.Headphones, ToolGroup.Page),
    Find("Find on this page", PorchIcons.Search, ToolGroup.Page), Translate("Translate", PorchIcons.Language, ToolGroup.Page), Save("Save page", PorchIcons.Save, ToolGroup.Page, kept = true), HomeScreen("Add to home screen", PorchIcons.Phone, ToolGroup.Page, kept = true),
    Print("Print or save as PDF", PorchIcons.Paste, ToolGroup.Page), Other("Open elsewhere", PorchIcons.Globe, ToolGroup.Page),
    Text("Text size", PorchIcons.Text, ToolGroup.Look, page = false), Full("Full screen", PorchIcons.Full, ToolGroup.Look), Sideways("Turn sideways", PorchIcons.Turn, ToolGroup.Look, page = false), Pictures("No pictures", PorchIcons.Photo, ToolGroup.Look, page = false),
    Computer("Computer view", PorchIcons.Computer, ToolGroup.Look), Agent("Show page as", PorchIcons.Person, ToolGroup.Look), Hide("Hide an ad", PorchIcons.Eraser, ToolGroup.Look), Shield("Ad blocker", PorchIcons.ShieldCheck, ToolGroup.Look),
    Files("Files on this page", PorchIcons.Music, ToolGroup.Behind), Source("Page source", PorchIcons.Code, ToolGroup.Behind), Log("Network log", PorchIcons.Activity, ToolGroup.Behind),
    Saved("Saved pages", PorchIcons.Layers, ToolGroup.Browser, page = false), Scan("Scan QR code", PorchIcons.Scan, ToolGroup.Browser, page = false), Clear("Clear history", PorchIcons.Trash, ToolGroup.Browser, page = false);

    companion object {
        val USUAL = listOf(Share, Note, Read, Find, Computer).map { it.name }
        const val MOST = 8
        fun of(names: List<String>) = names.mapNotNull { n -> entries.firstOrNull { it.name == n } }
    }
}

internal enum class ToolSheet { All, Translate, Text, Agent, Clear }

/** What the tools are doing now. It lives beside the pages, so turning the phone doesn't end it. */
internal class ToolState {
    var sheet by mutableStateOf<ToolSheet?>(null)
    var full by mutableStateOf(false)
    var sideways by mutableStateOf(false)
    var picking by mutableStateOf(false)
    var picked by mutableStateOf<Picked?>(null)
    var scanned by mutableStateOf<String?>(null)
    var source by mutableStateOf("")
    var open by mutableStateOf<SavedPage?>(null)
    fun end() { sheet = null; full = false; sideways = false; picking = false; picked = null; scanned = null; source = ""; open = null }
}

/** The pages of "All tools", five beside each other in two rows: what is done with a page, how it looks, and all the rest. */
internal val TOOL_PAGES: List<List<Tool>> = listOf(listOf(ToolGroup.Page), listOf(ToolGroup.Look), listOf(ToolGroup.Behind, ToolGroup.Browser)).map { groups -> Tool.entries.filter { it.group in groups } }

/** All tools: small signs on pages you slide through (the owner's wish). "Customize menu" picks which of them also stand behind the three dots. */
@Composable
internal fun ToolsBody(page: Boolean, private: Boolean, on: Set<Tool>, menu: List<Tool>, onTool: (Tool) -> Unit, onMenu: (List<Tool>) -> Unit, choosing: Boolean, onChoosing: (Boolean) -> Unit, onClose: () -> Unit, at: Int = 0) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 14.dp)) {
        val soft = MaterialTheme.colorScheme.onSurfaceVariant
        val pager = rememberPagerState(at) { TOOL_PAGES.size }
        if (choosing) Text("Tap the tools you want in the menu, ${Tool.MOST} at most.", Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = soft, textAlign = TextAlign.Center)
        // all pages are there from the start: the panel is as tall as the tallest and doesn't change while sliding
        HorizontalPager(pager, Modifier.fillMaxWidth(), beyondViewportPageCount = TOOL_PAGES.size, verticalAlignment = Alignment.Top) { p ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) { TOOL_PAGES[p].chunked(5).forEach { five -> Row {
                five.forEach { t ->
                    ToolTile(t, can = choosing || (page || !t.page) && !(private && t.kept), lit = if (choosing) t in menu else t in on, choosing) {
                        if (!choosing) onTool(t) else if (t in menu) onMenu(menu - t) else if (menu.size < Tool.MOST) onMenu(menu + t) else AppState.toast("${Tool.MOST} at most. Take one out first.")
                    }
                }
                repeat(5 - five.size) { Spacer(Modifier.weight(1f)) }
            } } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp).semantics { contentDescription = "Page ${pager.currentPage + 1} of ${TOOL_PAGES.size}" }, horizontalArrangement = Arrangement.Center) {
            repeat(TOOL_PAGES.size) { i -> Box(Modifier.padding(horizontal = 3.dp).size(6.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (i == pager.currentPage) 0.7f else 0.2f), CircleShape)) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(CircleShape).clickable(role = Role.Button) { onChoosing(!choosing) }.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (choosing) PorchIcons.Check else PorchIcons.Edit, null, Modifier.size(20.dp), tint = if (choosing) MaterialTheme.colorScheme.primary else soft)
                Text(if (choosing) "Done" else "Customize menu", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, color = if (choosing) MaterialTheme.colorScheme.primary else soft)
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(PorchIcons.Down, "Close the tools", Modifier.size(26.dp)) }
        }
    }

@Composable
private fun RowScope.ToolTile(t: Tool, can: Boolean, lit: Boolean, choosing: Boolean, onClick: () -> Unit) {
    val ink = if (lit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(enabled = can, role = Role.Button, onClick = onClick).semantics { if (lit) stateDescription = if (choosing) "In the menu" else "On" }
        .alpha(if (can) 1f else 0.35f).heightIn(min = 90.dp).padding(horizontal = 2.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // switched on: filled in, so it is seen without reading
        val full = lit && !choosing
        Box(if (full) Modifier.size(width = 44.dp, height = 26.dp).background(ink, CircleShape) else Modifier, contentAlignment = Alignment.Center) {
            Icon(t.icon, null, Modifier.size(if (full) 19.dp else 26.dp), tint = if (full) MaterialTheme.colorScheme.onPrimary else ink)
            if (choosing && lit) Box(Modifier.align(Alignment.TopEnd).offset(9.dp, (-7).dp).size(16.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Check, null, Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onPrimary) }
        }
        Text(t.label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolsPanel(b: BrowserTabs, tab: Tab, onTool: (Tool) -> Unit, onDismiss: () -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(after: () -> Unit) { scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); after() } }
    ModalBottomSheet(onDismiss, sheetState = state, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), containerColor = MaterialTheme.colorScheme.surfaceContainer, dragHandle = null) {
        ToolsBody(hasPage(tab), tab.private, toolsOn(b, tab), Tool.of(b.store.kept.menu), { t -> close { onTool(t) } }, { list -> b.store.change { it.copy(menu = list.map { t -> t.name }) } }, choosing, { choosing = it }, { close {} })
    }
}

/** The sheets and small questions of the tools. */
@Composable
internal fun ToolSheets(b: BrowserTabs, tab: Tab, onTool: (Tool) -> Unit) {
    val s = b.window.tools
    val kept = b.store.kept
    val end = { s.sheet = null }
    fun change(how: (BrowserKept) -> BrowserKept) { b.store.change { how(it) }; b.window.tuneAll() }
    when (s.sheet) {
        null -> {}
        ToolSheet.All -> ToolsPanel(b, tab, onTool, end)
        ToolSheet.Translate -> PorchSheet("Translate to", "Google translates the page, so Google sees its address. Pages you are signed in to may not work.", onDismiss = end) { close ->
            untranslated(tab.url)?.let { was -> ItemRow("Show the page as it was", icon = PorchIcons.Undo, arrow = false) { close { b.open(tab, was) } } }
            (LANGUAGES.filter { it.first == kept.translateTo } + LANGUAGES.filter { it.first != kept.translateTo }).forEach { (code, name) ->
                ItemRow(name, icon = if (code == kept.translateTo) PorchIcons.Check else PorchIcons.Language, arrow = false) { close { b.store.change { it.copy(translateTo = code) }; b.open(tab, translated(tab.url, code)) } }
            }
        }
        ToolSheet.Text -> PorchSheet("Text size", "For all pages, and the reading view.", onDismiss = end) { _ -> TextSizeRow(kept.textSize) { n -> change { it.copy(textSize = n) } } }
        ToolSheet.Agent -> PorchSheet("Show page as", "What the Browser tells the site it is. Only for this tab.", onDismiss = end) { close ->
            ShowAs.entries.forEach { a -> ItemRow(a.label, a.text, if (a == tab.agent) PorchIcons.Check else when (a) { ShowAs.Computer -> PorchIcons.Computer; else -> PorchIcons.Phone }, arrow = false) { close { b.window.showAs(tab, a) } } }
        }
        ToolSheet.Clear -> ClearSheet(end, ::change, { b.forgetSites() })
    }
    s.scanned?.let { text -> ConfirmDialog("Open this address?", text, "Open it", onDismiss = { s.scanned = null }, onConfirm = {
        s.scanned = null; webAddress(text)?.let { if (tab.empty) b.open(tab, it) else b.add(tab.private, it) } }) }
}

@Composable
internal fun TextSizeRow(size: Int, onSize: (Int) -> Unit) {
    val i = TEXT_SIZES.indexOfLast { it <= size }.coerceAtLeast(0)
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.md), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        DialogCancel({ if (i > 0) onSize(TEXT_SIZES[i - 1]) }, Modifier.semantics { contentDescription = "Smaller" }) { Icon(PorchIcons.Minus, null, Modifier.size(20.dp)) }
        Text("$size%", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        DialogCancel({ if (i < TEXT_SIZES.size - 1) onSize(TEXT_SIZES[i + 1]) }, Modifier.semantics { contentDescription = "Bigger" }) { Icon(PorchIcons.Plus, null, Modifier.size(20.dp)) }
    }
}
/** The same steps as in the settings. */
internal val TEXT_SIZES = listOf(70, 85, 100, 115, 130, 150, 180)

internal fun hasPage(tab: Tab) = tab.url.isNotEmpty() && tab.trouble == null
internal fun toolsOn(b: BrowserTabs, tab: Tab): Set<Tool> = buildSet {
    if (tab.agent == ShowAs.Computer) add(Tool.Computer) else if (tab.agent != ShowAs.Phone) add(Tool.Agent)
    if (b.window.tools.sideways) add(Tool.Sideways)
    if (b.store.kept.saveData) add(Tool.Pictures)
}

/** The whole screen for the page, until Back. A page that goes to another site gets its address bar back: you always see where you are. */
@Composable
internal fun WholeScreen(activity: Activity?, tab: Tab, onEnd: () -> Unit) {
    HideChatHeads()
    val site = remember { siteOf(tab.url) }
    LaunchedEffect(tab.url, tab.trouble) { if (siteOf(tab.url) != site || tab.trouble != null) onEnd() }
    LaunchedEffect(Unit) { AppState.toast("Go back to leave the full screen.") }
    DisposableEffect(activity) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
/** Lying on its side while the Browser is open, whatever the phone's own setting says. */
@Composable
internal fun Sideways(activity: Activity?, on: Boolean) = DisposableEffect(activity, on) {
    if (on) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    onDispose { if (on && activity?.isChangingConfigurations != true) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
}

/** Tapping things on a page to hide them. While it is on, taps never reach the page. */
@Composable
internal fun PickToHide(b: BrowserTabs, tab: Tab) {
    val s = b.window.tools
    val site = siteOf(tab.url)
    fun end() { tab.web?.evaluateJavascript(PICK_END, null); s.picking = false; s.picked = null }
    LaunchedEffect(tab.url, tab.id) { s.picked = null }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(tab.id) { detectTapGestures { at -> tab.web?.let { web ->
            web.evaluateJavascript(pickScript(at.x / web.width.coerceAtLeast(1), at.y / web.height.coerceAtLeast(1))) { a -> readPicked(a)?.let { s.picked = it } } } } }
            // the page itself can still be moved up and down
            .pointerInput(tab.id) { detectVerticalDragGestures { c, by -> c.consume(); tab.web?.scrollBy(0, -by.toInt()) } })
        PickBar(s.picked, hidden = b.store.kept.hidden[site]?.size ?: 0, onBigger = { tab.web?.evaluateJavascript(PICK_AROUND) { a -> readPicked(a)?.let { s.picked = it } } }, onHide = {
            s.picked?.let { p -> tab.web?.evaluateJavascript(PICK_END, null); b.hide(tab, p.sel); s.picked = null } }, onAll = { b.showHidden(tab); end() }, onEnd = ::end)
    }
}
@Composable
internal fun PickBar(picked: Picked?, hidden: Int, onBigger: () -> Unit, onHide: () -> Unit, onAll: () -> Unit, onEnd: () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(Space.lg)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (picked == null) "Tap what you want to hide" else "Hide what has the red line?", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(onClick = onEnd) { Icon(PorchIcons.Close, "Done") }
    }
    if (picked == null) Text("It stays hidden when you come back to this site.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    else Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DialogCancel(onBigger, Modifier.weight(1f), enabled = !picked.top) { Text("Take more") }
        DialogConfirm(onHide, Modifier.weight(1f)) { Text("Hide") }
    }
    if (picked == null && hidden > 0) DialogCancel(onAll, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(if (hidden == 1) "Show the hidden thing again" else "Show all $hidden hidden things again") }
}

/** An icon on the phone's own home screen that opens this page here. */
internal fun toHomeScreen(c: Context, tab: Tab, icons: SiteIcons) {
    val name = tab.title.ifBlank { siteOf(tab.url, true) }
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(c)) { AppState.toast("This phone's home screen doesn't take new icons."); return }
    val link = Intent(Intent.ACTION_VIEW, Uri.parse(shortcutLink(tab.url)), c, com.porch.app.MainActivity::class.java)
    val done = runCatching { ShortcutManagerCompat.requestPinShortcut(c, ShortcutInfoCompat.Builder(c, "web-" + tab.url.hashCode()).setShortLabel(name.take(30)).setLongLabel(name.take(80))
        .setIcon(IconCompat.createWithAdaptiveBitmap(homeIcon(name, icons.shown(siteOf(tab.url, true))?.asAndroidBitmap()))).setIntent(link).build(), null) }.getOrDefault(false)
    if (!done) AppState.toast("That didn't work on this phone.")
}
private fun homeIcon(name: String, icon: Bitmap?): Bitmap = Bitmap.createBitmap(216, 216, Bitmap.Config.ARGB_8888).also { out ->
    val c = android.graphics.Canvas(out); val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    c.drawColor(if (icon != null) android.graphics.Color.WHITE else 0xFFE0533D.toInt())
    if (icon != null) c.drawBitmap(icon, null, android.graphics.RectF(66f, 66f, 150f, 150f), p)
    else { p.color = android.graphics.Color.WHITE; p.textSize = 90f; p.textAlign = android.graphics.Paint.Align.CENTER; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        c.drawText((name.firstOrNull { it.isLetterOrDigit() } ?: 'P').uppercase(), 108f, 108f - (p.ascent() + p.descent()) / 2, p) }
}
