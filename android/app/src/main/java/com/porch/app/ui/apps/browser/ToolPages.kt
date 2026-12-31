package com.porch.app.ui.apps.browser

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.porch.app.data.AppState
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.delay

@Composable
private fun ToolPage(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
    TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }, actions = { actions() })
    content()
}
@Composable
private fun Nothing(words: String) = Text(words, Modifier.fillMaxWidth().padding(Space.xl), color = MaterialTheme.colorScheme.onSurfaceVariant)
@Composable
private fun SearchLine(words: String, hint: String, onWords: (String) -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 4.dp).height(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.weight(1f)) {
        BasicTextField(words, onWords, Modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
        if (words.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (words.isNotEmpty()) IconButton(onClick = { onWords("") }) { Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp)) }
}
private fun copy(c: Context, text: String) = runCatching { c.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Page", text)); AppState.toast("Copied") }

/** What the page is made of, as it stands now. */
@Composable
internal fun SourcePage(source: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val lines = remember(source) { sourceLines(source).withIndex().toList() }
    var words by remember { mutableStateOf("") }
    val shown = remember(lines, words) { if (words.isBlank()) lines else lines.filter { it.value.contains(words, true) } }
    // (Android's clipboard closes the app when it is given too much)
    ToolPage("Page source", onBack, { IconButton(onClick = { copy(context, source.take(150_000)) }) { Icon(PorchIcons.Copy, "Copy") } }) {
        SearchLine(words, "Search in the source") { words = it }
        SelectionContainer { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = Space.md, vertical = 8.dp)) { items(shown, key = { it.index }) { l -> Row {
            Text("${l.index + 1}", Modifier.widthIn(min = 40.dp).padding(end = 10.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.Text(l.value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
        } } } }
    }
}

/** A list that grows while the page loads. */
@Composable
private fun asked(tab: Tab): List<Asked> {
    var all by remember(tab) { mutableStateOf(tab.askedNow()) }
    LaunchedEffect(tab) { while (true) { delay(1000); val now = tab.askedNow(); if (now != all) all = now } }
    return all
}

@Composable
internal fun LogPage(tab: Tab, onBack: () -> Unit) = LogBody(asked(tab), onBack)
@Composable
internal fun LogBody(all: List<Asked>, onBack: () -> Unit) {
    val context = LocalContext.current
    var words by remember { mutableStateOf("") }
    val shown = if (words.isBlank()) all else all.filter { it.url.contains(words.trim(), true) }
    ToolPage("Network log", onBack) {
        Text("${all.size} things asked for, ${all.count { it.stopped }} stopped. Kept only while the page is open. Tap one to copy its address.", Modifier.padding(horizontal = Space.lg, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SearchLine(words, "Search in the log") { words = it }
        LazyColumn(Modifier.fillMaxSize()) { items(shown.asReversed()) { a ->
            PageRow(siteOf(a.url, true).ifEmpty { a.url.take(60) }, (if (a.stopped) "Stopped" else a.kind.label) + "  ·  " + a.url.substringAfter("//").substringAfter('/', "").take(200), if (a.stopped) PorchIcons.Block else iconOf(a.kind)) { copy(context, a.url) }
        } }
    }
}
private fun iconOf(k: AskedKind) = when (k) { AskedKind.Picture -> PorchIcons.Photo; AskedKind.Video -> PorchIcons.Video; AskedKind.Sound -> PorchIcons.Music; AskedKind.File, AskedKind.Page -> PorchIcons.Article; AskedKind.Script, AskedKind.Style -> PorchIcons.Code; AskedKind.Font -> PorchIcons.Text; AskedKind.Other -> PorchIcons.Activity }

@Composable
internal fun FilesPage(tab: Tab, onBack: () -> Unit, onSave: (String) -> Unit) = FilesBody(filesIn(asked(tab)), onBack, onSave)
@Composable
internal fun FilesBody(files: List<Asked>, onBack: () -> Unit, onSave: (String) -> Unit) = ToolPage("Files on this page", onBack) {
    Text("Tap one to download it. A video shows up after you play it. Some sites, like YouTube, send videos in pieces that can't be saved.", Modifier.padding(horizontal = Space.lg, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (files.isEmpty()) Nothing("Nothing to save has been found here yet.")
    LazyColumn(Modifier.fillMaxSize()) { items(files, key = { it.url }) { f ->
        PageRow(Uri.decode(f.url.substringBefore('?').substringAfterLast('/')).take(120).ifBlank { f.kind.label }, f.kind.label + "  ·  " + siteOf(f.url, true), iconOf(f.kind)) { onSave(f.url) }
    } }
}

@Composable
internal fun SavedBody(pages: List<SavedPage>, onBack: () -> Unit, onOpen: (SavedPage) -> Unit, onDelete: (SavedPage) -> Unit) = ToolPage("Saved pages", onBack) {
    if (pages.isEmpty()) Nothing("Save a page with \"Save page\" and read it here without internet. Saved pages stay on this phone.")
    LazyColumn(Modifier.fillMaxSize()) { items(pages, key = { it.id }) { p ->
        PageRow(p.title.ifBlank { siteOf(p.url, true) }, siteOf(p.url, true) + "  ·  " + sizeWords(p.size), null, Mark(p.url, siteOf(p.url, true)), trailing = { IconButton(onClick = { onDelete(p) }) { Icon(PorchIcons.Trash, "Delete ${p.title}", Modifier.size(20.dp)) } }) { onOpen(p) }
    } }
}

/**
 * A saved page. The only place where a page is read from a file, and it is held tight for it: no scripts, no internet,
 * and no file but its own. Its links open in a tab like any other.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SavedPageView(p: SavedPage, file: File, size: Int, onBack: () -> Unit, onLink: (String) -> Unit) = ToolPage(p.title.ifBlank { siteOf(p.url, true) }, onBack, { IconButton(onClick = { onLink(p.url) }) { Icon(PorchIcons.Globe, "Open the page itself") } }) {
    AndroidView({ c ->
        runCatching { WebView(c) as android.view.View }.getOrElse { android.view.View(c) }.also { v -> (v as? WebView)?.apply {
            settings.apply { javaScriptEnabled = false; allowFileAccess = true; allowContentAccess = false; blockNetworkLoads = true; useWideViewPort = true; loadWithOverviewMode = true; setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false; textZoom = size }
            val own = Uri.fromFile(file)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean { if (r.hasGesture()) webAddress(r.url.toString())?.let(onLink); return true }
                override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? =
                    if (r.url.scheme.equals("file", true) && r.url.path != own.path) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null
            }
            loadUrl(own.toString())
        } }
    }, Modifier.fillMaxSize(), onRelease = { (it as? WebView)?.destroy() })
}

/** The tools that take the whole screen. */
@Composable
internal fun ToolPages(over: Over, b: BrowserTabs, tab: Tab, onOver: (Over) -> Unit) {
    val s = b.window.tools
    val back = { onOver(Over.None) }
    val open: (String) -> Unit = { url -> onOver(Over.None); if (tab.empty) b.open(tab, url) else b.add(tab.private, url) }
    when (over) {
        Over.Source -> SourcePage(s.source, back)
        Over.Log -> LogPage(tab, back)
        Over.Files -> FilesPage(tab, back) { url -> b.window.download(tab, url, tab.web?.settings?.userAgentString, null, null, 0) }
        Over.Saved -> { val p = s.open
            if (p == null) SavedBody(b.store.kept.saved, back, { s.open = it }, { b.store.forgetPage(it) }) else SavedPageView(p, b.store.pageFile(p.id), b.store.kept.textSize, { s.open = null }, open) }
        else -> {}
    }
}
