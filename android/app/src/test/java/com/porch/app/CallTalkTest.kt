package com.porch.app

import com.porch.app.calls.CallLink
import com.porch.app.calls.CallPeer
import com.porch.app.calls.CallRoute
import com.porch.app.calls.CallTalk
import com.porch.app.calls.CallWay
import com.porch.app.calls.PeerLink
import com.porch.app.calls.callTime
import com.porch.app.calls.routeOf
import com.porch.app.calls.routesToOffer
import com.porch.app.calls.thrifty
import com.porch.app.data.Backend
import com.porch.app.data.iceHosts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The same examples as the website's tests/call-talk.test.mjs. */
@RunWith(RobolectricTestRunner::class)
class CallTalkTest {
    @Test fun time() = assertEquals(listOf("0:00", "0:07", "12:03", "1:02:03"), listOf(0L, 7L, 723L, 3723L).map(::callTime))

    @Test fun littleData() {
        val out = thrifty("v=0\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=1\r\na=ptime:20\r\na=rtpmap:0 PCMU/8000\r\n")
        assertTrue("a=fmtp:111 minptime=10;useinbandfec=1;usedtx=1;stereo=0;maxaveragebitrate=20000\r\na=ptime:40\r\n" in out)
        assertEquals(1, Regex("ptime:40").findAll(out).count())
        assertEquals(out, thrifty(out))
        assertTrue(thrifty("a=rtpmap:96 opus/48000/2\r\n").startsWith("a=rtpmap:96 opus/48000/2\r\na=fmtp:96 "))
        assertEquals("nothing", thrifty("nothing"))
    }

    @Test fun whereTheVoiceComesOut() {
        val phone = listOf(CallRoute.Phone, CallRoute.Speaker)
        assertEquals(CallRoute.Phone, routeOf(phone, null))
        assertEquals(CallRoute.Speaker, routeOf(phone, CallRoute.Speaker))
        assertEquals(CallRoute.Bluetooth, routeOf(phone + CallRoute.Bluetooth, null))
        assertEquals(CallRoute.Phone, routeOf(phone, CallRoute.Bluetooth))        // taken off meanwhile
        assertEquals(CallRoute.Speaker, routeOf(listOf(CallRoute.Speaker), null))  // a tablet
        assertEquals(listOf(CallRoute.Speaker, CallRoute.Headset), routesToOffer(phone + CallRoute.Headset))
    }

    @Test fun theHelpersAnswer() {
        fun hosts(s: String) = iceHosts(Backend.json.parseToJsonElement(s).jsonObject)
        val h = hosts("""{"iceServers":[{"urls":["stun:a"]},{"urls":["turn:a","turns:b"],"username":"u","credential":"p"}]}""")
        assertEquals(listOf("turn:a", "turns:b"), h[1].urls); assertEquals("u", h[1].user); assertEquals("p", h[1].password)
        assertEquals(listOf("turn:a"), hosts("""{"iceServers":{"urls":"turn:a"}}""").single().urls)
        assertTrue(hosts("{}").isEmpty())
    }

    /** A pretend connection: connected as soon as both sides are described. */
    private class Peer(val scope: CoroutineScope) : CallPeer {
        lateinit var talk: CallTalk
        override var mine: String? = null
        override var waitsForAnswer = false
        var theirs: String? = null; override val described get() = theirs != null
        var n = 0; val ways = mutableListOf<String>(); var closed = false
        private fun connected() { scope.launch { talk.link(PeerLink.Connected) } }
        override suspend fun offer(fresh: Boolean) { n++; mine = "offer$n" + if (fresh) "r" else ""; waitsForAnswer = true }
        override suspend fun answer() { mine = "answer to $theirs"; connected() }
        override suspend fun take(offer: Boolean, sdp: String) { theirs = sdp; if (!offer) { waitsForAnswer = false; connected() } }
        override suspend fun add(way: CallWay) { assertTrue(described); ways += way.candidate }
        override fun close() { closed = true }
    }
    private class Side(scope: CoroutineScope) { val peer = Peer(scope); val links = mutableListOf<CallLink>(); val talk get() = peer.talk }
    private class Pair2(scope: CoroutineScope, lose: (String, JsonObject) -> Boolean = { _, _ -> false }) {
        val a = Side(scope); val b = Side(scope); var sent = 0
        init {
            for ((name, me, other) in listOf(Triple("a", a, b), Triple("b", b, a))) me.peer.talk = CallTalk(me.peer, name == "a", scope,
                send = { m -> sent++; if (!lose(name, m)) scope.launch { delay(1); other.talk.hear(m) } }, onLink = { me.links += it }, readyEvery = 12, lostAfter = 40, giveUpAfter = 250)
        }
        fun stop() { a.talk.stop(); b.talk.stop() }
    }
    private fun msg(t: String, c: String? = null) = buildJsonObject { put("t", t); if (c != null) put("c", c) }

    @Test fun findEachOtherAlsoWhenASignalIsLost() = runBlocking {
        var dropped = 0
        val p = Pair2(this) { _, m -> m["t"]?.jsonPrimitive?.content == "offer" && dropped++ == 0 }
        p.a.talk.hear(msg("ice", "early"))
        p.a.talk.begin(); p.b.talk.begin(); delay(120)
        assertEquals(CallLink.Talking, p.a.links.last()); assertEquals(CallLink.Talking, p.b.links.last())
        assertEquals(listOf("early"), p.a.peer.ways)
        assertEquals("offer1", p.b.peer.theirs)
        val sent = p.sent; delay(50); assertEquals(sent, p.sent)
        p.stop()
    }
    @Test fun aLostWayIsFoundAgain() = runBlocking {
        val p = Pair2(this)
        p.a.talk.begin(); p.b.talk.begin(); delay(80)
        p.b.talk.link(PeerLink.Failed); delay(80)
        assertEquals(listOf(CallLink.Weak, CallLink.Talking), p.b.links.takeLast(2).distinct())
        assertTrue(p.b.peer.theirs!!.endsWith("r"))
        p.a.talk.link(PeerLink.Disconnected); delay(150)
        assertTrue(CallLink.Weak in p.a.links); assertEquals(CallLink.Talking, p.a.links.last())
        p.stop()
    }
    @Test fun byeAndGivingUp() = runBlocking {
        val p = Pair2(this)
        p.a.talk.begin(); p.b.talk.begin(); delay(80)
        p.b.talk.stop(); p.a.talk.hear(msg("bye"))
        assertEquals(CallLink.Over, p.a.links.last()); assertTrue(p.a.peer.closed)
        val lone = Pair2(this) { _, _ -> true }
        lone.b.talk.begin(); delay(400)
        assertEquals(CallLink.Over, lone.b.links.last()); assertTrue(lone.b.peer.closed)
    }
}
