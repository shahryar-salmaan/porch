package com.porch.app.calls

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import com.porch.app.PorchApp
import com.porch.app.R
import com.porch.app.data.AppState
import com.porch.app.data.AppStatus
import com.porch.app.data.Backend
import com.porch.app.data.CallPerson
import com.porch.app.data.Errors
import com.porch.app.data.FileHost
import com.porch.app.data.Repo
import com.porch.app.data.ViewAs
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class CallPhase { Calling, Ringing, Connecting, Talking, Over }
enum class CallEnd { Missed, Elsewhere, Lost }

data class Call(
    val id: String?, val chat: String, val person: CallPerson, val mine: Boolean, val phase: CallPhase,
    /** Phone's own clock (elapsedRealtime) when the voices met. */
    val since: Long? = null, val lasted: Long? = null, val end: CallEnd? = null,
    val muted: Boolean = false, val theyMuted: Boolean = false, val weak: Boolean = false,
    /** Their phone said that it rings. */
    val rings: Boolean = false,
    val route: CallRoute = CallRoute.Phone, val routes: List<CallRoute> = emptyList(),
) { val on get() = phase != CallPhase.Over }

/** The one voice call this phone can be in (database update 140). The website's twin is src/lib/calls.js. */
object Calls {
    private val _now = MutableStateFlow<Call?>(null)
    val now: StateFlow<Call?> = _now
    val available: Boolean get() = RtcPeer.available && !ViewAs.on
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val device = java.util.UUID.randomUUID().toString()
    private const val RING_MS = 45_000L
    private val app: Context get() = PorchApp.instance

    private class Line {
        val jobs = mutableListOf<Job>()
        var channel: RealtimeChannel? = null
        var peer: RtcPeer? = null
        var talk: CallTalk? = null
        var early: MutableList<JsonObject>? = null
        var ring: Job? = null
        var ringer: CallRinger? = null
        var audio: CallAudio? = null
        var held = false
        var who: String? = null
    }
    private var line: Line? = null
    private var done: String? = null   // the call that ended last

    private fun isNow(id: String?) = _now.value.let { it != null && it.on && it.id == id }
    private fun change(f: (Call) -> Call) = _now.update { it?.let(f) }

    // ---- starting ----

    /** Calls the other person of this chat. The microphone is allowed already ([com.porch.app.CallActivity] asks). */
    fun start(chat: String, person: CallPerson) {
        if (!available || _now.value?.on == true) return
        val l = Line(); line = l
        val call = Call(null, chat, person, mine = true, phase = CallPhase.Calling)
        _now.value = call
        begin(l)
        soundOn(l)
        l.audio?.play(R.raw.call_wait)
        scope.launch {
            try {
                Backend.ensureSession()
                val id = Repo.startCall(chat)
                if (line !== l) { runCatching { Repo.endCall(id) }; return@launch }
                // they were calling us at the same moment: that is the call we take
                if (runCatching { Repo.callerOf(id) }.getOrNull() == person.id) {
                    l.audio?.play(null)
                    change { it.copy(id = id, mine = false, phase = CallPhase.Ringing) }
                    listen(l, id); answer(); return@launch
                }
                change { it.copy(id = id) }
                listen(l, id)
                l.ring = scope.launch { delay(RING_MS); if (isNow(id) && _now.value?.phase == CallPhase.Calling) finish(CallEnd.Missed) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (line === l) { AppState.toast(Errors.message(e)); finish() } }
        }
    }

    /** A push about a call: it rings, or it was answered elsewhere, or it is over. */
    fun pushed(context: Context, d: Map<String, String>) {
        val id = d["call_id"] ?: return
        val chat = d["chat_id"] ?: return
        scope.launch {
            if (d["state"] != "ringing") { changed(id, d["state"], d["device"]); return@launch }
            ringing(id, chat, CallPerson(d["sender_id"] ?: return@launch, d["sender_name"] ?: "Someone", d["sender_avatar"]?.ifBlank { null }))
            // the push may be late, or the chat muted meanwhile. No answer (no internet yet): keep ringing.
            if (isNow(id)) runCatching { Backend.ensureSession(); Repo.ringingCall() }.onSuccess { if (it?.id != id && isNow(id) && _now.value?.phase == CallPhase.Ringing) finish(say = false) }
        }
    }

    /** The live connection says that somebody calls. */
    fun heard() { scope.launch {
        if (!available) return@launch
        val c = runCatching { Repo.ringingCall() }.getOrNull() ?: return@launch
        ringing(c.id, c.chatId, c.person)
    } }

    private fun ringing(id: String, chat: String, person: CallPerson) {
        val n = _now.value
        if (n?.id == id || id == done) return   // a late second notification must not ring again
        if (!available) return
        if (n?.on == true) { scope.launch { runCatching { Repo.endCall(id, "busy") } }; return }
        // With Porch's notifications switched off, the call's own screen is the only way to answer: no ringing without it.
        val quiet = !androidx.core.app.NotificationManagerCompat.from(app).areNotificationsEnabled()
        if (quiet && !com.porch.app.notify.ChatHeads.appVisible && !android.provider.Settings.canDrawOverlays(app)) return
        val l = Line(); line = l
        _now.value = Call(id, chat, person, mine = false, phase = CallPhase.Ringing)
        begin(l)
        // Somebody using Porch sees the call at once, also with "Do not disturb" on: the phone then hides the notification,
        // and all they got was "Missed voice call" (Dec 2026).
        if (quiet || com.porch.app.notify.ChatHeads.appVisible || com.porch.app.notify.ChatHeads.windowVisible) runCatching { com.porch.app.CallActivity.show(app) }
        if (app.getSystemService(AudioManager::class.java)?.mode != AudioManager.MODE_IN_CALL) l.ringer = CallRinger(app).also { it.start() }
        l.ring = scope.launch { delay(RING_MS); if (isNow(id) && _now.value?.phase == CallPhase.Ringing) finish(CallEnd.Missed, say = false) }
        scope.launch {
            runCatching { Backend.ensureSession() }
            if (isNow(id)) listen(l, id)
            // so the caller hears that it rings here; again and again, they may join the channel later
            while (isNow(id) && _now.value?.phase == CallPhase.Ringing) { tell(l, buildJsonObject { put("t", "ringing") }); delay(3_000) }
        }
    }

    /** The notification, and an eye on who is signed in. */
    private fun begin(l: Line) {
        val c = _now.value
        if (c == null || c.mine) com.porch.app.notify.CallService.start(app)
        else l.jobs += scope.launch {   // it rings already; the notification comes with their picture
            com.porch.app.notify.CallService.prepare(app, scope, c.person)
            if (line === l && _now.value?.on == true) com.porch.app.notify.CallService.start(app)
        }
        l.who = AppState.me?.id
        // another profile or account, or signed out: the call belongs to the one before
        l.jobs += AppState.status.onEach { s ->
            val id = (s as? AppStatus.SignedIn)?.me?.id
            if (l.who == null) l.who = id
            if (line === l && (s is AppStatus.SignedOut || id != null && id != l.who)) finish()
        }.launchIn(scope)
    }

    fun answer() {
        val c = _now.value ?: return
        val l = line ?: return
        val id = c.id ?: return
        if (c.phase != CallPhase.Ringing) return
        l.ringer?.stop(); l.ringer = null; l.ring?.cancel()
        change { it.copy(phase = CallPhase.Connecting) }
        soundOn(l)
        scope.launch {
            try {
                Backend.ensureSession()
                if (!Repo.answerCall(id, device)) { if (isNow(id)) finish(CallEnd.Elsewhere, say = false); return@launch }
                if (isNow(id)) connect(l, id)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (isNow(id)) { AppState.toast(Errors.message(e)); finish() } }
        }
    }

    private fun soundOn(l: Line) {
        if (l.audio != null) return
        com.porch.app.ui.chats.VoicePlayback.stop()
        l.audio = CallAudio(app, onRoutes = { r, all -> if (line === l) change { it.copy(route = r, routes = all) } }, onHeld = { held -> l.held = held; mind(l) }).also { it.start() }
    }

    // ---- signals ----

    private suspend fun listen(l: Line, id: String) {
        if (l.channel != null) return
        val ch = Backend.client.channel("call:$id") { broadcast { receiveOwnBroadcasts = false } }
        l.channel = ch
        l.jobs += ch.broadcastFlow<JsonObject>("sig").onEach { heardSignal(l, id, it) }.launchIn(scope)
        l.jobs += ch.postgresChangeFlow<PostgresAction.Update>(schema = "public") { table = "calls"; filter = "id=eq.$id" }.onEach { a ->
            fun word(k: String) = runCatching { a.record[k]?.jsonPrimitive?.contentOrNull }.getOrNull()
            changed(id, word("state"), word("device"))
        }.launchIn(scope)
        withTimeoutOrNull(10_000) { runCatching { ch.subscribe(blockUntilSubscribed = true) } }
    }

    private fun heardSignal(l: Line, id: String, m: JsonObject) {
        val c = _now.value ?: return
        if (line !== l || !isNow(id)) return
        fun word(k: String) = runCatching { m[k]?.jsonPrimitive?.contentOrNull }.getOrNull()
        if (word("from") == if (c.mine) "caller" else "callee") return
        if (word("t") == "bye") {
            finish(say = false)
            scope.launch { runCatching { Repo.endCall(id) } }   // twice is fine: their phone may be gone already
            return
        }
        if (word("t") == "ringing") {
            if (c.mine && c.phase == CallPhase.Calling && !c.rings) { change { it.copy(rings = true) }; l.audio?.play(R.raw.call_rings) }
            return
        }
        if (word("t") == "ready" && c.mine && c.phase == CallPhase.Calling) pickedUp(id)
        l.talk?.hear(m) ?: l.early?.add(m)
    }

    private fun changed(id: String, state: String?, by: String?) {
        val c = _now.value ?: return
        if (!isNow(id)) return
        when (state) {
            "ended" -> finish(if (c.mine && c.phase == CallPhase.Calling) CallEnd.Missed else null, say = false)
            "active" -> if (c.mine) pickedUp(id) else if (c.phase == CallPhase.Ringing && by != device) finish(CallEnd.Elsewhere, say = false)
        }
    }

    private fun pickedUp(id: String) {
        val l = line ?: return
        if (!isNow(id) || _now.value?.phase != CallPhase.Calling) return
        l.audio?.play(null); l.ring?.cancel()
        change { it.copy(phase = CallPhase.Connecting) }
        l.early = mutableListOf()
        scope.launch {
            try { connect(l, id) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (isNow(id)) { AppState.toast(Errors.message(e)); finish() } }
        }
    }

    private fun tell(l: Line, m: JsonObject) {
        val c = _now.value ?: return
        val ch = l.channel ?: return
        val from = if (c.mine) "caller" else "callee"
        scope.launch { runCatching { ch.broadcast("sig", buildJsonObject { put("from", from); m.forEach { (k, v) -> put(k, v) } }) } }
    }

    private suspend fun connect(l: Line, id: String) {
        if (l.early == null) l.early = mutableListOf()
        val hosts = FileHost.callWay(id)
        if (line !== l || !isNow(id)) return
        var talk: CallTalk? = null
        val peer = withContext(Dispatchers.Default) {
            RtcPeer(app, hosts, onWay = { w -> scope.launch { talk?.found(w) } }, onLink = { s -> scope.launch { talk?.link(s) } })
        }
        if (line !== l || !isNow(id)) { peer.close(); return }
        l.peer = peer
        mind(l)
        talk = CallTalk(peer, _now.value?.mine == true, scope, send = { tell(l, it) }, onLink = { s -> if (line === l) linked(l, s) },
            onMuted = { m -> if (line === l) change { it.copy(theyMuted = m) } })
        l.talk = talk
        val early = l.early.orEmpty().toList(); l.early = null
        talk.begin()
        early.forEach(talk::hear)
    }

    private fun linked(l: Line, s: CallLink) {
        when (s) {
            CallLink.Over -> finish(CallEnd.Lost)
            CallLink.Weak -> change { it.copy(weak = true) }
            CallLink.Talking -> {
                change { it.copy(phase = CallPhase.Talking, since = it.since ?: SystemClock.elapsedRealtime(), weak = false) }
                tell(l, buildJsonObject { put("t", "mute"); put("on", _now.value?.muted == true) })
            }
            CallLink.Connecting -> {}
        }
    }

    // ---- during ----

    private fun mind(l: Line) { l.peer?.speak(_now.value?.muted != true && !l.held); l.peer?.hear(!l.held) }
    fun mute(on: Boolean) {
        val l = line ?: return
        change { it.copy(muted = on) }; mind(l)
        if (_now.value?.phase == CallPhase.Talking) tell(l, buildJsonObject { put("t", "mute"); put("on", on) })
    }
    fun route(r: CallRoute) { line?.audio?.choose(r) }

    /** Ends it and waits (not for long) until the other side and the server know: for just before you become somebody else. */
    suspend fun hangUp() { finish(); kotlinx.coroutines.withTimeoutOrNull(2_500) { saying?.join() } }
    private var saying: Job? = null

    /** Ends it. [say] false: the other side or the database ended it. */
    fun finish(end: CallEnd? = null, say: Boolean = true) {
        val c = _now.value ?: return
        if (!c.on) return
        val l = line; line = null
        l?.ringer?.stop(); l?.ring?.cancel(); l?.audio?.end()
        val id = c.id
        done = id
        val from = if (c.mine) "caller" else "callee"
        saying = scope.launch {
            if (id != null && say) {
                launch { runCatching { Repo.endCall(id, if (c.phase == CallPhase.Ringing) "declined" else "cancelled") } }
                runCatching { l?.channel?.broadcast("sig", buildJsonObject { put("from", from); put("t", "bye") }) }
            }
            delay(400)
            l?.jobs?.forEach { it.cancel() }
            l?.channel?.let { runCatching { Backend.client.realtime.removeChannel(it) } }
        }
        l?.talk?.stop() ?: l?.peer?.close()
        val over = c.copy(phase = CallPhase.Over, end = end, lasted = c.since?.let { (SystemClock.elapsedRealtime() - it) / 1000 })
        _now.value = over
        scope.launch { delay(if (c.phase == CallPhase.Ringing) 0 else 1_800); if (_now.value === over) _now.value = null }
    }

    /** Only for pictures in tests. */
    internal fun pretend(c: Call?) { _now.value = c }
}
