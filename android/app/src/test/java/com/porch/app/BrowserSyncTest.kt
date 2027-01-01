package com.porch.app

import com.porch.app.ui.apps.browser.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Two phones, one server that behaves like database updates 176 and 189, and what the server must never see. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BrowserSyncTest {
    private class Server : SyncServer {
        var key: String? = null; var lock = ""; var proof: String? = null; var wrong = 0; val rows = linkedMapOf<String, SyncItem>(); var rev = 0L; var puts = 0
        override suspend fun get(after: Long) = buildJsonObject {
            put("on", true); if (key != null) { put("key", key); put("lock", shown()); put("more", false)
                put("items", Json.encodeToJsonElement(rows.values.filter { it.rev > after }.sortedBy { it.rev })) } }
        private fun shown() = if (proof == null) lock else lock.substringBeforeLast('.')
        override suspend fun start(lock: String, proof: String): JsonObject { if (key == null) { key = java.util.UUID.randomUUID().toString(); this.lock = lock; this.proof = proof }; return buildJsonObject { put("key", key); put("lock", shown()); put("mine", this@Server.lock == lock) } }
        override suspend fun open(proof: String) = buildJsonObject {
            if (wrong == 5) put("wait", 60) else if (proof == this@Server.proof) { wrong = 0; put("key", key); put("lock", lock) } else if (++wrong == 5) put("wait", 60) else put("left", 5 - wrong) }
        override suspend fun change(key: String, lock: String, proof: String): Boolean { if (key != this.key) return false; this.lock = lock; this.proof = proof; wrong = 0; return true }
        override suspend fun put(key: String, items: List<SyncItem>): JsonObject {
            if (key != this.key) return buildJsonObject { put("gone", true) }
            puts++
            val saved = mutableListOf<JsonObject>(); val newer = mutableListOf<SyncItem>()
            items.forEach { i -> val have = rows[i.id]; if (have != null && have.rev != i.rev) newer += have else { rows[i.id] = i.copy(rev = ++rev); saved += buildJsonObject { put("id", i.id); put("rev", rev) } } }
            return buildJsonObject { put("saved", JsonArray(saved)); put("newer", Json.encodeToJsonElement(newer)) }
        }
        override suspend fun stop() { key = null; rows.clear() }
    }
    private class Jar : Crumbs {
        val at = linkedMapOf<String, Crumb>()
        override val works = true
        override fun read(host: String) = at.values.filter { it.host == host || it.part("domain") != null && host.endsWith("." + it.host) }
        override fun put(host: String, line: String) { val c = crumb(host, line)!!; if ("1970" in line) at.remove(c.id) else at[c.id] = c }
        override fun done() {}
        val names get() = at.values.map { it.name }.toSet()
    }
    private var time = 1_000_000L
    private inner class Phone(name: String, server: Server) {
        private val c = RuntimeEnvironment.getApplication()
        private val id = name + System.nanoTime()
        val store = BrowserStore.of(c, id); val vault = BrowserVault.of(c, id); val jar = Jar()
        val sync = BrowserSync(store, vault, jar, server) { ++time }
        fun news() = runBlocking { sync.fetch(force = true) }
        fun signIn() { jar.put("www.facebook.com", "c_user=100; domain=.facebook.com; path=/; secure; expires=Fri, 31 Dec 2027 10:00:00 GMT"); jar.put("www.facebook.com", "xs=secret-session; domain=.facebook.com; path=/; secure; httponly"); sync.touch("https://www.facebook.com/home") }
    }
    private val server = Server()
    private lateinit var a: Phone; private lateinit var b: Phone
    @Before fun two() = runBlocking {
        a = Phone("a", server); b = Phone("b", server)
        a.news(); assertEquals(SyncStage.Off, a.sync.stage)
        assertTrue(a.sync.begin("492716"))
        b.news(); assertEquals(SyncStage.Elsewhere, b.sync.stage)
        assertEquals(Tried(false, left = 4), b.sync.join("492717")); assertEquals(Tried(true), b.sync.join("492716")); assertEquals(SyncStage.On, b.sync.stage)
    }

    @Test fun `signed in to Facebook on one phone, signed in on the other`() {
        a.signIn(); a.news(); b.news()
        assertEquals(setOf("c_user", "xs"), b.jar.names)
        assertTrue(b.jar.at.values.first { it.name == "xs" }.hidden)
        // and signing out goes along too
        b.jar.at.clear(); b.sync.touch("https://www.facebook.com/"); b.news(); a.news()
        assertEquals(emptySet<String>(), a.jar.names)
    }
    @Test fun `signed in before it was turned on`() {
        val s = Server(); val old = Phone("old", s)
        old.signIn(); old.store.change { it.copy(visits = listOf(Visit("https://www.facebook.com/home", "F", 5))) }
        // Porch was closed in between: what was opened today is forgotten, what the sites kept is not
        val next = BrowserSync(old.store, old.vault, old.jar, s) { ++time }
        runBlocking { next.fetch(force = true); assertTrue(next.begin("492716")) }
        val new = Phone("new", s); new.news(); runBlocking { assertTrue(new.sync.join("492716").ok) }
        assertTrue("xs" in new.jar.names)
    }
    @Test fun `a visit without being signed in never signs the other phone out`() {
        a.signIn(); a.news()
        b.jar.put("www.facebook.com", "datr=x; domain=.facebook.com; path=/; httponly"); b.sync.touch("https://www.facebook.com/")
        b.news(); a.news()
        assertTrue("xs" in a.jar.names && "xs" in b.jar.names)
    }
    @Test fun `passwords, bookmarks, history, settings and tabs`() {
        a.vault.change { it.copy(logins = listOf(Login("facebook.com", "nadia", "pass-word-1", 1))) }
        a.store.change { it.copy(marks = it.marks.drop(1) + Mark("https://porch.bd/", "Porch"), visits = listOf(Visit("https://x.com/", "X", 5)), engine = "Bing", tabs = listOf(SavedTab("https://y.com/", "Y"))) }
        a.news(); b.news()
        assertEquals("nadia", b.vault.kept.logins.single().name)
        assertEquals(a.store.kept.marks, b.store.kept.marks); assertEquals(1, b.store.kept.visits.size); assertEquals("Bing", b.store.kept.engine)
        assertEquals("https://y.com/", b.vault.kept.sync!!.others.single().tabs.single().url)
        // both change something before they hear of each other
        a.store.change { it.copy(marks = it.marks + Mark("https://a.com/", "A"), textSize = 130) }
        b.store.change { it.copy(marks = it.marks.filter { m -> m.title != "Porch" } + Mark("https://b.com/", "B"), visits = emptyList(), engine = "DuckDuckGo") }
        a.news(); b.news(); a.news()
        val names = a.store.kept.marks.map { it.title }.toSet()
        assertEquals(names, b.store.kept.marks.map { it.title }.toSet())
        assertTrue("A" in names && "B" in names && "Porch" !in names)
        assertTrue(a.store.kept.visits.isEmpty())
        listOf(a, b).forEach { assertEquals("DuckDuckGo", it.store.kept.engine); assertEquals(130, it.store.kept.textSize) }
        // nothing changed: nothing is sent
        val before = server.puts; a.news(); b.news(); a.news(); assertEquals(before, server.puts)
    }
    @Test fun `the server sees nothing`() {
        a.signIn(); a.vault.change { it.copy(logins = listOf(Login("facebook.com", "nadia", "pass-word-1", 1))) }; a.news()
        val all = server.rows.values.joinToString { it.id + it.data + String(Locks.back(it.data), Charsets.ISO_8859_1) } + server.lock + server.proof
        listOf("facebook", "nadia", "pass-word", "secret-session", "492716").forEach { assertFalse(it, it in all) }
        // two things changed places by somebody: they don't open
        val key = Locks.back(a.vault.kept.sync!!.key); val x = server.rows.values.first()
        assertNull(Locks.open(key, x.data, server.key + "another"))
    }
    @Test fun `a wrong code five times has to wait, and only who knows it gets the lock`() = runBlocking {
        val c = Phone("c", server); c.news()
        repeat(4) { n -> assertEquals(Tried(false, left = 4 - n), c.sync.join("00000$n")) }
        assertEquals(Tried(false, wait = 60), c.sync.join("000009")); assertEquals(Tried(false, wait = 60), c.sync.join("492716"))
        assertEquals(SyncStage.Elsewhere, c.sync.stage); assertNull(c.vault.kept.sync)
        assertEquals("Too many wrong codes. Try again in 60 minutes.", triedWords(Tried(false, wait = 60), true))
        assertEquals("That isn't the code. One more try, then you have to wait an hour.", triedWords(Tried(false, left = 1), true))
    }
    @Test fun `a second phone that starts it gets the first one's code question`() = runBlocking {
        val c = Phone("c", server); assertFalse(c.sync.begin("830517")); assertEquals(SyncStage.Elsewhere, c.sync.stage)
        assertTrue(c.sync.join("492716").ok)
    }
    @Test fun `another code, without losing anything`() = runBlocking {
        a.signIn(); a.news(); assertTrue(a.sync.change("830517"))
        val c = Phone("c", server); c.news(); assertFalse(c.sync.join("492716").ok); assertTrue(c.sync.join("830517").ok)
        assertTrue("xs" in c.jar.names)
        b.news(); assertEquals(SyncStage.On, b.sync.stage)
    }
    @Test fun `a long password from before goes on, and can become six digits`() = runBlocking {
        val key = Locks.back(a.vault.kept.sync!!.key); a.signIn(); a.news()
        server.lock = Locks.lockKey(key, "my long words 7", 1000); server.proof = null
        val c = Phone("c", server); c.news(); assertFalse(c.sync.byCode)
        assertEquals(Tried(false), c.sync.join("492716")); assertTrue(c.sync.join("my long words 7").ok); assertFalse(c.sync.byCode)
        assertTrue(c.sync.change("830517")); assertTrue(c.sync.byCode)
        val d = Phone("d", server); d.news(); assertTrue(d.sync.byCode); assertTrue(d.sync.join("830517").ok); assertTrue("xs" in d.jar.names)
    }
    @Test fun `turned off on one phone, the other goes on by itself`() {
        a.signIn(); a.news(); b.news()
        runBlocking { a.sync.stop() }; assertTrue(server.rows.isEmpty())
        b.news(); assertEquals(SyncStage.Off, b.sync.stage); assertTrue("xs" in b.jar.names); assertNull(b.vault.kept.sync)
    }
    @Test fun `what pages wrote down waits for that page`() {
        a.signIn(); a.sync.wrote("www.facebook.com", mapOf("auth_token" to "t'1\"")); a.news(); b.news()
        assertEquals(mapOf("auth_token" to "t'1\""), b.sync.locals["www.facebook.com"])
        b.sync.localPut("www.facebook.com"); assertTrue(b.sync.locals.isEmpty())
    }

    @Test fun crumbs() {
        assertEquals("login.x.com", crumb("login.x.com", "s=1; domain=login.x.com; path=/; secure")!!.let { assertNull(it.part("domain")); it.host })
        assertEquals("s=1; path=/; secure; domain=.x.com", crumb("login.x.com", "s=1; domain=.x.com; path=/; secure")!!.line)
        assertNull(crumb("x.com", "s=1; domain=.other.com; path=/")); assertNull(crumb("x.com", "_ga=1; path=/")); assertNull(crumb("evilx.com", "s=1; domain=.x.com"))
        assertNull(crumb("x.com", "__Host-s=1; domain=.x.com; path=/")!!.part("domain"))
        assertEquals(listOf("facebook.com", "x.com.bd", "bbc.co.uk", "10.0.0.1", "x.com"), listOf("m.facebook.com", "www.x.com.bd", "www.bbc.co.uk", "10.0.0.1", "x.com").map(::family))
    }
    @Test fun passwords() {
        assertEquals("facebook.com", loginSite("https://m.facebook.com/login")); assertEquals("m.com", loginSite("https://m.com/")); assertEquals("login.x.com", loginSite("https://login.x.com/"))
        val l = listOf(Login("x.com", "a", "p", 1))
        assertFalse(worthSaving(l, emptyList(), "x.com", "a", "p")); assertTrue(worthSaving(l, emptyList(), "x.com", "a", "q")); assertFalse(worthSaving(l, listOf("y.com"), "y.com", "a", "q"))
        listOf("12345", "1234567", "12345a", "111111", "121212", "123456", "654321", "492492").forEach { assertNotNull(it, weakCode(it)) }
        listOf("492716", "100294", "123457").forEach { assertNull(it, weakCode(it)) }
        assertTrue("\\\"" in fillScript("x.com", Login("x.com", "a", "p\"x", 1)))
        val lock = Locks.lockKey(ByteArray(32) { 7 }, "my long words 7", 1000); assertNull(Locks.openKey(lock, "x")); assertArrayEquals(ByteArray(32) { 7 }, Locks.openKey(lock, "my long words 7"))
    }
}
