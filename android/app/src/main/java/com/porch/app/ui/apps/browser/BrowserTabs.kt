package com.porch.app.ui.apps.browser

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.MutableContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.porch.app.data.SlowPhone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Why a page isn't there: shown by Porch, never by the page. */
internal enum class Trouble { Offline, NotFound, NoAnswer, Unsafe, NotSecure, Dangerous, Ad, Stopped }

/** One tab. Its page ([web]) can be put away to save memory; then its address and way back are kept and it comes back when opened. */
internal class Tab(val private: Boolean, start: String? = null, startTitle: String = "", val opener: Tab? = null) {
    val id = next++
    /** What the page really is; "" on the start page. */
    var url by mutableStateOf(start.orEmpty())
    var title by mutableStateOf(startTitle)
    /** On its way: shown without a padlock until the page has really come. */
    var coming by mutableStateOf<String?>(null)
    var progress by mutableIntStateOf(100)
    var trouble by mutableStateOf<Trouble?>(null)
    var troubleAt = ""
    var canBack by mutableStateOf(false)
    var canForward by mutableStateOf(false)
    /** The page left for the start page, with its own way back in [kept]: "Continue" and the arrow forward open it again. */
    var ahead by mutableStateOf<GoOn?>(null)
    /** Opened from a post or chat: Back returns there. */
    var fromPorch = false
    var stopped by mutableIntStateOf(0)
    var agent by mutableStateOf(ShowAs.Phone)
    /** What this page asked for, for the network log and the list of files. Written on another thread, never saved. */
    private val asked = ArrayDeque<Asked>()
    fun ask(a: Asked, fresh: Boolean = false) = synchronized(asked) { if (fresh) asked.clear(); if (asked.size >= 500) asked.removeFirst(); asked.addLast(a) }
    fun askedNow(): List<Asked> = synchronized(asked) { asked.toList() }
    var pictures by mutableStateOf(false)
    var picture by mutableStateOf<Bitmap?>(null)
    var web by mutableStateOf<WebView?>(null)
    var kept: Bundle? = null
    var used = System.nanoTime()

    // read while a page loads, on another thread
    @Volatile var site = siteOf(start)
    @Volatile var lastMain = start.orEmpty()
    val count = AtomicInteger(0)
    val telling = AtomicBoolean(false)
    /** An ad page the person chose to open all the same. */
    @Volatile var letThrough = ""
    var upgraded = ""; var upgrades = 0
    var dialogs = 0
    /** A window a page wanted, not among the tabs: nobody knows yet whether it is an ad (see [Popup]). */
    var held = false
    /** The link under the finger when this page last wanted a window, and when that was. */
    var poppedLink: String? = null; var poppedAt = 0L
    val empty get() = url.isEmpty() && coming == null && trouble == null
    /** Nothing in it at all: no page, and none to go on with. */
    val blank get() = empty && ahead == null && web == null && kept == null
    private companion object { var next = 1L }
}

/** The tabs of the profile in use. They stay while Porch is open, so you can answer a message and come back to the page. */
internal class BrowserTabs private constructor(private val app: Context, val profile: String, val store: BrowserStore) {
    val tabs = mutableStateListOf<Tab>()
    var at by mutableIntStateOf(0); private set
    /** The tab closed last, for Undo. Never a private one. */
    var closed by mutableStateOf<SavedTab?>(null)
    var onScreen = false
    /** The screen that shows the pages now: in Porch, or the window over another app. The one before it must not take them away any more. */
    var seat: Any? = null
    var dark = false
    /** Makes the pages; its questions are drawn by the screen. */
    val window = BrowserWindow(app, this)
    /** Saved passwords, and the same Browser on the person's other phones. */
    val vault = BrowserVault.of(app, profile)
    val sync = BrowserSync(store, vault, PhoneCrumbs { if (keepsApart) ProfileStore.getInstance().getOrCreateProfile(nameOf(profile)).cookieManager else null }, PorchServer,
        onSettings = { allowed = store.kept.allowed.toSet(); window.tuneAll() })
    @Volatile var allowed: Set<String> = store.kept.allowed.toSet()
    @Volatile var block = store.kept.block

    val now: Tab get() = tabs.getOrNull(at) ?: tabs.first()

    init {
        store.kept.let { k -> if (k.keepTabs) k.tabs.mapNotNull { t -> webAddress(t.url)?.let { Tab(false, it, t.title) } }.forEach(tabs::add); at = k.tabAt.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)) }
        if (tabs.isEmpty()) tabs.add(Tab(false))
    }

    fun choose(tab: Tab) { val i = tabs.indexOf(tab); if (i >= 0) { shoot(now); at = i; tab.used = System.nanoTime(); rest(); remember() } }

    fun add(private: Boolean, url: String? = null, opener: Tab? = null, show: Boolean = true): Tab {
        if (show) shoot(now)
        // an empty tab of the same kind is used instead of piling up
        if (url == null && opener == null) tabs.firstOrNull { it.empty && it.private == private && it.web == null }?.let { it.ahead = null; it.kept = null; choose(it); return it }
        if (tabs.size >= MOST_TABS) tabs.filter { it !== now }.minByOrNull { it.used }?.let { close(it, undo = false) }
        val t = Tab(private, opener = opener)
        tabs.add((at + 1).coerceAtMost(tabs.size), t)
        if (show) at = tabs.indexOf(t)
        if (url != null) { if (show) open(t, url) else { t.url = url; t.site = siteOf(url); t.title = siteOf(url, true) } }
        remember()
        return t
    }

    /** A window that was held back becomes a tab like any other. */
    fun adopt(t: Tab) {
        if (t in tabs) return
        shoot(now); t.held = false
        if (tabs.size >= MOST_TABS) tabs.filter { it !== now }.minByOrNull { it.used }?.let { close(it, undo = false) }
        tabs.add((tabs.indexOf(t.opener).takeIf { it >= 0 } ?: at) + 1, t); at = tabs.indexOf(t)
        remember()
    }

    fun close(tab: Tab, undo: Boolean = true) {
        val i = tabs.indexOf(tab); if (i < 0) return
        if (undo && !tab.private && tab.url.isNotEmpty()) closed = SavedTab(tab.url, tab.title)
        val back = tab.opener?.takeIf { it in tabs }
        val shown = now
        sleep(tab, forGood = true)
        tabs.removeAt(i)
        if (tabs.isEmpty()) tabs.add(Tab(false))
        at = (if (shown === tab) back?.let(tabs::indexOf) ?: i.coerceAtMost(tabs.size - 1) else tabs.indexOf(shown)).coerceIn(0, tabs.size - 1)
        if (tab.private && tabs.none { it.private }) forgetPrivate()
        remember()
    }
    fun closeAll(private: Boolean) { tabs.filter { it.private == private }.forEach { close(it, undo = false) } }
    fun undoClose() { closed?.let { c -> closed = null; add(false, c.url) } }

    /** Opens an address that was checked already (always https). */
    fun open(tab: Tab, url: String) {
        tab.trouble = null; tab.ahead = null; if (tab.web == null) tab.kept = null; tab.coming = url; tab.lastMain = url; tab.upgrades = 0; tab.upgraded = ""
        val web = tab.web ?: (if (onScreen) window.make(tab) else null)
        if (web == null) { tab.coming = null; tab.url = url; tab.site = siteOf(url); return }   // opens when it is shown
        web.loadUrl(url)
        rest()
    }

    /** To the start page, in the same tab. */
    fun home(tab: Tab) {
        if (tab.empty && tab.web == null) return
        shoot(tab)
        val left = if (tab.trouble == null && tab.url.isNotEmpty()) GoOn(tab.title, tab.url, tab.picture) else null
        sleep(tab, forGood = left == null)
        if (left == null) tab.kept = null
        tab.url = ""; tab.title = ""; tab.site = ""; tab.coming = null; tab.trouble = null; tab.progress = 100; tab.stopped = 0; tab.picture = null
        tab.canBack = false; tab.canForward = false; tab.fromPorch = false; tab.ahead = left
        remember()
    }
    /** Back to the page left for the start page, as it was. */
    fun goOn(tab: Tab) {
        val to = tab.ahead ?: return
        tab.ahead = null; tab.url = to.url; tab.site = siteOf(to.url); tab.title = to.title
        wake(tab)
    }

    /** The page of a tab that was put away, or not opened yet. */
    fun wake(tab: Tab) {
        if (tab.web != null || tab.empty || tab.trouble != null) return
        val web = (if (onScreen) window.make(tab) else null) ?: return
        val k = tab.kept; tab.kept = null
        if (k == null || runCatching { web.restoreState(k) }.getOrNull() == null) { tab.coming = tab.url; tab.lastMain = tab.url; web.loadUrl(tab.url) }
        rest()
    }

    /** At most a few pages stay in memory; the ones not used for the longest are put away. */
    fun rest(most: Int = if (SlowPhone.yes) 1 else 3) =
        tabs.filter { it.web != null && !(it === now && (onScreen || most > 0)) }.sortedByDescending { it.used }.drop((most - 1).coerceAtLeast(0)).forEach { sleep(it) }

    fun sleep(tab: Tab, forGood: Boolean = false) {
        val web = tab.web ?: return
        if (!forGood) tab.kept = Bundle().also { runCatching { web.saveState(it) } }.takeIf { !it.isEmpty }
        tab.web = null
        destroy(web)
    }
    fun destroy(web: WebView) = runCatching {
        (web.parent as? android.view.ViewGroup)?.removeView(web)
        web.stopLoading(); web.webChromeClient = null; web.setDownloadListener(null); web.removeAllViews(); web.destroy()
    }

    /** A small picture for the list of tabs. */
    fun shoot(tab: Tab) {
        val web = tab.web?.takeIf { it.width > 0 && it.height > 0 && tab.trouble == null && tab.url.isNotEmpty() } ?: return
        runCatching {
            val s = 260f / web.width
            val b = Bitmap.createBitmap(260, (web.height * s).toInt().coerceIn(1, 420), Bitmap.Config.RGB_565)
            Canvas(b).apply { drawColor(if (dark) 0xFF1B1B1D.toInt() else -1); scale(s, s); translate(-web.scrollX.toFloat(), -web.scrollY.toFloat()); web.draw(this) }
            tab.picture = b
        }
        tabs.filter { it.picture != null }.sortedByDescending { it.used }.drop(12).forEach { it.picture = null }
    }

    /** Writes down which pages are open (never private ones), so they are there again next time. */
    fun remember() {
        if (!store.kept.keepTabs) { if (store.kept.tabs.isNotEmpty()) store.change { it.copy(tabs = emptyList(), tabAt = 0) }; return }
        val open = tabs.filter { !it.private && it.url.isNotEmpty() }
        val list = open.map { SavedTab(it.url, it.title) }
        val i = open.indexOf(now).coerceAtLeast(0)
        if (list != store.kept.tabs || i != store.kept.tabAt) store.change { it.copy(tabs = list, tabAt = i) }
    }

    /** Something on a page the person doesn't want to see: gone now, and (never from a private tab) also next time. */
    fun hide(tab: Tab, selector: String) {
        val site = siteOf(tab.url); val s = safeSelector(selector) ?: return
        val all = (store.kept.hidden[site].orEmpty() - s + s).takeLast(60)
        tab.web?.evaluateJavascript(hiddenScript(all), null)
        if (!tab.private) store.change { k -> k.copy(hidden = (k.hidden - site + (site to all)).entries.toList().takeLast(200).associate { it.toPair() }) }
    }
    fun showHidden(tab: Tab) { store.change { it.copy(hidden = it.hidden - siteOf(tab.url)) }; tab.web?.evaluateJavascript(hiddenScript(emptyList()), null) }

    fun allow(site: String, yes: Boolean) {
        store.change { k -> k.copy(allowed = if (yes) (k.allowed - site + site).takeLast(500) else k.allowed - site) }
        allowed = store.kept.allowed.toSet()
    }

    // ---- what sites keep: apart for every Porch profile, and for private tabs, where the phone can do that
    private var privateName = freshPrivate()
    private fun freshPrivate() = "private-" + java.util.UUID.randomUUID()
    fun webProfile(tab: Tab): String? = if (!keepsApart) null else (if (tab.private) privateName else nameOf(profile)).also { ProfileStore.getInstance().getOrCreateProfile(it) }

    private fun forgetPrivate() {
        val old = privateName; privateName = freshPrivate()
        if (keepsApart) runCatching { ProfileStore.getInstance().getProfile(old)?.let(::empty) }
    }
    fun forgetSites() { runCatching { if (keepsApart) ProfileStore.getInstance().getProfile(nameOf(profile))?.let(::empty) else emptyShared() }; tabs.firstNotNullOfOrNull { it.web }?.clearCache(true); sync.forgotten() }

    private fun end() { onScreen = false; tabs.toList().forEach { sleep(it, forGood = true) }; if (tabs.any { it.private }) forgetPrivate(); tabs.clear(); tabs.add(Tab(false)) }

    companion object {
        const val MOST_TABS = 40
        private var open: BrowserTabs? = null
        /** Private tabs need this: a WebView from 2023 or newer. */
        val keepsApart: Boolean get() = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
        private fun nameOf(profile: String) = "porch-" + profile.filter { it.isLetterOrDigit() || it == '-' }

        fun of(context: Context, profile: String): BrowserTabs {
            open?.let { if (it.profile == profile && !it.store.closed) return it; it.end() }
            val app = context.applicationContext
            // private places left behind when Porch was closed: they can only be deleted before they are used again
            if (keepsApart) runCatching { ProfileStore.getInstance().run { allProfileNames.filter { it.startsWith("private-") }.forEach { n -> runCatching { deleteProfile(n) } } } }
            return BrowserTabs(app, profile, BrowserStore.of(app, profile)).also { open = it; listen(app) }
        }

        private var listening = false
        private fun listen(app: Context) {
            if (listening) return
            listening = true
            app.registerComponentCallbacks(object : ComponentCallbacks2 {
                override fun onConfigurationChanged(c: Configuration) {}
                @Deprecated("") override fun onLowMemory() { open?.rest(if (open?.onScreen == true) 1 else 0) }
                // Porch is in the background, or memory runs short: pages nobody looks at go
                override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) open?.run { onScreen = false; rest(0) } }
            })
        }

        private fun empty(p: androidx.webkit.Profile) { p.cookieManager.removeAllCookies(null); p.cookieManager.flush(); p.webStorage.deleteAllData() }
        private fun emptyShared() { CookieManager.getInstance().run { removeAllCookies(null); flush() }; WebStorage.getInstance().deleteAllData() }

        /** Signing out: pages, history, bookmarks and what sites kept for these profiles. */
        fun clear(context: Context, profiles: List<String>) {
            val app = context.applicationContext
            val used = profiles.filter { java.io.File(java.io.File(app.noBackupFilesDir, "browser"), "$it.json").exists() || java.io.File(java.io.File(app.noBackupFilesDir, "browser"), "$it.safe").exists() }
            Handler(Looper.getMainLooper()).post {
                open?.takeIf { it.profile in profiles }?.let { it.end(); open = null }
                BrowserStore.clear(app, profiles); BrowserVault.clear(app, profiles)
                // (only when the Browser was ever used: this starts Android's web part, which takes a moment)
                if (used.isNotEmpty()) runCatching { if (keepsApart) ProfileStore.getInstance().run { used.forEach { p -> getProfile(nameOf(p))?.let(::empty) } } else emptyShared() }
            }
        }

        /** A page's window: themed like Porch, and let go of when the Browser leaves the screen, so nothing is kept alive by it. */
        fun wrap(context: Context, dark: Boolean): Context = MutableContextWrapper(themed(context, dark))
        fun themed(context: Context, dark: Boolean): Context = ContextThemeWrapper(context, if (dark) android.R.style.Theme_DeviceDefault else android.R.style.Theme_DeviceDefault_Light)
        fun move(web: WebView, to: Context, dark: Boolean) { (web.context as? MutableContextWrapper)?.baseContext = themed(to, dark) }
        fun profileOf(web: WebView): String? = if (keepsApart) runCatching { WebViewCompat.getProfile(web).name }.getOrNull() else null
        fun cookies(web: WebView, url: String): String? = runCatching { (if (keepsApart) WebViewCompat.getProfile(web).cookieManager else CookieManager.getInstance()).getCookie(url) }.getOrNull()
    }
}
