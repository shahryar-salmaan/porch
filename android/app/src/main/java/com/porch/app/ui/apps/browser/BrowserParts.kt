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
internal data class BarLook(val site: String = "", val secure: Boolean = false, val loading: Boolean = false, val progress: Int = 100, val private: Boolean = false)

internal val PrivateInk = Color(0xFF8E7CF0)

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

/** A site's own little picture when it was opened here before; until then its first letter in its own colour. */
@Composable
internal fun SiteLetter(m: Mark, size: Int, round: Boolean = false) {
    val site = siteOf(m.url, true)
    val icons = LocalSiteIcons.current
    LaunchedEffect(icons, site) { icons?.look(site) }
    val icon = icons?.shown(site)
    val shape = if (round) CircleShape else RoundedCornerShape((size * 0.32f).dp)
    Box(Modifier.size(size.dp).clip(shape).background(if (icon != null) Color.White else LetterInks[Math.floorMod(site.hashCode(), LetterInks.size)]), contentAlignment = Alignment.Center) {
        if (icon != null) androidx.compose.foundation.Image(icon, null, Modifier.size((size * 0.62f).dp).clip(RoundedCornerShape((size * 0.12f).dp)), contentScale = ContentScale.Fit)
        else Text((m.title.ifBlank { site }.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), color = Color.White, fontWeight = FontWeight.Bold,
            style = if (size > 44) MaterialTheme.typography.titleLarge else if (size < 30) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium)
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
internal fun ReadingPage(a: Article, site: String, size: Int, listen: Boolean = false, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var voice by remember(a) { mutableStateOf<ReadAloud?>(null) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    fun start() { voice = voice ?: ReadAloud(context, toSay(a)); voice?.play() }
    LaunchedEffect(a) { if (listen) start() }
    androidx.compose.runtime.DisposableEffect(a) { onDispose { voice?.close() } }
    val first = if (a.by.isNotBlank()) 2 else 1
    val at = voice?.part
    LaunchedEffect(at) { if (at != null) runCatching { list.animateScrollToItem(if (at < 0) 0 else first + at) } }
    fun said(part: Int) = if (voice != null && at == part) Modifier.background(PrivateInk.copy(alpha = 0.22f), RoundedCornerShape(8.dp)) else Modifier
    val big = size / 100f
    fun androidx.compose.ui.text.TextStyle.by(n: Float) = copy(fontSize = fontSize * n, lineHeight = lineHeight * n)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(start = Space.xl, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$site  ·  ${a.minutes} min", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (voice == null) IconButton(onClick = ::start) { Icon(PorchIcons.Headphones, "Read aloud") }
            IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close reading view") }
        }
        androidx.compose.foundation.text.selection.SelectionContainer(Modifier.weight(1f)) { androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = Space.xl, end = Space.xl, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text(a.title, said(-1), style = MaterialTheme.typography.headlineSmall.by(big), fontWeight = FontWeight.Bold) }
            if (a.by.isNotBlank()) item { Text(a.by.take(120), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(a.parts.size) { i -> val p = a.parts[i]
                val body = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * 1.08f * big, lineHeight = it.fontSize * 1.75f * big) }
                when (p.kind) {
                    "h" -> Text(p.text, said(i).padding(top = 8.dp), style = MaterialTheme.typography.titleMedium.by(big * 1.1f), fontWeight = FontWeight.Bold)
                    "q" -> Row(said(i).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) { Box(Modifier.width(3.dp).heightIn(min = 20.dp).fillMaxSize().background(MaterialTheme.colorScheme.primary)); Text(p.text, Modifier.padding(start = 14.dp), style = body) }
                    "l" -> Row(said(i)) { Text("•", Modifier.width(18.dp), style = body); Text(p.text, style = body) }
                    else -> Text(p.text, said(i), style = body)
                }
            }
        } }
        voice?.let { v -> ListenBar(v.playing, v.speed, onPlay = { if (v.playing) v.pause() else v.play() }, onSkip = v::skip, onSpeed = v::faster) }
    }
}

@Composable
internal fun ListenBar(playing: Boolean, speed: Float, onPlay: () -> Unit, onSkip: (Int) -> Unit, onSpeed: () -> Unit) = Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = Space.lg, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Spacer(Modifier.width(56.dp))
    IconButton(onClick = { onSkip(-1) }) { Icon(PorchIcons.Left, "The part before") }
    Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = onPlay), contentAlignment = Alignment.Center) { Icon(if (playing) PorchIcons.Pause else PorchIcons.Play, if (playing) "Pause" else "Go on reading", tint = MaterialTheme.colorScheme.onPrimary) }
    IconButton(onClick = { onSkip(1) }) { Icon(PorchIcons.Right, "The next part") }
    Box(Modifier.width(56.dp).height(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Change the speed", onClick = onSpeed), contentAlignment = Alignment.Center) { Text("${if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()}×", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
}

/** Save data is on: say so on the page, and let the pictures come with a tap. */
@Composable
internal fun BoxScope.PicturesPill(above: androidx.compose.ui.unit.Dp, onShow: () -> Unit) = Row(
    Modifier.align(Alignment.BottomCenter).padding(bottom = above).padding(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.inverseSurface).clickable(role = Role.Button, onClick = onShow).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(PorchIcons.Photo, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.inverseOnSurface)
    Text("Saving data · Show pictures", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge)
}

/** A page wanted to open another one by itself. It goes again on its own; "Open" is for the time it was wanted after all. */
@Composable
internal fun BoxScope.StoppedPill(window: Boolean, site: String, above: androidx.compose.ui.unit.Dp, onOpen: () -> Unit, onGone: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(window, site) { kotlinx.coroutines.delay(7000); onGone() }
    androidx.compose.material3.Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = above).padding(14.dp), CircleShape, com.porch.app.ui.apps.floatColor, MaterialTheme.colorScheme.onSurface, border = com.porch.app.ui.apps.floatEdge, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.ShieldCheck, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f, fill = false).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
                Text(if (window) "Pop-up stopped" else "Another site was stopped", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Text(site, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            androidx.compose.material3.TextButton(onOpen, Modifier.padding(horizontal = 4.dp)) { Text("Open", fontWeight = FontWeight.Bold) }
        }
    }
}
