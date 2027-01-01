package com.porch.app.ui.apps.browser

import java.net.IDN
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

// What the Browser decides without a phone: addresses, searches, what a page may open, and its lists.
// Every page is untrusted, so the rules about links are strict and have tests (BrowserLogicTest).

/** Where words from the address bar are searched. */
internal enum class SearchEngine(val label: String, private val before: String) {
    Google("Google", "https://www.google.com/search?q="),
    DuckDuckGo("DuckDuckGo", "https://duckduckgo.com/?q="),
    Bing("Bing", "https://www.bing.com/search?q="),
    Startpage("Startpage", "https://www.startpage.com/sp/search?query=");
    /** [tongue]: the phone's language. Google otherwise picks one by the country, and answered in Bangla on an English phone. */
    fun address(words: String, tongue: String? = null) = before + URLEncoder.encode(words.trim(), "UTF-8") + if (this == Google && tongue != null) "&hl=$tongue" else ""
    companion object { fun of(name: String) = entries.firstOrNull { it.name == name } ?: Google }
}

private val HOST = Regex("(?=.{1,253}$)([a-z0-9]([a-z0-9_-]{0,61}[a-z0-9])?\\.)+([a-z]{2,63}|xn--[a-z0-9-]{2,59})", RegexOption.IGNORE_CASE)
private val NUMBERS = Regex("(\\d{1,3})(\\.\\d{1,3}){3}")

/** What was typed, as an address to open: an address if it looks like one, a search if not. Null when there is nothing. */
internal fun toAddress(typed: String, engine: SearchEngine, tongue: String? = null): String? {
    val words = typed.trim()
    if (words.isEmpty()) return null
    webAddress(words)?.let { return if (tongue != null && isGoogle(it)) "https://www.google.com/?hl=$tongue" else it }
    return engine.address(words, tongue)
}
/** Google's own first page, and nothing behind it. */
internal fun isGoogle(url: String) = url.trimEnd('/').let { it == "https://google.com" || it == "https://www.google.com" }

/** A language the way Google names it: "en", "bn", and for Chinese which letters. */
internal fun tongueOf(l: java.util.Locale): String? = l.toLanguageTag().split('-').let { tag ->
    if (tag[0] == "zh") (if ("TW" in tag || "HK" in tag || "Hant" in tag) "zh-TW" else "zh-CN") else tag[0].takeIf { it.length in 2..3 && it != "und" }
}

/** "prothomalo.com/sports" or a full address, always as https. Null when it isn't one. */
internal fun webAddress(typed: String): String? {
    val t = typed.trim()
    if (t.isEmpty() || t.any { it.isWhitespace() || it.isISOControl() }) return null
    val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://").find(t)?.groupValues?.get(1)?.lowercase()
    if (scheme != null && scheme != "http" && scheme != "https") return null
    val rest = if (scheme != null) t.substring(scheme.length + 3) else t
    val cut = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
    val place = rest.substring(0, cut)
    if ('@' in place) return null   // name@site: an email address, or an address made to look like another site
    val port = place.substringAfter(':', "")
    if (':' in place && (port.isEmpty() || port.any { !it.isDigit() } || port.toIntOrNull() !in 1..65535)) return null
    val host = runCatching { IDN.toASCII(place.substringBefore(':').trimEnd('.')) }.getOrNull()?.lowercase() ?: return null
    if (!HOST.matches(host) && !(NUMBERS.matches(host) && host.split('.').all { it.toInt() <= 255 })) return null
    // An http address with its usual port 80 can't stay on that port when it becomes https.
    val at = if (port.isEmpty() || port == "443" || scheme == "http" && port == "80") "" else ":$port"
    return "https://$host$at" + rest.substring(cut).let { if (it.startsWith("/")) it else "/$it" }
}

/** The site of an address ("www." left out when [short]), or "" when it has none. */
internal fun siteOf(url: String?, short: Boolean = false): String {
    if (url == null || !(url.startsWith("https://", true) || url.startsWith("http://", true))) return ""
    // not java.net.URI: it refuses many addresses real pages have, and then nothing would be known about them
    val place = url.substring(url.indexOf("//") + 2).let { r -> r.substring(0, r.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }.let { if (it < 0) r.length else it }) }
    val host = place.substringAfterLast('@').let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }.lowercase().trimEnd('.')
    return if (short) host.removePrefix("www.") else host
}

/** The parts that only say where you came from. */
private val TRACKING = setOf("fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "ttclid", "igshid", "igsh", "mc_eid", "mc_cid", "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id", "vero_id", "s_cid")

/** The same address without its tracking parts. Everything else stays exactly as it was. */
internal fun withoutTracking(url: String): String {
    val hash = url.indexOf('#').let { if (it < 0) url.length else it }
    val q = url.indexOf('?')
    if (q < 0 || q > hash) return url
    val parts = url.substring(q + 1, hash).split('&')
    val kept = parts.filterNot { p -> p.substringBefore('=').lowercase().let { it.startsWith("utm_") || it in TRACKING } }
    if (kept.size == parts.size) return url
    return url.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + url.substring(hash)
}

/** What a link on a page may do. */
internal sealed interface Going {
    /** Open it in the page. */
    data object Here : Going
    /** Open this address instead (its https one, or without tracking). */
    data class Instead(val url: String) : Going
    /** Another app: only after the person says yes. [app] is a package the page asked for, [otherwise] a web page to open when there is no such app. */
    data class App(val url: String, val app: String? = null, val otherwise: String? = null) : Going
    data object Never : Going
}

/** Addresses that could reach into the phone or into Porch itself, or run something: no page may open them. */
private val REFUSED = setOf("file", "content", "javascript", "data", "blob", "filesystem", "about", "chrome", "android-app", "android.resource", "jar", "porch", "view-source", "ws", "wss", "ftp", "resource", "package")
private val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

internal fun going(url: String, ownPackage: String): Going {
    val scheme = SCHEME.find(url)?.groupValues?.get(1)?.lowercase() ?: return Going.Never
    return when {
        scheme == "https" -> Going.Here
        scheme == "http" -> Going.Instead(toHttps(url))
        scheme == "intent" -> fromIntent(url, ownPackage)
        scheme in REFUSED -> Going.Never
        else -> Going.App(url)
    }
}

/** http://site:80/x becomes https://site/x. */
internal fun toHttps(url: String): String = "https://" + url.substring(url.indexOf("//") + 2).replaceFirst(Regex("^([^/?#]*):80(?=[/?#]|$)"), "$1")

/**
 * "intent://...#Intent;scheme=...;package=...;end". Only the address and the app's name are read: everything else in it
 * (a component, a selector, extras, an action) could steer another app, or Porch itself, and is thrown away.
 */
private fun fromIntent(url: String, ownPackage: String): Going {
    val at = url.lastIndexOf("#Intent;")
    if (at < 0) return Going.Never
    val said = url.substring(at + 8).split(';').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it) to p.substring(it + 1) } }.toMap()
    val scheme = said["scheme"]?.lowercase()
    val app = said["package"]?.takeIf { Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+").matches(it) }
    val otherwise = said["S.browser_fallback_url"]?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.let(::webAddress)
    fun no() = otherwise?.let { Going.Instead(it) } ?: Going.Never
    if (scheme == null || !SCHEME.matches("$scheme:") || app == ownPackage) return no()
    val address = scheme + ":" + url.substring("intent:".length, at)
    return when (scheme) {
        "http", "https" -> webAddress(address)?.let { if (app == null) Going.Instead(it) else Going.App(it, app, otherwise ?: it) } ?: no()
        "intent" -> no()
        in REFUSED -> no()
        else -> Going.App(address, app, otherwise)
    }
}

/** What to ask before another app opens, in plain words. */
internal fun appWords(url: String): String = when (SCHEME.find(url)?.groupValues?.get(1)?.lowercase()) {
    "tel" -> "Call " + decoded(url.substringAfter(':')).take(40)
    "sms", "smsto" -> "Write a text message to " + decoded(url.substringAfter(':').substringBefore('?')).take(40)
    "mailto" -> "Write an email to " + decoded(url.substringAfter(':').substringBefore('?')).take(80)
    "geo" -> "Show a place on a map"
    "whatsapp" -> "Open WhatsApp"
    "market" -> "Open Google Play"
    "tg" -> "Open Telegram"
    "fb", "fb-messenger" -> "Open Facebook or Messenger"
    else -> "Open another app"
}
private fun decoded(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s).filterNot { it.isISOControl() }

/** A file name for a download that can't leave the folder or hide what it is. */
internal fun safeFileName(name: String): String =
    name.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() || it in "\"*:<>?|" || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }
        .trim().trimStart('.').let { if (it.length <= 120) it else it.substringBeforeLast('.').take(110) + "." + it.substringAfterLast('.').take(9) }.ifEmpty { "download" }

/** "2.4 MB", or "" when the site doesn't say. */
internal fun sizeWords(bytes: Long): String = when {
    bytes <= 0 -> ""
    bytes < 1_000_000 -> "${(bytes + 999) / 1000} KB"
    bytes < 1_000_000_000 -> String.format(java.util.Locale.ENGLISH, "%.1f MB", bytes / 1e6)
    else -> String.format(java.util.Locale.ENGLISH, "%.1f GB", bytes / 1e9)
}

@Serializable internal data class Mark(val url: String, val title: String, val folder: String = "")
@Serializable internal data class Visit(val url: String, val title: String, val at: Long)
@Serializable internal data class SavedTab(val url: String, val title: String)

internal const val MOST_VISITS = 2000

/** A page was opened: newest first, and opening the same page again within half an hour doesn't make a second line. */
internal fun List<Visit>.visited(url: String, title: String, now: Long): List<Visit> =
    (listOf(Visit(url, title.ifBlank { siteOf(url, true) }.take(200), now)) + filterNot { it.url == url && now - it.at < 30 * 60_000L }).take(MOST_VISITS)

/** Forgets what was opened since [since]; 0 forgets everything. */
internal fun List<Visit>.forgetSince(since: Long): List<Visit> = if (since <= 0) emptyList() else filter { it.at < since }

/** What was opened, by day: "Today", "Yesterday", "Monday 28 December". */
internal fun List<Visit>.byDay(today: LocalDate, zone: ZoneId): List<Pair<String, List<Visit>>> =
    groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.toSortedMap(compareByDescending { it }).map { (d, v) ->
        (when (d) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.ENGLISH)) }) to v
    }

/** While typing: your own bookmarks and pages that fit, bookmarks first. Looked up on the phone only. */
internal fun suggestions(typed: String, marks: List<Mark>, visits: List<Visit>, most: Int = 6): List<Mark> {
    val words = typed.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    fun fits(url: String, title: String) = words.all { it in title.lowercase() || it in url.substringAfter("//").lowercase() }
    return (marks.filter { fits(it.url, it.title) } + visits.asSequence().filter { fits(it.url, it.title) }.map { Mark(it.url, it.title) }).distinctBy { it.url.trimEnd('/') }.take(most)
}

/** The words somebody searched for, when this is the page of a search. */
internal fun searchWords(url: String): String? {
    val site = siteOf(url, true)
    val key = when {
        site == "google.com" || site.startsWith("google.") -> if (url.substringAfter("//").substringAfter('/').startsWith("search")) "q" else return null
        site == "duckduckgo.com" || site == "bing.com" -> "q"
        site == "startpage.com" -> "query"
        else -> return null
    }
    val part = url.substringBefore('#').substringAfter('?', "").split('&').firstOrNull { it.startsWith("$key=") } ?: return null
    return runCatching { URLDecoder.decode(part.substringAfter('='), "UTF-8") }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
}

/** Something from before, offered in the empty address bar: words that were searched ([url] is null), or a page. */
internal data class Past(val words: String, val url: String? = null)
internal fun lately(visits: List<Visit>, most: Int = 8): List<Past> =
    visits.asSequence().map { v -> searchWords(v.url)?.let { Past(it) } ?: Past(v.title.ifBlank { siteOf(v.url, true) }, v.url) }.distinctBy { it.words.lowercase() }.take(most).toList()

/** The sites opened most lately and most often, for the start page. */
internal fun oftenOpened(visits: List<Visit>, marks: List<Mark>, now: Long, most: Int = 4): List<Mark> =
    visits.filter { now - it.at < 30L * 86_400_000 }.groupBy { siteOf(it.url, true) }.filter { (site, v) -> site.isNotEmpty() && v.size >= 3 && marks.none { siteOf(it.url, true) == site } }
        .entries.sortedByDescending { it.value.size }.take(most).map { (site, _) -> Mark("https://$site/", site) }

/** What the page's own script gave for reading: only words, never anything that runs. */
@Serializable internal data class Article(val title: String = "", val by: String = "", val parts: List<Part> = emptyList()) {
    /** [kind]: h a heading, q a quote, l a list line, p anything else. */
    @Serializable data class Part(val kind: String = "p", val text: String = "")
    val minutes get() = (parts.sumOf { p -> p.text.split(' ').size } / 200).coerceAtLeast(1)
    val worthIt get() = parts.sumOf { it.text.length } >= 400
}

internal enum class BackStep { PageBefore, OpenerTab, Start, Leave }
/** Where Back goes: the page before, the tab this one came from, the start page, and only from there out of the Browser. A link opened from a post or chat goes back to it. */
internal fun backStep(pageBefore: Boolean, opener: Boolean, empty: Boolean, fromPorch: Boolean): BackStep = when {
    pageBefore -> BackStep.PageBefore
    opener -> BackStep.OpenerTab
    empty || fromPorch -> BackStep.Leave
    else -> BackStep.Start
}

/** What becomes of a window a page wants to open: shown, thrown away (an ad), or held back until the person says so. */
internal enum class Popup { Show, Stop, Ask }

/** Signing in and sharing open a small window on purpose. Whole names only. */
private val WELCOME = setOf("accounts.google.com", "appleid.apple.com", "www.facebook.com", "m.facebook.com", "facebook.com", "login.microsoftonline.com", "login.live.com", "github.com",
    "x.com", "twitter.com", "api.twitter.com", "oauth.telegram.org", "www.linkedin.com", "wa.me", "api.whatsapp.com", "www.paypal.com")

/**
 * Sites with many ads open one page after another with every tap. A window is shown when it goes where the finger really
 * was ([link]; an [anyLink] is a picture with a link whose address isn't known), stays on the same site or is for signing
 * in. [again]: a second one from the same tap.
 */
internal fun popupFate(to: String, from: String, link: String?, anyLink: Boolean, ad: Boolean, again: Boolean): Popup {
    val site = siteOf(to)
    return when {
        ad -> Popup.Stop
        again -> Popup.Ask
        site.isEmpty() || family(site) == family(from) || site in WELCOME || anyLink -> Popup.Show
        link != null && siteOf(link) == site -> Popup.Show
        else -> Popup.Ask
    }
}
/** The trick's other half: your link opens in a new window and the page you were on turns into an ad. */
internal fun turnsIntoAd(to: String, from: String, link: String?, sincePopup: Long): Boolean {
    val site = siteOf(to)
    return sincePopup in 0..3000 && site.isNotEmpty() && from.isNotEmpty() && family(site) != family(from) && site !in WELCOME && (link == null || siteOf(link) != site)
}
