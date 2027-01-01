package com.porch.app.ui.apps.browser

import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.Serializable

/** How the Browser introduces itself to a site. */
internal enum class ShowAs(val label: String, val text: String?) {
    Phone("This phone", "The usual"), Computer("Computer", "Sites show their big version"), Tablet("Tablet", null), IPhone("iPhone", "For sites that work better there");

    fun name(usual: String) = when (this) {
        Phone -> usual
        Computer -> desktopName(usual)
        Tablet -> usual.replace(" Mobile ", " ")
        IPhone -> "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1"
    }
}

/** One thing a page asked for. Kept in memory while the page is open, never written down. */
internal data class Asked(val url: String, val kind: AskedKind, val stopped: Boolean)
internal enum class AskedKind(val label: String) { Page("Page"), Picture("Picture"), Video("Video"), Sound("Sound"), File("File"), Script("Script"), Style("Style"), Font("Font"), Other("Data") }

private val ENDINGS = mapOf(
    AskedKind.Picture to setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "svg", "ico", "bmp"), AskedKind.Video to setOf("mp4", "webm", "mov", "mkv", "3gp"), AskedKind.Sound to setOf("mp3", "m4a", "ogg", "opus", "wav", "aac", "flac"),
    AskedKind.File to setOf("pdf", "zip", "rar", "7z", "apk", "epub", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv"), AskedKind.Script to setOf("js", "mjs"), AskedKind.Style to setOf("css"), AskedKind.Font to setOf("woff", "woff2", "ttf", "otf"),
    AskedKind.Other to setOf("m3u8", "mpd", "ts", "m4s", "json", "vtt"),
)
/** What it is, by the end of its name, else by what the page said it wanted. */
internal fun kindOf(url: String, wants: String?, inParts: Boolean = false): AskedKind {
    val end = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
    ENDINGS.entries.firstOrNull { end in it.value }?.let { return it.key }
    return when {
        inParts -> AskedKind.Video
        wants == null -> AskedKind.Other
        wants.startsWith("text/html") -> AskedKind.Page
        wants.startsWith("image/") -> AskedKind.Picture
        wants.startsWith("text/css") -> AskedKind.Style
        else -> AskedKind.Other
    }
}
/** What can be saved out of a page, each once: videos first, then sound, files and pictures. */
internal fun filesIn(asked: List<Asked>): List<Asked> = listOf(AskedKind.Video, AskedKind.Sound, AskedKind.File, AskedKind.Picture)
    .flatMap { k -> asked.filter { it.kind == k && !it.stopped && it.url.startsWith("https://", true) } }.distinctBy { it.url }

/** The same page through Google Translate, and back again. */
internal fun translated(url: String, to: String) = "https://translate.google.com/translate?sl=auto&tl=$to&hl=$to&u=" + URLEncoder.encode(untranslated(url) ?: url, "UTF-8")
internal fun untranslated(url: String): String? {
    val host = siteOf(url)
    if (!host.endsWith(".translate.goog")) return null
    val real = host.removeSuffix(".translate.goog").replace("--", "\u0000").replace('-', '.').replace('\u0000', '-')
    val rest = url.substringAfter("//").let { it.substring(it.indexOfFirst { c -> c == '/' || c == '?' || c == '#' }.takeIf { i -> i >= 0 } ?: it.length) }
    val mark = rest.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
    val asks = rest.substringBefore('#').substringAfter('?', "").split('&').filter { it.isNotEmpty() && !it.startsWith("_x_tr_") }
    return "https://$real" + rest.substringBefore('#').substringBefore('?') + (if (asks.isEmpty()) "" else "?" + asks.joinToString("&")) + mark
}
internal val LANGUAGES = listOf("bn" to "Bangla", "en" to "English", "hi" to "Hindi", "ur" to "Urdu", "ar" to "Arabic", "es" to "Spanish", "fr" to "French", "de" to "German", "tr" to "Turkish", "id" to "Indonesian", "ms" to "Malay", "zh-CN" to "Chinese", "ja" to "Japanese", "ko" to "Korean", "ru" to "Russian", "pt" to "Portuguese")

/** A page kept to read without internet. Its file is named after [id]. */
@Serializable internal data class SavedPage(val id: String, val url: String, val title: String, val at: Long, val size: Long)

/** What someone hid on a site. It was put together inside the page, so only a plain selector is taken from it. */
internal fun safeSelector(s: String?) = s?.takeIf { it.length in 1..400 && it.none { c -> c in "{}<>@;\"'`" && c != '>' || c < ' ' } && !it.contains("/*") }
internal fun hiddenScript(selectors: List<String>): String {
    val css = selectors.mapNotNull(::safeSelector).joinToString("\n") { "$it{display:none!important}" }
    return "(function(){try{var s=window.__porchHidden;if(!s){s=new CSSStyleSheet();window.__porchHidden=s;document.adoptedStyleSheets=[].concat(Array.from(document.adoptedStyleSheets),[s]);}s.replaceSync(${kotlinx.serialization.json.JsonPrimitive(css)});}catch(e){}})()"
}
@Serializable internal data class Picked(val sel: String = "", val w: Int = 0, val h: Int = 0, val top: Boolean = false)
/** Marks what is under a finger ([across] and [down]: 0 to 1), or what is around the thing marked now. */
internal fun pickScript(across: Float, down: Float) = PICK.replace("#DO#", "var v=window.visualViewport,x=v?v.offsetLeft+$across*v.width:$across*innerWidth,y=v?v.offsetTop+$down*v.height:$down*innerHeight;e=document.elementFromPoint(x,y);")
internal val PICK_AROUND = PICK.replace("#DO#", "e=window.__porchPick&&window.__porchPick.parentElement;if(!ok(e))e=window.__porchPick;")
internal const val PICK_END = "(function(){var o=window.__porchPick;if(o){o.style.outline=window.__porchLine||'';window.__porchPick=null;}})()"
private const val PICK = """(function(){try{
function ok(e){return e&&e!==document.body&&e!==document.documentElement&&e.nodeType===1;}
function name(e){
 var parts=[];
 for(var n=e,i=0;ok(n)&&i<7;n=n.parentElement,i++){
  var s=n.id?'#'+CSS.escape(n.id):n.tagName.toLowerCase();
  if(!n.id){var c=Array.from(n.classList).slice(0,2).map(function(k){return '.'+CSS.escape(k);}).join('');s+=c;
   var same=n.parentElement?Array.from(n.parentElement.children).filter(function(o){return o.tagName===n.tagName;}):[];
   if(same.length>1)s+=':nth-of-type('+(same.indexOf(n)+1)+')';}
  parts.unshift(s);
  var all=parts.join(' > ');
  if(document.querySelectorAll(all).length===1)return all;
 }
 return parts.join(' > ');
}
var e=null;#DO#
if(!ok(e))return '{}';
var o=window.__porchPick;if(o)o.style.outline=window.__porchLine||'';
window.__porchPick=e;window.__porchLine=e.style.outline;e.style.outline='3px solid #e0533d';
var r=e.getBoundingClientRect();
return JSON.stringify({sel:name(e),w:Math.round(r.width),h:Math.round(r.height),top:!ok(e.parentElement)});
}catch(x){return '{}';}})()"""

private val answers = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }
/** The words a script in a page gave back. */
internal fun answerText(answer: String?): String? = runCatching { answers.decodeFromString(kotlinx.serialization.serializer<String>(), answer!!) }.getOrNull()
internal fun readPicked(answer: String?): Picked? = runCatching { answers.decodeFromString(Picked.serializer(), answerText(answer)!!) }.getOrNull()?.takeIf { safeSelector(it.sel) != null }

/** A page's own text in lines short enough to draw. */
internal fun sourceLines(text: String): List<String> = text.lineSequence().flatMap { l -> if (l.length <= 400) sequenceOf(l) else l.chunked(400).asSequence() }.toList()

// ---- reading aloud
/** What is said one after the other: the title is part -1. Android's voices take 4000 letters at a time at most. */
internal data class Say(val part: Int, val text: String)
internal fun toSay(a: Article): List<Say> = (listOf(Say(-1, a.title)) + a.parts.mapIndexed { i, p -> Say(i, p.text) }).filter { it.text.isNotBlank() }.flatMap { s ->
    if (s.text.length <= 1000) listOf(s) else s.text.split(Regex("(?<=[.!?।؟])\\s+")).flatMap { it.chunked(1000) }.fold(mutableListOf<String>()) { all, x ->
        if (all.isNotEmpty() && all.last().length + x.length < 1000) all[all.size - 1] = all.last() + " " + x else all += x; all }.map { Say(s.part, it) }
}
/** The language the words are written in, by their letters; null: the phone's own voice. */
internal fun voiceFor(text: String): String? {
    val some = text.filter { it.isLetter() }.take(600)
    if (some.isEmpty()) return null
    fun much(r: CharRange) = some.count { it in r } > some.length / 3
    return when {
        much('\u0980'..'\u09FF') -> "bn"; much('\u0900'..'\u097F') -> "hi"; much('\u0600'..'\u06FF') -> "ar"; much('\u3040'..'\u30FF') -> "ja"; much('\uAC00'..'\uD7AF') -> "ko"; much('\u4E00'..'\u9FFF') -> "zh"; much('\u0400'..'\u04FF') -> "ru"
        else -> null
    }
}

/** A place on the phone's home screen that opens a page here. */
internal fun shortcutLink(url: String) = "porch://apps/browser?open=" + URLEncoder.encode(url, "UTF-8")
