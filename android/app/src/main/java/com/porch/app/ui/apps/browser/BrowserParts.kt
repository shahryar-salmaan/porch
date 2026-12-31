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

/** What the address bar says. [site] is always the real site of the page, never the page's own words. */
internal data class BarLook(val site: String = "", val secure: Boolean = false, val loading: Boolean = false, val progress: Int = 100, val private: Boolean = false, val blocking: Boolean = true, val stopped: Int = 0)

internal val PrivateInk = Color(0xFF8E7CF0)

@Composable
internal fun AddressBar(
    look: BarLook, typing: Boolean, full: String, onType: () -> Unit, onStopTyping: () -> Unit, onGo: (String) -> Unit, onReload: () -> Unit, onShield: () -> Unit,
    suggest: (String) -> List<Mark>, engine: String,
) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    if (typing) return Typing(full, onStopTyping, onGo, suggest, engine)
    Column {
        Row(Modifier.fillMaxWidth().padding(start = Space.md, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(if (look.private) Modifier.border(1.5.dp, PrivateInk, CircleShape) else Modifier)
                    .clickable(onClickLabel = "Search or type an address", onClick = onType).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (look.private) PorchIcons.Hide else if (look.secure) PorchIcons.Lock else if (look.site.isEmpty()) PorchIcons.Search else PorchIcons.Globe,
                    if (look.private) "Private tab" else if (look.secure) "Secure connection" else null, Modifier.size(18.dp), tint = if (look.private) PrivateInk else soft)
                // a long address is cut at the front: the end of a site's name says whose it is
                Text(if (look.site.isEmpty()) "Search or type an address" else look.site.removePrefix("www."), Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 1,
                    overflow = if (look.site.isEmpty()) TextOverflow.Ellipsis else TextOverflow.StartEllipsis, color = if (look.site.isEmpty()) soft else MaterialTheme.colorScheme.onSurface)
                if (look.site.isNotEmpty()) IconButton(onClick = onReload) { Icon(if (look.loading) PorchIcons.Close else PorchIcons.Refresh, if (look.loading) "Stop" else "Load again", Modifier.size(20.dp), tint = soft) }
            }
            if (look.site.isNotEmpty()) Row(Modifier.padding(start = 4.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onShield).heightIn(min = 46.dp).padding(horizontal = 10.dp)
                .semantics(mergeDescendants = true) { contentDescription = if (look.blocking) "${look.stopped} ads and trackers stopped" else "Ads are let through here" }, verticalAlignment = Alignment.CenterVertically) {
                Icon(if (look.blocking) PorchIcons.ShieldCheck else PorchIcons.Shield, null, Modifier.size(22.dp), tint = if (look.blocking) MaterialTheme.colorScheme.primary else soft)
                if (look.blocking && look.stopped > 0) Text(if (look.stopped > 999) "999+" else "${look.stopped}", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge)
            } else Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (look.loading && look.site.isNotEmpty()) Box(Modifier.fillMaxWidth(look.progress.coerceIn(8, 100) / 100f).height(2.dp).background(if (look.private) PrivateInk else MaterialTheme.colorScheme.primary))
        }
    }
}

/** The address bar while someone types: their own pages that fit stand under it. Nothing typed is sent anywhere before Go. */
@Composable
private fun Typing(full: String, onStop: () -> Unit, onGo: (String) -> Unit, suggest: (String) -> List<Mark>, engine: String) {
    var words by remember { mutableStateOf(TextFieldValue(full, TextRange(0, full.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val typed = words.text.trim()
    val fits = remember(typed) { if (typed == full) emptyList() else suggest(typed) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = Space.md, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onStop) { Icon(PorchIcons.Back, "Back to the page") }
            Row(Modifier.weight(1f).height(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    BasicTextField(words, { words = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Address" }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions { onGo(words.text) })
                    if (words.text.isEmpty()) Text("Search or type an address", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                if (words.text.isNotEmpty()) IconButton(onClick = { words = TextFieldValue("") }) { Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp)) } else Spacer(Modifier.width(16.dp))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (typed.isNotEmpty() && typed != full) {
                val address = webAddress(typed)
                PageRow(address?.let { siteOf(it) } ?: typed, if (address != null) "Open" else "Search with $engine", if (address != null) PorchIcons.Globe else PorchIcons.Search) { onGo(typed) }
            }
            fits.forEach { m -> PageRow(m.title, siteOf(m.url, true), null, letter = m) { onGo(m.url) } }
        }
    }
}

/** A page in a list: its letter (or a sign), its name and its site. */
@Composable
internal fun PageRow(title: String, text: String, icon: ImageVector?, letter: Mark? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = Space.lg, end = Space.sm, top = 8.dp, bottom = 8.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (letter != null) SiteLetter(letter, 38) else Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { Icon(icon ?: PorchIcons.Globe, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    trailing?.invoke()
}

private val LetterInks = listOf(0xFF2F80ED, 0xFFE5484D, 0xFF1FA35B, 0xFF8E4EC6, 0xFFF2711C, 0xFF0E8C8C, 0xFFE0457B, 0xFF4C5BD4).map { Color(it) }

/** A site's first letter in its own colour: its real picture would have to be asked for on the internet. */
@Composable
internal fun SiteLetter(m: Mark, size: Int) {
    val site = siteOf(m.url, true)
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32f).dp)).background(LetterInks[Math.floorMod(site.hashCode(), LetterInks.size)]), contentAlignment = Alignment.Center) {
        Text((m.title.ifBlank { site }.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), color = Color.White, fontWeight = FontWeight.Bold, style = if (size > 44) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun FindBar(found: Pair<Int, Int>?, onFind: (String) -> Unit, onNext: (Boolean) -> Unit, onClose: () -> Unit) {
    var words by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).height(46.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close") }
        Box(Modifier.weight(1f)) {
            BasicTextField(words, { words = it; onFind(it) }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Find on this page" }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { onNext(true) })
            if (words.isEmpty()) Text("Find on this page", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (words.isNotEmpty() && found != null) Text(if (found.second == 0) "None" else "${found.first} of ${found.second}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = { onNext(false) }) { Icon(PorchIcons.Up, "The one before") }
        IconButton(onClick = { onNext(true) }) { Icon(PorchIcons.Down, "The next one") }
    }
}

@Composable
internal fun BottomBar(canBack: Boolean, canForward: Boolean, tabs: Int, private: Boolean, onBack: () -> Unit, onForward: () -> Unit, onSearch: () -> Unit, onTabs: () -> Unit, onMenu: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Column {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(MaterialTheme.colorScheme.outlineVariant))
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = Space.sm), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, enabled = canBack) { Icon(PorchIcons.Left, "Page before", Modifier.size(24.dp)) }
            IconButton(onClick = onForward, enabled = canForward) { Icon(PorchIcons.Right, "Next page", Modifier.size(24.dp)) }
            IconButton(onClick = onSearch) { Icon(PorchIcons.Search, "Search", Modifier.size(24.dp)) }
            IconButton(onClick = onTabs) {
                Box(Modifier.size(24.dp).border(2.dp, if (private) PrivateInk else ink, RoundedCornerShape(7.dp)).semantics { contentDescription = if (tabs == 1) "1 tab" else "$tabs tabs" }, contentAlignment = Alignment.Center) {
                    Text(if (tabs > 99) "∞" else "$tabs", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (private) PrivateInk else ink)
                }
            }
            IconButton(onClick = onMenu) { Icon(PorchIcons.More, "Browser menu", Modifier.size(24.dp)) }
        }
    }
}

/** A new tab: your bookmarks, the pages you open often, and what the shield has done. */
@Composable
internal fun StartPage(private: Boolean, kept: BrowserKept, onOpen: (String) -> Unit, onLibrary: () -> Unit, onRemove: (Mark) -> Unit, sync: SyncStage = SyncStage.On, onSync: () -> Unit = {}, now: Long = System.currentTimeMillis()) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    var taking by remember { mutableStateOf<Mark?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.lg)) {
        if (private) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(PrivateInk.copy(alpha = 0.14f)).padding(Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(PorchIcons.Hide, null, Modifier.size(22.dp), tint = PrivateInk); Text("Private tab", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            Text("Pages you open here aren't kept in your history, and what sites keep on your phone is thrown away when you close the last private tab. Your internet company, and the sites themselves, can still see your visit. Files you download stay.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        if (!private && sync == SyncStage.Elsewhere) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onSync).padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Computer, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Bring your Browser here", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Signed in on your other phone? Be signed in here too.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        val marks = kept.marks.filter { it.folder.isEmpty() }.take(12)
        val often = remember(kept.visits, kept.marks) { if (private) emptyList() else oftenOpened(kept.visits, kept.marks, now) }
        if (marks.isNotEmpty() || often.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            (marks + often).chunked(4).forEach { four -> Row {
                four.forEach { m -> Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).combinedClickable(onClickLabel = "Open", onLongClickLabel = if (m in kept.marks) "Remove" else null, onLongClick = if (m in kept.marks) ({ taking = m }) else null) { onOpen(m.url) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    SiteLetter(m, 52)
                    Text(m.title.ifBlank { siteOf(m.url, true) }, Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                } }
                repeat(4 - four.size) { Spacer(Modifier.weight(1f)) }
            } }
        }
        val last = if (private) emptyList() else kept.visits.distinctBy { it.url }.take(3)
        if (last.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = 6.dp)) {
            last.forEach { v -> PageRow(v.title, siteOf(v.url, true), null, letter = Mark(v.url, siteOf(v.url, true))) { onOpen(v.url) } }
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(onClick = onLibrary).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Bookmark, null, Modifier.size(22.dp), tint = soft)
            Text("Bookmarks and history", Modifier.weight(1f).padding(horizontal = 14.dp)); Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = soft)
        }
        if (kept.block) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.ShieldCheck, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(if (kept.stopped == 0L) "Ads and trackers are stopped" else "${java.text.NumberFormat.getIntegerInstance(java.util.Locale.ENGLISH).format(kept.stopped)} ads and trackers stopped", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = soft)
        }
    }
    taking?.let { m -> PorchSheet(m.title, siteOf(m.url, true), onDismiss = { taking = null }) { close -> com.porch.app.ui.settings.ItemRow("Remove bookmark", icon = PorchIcons.Trash, danger = true) { close { onRemove(m) } } } }
}

/** Why there is no page, in plain words, and what to do. Drawn by Porch, so a page can't pretend to be it. */
@Composable
internal fun TroublePage(what: Trouble, site: String, onAgain: () -> Unit, onAnyway: () -> Unit, onOther: () -> Unit, onLeave: () -> Unit) {
    val (title, text) = when (what) {
        Trouble.Offline -> "You're offline" to "Check your Wi-Fi or mobile data, then try again."
        Trouble.NotFound -> "This site can't be found" to "Check the address for a typing mistake: $site"
        Trouble.NoAnswer -> "The site doesn't answer" to "$site may be busy or down. Try again in a moment."
        Trouble.Unsafe -> "This connection isn't safe" to "$site can't prove that it is really $site. Someone could be reading along, so Porch didn't open it."
        Trouble.NotSecure -> "No secure connection" to "$site doesn't offer a secure connection, and Porch opens only secure pages."
        Trouble.Dangerous -> "Dangerous page" to "Google Safe Browsing warns that $site may try to trick you or harm your phone. Porch didn't open it."
        Trouble.Ad -> "An ad was stopped" to "This link goes to $site, which is known for ads or tracking."
        Trouble.Stopped -> "The page stopped" to "It may have needed more memory than your phone has free."
    }
    val danger = what == Trouble.Unsafe || what == Trouble.Dangerous
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(if (danger) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(if (danger) PorchIcons.Alert else if (what == Trouble.Ad) PorchIcons.ShieldCheck else if (what == Trouble.Offline) PorchIcons.CloudOff else PorchIcons.Globe, null, Modifier.size(32.dp), tint = if (danger) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface)
        }
        Text(title, Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 8.dp, bottom = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        val again = what in setOf(Trouble.Offline, Trouble.NotFound, Trouble.NoAnswer, Trouble.Stopped)
        com.porch.app.ui.components.DialogConfirm(onClick = if (again) onAgain else onLeave, Modifier.fillMaxWidth()) { Text(if (again) "Try again" else "Go back") }
        Spacer(Modifier.height(10.dp))
        if (what == Trouble.Ad) com.porch.app.ui.components.DialogCancel(onClick = onAnyway, Modifier.fillMaxWidth()) { Text("Open it anyway") }
        if (what == Trouble.NotSecure) com.porch.app.ui.components.DialogCancel(onClick = onOther, Modifier.fillMaxWidth()) { Text("Open in another browser") }
    }
}

/** An article without everything around it. Only words: Porch draws them itself. */
@Composable
internal fun ReadingPage(a: Article, site: String, size: Int, onClose: () -> Unit) {
    val big = size / 100f
    fun androidx.compose.ui.text.TextStyle.by(n: Float) = copy(fontSize = fontSize * n, lineHeight = lineHeight * n)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$site  ·  ${a.minutes} min", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close reading view") }
        }
        androidx.compose.foundation.text.selection.SelectionContainer { androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.xl, end = Space.xl, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text(a.title, style = MaterialTheme.typography.headlineSmall.by(big), fontWeight = FontWeight.Bold) }
            if (a.by.isNotBlank()) item { Text(a.by.take(120), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(a.parts.size) { i -> val p = a.parts[i]
                val body = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * 1.08f * big, lineHeight = it.fontSize * 1.75f * big) }
                when (p.kind) {
                    "h" -> Text(p.text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium.by(big * 1.1f), fontWeight = FontWeight.Bold)
                    "q" -> Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) { Box(Modifier.width(3.dp).heightIn(min = 20.dp).fillMaxSize().background(MaterialTheme.colorScheme.primary)); Text(p.text, Modifier.padding(start = 14.dp), style = body) }
                    "l" -> Row { Text("•", Modifier.width(18.dp), style = body); Text(p.text, style = body) }
                    else -> Text(p.text, style = body)
                }
            }
        } }
    }
}

/** Save data is on: say so on the page, and let the pictures come with a tap. */
@Composable
internal fun BoxScope.PicturesPill(onShow: () -> Unit) = Row(
    Modifier.align(Alignment.BottomCenter).padding(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.inverseSurface).clickable(role = Role.Button, onClick = onShow).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(PorchIcons.Photo, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.inverseOnSurface)
    Text("Saving data · Show pictures", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge)
}
