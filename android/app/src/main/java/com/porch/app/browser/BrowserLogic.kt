package com.porch.app.browser

import java.net.URLEncoder

/** The parts of the browser that are plain rules, kept apart so they can be tested. */
object BrowserLogic {
    enum class Engine(val key: String, val label: String, val url: String) {
        Google("google", "Google", "https://www.google.com/search?q="),
        DuckDuckGo("duck", "DuckDuckGo", "https://duckduckgo.com/?q="),
        Bing("bing", "Bing", "https://www.bing.com/search?q=");

        companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Google }
    }

    private val address = Regex("""^([\p{L}\p{N}_-]+(?:\.[\p{L}\p{N}_-]+)+)\.?(:\d{1,5})?([/?#]\S*)?$""")
    private val ipv4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** What was typed: an address opens, anything else is searched for. */
    fun target(typed: String, engine: Engine): String? {
        val t = typed.trim()
        if (t.isEmpty()) return null
        if (isWeb(t) && !t.contains(' ')) return secure(t)
        val host = address.matchEntire(t)?.groupValues?.get(1)
        val isAddress = host != null && (ipv4.matches(host) || host.substringAfterLast('.').let { end -> end.length >= 2 && end.none { it.isDigit() } || end.startsWith("xn--") })
        return if (isAddress) "https://$t" else engine.url + URLEncoder.encode(t, "UTF-8")
    }

    fun isWeb(url: String) = url.startsWith("https://", true) || url.startsWith("http://", true)

    /** http becomes https: Porch only opens protected pages. */
    fun secure(url: String): String = if (url.startsWith("http://", true)) "https://" + url.substring(7).replaceFirst(Regex("^([^/?#]*):80(?=[/?#]|$)"), "$1") else url

    /** The site's real name for the address bar, never the page's own title (a page can call itself anything). */
    fun host(url: String?): String = runCatching { java.net.URI(url.orEmpty().substringBefore('#').substringBefore('?')).host }.getOrNull()
        ?.lowercase() ?: url.orEmpty().substringAfter("://", "").takeWhile { it !in "/?#" }.substringAfterLast('@').substringBefore(':').lowercase()

    fun label(url: String?): String = host(url).removePrefix("www.")

    /** Links that belong to another app (a phone number, WhatsApp...). Addresses that could reach inside Porch or the phone's files are refused. */
    fun mayLeave(scheme: String?): Boolean = when (scheme?.lowercase()) {
        null, "", "http", "https", "file", "content", "javascript", "data", "blob", "about", "chrome", "porch", "android-app", "intent", "view-source" -> false
        else -> true
    }

    /** Google shows an error when you sign in inside another app; the phone's own browser works. */
    fun isGoogleSignIn(url: String?): Boolean = host(url) == "accounts.google.com"
}

/** Blocks requests to advertising and tracking companies. The list is our own, in assets. */
class AdBlock(lines: Sequence<String>) {
    private val hosts = lines.map { it.substringBefore('#').trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
    val size get() = hosts.size

    /** The advertising company [host] belongs to, or null. "a.b.ads.com" matches "ads.com", "myads.com" doesn't. */
    private fun match(host: String): String? {
        var h = host
        while (true) {
            if (h in hosts) return h
            val dot = h.indexOf('.')
            if (dot < 0) return null
            h = h.substring(dot + 1)
        }
    }

    fun isAd(host: String?): Boolean = host != null && match(host.lowercase()) != null

    /** Should this part of a page be left out? A company's own site still works when you visit it. */
    fun blocks(host: String?, pageHost: String?): Boolean {
        val ad = match(host?.lowercase() ?: return false) ?: return false
        val page = pageHost?.lowercase() ?: return true
        return page != ad && !page.endsWith(".$ad")
    }

    companion object {
        /** Takes away the empty boxes the blocked ads leave behind. */
        const val TIDY = """(function(){if(document.getElementById('porch-tidy'))return;var s=document.createElement('style');s.id='porch-tidy';s.textContent="ins.adsbygoogle,[id^='google_ads_iframe'],[id^='div-gpt-ad'],[data-ad-slot][data-ad-client],[id^='taboola-'],.OUTBRAIN,[data-widget-id][data-src*='outbrain'],amp-ad,amp-embed[type='taboola'],iframe[src*='doubleclick.net'],iframe[src*='googlesyndication.com']{display:none!important}";(document.head||document.documentElement).appendChild(s)})()"""
    }
}
