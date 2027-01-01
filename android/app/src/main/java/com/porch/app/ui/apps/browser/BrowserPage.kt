package com.porch.app.ui.apps.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.Connectivity
import com.porch.app.ui.PendingLink
import com.porch.app.ui.porchWebLink
import java.io.ByteArrayInputStream

/** A question for the person, drawn by Porch. */
internal sealed interface Ask {
    data class App(val going: Going.App, val site: String) : Ask
    data class Download(val url: String, val name: String, val size: Long, val kind: String, val agent: String, val cookies: String?, val from: String) : Ask
    data class Save(val login: Login) : Ask
    /** A long press on a link or a picture. */
    data class Held(val link: String?, val picture: String?) : Ask
}

/** A picture with a link: its address isn't told at once. */
private const val ANY = "*"

/**
 * Makes the pages and guards them. Every page is untrusted: it gets no bridge into Porch, no files, no camera,
 * microphone or location, only secure connections, and another app opens only after the person says yes.
 */
internal class BrowserWindow(app: Context, private val b: BrowserTabs) {
    /** The activity while the Browser is on screen, the app itself otherwise. */
    var context: Context = app
    var ask by mutableStateOf<Ask?>(null)
    /** A video over the whole screen. */
    var film by mutableStateOf<View?>(null); private set
    private var filmOver: WebChromeClient.CustomViewCallback? = null
    var chooseFiles: ((WebChromeClient.FileChooserParams, ValueCallback<Array<Uri>>) -> Unit)? = null
    var foundAt by mutableStateOf<Pair<Int, Int>?>(null)

    /** A page that was stopped from opening by itself: [popup] a window held back, or null when [tab] itself was to go to [url]. */
    class Stopped(val tab: Tab, val popup: Tab?, val url: String)
    var stopped by mutableStateOf<Stopped?>(null); private set
    /** "Open": the person wants it after all. */
    fun openStopped() {
        val s = stopped ?: return; stopped = null
        if (s.popup == null) { s.tab.poppedAt = 0; go(s.tab, s.url) } else { b.adopt(s.popup); go(s.popup, s.url) }
    }
    fun forgetStopped() { stopped?.popup?.let(::drop); stopped = null }
    private val later = Handler(Looper.getMainLooper())
    /** Never at once: this is asked from inside the page that goes. */
    private fun drop(t: Tab) { t.held = false; later.post { if (t !in b.tabs) t.web?.let { w -> t.web = null; b.destroy(w) } } }
    private fun guards(tab: Tab) = b.store.kept.popups && tab.site !in b.allowed

    /** Where a held window goes is known now. True: it doesn't open. */
    private fun holdsBack(t: Tab, url: String): Boolean {
        val from = t.opener ?: return false
        if (!url.startsWith("http", true)) return false
        return when (popupFate(url, siteOf(from.url), t.poppedLink, t.poppedLink == ANY, b.block && AdBlocker.knows(url), again = t.poppedAt < 0)) {
            Popup.Show -> { b.adopt(t); false }
            Popup.Stop -> { from.count.incrementAndGet(); from.stopped++; drop(t); true }
            Popup.Ask -> { t.held = false; forgetStopped(); stopped = Stopped(from, t, url); true }
        }
    }

    /** What the tools are doing (BrowserTools.kt). */
    val tools = ToolState()

    /** The bar at the bottom: whole, or a small label while someone reads on (BrowserBar.kt). */
    val bar = BarMove()

    fun leaveFilm() { film = null; filmOver?.onCustomViewHidden(); filmOver = null }

    @SuppressLint("SetJavaScriptEnabled")
    fun make(tab: Tab): WebView? {
        val web = runCatching { WebView(BrowserTabs.wrap(context, b.dark)) }.getOrElse {
            AppState.toast("Your phone's web part (Android System WebView) is missing or being updated. Please try again."); return null
        }
        // first of all, before anything is loaded: whose cookies these are. A private tab without a place of its own would not be private.
        val own = runCatching { b.webProfile(tab)?.let { WebViewCompat.setProfile(web, it); true } ?: false }.getOrDefault(false)
        if (tab.private && !own) { web.destroy(); AppState.toast("Private tabs don't work on this phone yet."); return null }
        web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION") allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION") allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = true
            useWideViewPort = true; loadWithOverviewMode = true
            setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
        }
        runCatching { (if (own) WebViewCompat.getProfile(web).cookieManager else android.webkit.CookieManager.getInstance()).setAcceptThirdPartyCookies(web, false) }
        tune(tab, web)
        forms(tab, web)
        web.webViewClient = Guard(tab)
        web.webChromeClient = Chrome(tab)
        web.setDownloadListener { url, agent, disposition, mime, size -> download(tab, url, agent, disposition, mime, size) }
        web.setFindListener { n, all, _ -> foundAt = (if (all == 0) 0 else n + 1) to all }
        web.setOnLongClickListener { held(web) }
        val dp = context.resources.displayMetrics.density
        web.setOnScrollChangeListener { _, _, y, _, old -> if (tab === b.now) {
            @Suppress("DEPRECATION") val left = web.contentHeight * web.scale - web.height - y
            bar.moved(old / dp, y / dp, left / dp, android.os.SystemClock.uptimeMillis())
        } }
        tab.web = web
        return web
    }

    /** A sign-in to offer: the page's site, and what is saved for it. */
    var offer by mutableStateOf<String?>(null)
    private val waiting = java.util.WeakHashMap<WebView, MutableMap<String, androidx.webkit.ScriptHandler>>()

    /** Hears of sign-in forms, and gives pages back what they wrote down on another phone. Only the page itself is heard, never a frame inside it. */
    private fun forms(tab: Tab, web: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        WebViewCompat.addWebMessageListener(web, "porchForms", setOf("*")) { _, m, from, mainPage, _ ->
            val site = siteOf(from.toString())
            if (!mainPage || from.scheme != "https" || site.isEmpty() || site != siteOf(web.url)) return@addWebMessageListener
            val o = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(m.data.orEmpty().take(2000)) as kotlinx.serialization.json.JsonObject }.getOrNull() ?: return@addWebMessageListener
            fun part(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            val at = loginSite("https://$site")
            when (part("t")) {
                "box" -> if (tab === b.now && b.vault.kept.logins.any { it.site == at }) offer = at
                "sent" -> { offer = null
                    if (!tab.private) { b.sync.signing("https://$site"); if (!b.store.kept.signedIn) b.store.change { it.copy(signedIn = true) }
                        if (tab === b.now && ask == null && worthSaving(b.vault.kept.logins, b.vault.kept.never, at, part("n"), part("p"))) ask = Ask.Save(Login(at, part("n").trim(), part("p"), System.currentTimeMillis())) } }
            }
        }
        WebViewCompat.addDocumentStartJavaScript(web, FORMS_SCRIPT, setOf("*"))
        if (!tab.private) locals(web)
    }
    private fun locals(web: WebView) = b.sync.locals.forEach { (host, kept) -> val mine = waiting.getOrPut(web) { mutableMapOf() }
        if (host !in mine) runCatching { mine[host] = WebViewCompat.addDocumentStartJavaScript(web, localBack(host, kept), setOf("https://$host")) } }
    /** Another phone's news came while pages are in memory. */
    fun newsForPages() { if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) b.tabs.filter { !it.private }.forEach { t -> t.web?.let(::locals) } }

    fun fill(tab: Tab, l: Login) {
        val web = tab.web ?: return
        val site = siteOf(web.url)
        if (loginSite("https://$site") == l.site) web.evaluateJavascript(fillScript(site, l), null)
        offer = null
    }

    /** The person's settings, on a page that is there already too. */
    fun tune(tab: Tab, web: WebView) {
        val k = b.store.kept
        web.settings.textZoom = k.textSize
        web.settings.blockNetworkImage = k.saveData && !tab.pictures
        val usual = WebSettings.getDefaultUserAgent(context)
        web.settings.userAgentString = tab.agent.name(usual)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) WebSettingsCompat.setAlgorithmicDarkeningAllowed(web.settings, k.dark)
        web.setBackgroundColor(if (b.dark && k.dark) 0xFF1B1B1D.toInt() else -1)
    }
    fun showAs(tab: Tab, a: ShowAs) { if (tab.agent == a) return; tab.agent = a; tab.web?.let { tune(tab, it); it.reload() } }
    fun tuneAll() { b.block = b.store.kept.block; b.tabs.forEach { t -> t.web?.let { tune(t, it) } } }

    fun reload(tab: Tab) {
        val trouble = tab.trouble; tab.trouble = null
        val web = tab.web
        if (web == null) { if (trouble != null && tab.troubleAt.isNotEmpty()) b.open(tab, tab.troubleAt) else b.wake(tab) }
        else if (trouble != null && tab.troubleAt.isNotEmpty()) b.open(tab, tab.troubleAt) else web.reload()
    }

    fun download(tab: Tab, url: String, agent: String?, disposition: String?, mime: String?, size: Long) {
        // a tab a link opened only for a download is empty: it goes again
        val from = tab.site
        tab.coming = null
        if (!url.startsWith("https://", true)) { AppState.toast("This file can't be downloaded here. You can open the page in another browser."); return }
        ask = Ask.Download(url, safeFileName(URLUtil.guessFileName(url, disposition, mime)), size, mime.orEmpty(), agent.orEmpty(), tab.web?.let { BrowserTabs.cookies(it, url) }, from)
        if (tab.url.isEmpty() && tab.opener != null) b.close(tab, undo = false)
    }

    private fun held(web: WebView): Boolean {
        val hit = web.hitTestResult
        val what = hit.extra
        when (hit.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> ask = Ask.Held(what?.takeIf { it.startsWith("http") } ?: return false, null)
            WebView.HitTestResult.IMAGE_TYPE -> ask = Ask.Held(null, what ?: return false)
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> web.requestFocusNodeHref(Handler(Looper.getMainLooper()) { m ->
                ask = Ask.Held(m.data.getString("url")?.takeIf { it.startsWith("http") }, what ?: m.data.getString("src")); true }.obtainMessage())
            else -> return false   // words: Android's own way of choosing them
        }
        return true
    }

    /** What happened when a page wanted to go somewhere. True: Porch took care of it. */
    private fun goes(tab: Tab, url: String, mainPage: Boolean, touched: Boolean, redirect: Boolean): Boolean {
        val to = going(url, context.packageName)
        if (mainPage && tab.held && to !is Going.App && to != Going.Never && holdsBack(tab, (to as? Going.Instead)?.url ?: url)) return true
        if (!mainPage) return to != Going.Here && to !is Going.Instead   // a frame inside a page never opens another app
        when (to) {
            Going.Never -> return true
            is Going.App -> {
                // only after a tap: a page can't open other apps by itself, or ask again and again
                if (touched && ask == null) ask = Ask.App(to, tab.site) else to.otherwise?.let { b.open(tab, it) }
                if (tab.held) drop(tab)
                else if (tab.url.isEmpty()) { tab.coming = null; if (tab.opener != null) b.close(tab, undo = false) }
                return true
            }
            is Going.Instead -> {
                if (stuck(tab, to.url)) return true
                go(tab, to.url); return true
            }
            Going.Here -> {
                if (touched && !redirect) porchWebLink(url, BuildConfig.SITE_URL)?.let { PendingLink.open(context, Uri.parse(it.appUri())); return true }
                if (!redirect && guards(tab) && turnsIntoAd(url, siteOf(tab.url), tab.poppedLink, android.os.SystemClock.uptimeMillis() - tab.poppedAt)) {
                    if (stopped?.tab !== tab) stopped = Stopped(tab, null, url)   // the window it opened is asked about already
                    return true
                }
                if (isAd(tab, url)) { trouble(tab, Trouble.Ad, url); return true }
                val clean = withoutTracking(url)
                if (clean != url && touched && !redirect) { go(tab, clean); return true }
                tab.coming = url; tab.lastMain = url
                return false
            }
        }
    }
    private fun go(tab: Tab, url: String) { tab.coming = url; tab.lastMain = url; tab.trouble = null; tab.web?.loadUrl(url) }

    /** A site that sends its secure address back to the insecure one would go round for ever. */
    private fun stuck(tab: Tab, url: String): Boolean {
        if (tab.upgraded == url) tab.upgrades++ else { tab.upgraded = url; tab.upgrades = 1 }
        if (tab.upgrades <= 2) return false
        trouble(tab, Trouble.NotSecure, url); return true
    }
    private fun isAd(tab: Tab, url: String) = b.block && tab.letThrough != siteOf(url) && tab.site !in b.allowed && siteOf(url) !in b.allowed && AdBlocker.knows(url)
    private fun trouble(tab: Tab, what: Trouble, url: String) { tab.trouble = what; tab.troubleAt = url; tab.coming = null; tab.progress = 100 }

    private inner class Guard(private val tab: Tab) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean = goes(tab, r.url.toString(), r.isForMainFrame, r.hasGesture(), r.isRedirect)

        // On another thread, for everything a page loads: quick, and nothing here touches the screen.
        override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? {
            val url = r.url.toString()
            if (r.isForMainFrame) { tab.site = siteOf(url); tab.lastMain = url; tab.count.set(0); if (!tab.private) b.sync.touch(url); tab.ask(Asked(url, AskedKind.Page, false), fresh = true); return null }
            val stop = b.block && tab.site !in b.allowed && AdBlocker.stops(url, tab.site)
            if (!url.startsWith("data:")) tab.ask(Asked(url, kindOf(url, r.requestHeaders?.get("Accept"), r.requestHeaders?.containsKey("Range") == true), stop))
            if (!stop) return null
            tab.count.incrementAndGet()
            if (tab.telling.compareAndSet(false, true)) Handler(Looper.getMainLooper()).postDelayed({
                tab.telling.set(false)
                val n = tab.count.get(); val more = if (n >= tab.stopped) n - tab.stopped else n
                tab.stopped = n
                if (more > 0) b.store.change { it.copy(stopped = it.stopped + more) }
            }, 400)
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }

        override fun onPageStarted(view: WebView, url: String, icon: Bitmap?) {
            if (tab.held && holdsBack(tab, url)) { view.stopLoading(); return }   // some first pages aren't asked about before
            if (tab.trouble != null && url != tab.troubleAt) tab.trouble = null
            tab.stopped = 0; tab.dialogs = 0; tab.progress = 5
            if (tab === b.now) offer = null
        }
        // The page has really come: from now on its address is the one shown.
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (!url.startsWith("https://", true)) return
            if (siteOf(url) != siteOf(tab.url)) { tab.title = siteOf(url, true); tab.pictures = false; view.settings.blockNetworkImage = b.store.kept.saveData }
            tab.url = url; tab.coming = null; tab.site = siteOf(url)
            tab.canBack = view.canGoBack(); tab.canForward = view.canGoForward()
            hideAgain(view, url)
            // a moment later, when its title is known; pages that only passed by aren't written down
            view.postDelayed({ if (tab.url == url && tab.trouble == null) { note(url); b.remember() } }, 1500)
        }
        private fun hideAgain(view: WebView, url: String) { b.store.kept.hidden[siteOf(url)]?.let { view.evaluateJavascript(hiddenScript(it), null) } }
        private fun note(url: String) { if (!tab.private && b.store.kept.keepHistory) b.store.change { it.copy(visits = it.visits.visited(url, tab.title, System.currentTimeMillis())) } }

        override fun onPageFinished(view: WebView, url: String) {
            tab.progress = 100; tab.canBack = view.canGoBack(); tab.canForward = view.canGoForward()
            if (tab.coming == url) tab.coming = null
            hideAgain(view, url)
            val host = siteOf(url)
            if (tab.private || host.isEmpty() || tab.trouble != null) return
            b.sync.touch(url)
            // given back once: from now on the page looks after it itself
            waiting[view]?.remove(host)?.let { runCatching { it.remove() } }; b.sync.localPut(host)
            view.evaluateJavascript(LOCAL_SCRIPT) { a -> runCatching {
                val j = kotlinx.serialization.json.Json
                val words = kotlinx.serialization.serializer<Map<String, String>>()
                if (siteOf(view.url) == host && a != null && a.length < 200_000) b.sync.wrote(host, j.decodeFromString(words, j.decodeFromString(kotlinx.serialization.serializer<String>(), a)))
            } }
        }

        override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) {
            if (!r.isForMainFrame || e.description?.contains("ERR_ABORTED") == true) return
            trouble(tab, when {
                !Connectivity.online.value -> Trouble.Offline
                e.errorCode == ERROR_HOST_LOOKUP -> Trouble.NotFound
                e.errorCode == ERROR_FAILED_SSL_HANDSHAKE || e.description?.contains("CLEARTEXT") == true -> Trouble.NotSecure
                e.errorCode == ERROR_UNSAFE_RESOURCE -> Trouble.Dangerous
                else -> Trouble.NoAnswer
            }, r.url.toString())
        }
        // Never "go on anyway": someone could be reading along.
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, e: SslError) {
            handler.cancel()
            if (siteOf(e.url) == siteOf(tab.lastMain)) trouble(tab, Trouble.Unsafe, tab.lastMain)
        }
        // (Android asks this from 8.1 on; before, it warns with its own page)
        @androidx.annotation.RequiresApi(27)
        override fun onSafeBrowsingHit(view: WebView, r: WebResourceRequest, threat: Int, callback: SafeBrowsingResponse) {
            callback.backToSafety(false)
            if (r.isForMainFrame) trouble(tab, Trouble.Dangerous, r.url.toString())
        }
        // The page used too much memory or crashed. Without this Android would close Porch with it.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (film != null) leaveFilm()
            b.tabs.filter { it.web === view }.forEach { t -> t.web = null; t.kept = null; trouble(t, Trouble.Stopped, t.url.ifEmpty { t.lastMain }) }
            b.destroy(view)
            return true
        }
    }

    private inner class Chrome(private val tab: Tab) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, now: Int) { tab.progress = now }
        override fun onReceivedTitle(view: WebView, title: String?) { if (!title.isNullOrBlank() && tab.trouble == null) tab.title = title.trim().take(200) }

        override fun onReceivedIcon(view: WebView, icon: android.graphics.Bitmap?) { if (icon != null && !tab.private && tab.trouble == null && siteOf(view.url) == siteOf(tab.url)) b.store.icons.keep(siteOf(tab.url, true), icon) }

        // A page wants a new window: only after a tap, and then it is a tab like any other, with its real address on top.
        override fun onCreateWindow(view: WebView, dialog: Boolean, touched: Boolean, result: Message): Boolean {
            if (!touched || b.tabs.size >= BrowserTabs.MOST_TABS) return false
            val hold = guards(tab)
            val now = android.os.SystemClock.uptimeMillis()
            val fresh = if (hold) Tab(tab.private, opener = tab) else b.add(tab.private, opener = tab)
            val web = make(fresh) ?: run { b.close(fresh, undo = false); return false }
            if (hold) {
                val hit = view.hitTestResult
                fresh.held = true
                fresh.poppedLink = when (hit.type) { WebView.HitTestResult.SRC_ANCHOR_TYPE -> hit.extra; WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> ANY; else -> null }
                fresh.poppedAt = if (tab.poppedAt > 0 && now - tab.poppedAt < 700) -1 else 0   // -1: the second from one tap
                tab.poppedLink = fresh.poppedLink; tab.poppedAt = now
                later.postDelayed({ if (fresh.held) drop(fresh) }, 15_000)   // opened empty and never used
            }
            (result.obj as WebView.WebViewTransport).webView = web
            result.sendToTarget()
            return true
        }
        override fun onCloseWindow(view: WebView) { if (tab.held) drop(tab) else if (tab.opener != null) b.close(tab, undo = false) }

        override fun onShowFileChooser(view: WebView, answer: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            val choose = chooseFiles ?: return false
            choose(params, answer); return true
        }
        override fun onShowCustomView(view: View, over: CustomViewCallback) { if (film != null) { over.onCustomViewHidden(); return }; film = view; filmOver = over }
        override fun onHideCustomView() { film = null; filmOver = null }

        override fun onPermissionRequest(r: PermissionRequest) { r.deny(); AppState.toast("Pages can't use your camera or microphone in Porch.") }
        override fun onGeolocationPermissionsShowPrompt(origin: String, answer: GeolocationPermissions.Callback) = answer.invoke(origin, false, false)

        // A few messages from a page are fine; one that goes on and on can't keep anyone there.
        private fun enough(r: JsResult) = (tab !== b.now || ++tab.dialogs > 3).also { if (it) r.cancel() }
        override fun onJsAlert(view: WebView, url: String, message: String, r: JsResult) = enough(r)
        override fun onJsConfirm(view: WebView, url: String, message: String, r: JsResult) = enough(r)
        override fun onJsPrompt(view: WebView, url: String, message: String, start: String?, r: JsPromptResult) = enough(r)
        override fun onJsBeforeUnload(view: WebView, url: String, message: String, r: JsResult): Boolean { r.confirm(); return true }
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }
}

/** The same browser, as it would call itself on a computer. */
internal fun desktopName(usual: String): String =
    usual.replaceFirst(Regex("\\([^)]*\\)"), "(X11; Linux x86_64)").replace(" Mobile ", " ").replace(Regex(" Version/[0-9.]+"), "")

/**
 * Reads the words of an article out of a page, for the reading view. It runs in the page, so what comes back is as
 * untrusted as the page itself: only words are taken from it, never anything that runs.
 */
internal const val READ_SCRIPT = """(function(){try{
var skip=/comment|footer|navbar|menu|share|social|related|promo|advert|sidebar|cookie|newsletter|subscribe|breadcrumb/i;
function words(e){return (e.innerText||'').replace(/\s+/g,' ').trim();}
function off(e,top){for(var n=e;n&&n!==top;n=n.parentElement){var t=n.tagName;if(t==='NAV'||t==='FOOTER'||t==='ASIDE'||t==='FORM'||t==='FIGURE'||skip.test((n.id||'')+' '+(typeof n.className==='string'?n.className:'')))return true;}return false;}
var best=null,most=0,score=new Map();
document.querySelectorAll('p').forEach(function(p){var n=words(p).length;if(n<50)return;var a=p.parentElement,i=0;while(a&&i<3){var s=(score.get(a)||0)+n/(i+1);score.set(a,s);if(s>most){most=s;best=a;}a=a.parentElement;i++;}});
if(!best)return JSON.stringify({});
var parts=[],size=0;
best.querySelectorAll('h2,h3,h4,p,blockquote,li').forEach(function(e){if(size>400000||e.tagName==='P'&&e.closest('blockquote,li')||off(e,best))return;var t=words(e);if(!t)return;var k=e.tagName==='P'?'p':e.tagName==='LI'?'l':e.tagName==='BLOCKQUOTE'?'q':'h';size+=t.length;parts.push({kind:k,text:t});});
var h=document.querySelector('h1'),by=document.querySelector('meta[name="author"]');
return JSON.stringify({title:(h&&words(h))||document.title||'',by:(by&&by.content)||'',parts:parts});
}catch(e){return JSON.stringify({});}})()"""

internal fun readArticle(answer: String?): Article? {
    if (answer == null || answer.length > 3_000_000) return null
    val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    return runCatching { json.decodeFromString(Article.serializer(), json.decodeFromString(kotlinx.serialization.serializer<String>(), answer)) }.getOrNull()?.takeIf { it.worthIt }
}
