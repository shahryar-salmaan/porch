package com.porch.app.calls

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/*
 * How two sides of a call find each other and keep the call alive. The website does the same in src/lib/callTalk.js.
 * They talk over the live channel "call:<id>"; the voice itself goes from one to the other, encrypted, through Cloudflare.
 *   answering side: "ready" again and again until an offer comes; then "answer"
 *   calling side:   on "ready": "offer" (the same one again when asked again)
 *   both:           "ice" for each way that was found, "mute", "bye"
 */

/** Little data: about 20 kbit/s for a voice, almost nothing while nobody speaks, and fewer, fuller packets. */
fun thrifty(sdp: String): String {
    val opus = Regex("a=rtpmap:(\\d+) opus/48000", RegexOption.IGNORE_CASE).find(sdp)?.groupValues?.get(1) ?: return sdp
    val line = "a=fmtp:$opus minptime=10;useinbandfec=1;usedtx=1;stereo=0;maxaveragebitrate=20000"
    val has = Regex("a=fmtp:$opus [^\r\n]*")
    val out = if (has.containsMatchIn(sdp)) sdp.replaceFirst(has, line)
        else sdp.replaceFirst(Regex("(a=rtpmap:$opus [^\r\n]*)"), "\$1\r\n$line")
    return out.replace(Regex("a=ptime:\\d+\r?\n"), "").replaceFirst(line, "$line\r\na=ptime:40")
}

/** 0:07, 12:03, 1:02:03. The website says the same (`callTime`). */
fun callTime(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}" else "${s / 60}:${two(s % 60)}"
}

data class CallWay(val candidate: String, val mid: String?, val index: Int)

/** The connection itself ([RtcPeer]); tests give a pretend one. */
interface CallPeer {
    /** Our description as it is now. */
    val mine: String?
    /** We made an offer that isn't answered yet. */
    val waitsForAnswer: Boolean
    val described: Boolean
    suspend fun offer(fresh: Boolean)
    suspend fun answer()
    suspend fun take(offer: Boolean, sdp: String)
    suspend fun add(way: CallWay)
    fun close()
}

enum class CallLink { Connecting, Talking, Weak, Over }
enum class PeerLink { Connected, Disconnected, Failed }

class CallTalk(
    private val peer: CallPeer, private val caller: Boolean, private val scope: CoroutineScope,
    private val send: (JsonObject) -> Unit, private val onLink: (CallLink) -> Unit, private val onMuted: (Boolean) -> Unit = {},
    private val readyEvery: Long = 1_200, private val lostAfter: Long = 4_000, private val giveUpAfter: Long = 25_000,
) {
    private var over = false
    private var offered = false
    private var answeredTo = ""
    private val waiting = mutableListOf<CallWay>()
    private var asking: Job? = null
    private var lost: Job? = null
    private var giveUp: Job? = null
    private val turn = Mutex()   // one description at a time, in the order they came

    private fun say(t: String, more: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) = send(buildJsonObject { put("t", t); more() })
    private fun inTurn(job: suspend () -> Unit) {
        scope.launch {
            turn.withLock {
                if (over) return@withLock
                try { job() } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Porch", "call: ${e.message}") }
            }
        }
    }

    /** The other one picked up (or we did): find each other. */
    fun begin() { onLink(CallLink.Connecting); watch(); if (!caller) ready(false) }

    fun stop() {
        if (over) return
        over = true
        asking?.cancel(); lost?.cancel(); giveUp?.cancel()
        peer.close()
    }
    private fun fail() { if (!over) { stop(); onLink(CallLink.Over) } }
    private fun watch() { giveUp?.cancel(); giveUp = scope.launch { delay(giveUpAfter); giveUp = null; fail() } }

    private fun ready(again: Boolean) {
        asking?.cancel()
        asking = scope.launch { while (!over) { say("ready") { if (again) put("again", true) }; delay(readyEvery) } }
    }
    private suspend fun offer(fresh: Boolean) {
        if (fresh || !offered) { peer.offer(fresh); offered = true }
        say("offer") { put("sdp", thrifty(peer.mine ?: return@say)) }
    }
    private suspend fun described(offer: Boolean, sdp: String) {
        peer.take(offer, sdp)
        val some = waiting.toList(); waiting.clear()
        some.forEach { peer.add(it) }
    }
    private fun findNewWay() {
        if (over) return
        onLink(CallLink.Weak)
        if (caller) inTurn { offer(true) } else ready(true)
    }

    /** A way that our phone found. */
    fun found(way: CallWay) { if (!over) say("ice") { put("c", way.candidate); put("m", way.mid); put("i", way.index) } }

    fun link(l: PeerLink) {
        if (over) return
        lost?.cancel()
        if (l == PeerLink.Connected) { giveUp?.cancel(); giveUp = null; onLink(CallLink.Talking); return }
        if (giveUp == null) watch()
        if (l == PeerLink.Failed) findNewWay() else lost = scope.launch { delay(lostAfter); findNewWay() }
    }

    fun hear(m: JsonObject) {
        if (over) return
        fun text(k: String) = runCatching { m[k]?.jsonPrimitive?.contentOrNull }.getOrNull()
        fun yes(k: String) = runCatching { m[k]?.jsonPrimitive?.booleanOrNull }.getOrNull() == true
        when (text("t")) {
            "bye" -> fail()
            "mute" -> onMuted(yes("on"))
            "ready" -> if (caller) inTurn { offer(yes("again") && !offered) }
            "offer" -> { val sdp = text("sdp"); if (!caller && sdp != null) {
                asking?.cancel()
                inTurn {
                    if (answeredTo != sdp) { described(true, sdp); peer.answer(); answeredTo = sdp }
                    say("answer") { put("sdp", thrifty(peer.mine ?: return@say)) }
                }
            } }
            "answer" -> { val sdp = text("sdp"); if (caller && sdp != null) inTurn { if (peer.waitsForAnswer) { described(false, sdp); offered = false } } }
            "ice" -> { val c = text("c"); if (c != null) {
                val way = CallWay(c, text("m"), runCatching { m["i"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: 0)
                inTurn { if (!peer.described || peer.waitsForAnswer) waiting += way else peer.add(way) }
            } }
        }
    }
}
