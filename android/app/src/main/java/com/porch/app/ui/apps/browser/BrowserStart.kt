package com.porch.app.ui.apps.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate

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
        // the box stands on the keyboard, near the thumb: what fits best is right above it
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState(), reverseScrolling = true).padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
            if (typed.isEmpty() || typed == full) {
                if (lately.isNotEmpty()) Group { lately.reversed().forEachIndexed { i, p ->
                    if (i > 0) Hair()
                    LineRow(p.words, PorchIcons.History, letter = p.url?.let { Mark(it, siteOf(it, true)) }, onFill = { fill(p.url ?: p.words) }) { onGo(p.url ?: p.words) }
                } }
                if (copied != null) Group { LineRow("Text you copied", PorchIcons.Paste) { copied()?.trim()?.lineSequence()?.firstOrNull()?.take(2000)?.let(::fill) } }
            } else Group {
                val address = webAddress(typed)
                fits.reversed().forEach { m -> LineRow(m.title, PorchIcons.Globe, siteOf(m.url, true), Mark(m.url, siteOf(m.url, true)), onFill = { fill(m.url) }) { onGo(m.url) }; Hair() }
                LineRow(address?.let { siteOf(it) } ?: typed, if (address != null) PorchIcons.Globe else PorchIcons.Search, if (address != null) "Open" else "Search with $engine") { onGo(typed) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).height(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 2.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onStop) { Icon(PorchIcons.Back, "Back to the page", Modifier.size(22.dp)) }
            Box(Modifier.weight(1f).padding(start = 2.dp)) {
                BasicTextField(words, { words = it }, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Address" }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions { onGo(words.text) })
                if (words.text.isEmpty()) Text("Search $engine or type an address", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (words.text.isNotEmpty()) IconButton(onClick = { words = TextFieldValue("") }) { Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp)) }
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

/** "Good morning", by the hour. */
internal fun greeting(hour: Int) = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

/** A new tab: the page you were at, and the ones you open often. Searching is in the bar at the bottom. */
@Composable
internal fun StartPage(private: Boolean, kept: BrowserKept, onOpen: (String) -> Unit, onLibrary: () -> Unit, onRemove: (Mark) -> Unit, onPrivate: (() -> Unit)? = null, goOn: GoOn? = null, onGoOn: () -> Unit = {}, sync: SyncStage = SyncStage.On, onSync: () -> Unit = {}, now: Long = System.currentTimeMillis(), onDone: () -> Unit = {}, onNotOften: (String) -> Unit = {}, hour: Int = java.time.LocalTime.now().hour, onKeepAway: () -> Unit = {}) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val card = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
    var taking by remember { mutableStateOf<Mark?>(null) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (private) Column(Modifier.padding(top = 20.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(PrivateInk.copy(alpha = 0.14f)).padding(20.dp)) {
            Icon(PorchIcons.Hide, null, Modifier.size(34.dp), tint = PrivateInk)
            Text("Private tab", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Pages you open here aren't kept in your history, and what sites keep on your phone is thrown away when you close the last private tab. Your internet company, and the sites themselves, can still see your visit. Files you download stay.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        } else Text(greeting(hour), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        if (!private && sync == SyncStage.Elsewhere) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onSync).padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Phone, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Bring your Browser here", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Signed in on your other phone? Be signed in here too.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        if (goOn != null) Row(card.clickable(onClickLabel = "Open", onClick = onGoOn).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (goOn.picture != null) Image(goOn.picture.asImageBitmap(), null, Modifier.size(width = 100.dp, height = 92.dp).clip(RoundedCornerShape(17.dp)), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            else SiteLetter(Mark(goOn.url, siteOf(goOn.url, true)), 54)
            Column(Modifier.weight(1f).padding(start = 15.dp)) {
                Text("Continue", style = MaterialTheme.typography.labelLarge, color = soft)
                Text(goOn.title.ifBlank { siteOf(goOn.url, true) }, Modifier.padding(vertical = 2.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(siteOf(goOn.url, true), style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDone, Modifier.align(Alignment.Top).offset(x = 6.dp, y = (-6).dp).size(44.dp)) { Icon(PorchIcons.Close, "Take this away", Modifier.size(19.dp), tint = soft) }
        }
        val marks = kept.marks.filter { it.folder.isEmpty() }.take(12)
        val often = remember(kept.visits, kept.marks, kept.notOften) { if (private) emptyList() else oftenOpened(kept.visits, kept.marks, now).filter { siteOf(it.url, true) !in kept.notOften } }
        if (marks.isNotEmpty() || often.isNotEmpty()) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (marks + often).chunked(4).forEach { four -> Row {
                four.forEach { m -> Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).combinedClickable(onClickLabel = "Open", onLongClickLabel = "Remove", onLongClick = { taking = m }) { onOpen(m.url) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    SiteLetter(m, 54)
                    Text(m.title.ifBlank { siteOf(m.url, true) }, Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.labelMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                } }
                repeat(4 - four.size) { Spacer(Modifier.weight(1f)) }
            } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip(PorchIcons.Bookmark, if (!private && onPrivate != null) "Bookmarks" else "Bookmarks and history", onLibrary)
            if (!private && onPrivate != null) Chip(PorchIcons.Hide, "Private tab", onPrivate)
        }
        // last on the page: it comes a moment later, when the server has answered, and nothing may jump for it
        if (!private && sync == SyncStage.Off && !kept.keepAway) KeepCard(onSync, onKeepAway)
        if (kept.block) Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.ShieldCheck, null, Modifier.size(17.dp), tint = soft)
            Text(if (kept.stopped == 0L) "Ads and trackers are stopped" else "${java.text.NumberFormat.getIntegerInstance(java.util.Locale.ENGLISH).format(kept.stopped)} ads and trackers stopped", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = soft)
        }
    }
    taking?.let { m -> PorchSheet(m.title, siteOf(m.url, true), onDismiss = { taking = null }) { close -> if (m in kept.marks) com.porch.app.ui.settings.ItemRow("Remove bookmark", icon = PorchIcons.Trash, danger = true) { close { onRemove(m) } }
        else com.porch.app.ui.settings.ItemRow("Don't show this site here", icon = PorchIcons.Close) { close { onNotOften(siteOf(m.url, true)) } } } }
}

/** Offers to keep sign-ins for every phone, until it is on or taken away. */
@Composable
private fun KeepCard(onOpen: () -> Unit, onAway: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onOpen).padding(start = Space.lg, top = 10.dp, bottom = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(PorchIcons.Lock, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text("Keep your sign-ins", fontWeight = FontWeight.Bold)
        Text("New phone, or cleared Porch? One password brings them back.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    IconButton(onClick = onAway, Modifier.size(44.dp)) { Icon(PorchIcons.Close, "Don't offer this here", Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Once, back on the start page after somebody signed in to a site: that is when it is worth something. Never in the middle of signing in. */
@Composable
internal fun KeepSheet(onYes: () -> Unit, onDismiss: () -> Unit) = PorchSheet("Keep your sign-ins?", "You signed in to a site. One Browser password brings your sign-ins to your other phones, and back after clearing Porch. Everything is locked on your phone first: nobody at Porch can read it.", onDismiss = onDismiss) { close ->
    Row(Modifier.padding(start = Space.xl, end = Space.xl, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        com.porch.app.ui.components.DialogCancel({ close {} }, Modifier.weight(1f)) { Text("Not now") }
        com.porch.app.ui.components.DialogConfirm({ close(onYes) }, Modifier.weight(1f)) { Text("Choose a password") }
    }
}

@Composable
private fun RowScope.Chip(icon: ImageVector, words: String, onClick: () -> Unit) = Row(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onClick), Arrangement.Center, Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(20.dp)); Text(words, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
}
