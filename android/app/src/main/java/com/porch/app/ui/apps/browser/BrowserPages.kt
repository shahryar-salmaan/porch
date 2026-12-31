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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.MiniApp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.platform.LocalContext
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.porch.app.data.AppState
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.Pick
import com.porch.app.ui.settings.PickRow
import com.porch.app.ui.settings.SettingsCard
import com.porch.app.ui.settings.ToggleRow

internal class MenuActs(
    val share: () -> Unit, val shareOut: () -> Unit, val mark: () -> Unit, val note: () -> Unit, val find: () -> Unit, val read: () -> Unit, val desktop: () -> Unit, val print: () -> Unit, val other: () -> Unit,
    val newTab: () -> Unit, val newPrivate: () -> Unit, val library: () -> Unit, val downloads: () -> Unit, val settings: () -> Unit,
)

@Composable
internal fun MenuSheet(tab: Tab, kept: BrowserKept, isMarked: Boolean, onDismiss: () -> Unit, act: MenuActs) {
    val page = tab.url.isNotEmpty() && tab.trouble == null
    PorchSheet(if (page) tab.title.ifBlank { siteOf(tab.url, true) }.let { if (it.length > 60) it.take(58) + "…" else it } else "Browser", if (page) siteOf(tab.url, true) else null, onDismiss = onDismiss) { close ->
        MenuBody(page, isMarked, tab.desktop, { a -> close(a) }, act)
    }
}

@Composable
internal fun MenuBody(page: Boolean, isMarked: Boolean, desktop: Boolean, close: (() -> Unit) -> Unit, act: MenuActs) {
    if (page) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Quick(PorchIcons.Share, "To Porch") { close(act.share) }
            Quick(if (isMarked) PorchIcons.BookmarkFull else PorchIcons.Bookmark, if (isMarked) "Saved" else "Bookmark") { close(act.mark) }
            Quick(PorchIcons.Article, "Read") { close(act.read) }
            Quick(PorchIcons.Note, "To Notes") { close(act.note) }
        }
        ItemRow("Share with other apps", icon = PorchIcons.Open, arrow = false) { close(act.shareOut) }
        ItemRow("Find on this page", icon = PorchIcons.Search, arrow = false) { close(act.find) }
        ToggleRow("Show as on a computer", desktop, icon = PorchIcons.Computer) { close(act.desktop) }
        ItemRow("Print or save as PDF", icon = PorchIcons.Paste, arrow = false) { close(act.print) }
        ItemRow("Open in another browser", icon = PorchIcons.Globe, arrow = false) { close(act.other) }
    }
    ItemRow("New tab", icon = PorchIcons.Plus, arrow = false) { close(act.newTab) }
    val apart = remember { BrowserTabs.keepsApart }
    ItemRow("New private tab", if (apart) null else "Needs a newer Android System WebView: update it in Google Play", icon = PorchIcons.Hide, arrow = false, enabled = apart) { close(act.newPrivate) }
    ItemRow("Bookmarks and history", icon = PorchIcons.History, arrow = false) { close(act.library) }
    ItemRow("Downloads", icon = PorchIcons.Download, arrow = false) { close(act.downloads) }
    ItemRow("Browser settings", icon = PorchIcons.Settings, arrow = false) { close(act.settings) }
}

@Composable
private fun Quick(icon: ImageVector, label: String, onClick: () -> Unit) = com.porch.app.ui.components.QuickPlace(icon, label, onClick = onClick)

/** The shield: what was stopped here, and letting one site through. */
@Composable
internal fun ShieldSheet(site: String, stopped: Int, kept: BrowserKept, onDismiss: () -> Unit, onSite: (Boolean) -> Unit) = PorchSheet(site.removePrefix("www."), onDismiss = onDismiss) { close ->
    val on = kept.block && site !in kept.allowed
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Text("$stopped", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(if (stopped == 1) "ad or tracker stopped on this page" else "ads and trackers stopped on this page", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (kept.block) ToggleRow("Stop ads on this site", on, "Turn it off if something on the page doesn't work", PorchIcons.ShieldCheck) { yes -> close { onSite(yes) } }
    else ItemRow("The ad blocker is off", "Turn it on in Browser settings", PorchIcons.Shield)
}

/** Questions the pages raise: another app, a download, a long press. */
@Composable
internal fun AskSheet(ask: Ask, private: Boolean, onDismiss: () -> Unit, onTab: (String, Boolean) -> Unit, onDownloadPicture: (String) -> Unit) {
    val context = LocalContext.current
    when (ask) {
        is Ask.App -> PorchSheet(appWords(ask.going.url) + "?", (if (ask.site.isEmpty()) "This page" else ask.site) + " wants to leave Porch for this.", onDismiss = onDismiss) { close ->
            Buttons("Open", { close { openApp(context, ask.going) } }, { close {} })
        }
        is Ask.Download -> {
            fun start() = download(context, ask)
            val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) start() else AppState.toast("Porch needs that permission to put files in Downloads."); onDismiss() }
            PorchSheet("Download this file?", onDismiss = onDismiss) { close ->
                PageRow(ask.name, listOf(sizeWords(ask.size), siteOf(ask.url, true)).filter { it.isNotEmpty() }.joinToString("  ·  "), PorchIcons.Download) {}
                if (ask.name.endsWith(".apk", true)) Text("This is an app. Install apps only from people and sites you trust.", Modifier.padding(horizontal = Space.xl, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                Buttons("Download", {
                    if (android.os.Build.VERSION.SDK_INT <= 28 && context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) allow.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    else close { start() }
                }, { close {} })
            }
        }
        is Ask.Save -> {}
        is Ask.Held -> PorchSheet(ask.link?.let { siteOf(it, true) } ?: "Picture", ask.link?.let { if (it.length > 140) it.take(138) + "…" else it }, onDismiss = onDismiss) { close ->
            ask.link?.let(::webAddress)?.let { link ->
                ItemRow("Open in a new tab", icon = PorchIcons.Plus, arrow = false) { close { onTab(withoutTracking(link), private) } }
                if (!private && BrowserTabs.keepsApart) ItemRow("Open in a private tab", icon = PorchIcons.Hide, arrow = false) { close { onTab(withoutTracking(link), true) } }
                ItemRow("Copy link", icon = PorchIcons.Copy, arrow = false) { close { copy(context, withoutTracking(link)) } }
                ItemRow("Send or post in Porch", icon = PorchIcons.Share, arrow = false) { close { com.porch.app.ui.components.ShareInto.words(withoutTracking(link)) } }
            }
            ask.picture?.let { p ->
                val there = p.startsWith("https://", true)
                if (there) ItemRow("Open picture in a new tab", icon = PorchIcons.Photo, arrow = false) { close { onTab(p, private) } }
                ItemRow("Save picture", if (there) null else "This one is part of the page and can't be saved", PorchIcons.Download, arrow = false, enabled = there) { close { onDownloadPicture(p) } }
            }
        }
    }
}

@Composable
private fun Buttons(yes: String, onYes: () -> Unit, onNo: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(top = Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    DialogCancel(onNo, Modifier.weight(1f)) { Text("Not now") }
    DialogConfirm(onYes, Modifier.weight(1f)) { Text(yes) }
}

private fun copy(c: Context, text: String) {
    c.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Link", text))
    if (android.os.Build.VERSION.SDK_INT < 33) AppState.toast("Copied")
}

/** A plain "look at this address" and nothing else the page may have wanted, never aimed at Porch itself. */
private fun openApp(c: Context, to: Going.App) {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(to.url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (to.app != null && to.app != c.packageName) i.setPackage(to.app)
    runCatching { c.startActivity(i) }.onFailure {
        val web = to.otherwise
        if (web != null) AppState.me?.let { me -> BrowserTabs.of(c, me.id).run { open(now, web) } } else AppState.toast("No app on this phone can open that.")
    }
}

private fun download(c: Context, d: Ask.Download) = runCatching {
    val r = DownloadManager.Request(Uri.parse(d.url)).setTitle(d.name).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, d.name)
    if ('/' in d.kind && '*' !in d.kind) r.setMimeType(d.kind)
    if (d.agent.isNotEmpty()) r.addRequestHeader("User-Agent", d.agent)
    d.cookies?.let { r.addRequestHeader("Cookie", it) }   // the site's own, so it knows who asks
    c.getSystemService(DownloadManager::class.java).enqueue(r)
    AppState.toast("Downloading. You'll find it in Downloads.")
}.onFailure { AppState.toast("The download couldn't start. Please try again.") }

/** All tabs as small pages; private ones apart. */
@Composable
internal fun TabsPage(b: BrowserTabs, onClose: () -> Unit, onNew: (Boolean) -> Unit) {
    var private by remember { mutableStateOf(b.now.private) }
    TabsBody(b.tabs.filter { it.private == private }, b.now, private, b.closed, BrowserTabs.keepsApart, onSide = { private = it }, onClose, onNew, onOpen = { b.choose(it); onClose() }, onShut = { b.close(it) }, onUndo = { b.undoClose(); onClose() }, onShutAll = { b.closeAll(private) }, others = b.vault.kept.sync?.others.orEmpty().filter { it.tabs.isNotEmpty() && System.currentTimeMillis() - it.at < 30 * 86_400_000L }, onOther = { b.add(false, it); onClose() })
}

@Composable
internal fun TabsBody(tabs: List<Tab>, now: Tab, private: Boolean, closed: SavedTab?, canPrivate: Boolean, onSide: (Boolean) -> Unit, onClose: () -> Unit, onNew: (Boolean) -> Unit, onOpen: (Tab) -> Unit, onShut: (Tab) -> Unit, onUndo: () -> Unit, onShutAll: () -> Unit, others: List<OtherPhone> = emptyList(), onOther: (String) -> Unit = {}) {
    var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(PorchIcons.Back, "Back to the page") }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) { listOf(false to "Tabs", true to "Private").filter { canPrivate || !it.first }.forEach { (side, name) ->
                Text(name, Modifier.clip(CircleShape).background(if (side == private) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent).clickable(role = Role.Tab) { onSide(side) }.padding(horizontal = 18.dp, vertical = 11.dp),
                    style = MaterialTheme.typography.labelLarge, color = if (side && private) PrivateInk else MaterialTheme.colorScheme.onSurface) } }
            IconButton(onClick = { sure = true }, enabled = tabs.isNotEmpty()) { Icon(PorchIcons.Trash, "Close all") }
        }
        if (tabs.isEmpty() && (private || others.isEmpty())) Column(Modifier.weight(1f).fillMaxWidth().padding(Space.xl), Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(if (private) PorchIcons.Hide else PorchIcons.Globe, null, Modifier.size(36.dp), tint = if (private) PrivateInk else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (private) "No private tabs" else "No tabs", Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), contentPadding = PaddingValues(Space.md), horizontalArrangement = Arrangement.spacedBy(Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            items(tabs, key = { it.id }) { t -> TabCard(t, t === now, { onOpen(t) }) { onShut(t) } }
            if (!private) others.forEach { p ->
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) { com.porch.app.ui.components.SheetHeading("Open on ${p.name}") }
                items(p.tabs, span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) { t -> PageRow(t.title.ifBlank { siteOf(t.url, true) }, siteOf(t.url, true), null, letter = Mark(t.url, siteOf(t.url, true))) { onOther(t.url) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (closed != null && !private) DialogCancel(onUndo, Modifier.weight(1f)) { Icon(PorchIcons.Undo, null, Modifier.size(18.dp)); Text("Open last closed", Modifier.padding(start = 8.dp), maxLines = 1) }
            DialogConfirm({ onNew(private) }, Modifier.weight(1f)) { Icon(PorchIcons.Plus, null, Modifier.size(18.dp)); Text(if (private) "New private tab" else "New tab", Modifier.padding(start = 8.dp), maxLines = 1) }
        }
    }
    if (sure) PorchSheet(if (private) "Close all private tabs?" else "Close all tabs?", onDismiss = { sure = false }) { close -> Buttons("Close all", { close(onShutAll) }, { close {} }) }
}

@Composable
private fun TabCard(t: Tab, here: Boolean, onOpen: () -> Unit, onShut: () -> Unit) {
    val name = t.title.ifBlank { siteOf(t.url, true) }.ifBlank { "New tab" }
    Column(Modifier.clip(RoundedCornerShape(18.dp)).border(if (here) 2.dp else 1.dp, if (here) (if (t.private) PrivateInk else MaterialTheme.colorScheme.primary) else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClickLabel = "Open", onClick = onOpen)) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onShut) { Icon(PorchIcons.Close, "Close $name", Modifier.size(18.dp)) }
        }
        Box(Modifier.fillMaxWidth().height(150.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            val p = t.picture
            if (p != null) Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            else if (t.url.isEmpty()) Icon(if (t.private) PorchIcons.Hide else PorchIcons.Search, null, Modifier.size(28.dp), tint = if (t.private) PrivateInk else MaterialTheme.colorScheme.onSurfaceVariant)
            else SiteLetter(Mark(t.url, siteOf(t.url, true)), 52)
        }
    }
}

/** Bookmarks and history: searched and cleared here, kept only on this phone. */
@Composable
internal fun LibraryPage(store: BrowserStore, onBack: () -> Unit, onOpen: (String) -> Unit, onForgetSites: () -> Unit) {
    var marks by remember { mutableStateOf(true) }
    LibraryBody(store.kept, marks, { marks = it }, onBack, onOpen, onChange = { how -> store.change { how(it) } }, onForgetSites)
}

@Composable
internal fun LibraryBody(kept: BrowserKept, marks: Boolean, onSide: (Boolean) -> Unit, onBack: () -> Unit, onOpen: (String) -> Unit, onChange: ((BrowserKept) -> BrowserKept) -> Unit, onForgetSites: () -> Unit, today: java.time.LocalDate = java.time.LocalDate.now()) {
    var words by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<Mark?>(null) }
    var clearing by remember { mutableStateOf(false) }
    fun fits(title: String, url: String) = words.isBlank() || title.contains(words.trim(), true) || url.contains(words.trim(), true)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = {
            Row { listOf(true to "Bookmarks", false to "History").forEach { (side, name) -> Text(name, Modifier.clip(CircleShape).background(if (side == marks) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent).clickable(role = Role.Tab) { onSide(side) }.padding(horizontal = 16.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge) } }
        }, actions = { if (!marks && kept.visits.isNotEmpty()) IconButton(onClick = { clearing = true }) { Icon(PorchIcons.Trash, "Clear history") } })
        com.porch.app.ui.components.SheetSearch(words, { words = it }, if (marks) "Search bookmarks" else "Search history")
        val quiet: @Composable (String) -> Unit = { Text(it, Modifier.fillMaxWidth().padding(Space.xl), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (marks) {
                val shown = kept.marks.filter { fits(it.title + " " + it.folder, it.url) }
                if (shown.isEmpty()) item { quiet(if (words.isBlank()) "Tap Bookmark in the menu of a page to keep it here." else "Nothing found") }
                shown.groupBy { it.folder }.toSortedMap().forEach { (folder, list) ->
                    if (folder.isNotEmpty()) item { com.porch.app.ui.components.SheetHeading(folder) }
                    items(list) { m -> PageRow(m.title, siteOf(m.url, true), null, letter = m, trailing = { IconButton(onClick = { edit = m }) { Icon(PorchIcons.More, "Change ${m.title}", Modifier.size(20.dp)) } }) { onOpen(m.url) } }
                }
            } else {
                val days = kept.visits.filter { fits(it.title, it.url) }.byDay(today, java.time.ZoneId.systemDefault())
                if (days.isEmpty()) item { quiet(if (!kept.keepHistory) "History is turned off in Browser settings." else if (words.isBlank()) "Pages you open are listed here." else "Nothing found") }
                days.forEach { (day, list) ->
                    item { com.porch.app.ui.components.SheetHeading(day) }
                    items(list) { v -> PageRow(v.title, siteOf(v.url, true) + "  ·  " + com.porch.app.ui.apps.PrayerTimes.clock(java.time.Instant.ofEpochMilli(v.at).atZone(java.time.ZoneId.systemDefault()).toLocalTime()), null, letter = Mark(v.url, siteOf(v.url, true)),
                        trailing = { IconButton(onClick = { onChange { k -> k.copy(visits = k.visits - v) } }) { Icon(PorchIcons.Close, "Forget this page", Modifier.size(18.dp)) } }) { onOpen(v.url) } }
                }
            }
        }
    }
    edit?.let { m -> MarkSheet(m, kept.marks.map { it.folder }.filter { it.isNotEmpty() }.distinct().sorted(), { edit = null }, onSave = { n -> onChange { k -> k.copy(marks = k.marks.map { if (it == m) n else it }) } }, onRemove = { onChange { k -> k.copy(marks = k.marks - m) } }) }
    if (clearing) ClearSheet({ clearing = false }, onChange, onForgetSites)
}

@Composable
private fun MarkSheet(m: Mark, folders: List<String>, onDismiss: () -> Unit, onSave: (Mark) -> Unit, onRemove: () -> Unit) = PorchSheet("Bookmark", siteOf(m.url, true), onDismiss = onDismiss) { close ->
    var name by remember { mutableStateOf(m.title) }
    var folder by remember { mutableStateOf(m.folder) }
    Column(Modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(name, { name = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        OutlinedTextField(folder, { folder = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Folder (optional)") }, singleLine = true)
        if (folders.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { folders.take(8).forEach { f ->
            Text(f, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { folder = f }.padding(horizontal = 14.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge) } }
        DialogConfirm({ close { onSave(m.copy(title = name.trim().ifEmpty { siteOf(m.url, true) }, folder = folder.trim())) } }, Modifier.fillMaxWidth()) { Text("Save") }
    }
    ItemRow("Remove bookmark", icon = PorchIcons.Trash, danger = true) { close(onRemove) }
}

@Composable
internal fun ClearSheet(onDismiss: () -> Unit, onChange: ((BrowserKept) -> BrowserKept) -> Unit, onForgetSites: () -> Unit) = PorchSheet("Clear history", "Bookmarks stay.", onDismiss = onDismiss) { close ->
    fun since(at: Long) = close { onChange { k -> k.copy(visits = k.visits.forgetSince(at)) }; AppState.toast("History cleared") }
    ItemRow("The last hour", icon = PorchIcons.Clock, arrow = false) { since(System.currentTimeMillis() - 3_600_000) }
    ItemRow("Today", icon = PorchIcons.Calendar, arrow = false) { since(java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    ItemRow("All history", icon = PorchIcons.History, arrow = false) { since(0) }
    ItemRow("All history, and what sites kept", "You'll be signed out of sites in this Browser, on all your phones", PorchIcons.Trash, danger = true) { close { onChange { it.copy(visits = emptyList()) }; onForgetSites(); AppState.toast("Everything cleared") } }
}

@Composable
internal fun BrowserSettingsPage(b: BrowserTabs, onBack: () -> Unit, onPhones: () -> Unit, onPasswords: () -> Unit) {
    var clearing by remember { mutableStateOf(false) }
    val change: ((BrowserKept) -> BrowserKept) -> Unit = { how -> b.store.change { how(it) }; b.window.tuneAll(); b.sync.push() }
    BrowserSettingsBody(b.store.kept, BrowserTabs.keepsApart, onBack, change, onAllow = { b.allow(it, false) }, onTabsKept = { yes -> change { it.copy(keepTabs = yes) }; b.remember() }, onClear = { clearing = true }, sync = b.sync.stage, passwords = b.vault.kept.logins.size, onPhones, onPasswords)
    if (clearing) ClearSheet({ clearing = false }, change, { b.forgetSites() })
}

@Composable
internal fun BrowserSettingsBody(k: BrowserKept, apart: Boolean, onBack: () -> Unit, change: ((BrowserKept) -> BrowserKept) -> Unit, onAllow: (String) -> Unit, onTabsKept: (Boolean) -> Unit, onClear: () -> Unit, sync: SyncStage = SyncStage.Off, passwords: Int = 0, onPhones: () -> Unit = {}, onPasswords: () -> Unit = {}) {
    var sites by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { Text("Browser settings", fontWeight = FontWeight.Bold) })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.lg).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(Space.lg)) {
            SettingsCard("You") {
                if (sync != SyncStage.Closed) ItemRow("The same on all your phones", when (sync) { SyncStage.On -> "On: sign-ins, passwords, bookmarks, history and tabs"; SyncStage.Elsewhere -> "On another phone. Bring it here"; else -> "Sign in once, be signed in everywhere" }, PorchIcons.Computer, onClick = onPhones)
                ItemRow("Saved passwords", icon = PorchIcons.Lock, value = if (passwords == 0) null else "$passwords", onClick = onPasswords)
            }
            SettingsCard("Ads and data", "The list of ad sites is on your phone. Ads that a site serves itself, like the ones in YouTube videos, can't be stopped this way.") {
                ToggleRow("Stop ads and trackers", k.block, "Pages load faster and use less data", PorchIcons.ShieldCheck) { on -> change { it.copy(block = on) } }
                if (k.allowed.isNotEmpty()) ItemRow("Sites where ads are let through", icon = PorchIcons.Globe, value = "${k.allowed.size}") { sites = true }
                ToggleRow("Save data", k.saveData, "Pictures come only when you ask", PorchIcons.Photo) { on -> change { it.copy(saveData = on) } }
            }
            SettingsCard("Pages") {
                PickRow("Search with", PorchIcons.Search, SearchEngine.entries.map { Pick(it.name, it.label) }, SearchEngine.of(k.engine).name) { e -> change { it.copy(engine = e) } }
                PickRow("Size of the words", PorchIcons.Text, listOf(85, 100, 115, 130, 150, 180).map { Pick("$it", if (it == 100) "100% (usual)" else "$it%") }, "${k.textSize}") { s -> change { it.copy(textSize = s.toInt()) } }
                ToggleRow("Dark pages", k.dark, "When Porch is dark, pages are too", PorchIcons.Moon) { on -> change { it.copy(dark = on) } }
                ToggleRow("Open links from Porch here", k.porchLinks, "Links in posts and chats open in this Browser", PorchIcons.Link) { on -> change { it.copy(porchLinks = on) } }
            }
            SettingsCard("Privacy", (if (sync == SyncStage.On) "What goes to your other phones is locked on this one first. Porch can't read it." else "History, bookmarks and settings stay on this phone.") + if (apart) "" else " On this phone all your Porch profiles share the same sign-ins on sites, until Android System WebView is updated.") {
                ToggleRow("Keep history", k.keepHistory, icon = PorchIcons.History) { on -> change { it.copy(keepHistory = on) } }
                ToggleRow("Keep my tabs", k.keepTabs, "They are there again next time", PorchIcons.Layers) { on -> onTabsKept(on) }
                ItemRow("Clear history", icon = PorchIcons.Trash, onClick = onClear)
            }
        }
    }
    if (sites) PorchSheet("Ads are let through on", "Tap a site to stop ads there again.", onDismiss = { sites = false }) { _ -> k.allowed.forEach { s -> ItemRow(s.removePrefix("www."), icon = PorchIcons.Close, arrow = false) { onAllow(s) } } }
}
