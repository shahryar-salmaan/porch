package com.porch.app.ui.apps.browser

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// "The same Browser on all your phones": how things are locked, and how two phones' changes are put together.
// Everything is locked here, on the phone. The server only ever gets the locked form. Tests: SyncLogicTest.

@Serializable internal data class Login(val site: String, val name: String, val password: String, val at: Long)

/** Locks and opens. AES-256 in GCM: what was changed on the way doesn't open. */
internal object Locks {
    private val random = SecureRandom()
    const val ROUNDS = 600_000
    fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)
    fun text(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun back(s: String): ByteArray = Base64.getDecoder().decode(s)

    /** [about] isn't secret, but it has to be the same when opening: one locked thing can't be passed off as another. */
    fun lock(key: ByteArray, plain: ByteArray, about: String): String {
        val iv = bytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); updateAAD(about.toByteArray()) }
        return text(iv + c.doFinal(plain))
    }
    fun open(key: ByteArray, locked: String, about: String): ByteArray? = runCatching {
        val b = back(locked)
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, b, 0, 12)); updateAAD(about.toByteArray()) }.doFinal(b, 12, b.size - 12)
    }.getOrNull()

    /** The key, locked with the person's own password. Slow on purpose, so that guessing is slow too. */
    fun lockKey(key: ByteArray, password: String, rounds: Int = ROUNDS): String = bytes(16).let { salt -> "1.$rounds.${text(salt)}.${lock(slow(password, salt, rounds), key, "porch-browser-key")}" }
    fun openKey(lock: String, password: String): ByteArray? = runCatching {
        val (kind, rounds, salt, locked) = lock.split('.')
        if (kind != "1" || rounds.toInt() !in 1..5_000_000) return null
        open(slow(password, back(salt), rounds.toInt()), locked, "porch-browser-key")?.takeIf { it.size == 32 }
    }.getOrNull()

    // The six digits. The server gives the lock only to a phone that shows the proof, and stops after five wrong ones:
    // a million codes are tried out quickly by whoever holds the lock. The code itself is never sent.
    const val DIGITS = 6
    class Code(val lock: String, val proof: String)
    private class Halves(private val stretched: ByteArray) {
        private fun half(what: String) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(stretched, "HmacSHA256")); doFinal("porch-browser-code:$what".toByteArray()) }
        val opens = half("opens"); val proof = text(half("proof"))
    }
    fun isCode(lock: String) = lock.startsWith("2.")
    fun lockCode(key: ByteArray, code: String, rounds: Int = ROUNDS): Code { val salt = bytes(16); val h = Halves(slow(code, salt, rounds)); return Code("2.$rounds.${text(salt)}.${lock(h.opens, key, "porch-browser-key")}", h.proof) }
    /** What a phone shows to get the lock, and how it opens it then. [shown]: the lock without its inside. */
    fun knowing(shown: String, code: String): Pair<String, (String) -> ByteArray?>? = runCatching {
        val (kind, rounds, salt) = shown.split('.')
        if (kind != "2" || rounds.toInt() !in 1..5_000_000) return null
        val h = Halves(slow(code, back(salt), rounds.toInt()))
        h.proof to { whole: String -> open(h.opens, whole.substringAfterLast('.'), "porch-browser-key")?.takeIf { it.size == 32 } }
    }.getOrNull()
    private fun slow(password: String, salt: ByteArray, rounds: Int) = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(java.text.Normalizer.normalize(password, java.text.Normalizer.Form.NFKC).toCharArray(), salt, rounds, 256)).encoded

    /** A name the server can't read: the same one on every phone that has the key. */
    fun scrambled(key: ByteArray, name: String): String = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal("porch-browser-name:$name".toByteArray()).joinToString("") { "%02x".format(it) } }
    fun short(s: String): String = text(java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray())).take(12)
}

/** What is wrong with a new Browser code, or null. */
internal fun weakCode(code: String): String? = when {
    code.length != Locks.DIGITS || code.any { it !in '0'..'9' } -> "Six digits"
    code.toSet().size < 3 || code.zipWithNext { a, b -> b - a }.toSet().let { it == setOf(1) || it == setOf(-1) } || code.take(3) == code.drop(3) -> "Too easy to guess. Choose other digits."
    else -> null
}

/**
 * Puts a list from another phone ([theirs]) together with this one's ([mine]). [base] is what both had the last time:
 * so something taken away here goes there too, instead of coming back.
 */
internal fun <T, K> together(base: List<T>, mine: List<T>, theirs: List<T>, key: (T) -> K): List<T> {
    val b = base.associateBy(key); val m = mine.associateBy(key); val t = theirs.mapTo(HashSet(), key)
    return theirs.filter { key(it) !in b || key(it) in m }.map { x -> m[key(x)]?.takeIf { it != b[key(x)] } ?: x } +
        mine.filter { key(it) !in t && it != b[key(it)] }
}

internal const val SHARED_VISITS = 400
internal fun togetherVisits(base: List<Visit>, mine: List<Visit>, theirs: List<Visit>): List<Visit> {
    // what only fell off the end of the list because it is long wasn't taken away
    val end = if (mine.size >= SHARED_VISITS) mine.minOf { it.at } else 0
    return together(base.filter { it.at >= end }, mine, theirs) { it.url to it.at }.sortedByDescending { it.at }.take(SHARED_VISITS)
}
/** The history of this phone after another one's came: its own older pages stay. */
internal fun withShared(own: List<Visit>, shared: List<Visit>): List<Visit> =
    if (shared.size < SHARED_VISITS) shared else shared + own.filter { it.at < shared.last().at }

/** Settings, one by one: what was changed here wins, the rest is taken over. */
internal fun togetherFields(base: JsonObject, mine: JsonObject, theirs: JsonObject): JsonObject =
    JsonObject((theirs.keys + mine.keys).associateWith { k -> mine[k]?.takeIf { it != base[k] } ?: theirs[k] ?: mine.getValue(k) })

// ---------------------------------------------------------------- sign-ins

/** One thing a site keeps to know you again. [host] is who set it; [domain] says that its other addresses get it too. */
@Serializable internal data class Crumb(val host: String, val line: String) {
    val name get() = line.substringBefore('=').trim()
    fun part(p: String): String? = line.split(';').drop(1).map { it.trim() }.firstOrNull { it.equals(p, true) || it.startsWith("$p=", true) }?.let { if ('=' in it) it.substringAfter('=').trim() else "" }
    val hidden get() = part("httponly") != null
    val id get() = name + "|" + host + "|" + (part("path") ?: "/") + (if (part("domain") != null) "|d" else "")
    /** Takes it away again: the same place, already over. */
    val gone get() = "$name=; path=${part("path") ?: "/"}" + (part("domain")?.let { "; domain=$it" } ?: "") + "; secure; expires=Thu, 01 Jan 1970 00:00:00 GMT"
}

/** Only for counting visitors or for one phone: it changes all the time and signs nobody in. */
private val NOISE = Regex("_ga.*|_gid|_gat.*|_gcl.*|_fbp|_fbc|__utm.*|__cf_bm|cf_clearance|_cfuvid|_hj.*|_clck|_clsk|_uet.*|__gads|__gpi|__eoi|amplitude.*|mp_.*|optimizely.*|ajs_.*|wd|dpr", RegexOption.IGNORE_CASE)

/**
 * A line as Android's web part gives it. A domain without a dot in front is a cookie of that one address only: it has
 * to be put back without the domain, or it would become one for all, and "__Host-" ones would be refused.
 */
internal fun crumb(asked: String, line: String): Crumb? {
    val parts = line.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    val name = parts.firstOrNull()?.substringBefore('=')?.trim().orEmpty()
    if (name.isEmpty() || '=' !in parts[0] || NOISE.matches(name)) return null
    val domain = parts.drop(1).firstOrNull { it.startsWith("domain=", true) }?.substringAfter('=')?.trim()?.lowercase()
    val everywhere = domain != null && domain.startsWith(".") && !name.startsWith("__Host-")
    val host = domain?.trimStart('.')?.ifEmpty { null } ?: asked
    // never for a site that has nothing to do with the one that was asked
    if (asked != host && !asked.endsWith(".$host")) return null
    val rest = parts.drop(1).filterNot { it.startsWith("domain=", true) || it.startsWith("max-age=", true) && parts.any { p -> p.startsWith("expires=", true) } }
    return Crumb(host, (listOf(parts[0]) + rest + (if (everywhere) listOf("domain=.$host") else emptyList())).joinToString("; "))
}

/** Addresses that belong together, for keeping them in one place: www.x.com and login.x.com. It decides nothing about who gets what. */
internal fun family(host: String): String {
    val p = host.split('.')
    if (p.size < 3 || p.all { it.all(Char::isDigit) }) return host
    val n = if (p.last().length == 2 && p[p.size - 2].length <= 3) 3 else 2
    return p.takeLast(n).joinToString(".")
}

/** What one family of addresses keeps. [local] is what pages themselves wrote down to know you, by address. */
@Serializable internal data class SignIn(val family: String, val hosts: List<String> = emptyList(), val crumbs: List<Crumb> = emptyList(), val local: Map<String, Map<String, String>> = emptyMap(), val at: Long = 0) {
    /** Which parts there are, and a short mark of each: enough to see what changed, without keeping it twice. */
    fun marks(): Map<String, String> = crumbs.associate { it.id to Locks.short(it.line.substringBefore(';')) } + local.flatMap { (h, m) -> m.map { (k, v) -> "local|$h|$k" to Locks.short(v) } }
}

/** A saved password belongs to one address; "www." and "m." are the same site's own. */
internal fun loginSite(url: String): String = siteOf(url, true).let { if (it.startsWith("m.") && it.count { c -> c == '.' } >= 2) it.drop(2) else it }

/** Ask to save? Not when it is saved like this already, and not where the person said never. */
internal fun worthSaving(logins: List<Login>, never: List<String>, site: String, name: String, password: String): Boolean =
    site.isNotEmpty() && password.length in 1..200 && name.length <= 200 && site !in never && logins.none { it.site == site && it.password == password && (it.name == name || name.isEmpty()) }

/**
 * Runs in every page before its own scripts. It says when a sign-in form was sent, and when someone stands in a
 * password box, so Porch can offer. It gets nothing back: a page never learns that a password is saved. What it says is
 * as untrusted as the page: at worst Porch asks whether to save something for that page's own address.
 */
internal const val FORMS_SCRIPT = """(function(){if(window!==window.top||!window.porchForms)return;var P=window.porchForms,say=P.postMessage.bind(P),last='',asked=0;
function boxes(){return Array.prototype.filter.call(document.querySelectorAll('input[type=password]'),function(e){return e.offsetParent!==null||e.value;});}
function nameFor(p){var all=Array.prototype.slice.call((p.form||document).querySelectorAll('input')),i=all.indexOf(p),n='';
for(var j=(i<0?all.length:i)-1;j>=0;j--){var e=all[j],t=(e.type||'text').toLowerCase();if((t==='text'||t==='email'||t==='tel')&&e.value){n=e.value;break;}}return n;}
function look(){try{var b=boxes().filter(function(e){return e.value;});if(!b.length)return;var p=b.length>1?b[b.length-1]:b[0],m=JSON.stringify({t:'sent',n:nameFor(p).slice(0,200),p:p.value.slice(0,201)});if(m!==last){last=m;say(m);}}catch(e){}}
document.addEventListener('submit',look,true);
document.addEventListener('keydown',function(e){if(e.key==='Enter')look();},true);
document.addEventListener('click',function(e){var b=e.target&&e.target.closest&&e.target.closest('button,input[type=submit],[role=button]');if(b)look();},true);
document.addEventListener('focusin',function(e){var i=e.target;if(!i||i.tagName!=='INPUT')return;if(i.type==='password'||(boxes().length&&/^(text|email|tel)$/.test(i.type)&&/user|mail|login|phone|name|id/i.test(i.name+i.id+i.autocomplete)))if(Date.now()-asked>800){asked=Date.now();say(JSON.stringify({t:'box'}));}},true);
})();"""

/** Fills in a sign-in, after the person tapped it. Checks the address once more, inside the page itself. */
internal fun fillScript(site: String, l: Login): String {
    fun q(s: String) = kotlinx.serialization.json.JsonPrimitive(s).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    return """(function(){if(window!==window.top||location.protocol!=='https:'||location.hostname!==${q(site)})return;
function put(e,v){var d=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');d.set.call(e,v);e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));}
var p=Array.prototype.filter.call(document.querySelectorAll('input[type=password]'),function(e){return e.offsetParent!==null;})[0],all=Array.prototype.slice.call(((p&&p.form)||document).querySelectorAll('input')).filter(function(e){return /^(text|email|tel)${'$'}/.test(e.type)&&e.offsetParent!==null;}),n=null;
if(p){all.forEach(function(e){if(p.compareDocumentPosition(e)&2)n=e;});put(p,${q(l.password)});}else n=document.activeElement&&/^(text|email|tel)${'$'}/.test(document.activeElement.type||'')?document.activeElement:null;
if(n&&${q(l.name)})put(n,${q(l.name)});})()"""
}

/** Pages that keep who you are in their own storage: only what sounds like it. */
internal const val LOCAL_SCRIPT = """(function(){try{var o={},n=0;for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i),v=localStorage.getItem(k);if(/token|auth|session|jwt|login|credential|account|user/i.test(k)&&v.length<12000&&(n+=v.length+k.length)<40000)o[k]=v;}return JSON.stringify(o);}catch(e){return '{}';}})()"""
internal fun localBack(host: String, kept: Map<String, String>): String {
    val o = JsonObject(kept.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    return "(function(){try{if(window!==window.top||location.hostname!==${kotlinx.serialization.json.JsonPrimitive(host)})return;var o=JSON.parse(${kotlinx.serialization.json.JsonPrimitive(o)});for(var k in o)localStorage.setItem(k,o[k]);}catch(e){}})()"
}
