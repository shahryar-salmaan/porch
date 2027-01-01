package com.porch.app.ui.apps.browser

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.porch.app.data.AppState
import com.porch.app.data.ViewAs
import com.porch.app.ui.components.HideChatHeads
import com.porch.app.ui.components.ShareInto
import com.porch.app.ui.components.fromOutside
import com.porch.app.ui.components.noteFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private fun Context.activity(): Activity? { var at: Context? = this; while (at is ContextWrapper) { if (at is Activity) return at; at = at.baseContext }; return null }

/** Pages over the Browser itself. */
internal enum class Over { None, Tabs, Library, History, Settings, Phones, Passwords, Source, Log, Files, Saved }

/** The Browser: an address bar that searches, tabs, and pages without ads and trackers. */
@Composable
fun BrowserScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    if (ViewAs.on) { LaunchedEffect(Unit) { AppState.toast("The Browser isn't part of this view."); onBack() }; return }
    val context = LocalContext.current
    val activity = remember(context) { context.activity() }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val b = remember(me.id) { BrowserTabs.of(context, me.id) }
    val w = b.window
    val store = b.store
    val tab = b.now
    var typing by remember { mutableStateOf(false) }
    var over by rememberSaveable { mutableStateOf(Over.None) }
    var finding by remember { mutableStateOf(false) }
    var article by remember { mutableStateOf<Article?>(null) }
    var aloud by remember { mutableStateOf(false) }
    val tools = w.tools
    val wentBack = remember { booleanArrayOf(false) }
    var menu by remember { mutableStateOf(false) }
    var shield by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    DisposableEffect(b) {
        val seat = Any(); b.seat = seat
        b.onScreen = true; b.dark = dark; w.context = activity ?: context; BrowserMini.gone()
        b.tabs.forEach { t -> t.web?.let { BrowserTabs.move(it, w.context, dark) } }
        onDispose {
            if (b.seat !== seat) return@onDispose   // another window shows them already
            w.chooseFiles = null
            // turned on its side: this same screen comes back in a moment
            if (activity?.isChangingConfigurations != true) { b.shoot(b.now); w.leaveFilm(); tools.end(); w.ask = null; w.offer = null; b.onScreen = false; b.sync.push(300); BrowserMini.left(b, wentBack[0]) }
            w.context = context.applicationContext
            b.tabs.forEach { t -> t.web?.let { (it.parent as? ViewGroup)?.removeView(it); it.onPause(); BrowserTabs.move(it, w.context, dark) } }
        }
    }
    // the list of ad sites first: the first page is without ads too. And what your other phones signed in to, but a slow
    // connection never keeps anyone waiting for long.
    LaunchedEffect(b) {
        withContext(Dispatchers.IO) { AdBlocker.load(context.applicationContext) }
        val news = scope.launch { b.sync.fetch(); w.newsForPages() }
        if (b.sync.stage == SyncStage.On) withTimeoutOrNull(4000) { news.join() }
        ready = true
    }
    LaunchedEffect(ready, tab, over) { if (ready && over == Over.None) { b.wake(tab); tab.web?.onResume() }; finding = false; article = null }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { b.onScreen = true; if (ready) { b.wake(b.now); b.now.web?.onResume(); scope.launch { b.sync.fetch(); w.newsForPages() } } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { b.tabs.forEach { it.web?.onPause() }; b.remember(); b.sync.push(300) }

    // a page asks for a file: Android's own picker, and only what other apps lend (never a file of Porch's own)
    var waiting by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val got = WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)
            ?: r.data?.clipData?.let { c -> Array(c.itemCount) { c.getItemAt(it).uri } }
        waiting?.onReceiveValue(got?.filterNotNull()?.filter { fromOutside(it.scheme, it.authority, context.packageName) }?.takeIf { it.isNotEmpty() }?.toTypedArray())
        waiting = null
    }
    DisposableEffect(b) {
        w.chooseFiles = { params, answer ->
            waiting?.onReceiveValue(null); waiting = answer
            val many = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
            val kinds = params.acceptTypes.orEmpty().flatMap { it.split(',') }.map { it.trim() }.filter { '/' in it }
            runCatching { pick.launch(Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(kinds.singleOrNull() ?: "*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many).apply { if (kinds.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, kinds.toTypedArray()) }) }
                .onFailure { waiting = null; answer.onReceiveValue(null); AppState.toast("No app on this phone can choose a file.") }
        }
        onDispose { waiting?.onReceiveValue(null) }
    }

    // private pages don't show in the phone's list of recent apps, and can't be photographed by accident
    if (tab.private) DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    fun go(typed: String) { typing = false; toAddress(typed, SearchEngine.of(store.kept.engine), tongueOf(java.util.Locale.getDefault()))?.let { b.open(tab, it) } }
    // bookmarks, settings and saved passwords go to the other phones soon after they change
    LaunchedEffect(store.kept.marks, b.vault.kept.logins, store.kept.engine, store.kept.block, store.kept.allowed) { if (ready) b.sync.push() }
    fun leavePage() {
        val trouble = tab.trouble
        when {
            trouble != null -> {
                tab.trouble = null
                val under = tab.web != null && (trouble == Trouble.Ad || trouble == Trouble.NotSecure && tab.url.isNotEmpty())
                if (!under) { if (tab.web?.canGoBack() == true) tab.web?.goBack() else if (tab.opener != null) b.close(tab, undo = false) else b.home(tab) }
            }
            else -> when (backStep(tab.web?.canGoBack() == true, tab.opener != null && tab.opener in b.tabs, tab.empty, tab.fromPorch)) {
                BackStep.PageBefore -> tab.web?.goBack()
                BackStep.OpenerTab -> b.close(tab, undo = false)
                BackStep.Start -> { w.offer = null; b.home(tab) }
                BackStep.Leave -> { tab.fromPorch = false; wentBack[0] = true; onBack() }
            }
        }
    }
    BackHandler {
        when {
            w.film != null -> w.leaveFilm()
            over == Over.Saved && tools.open != null -> tools.open = null
            over != Over.None -> over = Over.None
            tools.picking -> { tools.picking = false; tools.picked = null; tab.web?.evaluateJavascript(PICK_END, null) }
            tools.full -> tools.full = false
            typing -> typing = false
            article != null -> article = null
            finding -> { finding = false; tab.web?.clearMatches() }
            else -> leavePage()
        }
    }

    fun tool(t: Tool) = useTool(t, b, tab, me.id, context, activity, onOver = { over = it }, onFind = { finding = true }, onShield = { shield = true }, onRead = { a, listen -> aloud = listen; article = a })
    val acts = PanelActs(
        back = ::leavePage, forward = { if (tab.ahead != null) b.goOn(tab) else tab.web?.goForward() }, home = { w.offer = null; b.home(tab) }, shield = { shield = true },
        stopAds = { yes -> b.allow(siteOf(tab.url), !yes) }, reload = { tab.web?.reload() }, shareOut = { shareOut(context, withoutTracking(tab.url)) },
        mark = { store.change { k -> if (k.marks.any { it.url == tab.url }) k.copy(marks = k.marks.filter { it.url != tab.url }) else k.copy(marks = k.marks + Mark(tab.url, tab.title.ifBlank { siteOf(tab.url, true) })) }
            AppState.toast(if (store.kept.marks.any { it.url == tab.url }) "Bookmarked" else "Bookmark removed") },
        tool = ::tool, choose = { list -> store.change { it.copy(menu = list.map { t -> t.name }) } },
        newTab = { b.add(false) }, newPrivate = { b.add(true) }, marks = { over = Over.Library }, history = { over = Over.History },
        downloads = { runCatching { context.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)) }.onFailure { AppState.toast("Your downloads are in the phone's Files app.") } },
        settings = { over = Over.Settings },
    )

    // the small label only over a page being read; everything else, and every other page, starts with the whole bar
    val reading = hasPage(tab) && tab.coming == null && article == null && !tools.picking && w.offer == null
    LaunchedEffect(tab, siteOf(tab.url), reading) { w.bar.full() }
    val place = barPlace(w.bar.small && reading)
    val barless = typing || finding || tools.full
    val room = if (!barless && place.stands) BAR_ROOM else 0.dp

    androidx.compose.runtime.CompositionLocalProvider(LocalSiteIcons provides store.icons) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            if (tools.full && w.film == null) WholeScreen(activity, tab) { tools.full = false }
            Box(Modifier.weight(1f)) { Column(Modifier.fillMaxSize().padding(bottom = room)) { Box(Modifier.weight(1f)) {
                if (ready) PageView(tab, behind = menu)
                val trouble = tab.trouble
                when {
                    trouble != null -> TroublePage(trouble, siteOf(tab.troubleAt), onAgain = { w.reload(tab) }, onAnyway = { tab.letThrough = siteOf(tab.troubleAt); b.open(tab, tab.troubleAt) },
                        onOther = { openElsewhere(context, tab.troubleAt) }, onLeave = ::leavePage)
                    tab.empty -> StartPage(tab.private, store.kept, onOpen = { if (isGoogle(it)) go(it) else b.open(tab, it) }, onLibrary = { over = Over.Library }, onRemove = { m -> store.change { it.copy(marks = it.marks - m) }; b.sync.push() },
                        onPrivate = if (BrowserTabs.keepsApart) ({ b.add(true) }) else null, goOn = tab.ahead ?: store.kept.visits.firstOrNull()?.takeIf { !tab.private && it.at > store.kept.doneAt }?.let { GoOn(it.title, it.url) },
                        onGoOn = { if (tab.ahead != null) b.goOn(tab) else store.kept.visits.firstOrNull()?.let { b.open(tab, it.url) } }, sync = b.sync.stage, onSync = { over = Over.Phones },
                        onDone = { takenAway(b, tab) }, onNotOften = { site -> store.change { it.copy(notOften = (it.notOften + site).distinct()) } }, onKeepAway = { store.change { it.copy(keepAway = true) } })
                }
                article?.let { ReadingPage(it, siteOf(tab.url, true), store.kept.textSize, aloud) { article = null } }
                if (tools.picking && hasPage(tab)) PickToHide(b, tab)
                if (store.kept.saveData && !tab.pictures && !tab.empty && trouble == null && article == null)
                    PicturesPill(if (place.stands) 0.dp else 40.dp) { tab.pictures = true; tab.web?.let { w.tune(tab, it) } }
            }
            w.offer?.let { site -> if (!typing && !finding && !tools.picking && trouble(tab)) FillBar(b.vault.kept.logins.filter { it.site == site }, onPick = { w.fill(tab, it) }, onClose = { w.offer = null }) }
            }
                w.stopped?.takeIf { it.tab === tab && !barless }?.let { s -> StoppedPill(s.popup != null, siteOf(s.url, true), room, onOpen = w::openStopped, onGone = w::forgetStopped) }
                if (!barless) BrowserBottom(b, tab, place, onBack = ::leavePage, onSmall = onBack, onType = { typing = true }, onShield = { shield = true }, onScan = { tool(Tool.Scan) }, onTabs = { b.shoot(tab); over = Over.Tabs }, onAll = { menu = true })
                if (typing) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) {}) {
                    val clips = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager }
                    // whether something was copied can be seen without reading it
                    val has = remember { runCatching { clips?.primaryClipDescription?.hasMimeType("text/*") == true }.getOrDefault(false) }
                    Typing(tab.url, { typing = false }, ::go, { suggestions(it, store.kept.marks, if (tab.private) emptyList() else store.kept.visits) }, SearchEngine.of(store.kept.engine).label,
                        lately = if (tab.private) emptyList() else remember { lately(store.kept.visits) }, copied = if (has) ({ runCatching { clips?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull() }) else null)
                }
            }
            if (finding) FindBar(w.foundAt, onFind = { if (it.isEmpty()) { tab.web?.clearMatches(); w.foundAt = null } else tab.web?.findAllAsync(it) }, onNext = { tab.web?.findNext(it) }, onClose = { finding = false; tab.web?.clearMatches(); w.foundAt = null })
        }
        // over the page: the empty box keeps taps from reaching it
        if (over != Over.None) Box(Modifier.fillMaxSize().imePadding().pointerInput(Unit) {}) { when (over) {
            Over.Tabs -> TabsPage(b, onClose = { over = Over.None }, onNew = { private -> b.add(private); over = Over.None })
            Over.Library, Over.History -> LibraryPage(store, over == Over.History, onBack = { over = Over.None }, onOpen = { url -> over = Over.None; if (tab.empty) b.open(tab, url) else b.add(tab.private, url) }, onForgetSites = { b.forgetSites() })
            Over.Settings -> BrowserSettingsPage(b, onBack = { over = Over.None }, onPhones = { over = Over.Phones }, onPasswords = { over = Over.Passwords })
            Over.Phones -> PhonesPage(b.sync, { over = Over.None })
            Over.Passwords -> PasswordsPage(b.vault, { over = Over.None }, onChanged = { b.sync.push() })
            Over.Source, Over.Log, Over.Files, Over.Saved -> ToolPages(over, b, tab) { over = it }
            Over.None -> {}
        } }
        androidx.compose.runtime.CompositionLocalProvider(LocalSiteIcons provides store.icons) { BrowserPanel(menu, panelLook(b, tab), acts) { menu = false } }
        w.film?.let { film ->
            HideChatHeads()
            DisposableEffect(film) {
                val bars = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
                activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()); activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            AndroidView({ FrameLayout(it).apply { setBackgroundColor(android.graphics.Color.BLACK) } }, Modifier.fillMaxSize().background(Color.Black)) { box -> put(film, box) }
        }
    } }

    if (tab.empty && !tab.private && over == Over.None && !typing && !menu && w.ask == null && b.sync.stage == SyncStage.Off && store.kept.run { signedIn && !keepOffered })
        KeepSheet(onYes = { over = Over.Phones }) { store.change { it.copy(keepOffered = true) } }
    Sideways(activity, tools.sideways)
    ToolSheets(b, tab)
    if (shield) ShieldSheet(siteOf(tab.url), tab.coming == null, tab.stopped, store.kept, onDismiss = { shield = false },
        onSite = { yes -> b.allow(siteOf(tab.url), !yes); tab.web?.reload() })
    (w.ask as? Ask.Save)?.let { a -> SaveSheet(a.login, known = b.vault.kept.logins.any { it.site == a.login.site && it.name == a.login.name }, onDismiss = { if (w.ask === a) w.ask = null },
        onNever = { b.vault.change { it.copy(never = it.never - a.login.site + a.login.site) }; b.sync.push() },
        onSave = { l -> b.vault.change { v -> v.copy(logins = v.logins.filterNot { it.site == l.site && it.name == l.name } + l) }; b.sync.push(500); AppState.toast("Password saved") }) }
    w.ask?.takeIf { it !is Ask.Save }?.let { ask -> AskSheet(ask, onDismiss = { if (w.ask === ask) w.ask = null }, onTab = { url, private -> b.add(private, url, opener = tab, show = false); AppState.toast("Opened in a new tab", "Show") { b.tabs.firstOrNull { it.url == url || it.coming == url }?.let(b::choose) } },
        private = tab.private, onDownloadPicture = { url -> w.download(tab, url, tab.web?.settings?.userAgentString, null, "image/*", 0) }) }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.BrowserBottom(b: BrowserTabs, tab: Tab, place: BarPlace, onBack: () -> Unit, onSmall: () -> Unit, onType: () -> Unit, onShield: () -> Unit, onScan: () -> Unit, onTabs: () -> Unit, onAll: () -> Unit) {
    val loading = tab.progress < 100 || tab.coming != null
    BottomBar(BarLook(tab.coming?.let(::siteOf) ?: siteOf(tab.troubleAt.takeIf { tab.trouble != null } ?: tab.url), secure = tab.coming == null && tab.trouble == null && tab.url.isNotEmpty(), loading = loading, progress = tab.progress, private = tab.private),
        b.tabs.count { it.private == tab.private }, start = tab.empty, place, onSmall = onSmall, onLeave = onBack, onType = onType, onAbout = { if (trouble(tab)) onShield() },
        onReload = { if (loading) { tab.web?.stopLoading(); tab.coming = null; tab.progress = 100 } else b.window.reload(tab) }, onScan = onScan, onTabs = onTabs, onNew = { b.add(tab.private) }, onAll = onAll, onFull = { b.window.bar.full() })
}

private fun panelLook(b: BrowserTabs, tab: Tab) = PanelLook(page = hasPage(tab), title = tab.title, url = tab.url, secure = tab.coming == null, marked = b.store.kept.marks.any { it.url == tab.url }, back = !tab.empty, forward = tab.canForward || tab.ahead != null,
    stopped = tab.stopped, blocking = siteOf(tab.url) !in b.store.kept.allowed, blocker = b.store.kept.block, apart = BrowserTabs.keepsApart, private = tab.private, first = Tool.chosen(b.store.kept.menu), on = toolsOn(b, tab))

/** What each tool does. */
private fun useTool(t: Tool, b: BrowserTabs, tab: Tab, me: String, context: Context, activity: Activity?, onOver: (Over) -> Unit, onFind: () -> Unit, onShield: () -> Unit, onRead: (Article, Boolean) -> Unit) {
    val w = b.window; val s = w.tools
    val link = withoutTracking(tab.url)
    fun read(listen: Boolean) { tab.web?.evaluateJavascript(READ_SCRIPT) { a -> readArticle(a)?.let { onRead(it, listen) } ?: AppState.toast(if (listen) "There is no article on this page to read aloud." else "There is no article on this page to show.") } }
    when (t) {
        Tool.Share -> { ShareInto.words(link); if (activity is FloatingBrowserActivity) context.startActivity(Intent(context, com.porch.app.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }   // the people to send it to are in Porch itself
        Tool.Note -> noteFrom(me, (tab.title + "\n" + link).trim())
        Tool.Read -> read(false)
        Tool.Listen -> read(true)
        Tool.Find -> onFind()
        Tool.Translate -> s.sheet = ToolSheet.Translate
        Tool.Save -> tab.web?.let { web -> b.store.savePage(web, tab.url, tab.title) { ok -> if (ok) AppState.toast("Page saved", "Show") { s.open = null; onOver(Over.Saved) } else AppState.toast("This page couldn't be saved.") } }
        Tool.Saved -> { s.open = null; onOver(Over.Saved) }
        Tool.HomeScreen -> toHomeScreen(context, tab, b.store.icons)
        Tool.Print -> runCatching { val name = tab.title.ifBlank { "Page" }.take(60)
            (activity?.getSystemService(Context.PRINT_SERVICE) as android.print.PrintManager).print(name, tab.web!!.createPrintDocumentAdapter(name), null) }.onFailure { AppState.toast("This phone can't print.") }
        Tool.Other -> openElsewhere(context, tab.url)
        Tool.Text -> s.sheet = ToolSheet.Text
        Tool.Full -> s.full = true
        Tool.Sideways -> s.sideways = !s.sideways
        Tool.Pictures -> { val off = !b.store.kept.saveData; b.store.change { it.copy(saveData = off) }; b.tabs.forEach { it.pictures = false }; w.tuneAll(); if (hasPage(tab)) tab.web?.reload()
            AppState.toast(if (off) "Pictures stay away until you ask" else "Pictures are back") }
        Tool.Computer -> w.showAs(tab, if (tab.agent == ShowAs.Computer) ShowAs.Phone else ShowAs.Computer)
        Tool.Agent -> s.sheet = ToolSheet.Agent
        Tool.Hide -> { s.picked = null; s.picking = true }
        Tool.Shield -> onShield()
        Tool.Files -> onOver(Over.Files)
        Tool.Log -> onOver(Over.Log)
        Tool.Source -> tab.web?.evaluateJavascript("document.documentElement.outerHTML.slice(0,1500000)") { a -> answerText(a)?.let { s.source = it; onOver(Over.Source) } ?: AppState.toast("This page's source couldn't be read.") }
        Tool.Scan -> com.porch.app.ui.profile.QrCard.scan(context) { text -> val clean = text?.trim().orEmpty()
            if (webAddress(clean) != null && com.porch.app.ui.porchWebLink(clean, com.porch.app.BuildConfig.SITE_URL) == null) s.scanned = clean else com.porch.app.ui.profile.QrCard.found(context, text) }
        Tool.Clear -> s.sheet = ToolSheet.Clear
    }
}

private fun trouble(tab: Tab) = tab.trouble == null && !tab.empty

/** The page itself. The same page is moved here and away, never made again while it is in memory. */
@Composable
private fun PageView(tab: Tab, behind: Boolean) {
    val web = tab.web
    AndroidView({ FrameLayout(it) }, Modifier.fillMaxSize()) { box ->
        // the panel lies over it: a screen reader reads that, not the page
        box.importantForAccessibility = if (behind) android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (web == null) box.removeAllViews() else put(web, box) }
}
private fun put(view: android.view.View, box: FrameLayout) {
    if (view.parent === box) return
    box.removeAllViews()
    (view.parent as? ViewGroup)?.removeView(view)
    box.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
}

internal fun shareOut(context: Context, text: String) = runCatching {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }

/** In the phone's own browser. */
internal fun openElsewhere(context: Context, url: String) {
    if (webAddress(url) == null) return
    // asked for by a page nobody owns: otherwise a porch.bd link would come straight back to Porch
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).also { it.selector = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE) }) }
        .onFailure { AppState.toast("No other browser on this phone.") }
}

/** "Open links from Porch here": links in posts and chats then open in this Browser. Off until someone turns it on. */
internal object PorchLinks {
    private var show: (() -> Unit)? = null
    fun here(open: (() -> Unit)?) { show = open }
    /** From an icon on the phone's home screen: in a new tab of whoever uses Porch now. */
    fun fromHome(context: Context, url: String?) {
        val me = AppState.me ?: return
        if (!ViewAs.on) url?.let(::webAddress)?.let { BrowserTabs.of(context, me.id).add(false, it) }
    }
    /** True: the Browser opens it. */
    fun take(context: Context, url: String): Boolean {
        val go = show ?: return false
        val me = AppState.me ?: return false
        if (ViewAs.on || !url.startsWith("http", true) || com.porch.app.ui.porchWebLink(url, com.porch.app.BuildConfig.SITE_URL) != null || !BrowserStore.of(context, me.id).kept.porchLinks) return false
        val address = webAddress(url) ?: return false
        BrowserTabs.of(context, me.id).add(false, address).fromPorch = true
        go(); return true
    }
}
@Composable
fun LinksInBrowser(open: () -> Unit) = DisposableEffect(Unit) { PorchLinks.here(open); onDispose { PorchLinks.here(null) } }

/** Opens links the usual way, or in Porch's own Browser when the person chose that. */
class PorchUriHandler(private val context: Context, private val usual: androidx.compose.ui.platform.UriHandler) : androidx.compose.ui.platform.UriHandler {
    override fun openUri(uri: String) { if (!PorchLinks.take(context, uri)) usual.openUri(uri) }
}

/** "Continue" goes from the start page, and if the person wants, its page from the history too. */
private fun takenAway(b: BrowserTabs, tab: Tab) {
    val url = tab.ahead?.url ?: b.store.kept.visits.firstOrNull()?.url
    tab.ahead = null; tab.kept = null
    if (tab.private) return
    b.store.change { it.copy(doneAt = System.currentTimeMillis()) }
    if (url != null && b.store.kept.visits.any { it.url == url }) AppState.toast("Taken away", "Delete from history") { b.store.change { k -> k.copy(visits = k.visits.filter { it.url != url }) } }
}
