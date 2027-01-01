package com.porch.app.ui.apps.browser

import android.os.Build
import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.CookieManagerCompat
import androidx.webkit.WebViewFeature
import com.porch.app.data.Repo
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** What the server says and keeps; a pretend one in the tests. */
internal interface SyncServer {
    suspend fun get(after: Long): JsonObject
    suspend fun start(lock: String, proof: String): JsonObject
    suspend fun open(proof: String): JsonObject
    suspend fun change(key: String, lock: String, proof: String): Boolean
    suspend fun put(key: String, items: List<SyncItem>): JsonObject
    suspend fun stop()
}
@Serializable internal data class SyncItem(val id: String, val data: String, val rev: Long)
internal object PorchServer : SyncServer {
    override suspend fun get(after: Long) = Repo.browserGet(after)
    override suspend fun start(lock: String, proof: String) = Repo.browserCodeStart(lock, proof)
    override suspend fun open(proof: String) = Repo.browserCodeOpen(proof)
    override suspend fun change(key: String, lock: String, proof: String) = Repo.browserCodeChange(key, lock, proof)
    override suspend fun put(key: String, items: List<SyncItem>) = Repo.browserPut(key, items.map { Triple(it.id, it.data, it.rev) })
    override suspend fun stop() = Repo.browserStop()
}

/** Where sites keep who you are. */
internal interface Crumbs {
    val works: Boolean
    fun read(host: String): List<Crumb>
    fun put(host: String, line: String)
    fun done()
}

@Serializable private data class Sealed(val name: String, val body: JsonElement)
@Serializable private data class Shared(val engine: String, val block: Boolean, val allowed: List<String>, val saveData: Boolean, val dark: Boolean, val textSize: Int, val keepHistory: Boolean, val keepTabs: Boolean, val porchLinks: Boolean)
private fun BrowserKept.shared() = Shared(engine, block, allowed, saveData, dark, textSize, keepHistory, keepTabs, porchLinks)

/** Off: nobody started it. Elsewhere: another phone did, and this one needs the code once. */
internal enum class SyncStage { Unknown, Off, Elsewhere, On, Closed }
/** How a code or password did: [left] tries before it has to wait, or [wait] minutes. */
internal data class Tried(val ok: Boolean, val left: Int? = null, val wait: Int? = null)

/**
 * The same Browser on all your phones. It asks when the Browser opens and sends what changed when something important
 * happens and when you leave: only the parts that are different. Runs on the main thread; the heavy work doesn't.
 */
internal class BrowserSync(private val store: BrowserStore, private val vault: BrowserVault, private val crumbs: Crumbs, private val server: SyncServer, private val onSettings: () -> Unit = {}, private val clock: () -> Long = System::currentTimeMillis) {
    var stage by mutableStateOf(if (vault.kept.sync != null) SyncStage.On else SyncStage.Unknown); private set
    var busy by mutableStateOf(false); private set
    var last by mutableStateOf(0L); private set
    /** Six digits open it; false: a long password from before database update 189. */
    var byCode by mutableStateOf(true); private set
    /** The other phone's lock, until the code opens it. */
    private var lock: Pair<String, String>? = null
    private val one = Mutex()
    private var asked = 0L
    private var soon: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // sites opened since the last time, told from the pages' own threads
    private val touched = ConcurrentHashMap<String, MutableSet<String>>()
    private val written = ConcurrentHashMap<String, Map<String, String>>()
    private val signed = ConcurrentHashMap.newKeySet<String>()
    fun touch(url: String) { val h = siteOf(url); if (h.isNotEmpty()) touched.getOrPut(family(h)) { ConcurrentHashMap.newKeySet() }.add(h) }
    fun wrote(host: String, kept: Map<String, String>) { if (kept.isNotEmpty()) written[host] = kept }
    /** A sign-in form was sent: this site is worth keeping, and soon. */
    fun signing(url: String) { signed.add(family(siteOf(url))); touch(url); push(6_000) }

    /** Before the first page opens, so it knows you already. Asks at most every twenty seconds. */
    suspend fun fetch(force: Boolean = false) {
        if (!force && clock() - asked < 20_000) return
        asked = clock()
        runCatching { one.withLock { busy = true; round() } }
        busy = false
    }
    fun push(after: Long = 3_000) {
        if (stage != SyncStage.On) return
        soon?.cancel()
        soon = scope.launch { delay(after); launch { runCatching { one.withLock { busy = true; send() } }; busy = false } }
    }

    private suspend fun round() {
        var more = true
        while (more) {
            val s = vault.kept.sync
            val r = server.get(s?.after ?: Long.MAX_VALUE)   // without the key only the lock is asked for
            if (r["on"]?.jsonPrimitive?.boolean == false) { stage = if (s != null) SyncStage.On else SyncStage.Closed; return }
            val key = r["key"]?.jsonPrimitive?.content
            if (key == null) { if (s != null) leave(); stage = SyncStage.Off; return }
            r["lock"]?.jsonPrimitive?.content?.let { byCode = Locks.isCode(it) }
            if (s == null || s.keyId != key) { if (s != null) leave(); elsewhere(key, r.getValue("lock").jsonPrimitive.content); return }
            take(r.getValue("items").jsonArray.map { json.decodeFromJsonElement(SyncItem.serializer(), it) })
            more = r["more"]?.jsonPrimitive?.boolean == true
        }
        send()
    }
    /** Turned off or started again on another phone: what is here stays here, on its own. */
    private fun leave() { vault.change { it.copy(sync = null) }; stage = SyncStage.Off }

    /** Starts it with a new code. False: another phone was first, and its code is needed. */
    suspend fun begin(code: String): Boolean = one.withLock {
        val key = Locks.bytes(32)
        val mine = withContext(Dispatchers.Default) { Locks.lockCode(key, code) }
        val r = server.start(mine.lock, mine.proof)
        val id = r.getValue("key").jsonPrimitive.content
        if (!r.getValue("mine").jsonPrimitive.boolean) { elsewhere(id, r.getValue("lock").jsonPrimitive.content); return@withLock false }
        byCode = true; on(id, key); true
    }
    private fun elsewhere(id: String, shown: String) { lock = id to shown; byCode = Locks.isCode(shown); stage = SyncStage.Elsewhere }
    /** The code (or, from before, the password) of the other phone. */
    suspend fun join(secret: String): Tried = one.withLock {
        val (id, l) = lock ?: return@withLock Tried(false)
        if (!Locks.isCode(l)) {
            val key = withContext(Dispatchers.Default) { Locks.openKey(l, secret) } ?: return@withLock Tried(false)
            on(id, key); return@withLock Tried(true)
        }
        val (proof, opens) = withContext(Dispatchers.Default) { Locks.knowing(l, secret) } ?: return@withLock Tried(false)
        val r = server.open(proof)
        val whole = r["lock"]?.jsonPrimitive?.content ?: return@withLock Tried(false, r["left"]?.jsonPrimitive?.int, r["wait"]?.jsonPrimitive?.int)
        val key = opens(whole) ?: return@withLock Tried(false)
        on(r.getValue("key").jsonPrimitive.content, key); Tried(true)
    }
    /** Another code, or six digits instead of a password. What is kept stays, and the other phones go on without typing it. */
    suspend fun change(code: String): Boolean = one.withLock {
        val s = vault.kept.sync ?: return@withLock false
        val next = withContext(Dispatchers.Default) { Locks.lockCode(Locks.back(s.key), code) }
        server.change(s.keyId, next.lock, next.proof).also { if (it) byCode = true }
    }
    private suspend fun on(id: String, key: ByteArray) {
        vault.change { it.copy(sync = SyncState(id, Locks.text(key), Locks.text(Locks.bytes(9)))) }
        lock = null; stage = SyncStage.On; asked = clock()
        // sites signed in to before it was turned on go along too, not only once they are opened again
        store.kept.visits.asSequence().map { it.url }.distinctBy { siteOf(it) }.take(EARLIER_SITES).forEach(::touch)
        busy = true
        // it is on now, also when the first exchange has to wait for the internet
        runCatching { round() }
        busy = false
    }
    suspend fun stop() = one.withLock { server.stop(); leave() }
    /** Forgets every sign-in, on all phones: called after the pages' own places were emptied. */
    fun forgotten() { vault.kept.sync?.known?.keys?.filter { it.startsWith(SITE) }?.forEach { touched.getOrPut(it.removePrefix(SITE)) { ConcurrentHashMap.newKeySet() } }; written.clear(); signed.clear(); push(500) }

    // ------------------------------------------------------------ what there is

    private class Doc<T>(val kind: KSerializer<T>, val empty: T, val mine: () -> T, val join: (T, T, T) -> T, val put: (T) -> Unit)
    private val docs: Map<String, Doc<*>> = mapOf(
        "marks" to Doc(ListSerializer(Mark.serializer()), START_MARKS, { store.kept.marks }, { b, m, t -> together(b, m, t) { it.url } }, { v -> store.change { it.copy(marks = v) } }),
        "history" to Doc(ListSerializer(Visit.serializer()), emptyList(), { store.kept.visits.take(SHARED_VISITS) }, ::togetherVisits, { v -> store.change { it.copy(visits = withShared(it.visits, v)) } }),
        "logins" to Doc(ListSerializer(Login.serializer()), emptyList(), { vault.kept.logins }, { b, m, t -> together(b, m, t) { it.site to it.name } }, { v -> vault.change { it.copy(logins = v) } }),
        "never" to Doc(ListSerializer(String.serializer()), emptyList(), { vault.kept.never }, { b, m, t -> together(b, m, t) { it } }, { v -> vault.change { it.copy(never = v) } }),
        "settings" to Doc(JsonObject.serializer(), json.encodeToJsonElement(Shared.serializer(), BrowserKept().shared()).jsonObject, { json.encodeToJsonElement(Shared.serializer(), store.kept.shared()).jsonObject }, ::togetherFields, { v ->
            runCatching { json.decodeFromJsonElement(Shared.serializer(), v) }.getOrNull()?.let { s -> store.change { it.copy(engine = s.engine, block = s.block, allowed = s.allowed, saveData = s.saveData, dark = s.dark, textSize = s.textSize.coerceIn(50, 300), keepHistory = s.keepHistory, keepTabs = s.keepTabs, porchLinks = s.porchLinks) }; onSettings() }
        }),
    )
    private fun <T> Doc<T>.text(v: T) = json.encodeToString(kind, v)
    private fun <T> Doc<T>.now() = text(mine())
    private fun <T> Doc<T>.takeIn(base: String?, theirs: JsonElement): String {
        val t = json.decodeFromJsonElement(kind, theirs); val b = base?.let { json.decodeFromString(kind, it) } ?: empty
        val now = mine(); val all = join(b, now, t)
        if (all != now) put(all)
        return text(t)
    }

    private fun known(name: String, k: Known) = vault.change { v -> v.copy(sync = v.sync?.copy(known = v.sync.known + (name to k))) }

    private suspend fun take(items: List<SyncItem>) {
        val s = vault.kept.sync ?: return
        val key = Locks.back(s.key)
        val open = withContext(Dispatchers.Default) { items.map { i -> i to (Locks.open(key, i.data, s.keyId + i.id)?.let { runCatching { json.decodeFromString(Sealed.serializer(), it.decodeToString()) }.getOrNull() }?.takeIf { Locks.scrambled(key, it.name) == i.id }) } }
        open.forEach { (i, d) -> if (d != null) runCatching {
            val before = vault.kept.sync?.known?.get(d.name)
            if (before == null || i.rev > before.rev) when {
                d.name in docs -> known(d.name, Known(i.rev, docs.getValue(d.name).takeIn(before?.base, d.body)))
                d.name.startsWith(SITE) -> known(d.name, Known(i.rev, signIn(json.decodeFromJsonElement(SignIn.serializer(), d.body), before)))
                d.name.startsWith(PHONE) -> { val p = json.decodeFromJsonElement(OtherPhone.serializer(), d.body)
                    if (p.id != s.device) vault.change { v -> v.copy(sync = v.sync?.copy(others = v.sync.others.filter { it.id != p.id } + p)) }
                    known(d.name, Known(i.rev, "")) }
            }
        } }
        items.maxOfOrNull { it.rev }?.let { m -> vault.change { v -> v.copy(sync = v.sync?.copy(after = maxOf(v.sync.after, m))) } }
    }

    /** Another phone signed in (or out) somewhere: the same here. */
    private fun signIn(theirs: SignIn, before: Known?): String {
        val base = before?.base?.let { json.decodeFromString(marksKind, it) }
        val mine = collect(theirs.family, theirs.hosts)
        // both phones used the site since: the later one counts. A site this phone never shared: the other one's.
        val changed = base != null && mine.marks() != base && touched.containsKey(theirs.family)
        if (!(changed && mine.at > theirs.at) && crumbs.works) {
            val there = theirs.crumbs.mapTo(HashSet()) { it.id }
            mine.crumbs.filter { it.id !in there && (base == null || it.id in base) }.forEach { crumbs.put(it.host, it.gone) }
            theirs.crumbs.filter { it.host == theirs.family || it.host.endsWith("." + theirs.family) }.forEach { crumbs.put(it.host, it.line) }
            crumbs.done()
            touched.remove(theirs.family)
            theirs.local.keys.forEach(written::remove)
            vault.change { v -> v.copy(sync = v.sync?.copy(locals = v.sync.locals + theirs.local.filterKeys { h -> h == theirs.family || h.endsWith("." + theirs.family) })) }
        }
        return json.encodeToString(marksKind, theirs.marks())
    }
    fun localPut(host: String) { if (vault.kept.sync?.locals?.containsKey(host) == true) vault.change { v -> v.copy(sync = v.sync?.copy(locals = v.sync.locals - host)) } }
    val locals get() = vault.kept.sync?.locals.orEmpty()

    private fun collect(family: String, hosts: Collection<String>): SignIn {
        val all = (hosts + touched[family].orEmpty() + family).distinct().filter { it == family || it.endsWith(".$family") }.take(30)
        return SignIn(family, all.sorted(), if (crumbs.works) all.flatMap(crumbs::read).distinctBy { it.id }.sortedBy { it.id } else emptyList(), written.filterKeys { it in all }.toSortedMap(), clock())
    }

    // ------------------------------------------------------------ sending

    private suspend fun send() {
        repeat(3) {
            val s = vault.kept.sync ?: return
            val out = mutableListOf<Triple<String, JsonElement, String>>()   // name, what, how it is remembered
            docs.forEach { (name, d) -> val now = d.now(); if (now != (s.known[name]?.base ?: if (s.known.isEmpty()) null else d.first())) out += Triple(name, json.parseToJsonElement(now), now) }
            val tabs = OtherPhone(s.device, Build.MODEL.orEmpty().ifBlank { "Phone" }.take(40), if (store.kept.keepTabs) store.kept.tabs else emptyList(), clock())
            val mark = Locks.short(tabs.tabs.toString() + tabs.name)
            if (s.known[PHONE + s.device]?.base != mark) out += Triple(PHONE + s.device, json.encodeToJsonElement(OtherPhone.serializer(), tabs), mark)
            if (crumbs.works) touched.keys.toList().forEach { f ->
                val old = s.known[SITE + f]?.base?.let { json.decodeFromString(marksKind, it) }
                val now = collect(f, emptyList())
                val worth = old != null || f in signed || now.crumbs.any { it.hidden }
                if (worth && now.marks() != old.orEmpty() && json.encodeToString(SignIn.serializer(), now).length < 90_000) out += Triple(SITE + f, json.encodeToJsonElement(SignIn.serializer(), now), json.encodeToString(marksKind, now.marks()))
                else touched.remove(f)
            }
            if (out.isEmpty()) { last = clock(); return }
            val key = Locks.back(s.key)
            val locked = withContext(Dispatchers.Default) { out.map { (name, body, _) -> val id = Locks.scrambled(key, name)
                SyncItem(id, Locks.lock(key, json.encodeToString(Sealed.serializer(), Sealed(name, body)).toByteArray(), s.keyId + id), s.known[name]?.rev ?: 0) } }
            val names = locked.map { it.id }.zip(out).toMap()
            val newer = mutableListOf<SyncItem>()
            for (few in inParts(locked)) {
                val r = server.put(s.keyId, few)
                if (r["gone"] != null) { leave(); return }
                r.getValue("saved").jsonArray.forEach { x -> val o = x.jsonObject; names[o.getValue("id").jsonPrimitive.content]?.let { (name, _, base) ->
                    known(name, Known(o.getValue("rev").jsonPrimitive.long, base)); if (name.startsWith(SITE)) touched.remove(name.removePrefix(SITE)) } }
                newer += r.getValue("newer").jsonArray.map { json.decodeFromJsonElement(SyncItem.serializer(), it) }
            }
            if (newer.isEmpty()) { last = clock(); return }
            // another phone was quicker: put the two together and send again. "after" stays, so nothing in between is missed.
            val after = vault.kept.sync?.after ?: 0
            take(newer)
            vault.change { v -> v.copy(sync = v.sync?.copy(after = after)) }
        }
    }
    private fun <T> Doc<T>.first() = text(empty)
    private fun inParts(all: List<SyncItem>): List<List<SyncItem>> {
        val parts = mutableListOf<MutableList<SyncItem>>(); var size = 0
        all.forEach { i -> if (parts.isEmpty() || size + i.data.length > 800_000 || parts.last().size >= 50) { parts += mutableListOf<SyncItem>(); size = 0 }; parts.last() += i; size += i.data.length }
        return parts
    }

    companion object {
        private const val EARLIER_SITES = 60
        const val SITE = "site:"; const val PHONE = "phone:"
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
        private val marksKind = MapSerializer(String.serializer(), String.serializer())
    }
}

/** The cookies of one Porch profile. Needs a WebView that keeps profiles apart and says everything about a cookie (2023 or newer). */
internal class PhoneCrumbs(private val jar: () -> CookieManager?) : Crumbs {
    override val works: Boolean get() = BrowserTabs.keepsApart && runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO) }.getOrDefault(false)
    override fun read(host: String) = runCatching { jar()?.let { CookieManagerCompat.getCookieInfo(it, "https://$host/") }.orEmpty().mapNotNull { crumb(host, it) } }.getOrDefault(emptyList())
    override fun put(host: String, line: String) { runCatching { jar()?.setCookie("https://$host/", line) } }
    override fun done() { runCatching { jar()?.flush() } }
}
