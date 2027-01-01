package com.porch.app.ui.apps.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.MiniApp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.Image
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/** The one bar of the Browser, on top as in Chrome (the owner's wish): Home, the address, Minimize, a new tab, the tabs and the menu. */
@Composable
internal fun TopBar(look: BarLook, tabs: Int, start: Boolean, onHome: () -> Unit, onLeave: () -> Unit, onType: () -> Unit, onShield: () -> Unit, onNew: () -> Unit, onTabs: () -> Unit, onMenu: () -> Unit, onSmall: () -> Unit = {}, menu: @Composable () -> Unit = {}) {
    val ink = MaterialTheme.colorScheme.onSurface
    val mine = if (look.private) PrivateInk else ink
    Column {
        Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (start) BarSign(onLeave) { Icon(PorchIcons.Back, "Leave the Browser") }
            else BarSign(onHome) { Icon(PorchIcons.Home, "Start page") }
            if (start) Spacer(Modifier.weight(1f))
            else Row(Modifier.weight(1f).height(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(if (look.private) Modifier.border(1.5.dp, PrivateInk, CircleShape) else Modifier)
                .clickable(onClickLabel = "Search or type an address", onClick = onType), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 40.dp, height = 44.dp).clickable(role = Role.Button, onClickLabel = "About this page", onClick = onShield), contentAlignment = Alignment.Center) {
                    Icon(if (look.private) PorchIcons.Hide else if (look.secure) PorchIcons.Lock else PorchIcons.Globe, if (look.private) "Private tab" else if (look.secure) "Secure connection" else "Page on its way",
                        Modifier.size(17.dp), tint = if (look.private) PrivateInk else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // a long address is cut at the front: the end of a site's name says whose it is
                Text(look.site.removePrefix("www."), Modifier.weight(1f).padding(end = 14.dp), maxLines = 1, overflow = TextOverflow.StartEllipsis, color = ink)
            }
            // straight to Porch, the page stays in a bubble (the owner's wish: it was hard to find in the menu)
            if (!start) BarSign(onSmall) { Icon(PorchIcons.Shrink, "Minimize", Modifier.size(21.dp)) }
            if (!start) BarSign(onNew) { Icon(PorchIcons.Plus, if (look.private) "New private tab" else "New tab") }
            BarSign(onTabs) {
                Box(Modifier.size(23.dp).border(2.dp, mine, RoundedCornerShape(7.dp)).semantics { contentDescription = if (tabs == 1) "1 tab" else "$tabs tabs" }, contentAlignment = Alignment.Center) {
                    Text(if (tabs > 99) "∞" else "$tabs", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = mine)
                }
            }
            Box { BarSign(onMenu) { Icon(PorchIcons.More, "Browser menu") }; menu() }
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (look.loading && !start) Box(Modifier.fillMaxWidth(look.progress.coerceIn(8, 100) / 100f).height(2.dp).background(if (look.private) PrivateInk else MaterialTheme.colorScheme.primary))
        }
    }
}

/** A little narrower than the usual button, so five of them leave room for the address on a small phone. */
@Composable
private fun BarSign(onClick: () -> Unit, picture: @Composable () -> Unit) = Box(Modifier.size(width = 42.dp, height = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { picture() }

/**
 * The address bar while someone types. Before the first letter: what they looked for and opened lately. Then their own pages that fit.
 * Nothing typed is sent anywhere before Go, and copied words are read only after a tap.
 */
@Composable
internal fun Typing(full: String, onStop: () -> Unit, onGo: (String) -> Unit, suggest: (String) -> List<Mark>, engine: String, lately: List<Past> = emptyList(), copied: (() -> String?)? = null) {
    var words by remember { mutableStateOf(TextFieldValue(full, TextRange(0, full.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val typed = words.text.trim()
    val fits = remember(typed) { if (typed == full) emptyList() else suggest(typed) }
    fun fill(text: String) { words = TextFieldValue(text, TextRange(text.length)) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp).height(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 2.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onStop) { Icon(PorchIcons.Back, "Back to the page", Modifier.size(22.dp)) }
            Box(Modifier.weight(1f).padding(start = 2.dp)) {
                BasicTextField(words, { words = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Address" }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions { onGo(words.text) })
                if (words.text.isEmpty()) Text("Search $engine or type an address", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (words.text.isNotEmpty()) IconButton(onClick = { words = TextFieldValue("") }) { Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (typed.isEmpty() || typed == full) {
                if (copied != null) Group { LineRow("Text you copied", PorchIcons.Paste) { copied()?.trim()?.lineSequence()?.firstOrNull()?.take(2000)?.let(::fill) } }
                if (lately.isNotEmpty()) Group { lately.forEachIndexed { i, p ->
                    if (i > 0) Hair()
                    LineRow(p.words, PorchIcons.History, letter = p.url?.let { Mark(it, siteOf(it, true)) }, onFill = { fill(p.url ?: p.words) }) { onGo(p.url ?: p.words) }
                } }
            } else Group {
                val address = webAddress(typed)
                LineRow(address?.let { siteOf(it) } ?: typed, if (address != null) PorchIcons.Globe else PorchIcons.Search, if (address != null) "Open" else "Search with $engine") { onGo(typed) }
                fits.forEach { m -> Hair(); LineRow(m.title, PorchIcons.Globe, siteOf(m.url, true), Mark(m.url, siteOf(m.url, true)), onFill = { fill(m.url) }) { onGo(m.url) } }
            }
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) { content() }
@Composable
private fun Hair() = HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun LineRow(words: String, icon: ImageVector, small: String? = null, letter: Mark? = null, onFill: (() -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(start = 14.dp, end = if (onFill == null) 14.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { if (letter != null) SiteLetter(letter, 26) else Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(words, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (small != null) Text(small, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (onFill != null) IconButton(onClick = onFill) { Icon(PorchIcons.Up, "Put in the box: $words", Modifier.size(20.dp).rotate(-45f), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** A page to go on with, on the start page: the one just left, or the last one opened. */
internal class GoOn(val title: String, val url: String, val picture: android.graphics.Bitmap? = null)

/** A new tab: search, the pages you open often, and the one you were at. */
@Composable
internal fun StartPage(private: Boolean, kept: BrowserKept, onType: () -> Unit, onOpen: (String) -> Unit, onLibrary: () -> Unit, onRemove: (Mark) -> Unit, onPrivate: (() -> Unit)? = null, goOn: GoOn? = null, onGoOn: () -> Unit = {}, sync: SyncStage = SyncStage.On, onSync: () -> Unit = {}, now: Long = System.currentTimeMillis(), onDone: () -> Unit = {}, onNotOften: (String) -> Unit = {}) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
    var taking by remember { mutableStateOf<Mark?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(start = Space.lg, end = Space.lg, bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (private) Icon(PorchIcons.Hide, null, Modifier.align(Alignment.CenterHorizontally).padding(top = 22.dp, bottom = 10.dp).size(46.dp), tint = PrivateInk)
        else Text(buildAnnotatedString { append("porch"); withStyle(SpanStyle(color = com.porch.app.ui.theme.PorchOrange)) { append(".") } }, Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp, bottom = 8.dp),
            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-2).sp))
        Row(Modifier.fillMaxWidth().height(62.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).then(if (private) Modifier.border(1.5.dp, PrivateInk, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onType).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Search, null, Modifier.size(22.dp), tint = if (private) PrivateInk else soft)
            Text("Search or type an address", Modifier.padding(start = 14.dp), color = soft, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!private && onPrivate != null) Chip(PorchIcons.Hide, "Private tab", onPrivate)
            Chip(PorchIcons.Bookmark, if (!private && onPrivate != null) "Bookmarks" else "Bookmarks and history", onLibrary)
        }
        if (private) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(PrivateInk.copy(alpha = 0.14f)).padding(Space.lg)) {
            Text("Private tab", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Pages you open here aren't kept in your history, and what sites keep on your phone is thrown away when you close the last private tab. Your internet company, and the sites themselves, can still see your visit. Files you download stay.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        if (!private && sync == SyncStage.Elsewhere) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onSync).padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Phone, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Bring your Browser here", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Signed in on your other phone? Be signed in here too.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        val marks = kept.marks.filter { it.folder.isEmpty() }.take(12)
        val often = remember(kept.visits, kept.marks, kept.notOften) { if (private) emptyList() else oftenOpened(kept.visits, kept.marks, now).filter { siteOf(it.url, true) !in kept.notOften } }
        if (marks.isNotEmpty() || often.isNotEmpty()) Column(card.padding(horizontal = 8.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (marks + often).chunked(4).forEach { four -> Row {
                four.forEach { m -> Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).combinedClickable(onClickLabel = "Open", onLongClickLabel = "Remove", onLongClick = { taking = m }) { onOpen(m.url) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    SiteLetter(m, 50, round = true)
                    Text(m.title.ifBlank { siteOf(m.url, true) }, Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                } }
                repeat(4 - four.size) { Spacer(Modifier.weight(1f)) }
            } }
        }
        if (goOn != null) Column(card.clickable(onClickLabel = "Open", onClick = onGoOn).padding(start = Space.lg, end = Space.lg, top = 6.dp, bottom = Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Continue", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = soft)
                IconButton(onClick = onDone, Modifier.offset(x = 12.dp).size(44.dp)) { Icon(PorchIcons.Close, "Take this away", Modifier.size(20.dp), tint = soft) }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (goOn.picture != null) Image(goOn.picture.asImageBitmap(), null, Modifier.size(width = 104.dp, height = 92.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else SiteLetter(Mark(goOn.url, siteOf(goOn.url, true)), 50)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(goOn.title.ifBlank { siteOf(goOn.url, true) }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(siteOf(goOn.url, true), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (kept.block) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.ShieldCheck, null, Modifier.size(18.dp), tint = soft)
            Text(if (kept.stopped == 0L) "Ads and trackers are stopped" else "${java.text.NumberFormat.getIntegerInstance(java.util.Locale.ENGLISH).format(kept.stopped)} ads and trackers stopped", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = soft)
        }
    }
    taking?.let { m -> PorchSheet(m.title, siteOf(m.url, true), onDismiss = { taking = null }) { close -> if (m in kept.marks) com.porch.app.ui.settings.ItemRow("Remove bookmark", icon = PorchIcons.Trash, danger = true) { close { onRemove(m) } }
        else com.porch.app.ui.settings.ItemRow("Don't show this site here", icon = PorchIcons.Close) { close { onNotOften(siteOf(m.url, true)) } } } }
}

@Composable
private fun RowScope.Chip(icon: ImageVector, words: String, onClick: () -> Unit) = Row(Modifier.weight(1f).height(50.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick), Arrangement.Center, Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(20.dp)); Text(words, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

internal class MenuActs(
    val back: () -> Unit, val forward: () -> Unit, val reload: () -> Unit, val shield: () -> Unit,
    val shareOut: () -> Unit, val mark: () -> Unit, val tool: (Tool) -> Unit, val all: () -> Unit, val small: () -> Unit,
    val newTab: () -> Unit, val newPrivate: () -> Unit, val library: () -> Unit, val downloads: () -> Unit, val settings: () -> Unit,
)
internal data class MenuLook(val page: Boolean, val marked: Boolean = false, val back: Boolean = false, val forward: Boolean = false, val loading: Boolean = false, val stopped: Int = 0, val blocking: Boolean = true, val apart: Boolean = true, val private: Boolean = false, val tools: List<Tool> = emptyList(), val on: Set<Tool> = emptySet())

/** Falls out of the three dots. What is done most stands in the row on top. */
@Composable
internal fun BrowserMenu(open: Boolean, look: MenuLook, onDismiss: () -> Unit, act: MenuActs) = DropdownMenu(open, onDismiss, shape = RoundedCornerShape(26.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
    MenuBody(look, act) { what -> onDismiss(); what() }
}

@Composable
internal fun MenuBody(look: MenuLook, act: MenuActs, close: (() -> Unit) -> Unit) = Column(Modifier.width(288.dp)) {
    @Composable fun line(words: String, icon: ImageVector, small: String? = null, on: Boolean = true, checked: Boolean = false, what: () -> Unit) = Row(
        Modifier.fillMaxWidth().clickable(enabled = on, role = Role.Button) { close(what) }.alpha(if (on) 1f else 0.45f).heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(21.dp))
        Column(Modifier.weight(1f).padding(start = 18.dp)) { Text(words, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); if (small != null) Text(small, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (checked) Icon(PorchIcons.Check, "On", Modifier.size(20.dp))
    }
    @Composable fun gap() = HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        @Composable fun quick(icon: ImageVector, name: String, on: Boolean, what: () -> Unit, turned: Boolean = false) = Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).clickable(enabled = on, role = Role.Button) { close(what) }.alpha(if (on) 1f else 0.35f), contentAlignment = Alignment.Center) { Icon(icon, name, Modifier.size(21.dp).rotate(if (turned) 180f else 0f)) }
        quick(PorchIcons.Back, "Page before", look.back, act.back)
        quick(PorchIcons.Back, "Next page", look.forward, act.forward, turned = true)
        quick(if (look.marked) PorchIcons.BookmarkFull else PorchIcons.Bookmark, if (look.marked) "Remove bookmark" else "Bookmark", look.page, act.mark)
        quick(PorchIcons.Share, "Share", look.page, act.shareOut)
        quick(if (look.loading) PorchIcons.Close else PorchIcons.Refresh, if (look.loading) "Stop" else "Load again", look.page || look.loading, act.reload)
    }
    if (look.page) { line("Minimize", PorchIcons.Shrink, what = act.small); gap() }
    line("New tab", PorchIcons.Plus, what = act.newTab)
    line("New private tab", PorchIcons.Hide, if (look.apart) null else "Needs a newer Android System WebView: update it in Google Play", on = look.apart, what = act.newPrivate)
    gap()
    line("Bookmarks and history", PorchIcons.History, what = act.library)
    line("Downloads", PorchIcons.Download, what = act.downloads)
    // the person's own choice of tools
    val mine = look.tools.filter { (look.page || !it.page) && !(look.private && it.kept) && it != Tool.Shield }
    if (mine.isNotEmpty()) { gap(); mine.forEach { t -> line(t.label, t.icon, checked = t in look.on) { act.tool(t) } } }
    gap()
    if (look.page) line(if (!look.blocking) "Ads are let through here" else if (look.stopped == 0) "Ad blocker" else if (look.stopped == 1) "1 ad stopped here" else "${look.stopped} ads stopped here", if (look.blocking) PorchIcons.ShieldCheck else PorchIcons.Shield, what = act.shield)
    line("All tools", PorchIcons.Apps, what = act.all)
    line("Browser settings", PorchIcons.Settings, what = act.settings)
}
