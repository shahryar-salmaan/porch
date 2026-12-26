package com.porch.app.data

import android.os.SystemClock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The owner's read-only view (database update 102): the whole app, as one other person sees it, for serious
 * matters only. The sign-in stays the owner's. Every request carries the view's id, and the database then
 * answers as that person and refuses every change; the app also stops changes before they are sent.
 * It is never saved: if the app restarts, you're yourself again.
 */
object ViewAs {
    class View(val session: String, val account: String, val profile: Profile, val home: String?)

    private val _now = MutableStateFlow<View?>(null)
    val now: StateFlow<View?> = _now.asStateFlow()
    val on: Boolean get() = _now.value != null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val viewed = ConcurrentHashMap.newKeySet<String>()
    private val opened = ConcurrentHashMap.newKeySet<String>()
    private val opening = Mutex()
    private var watch: Job? = null
    @Volatile private var touchedAt = 0L

    /** Nothing about [profileId] may be kept on this phone. */
    fun keepsNothing(profileId: String): Boolean = on || profileId in viewed

    fun touched() { touchedAt = SystemClock.elapsedRealtime() }

    suspend fun start(profile: Profile, reason: String) {
        if (!com.porch.app.calls.CallFirst.ready()) throw IllegalStateException("call_goes_on")
        val (session, account) = Repo.viewAsStart(profile.id, reason)
        viewed += profile.id
        opened.clear()
        val view = View(session, account, profile, AppState.me?.id)
        AppState.changePerson { _now.value = view }
        touched()
        val began = touchedAt
        watch?.cancel()
        watch = scope.launch {
            var told = touchedAt
            while (true) {
                delay(30_000)
                val t = SystemClock.elapsedRealtime()
                if (t - touchedAt >= IDLE_MS || t - began >= LONGEST_MS) { leave("idle_timeout"); break }
                if (touchedAt > told) {
                    told = touchedAt
                    if (attempt { Repo.viewAsTouch(session) }.getOrNull() == false) { leave("idle_timeout"); break }
                }
            }
        }
    }

    fun leave(why: String = "manual") {
        val view = _now.value ?: return
        AppState.changePerson { _now.value = null }
        if (why != "manual") AppState.toast("The read-only view closed. Open it again with a new code.")
        scope.launch { runCatching { Repo.viewAsEnd(view.session, why) } }   // the database closes it by itself too
        watch?.cancel(); watch = null
        Outbox.flush()   // your own messages that waited meanwhile
    }

    /** Opening a chat in the view is logged first; the database shows its messages only after that. */
    suspend fun openChat(chatId: String) {
        val view = _now.value ?: return
        opening.withLock {
            if (chatId in opened) return
            if (!Repo.viewAsOpenChat(view.session, chatId)) throw IOException("view_as_ended")
            opened += chatId
        }
    }

    /** Opening Notes, Tasks, Calendar or Wallet in the view is logged first (update 103). Gives the day from which things are shown. */
    suspend fun openApp(app: String): String? {
        val view = _now.value ?: return null
        var since: String? = null
        for (a in if (app == "calendar") listOf("calendar", "tasks") else listOf(app))   // Calendar shows tasks too
            since = Repo.viewAsOpenApp(view.session, a) ?: throw IOException("view_as_ended")
        MiniApps.look(app, view.profile.id)
        return since
    }

    /**
     * Takes something away for everyone from inside the view (update 131). The view still changes nothing: the owner
     * does it as the owner, with this view's reason, and the person gets the usual notice. [kind]: post, comment,
     * story, message, reaction (of [profile], on message [id]) or note (of [profile]).
     */
    suspend fun remove(kind: String, id: Long?, profile: String? = null) {
        val view = _now.value ?: throw IOException("view_as_ended")
        if (!Repo.viewAsRemove(view.session, kind, id, profile)) throw IOException("view_as_ended")
    }

    const val HEADER = "x-porch-view"
    private const val IDLE_MS = 20 * 60_000L
    private const val LONGEST_MS = 2 * 60 * 60_000L
}

internal enum class ViewRule { AsYourself, AsThem, Refuse }

/** What may leave the phone during a read-only view: looking, as them. The database refuses changes as well. */
internal fun viewRule(method: String, path: String): ViewRule {
    val looking = method == "GET" || method == "HEAD"
    return when {
        path.startsWith("/rest/v1/rpc/owner_view_as_") -> ViewRule.AsYourself
        path.startsWith("/rest/v1/rpc/") -> ViewRule.AsThem   // most functions only read; the database stops the others
        path.startsWith("/rest/v1/") -> if (looking) ViewRule.AsThem else ViewRule.Refuse
        path.startsWith("/auth/v1/") -> if (looking || path.endsWith("/token")) ViewRule.AsYourself else ViewRule.Refuse
        path.startsWith("/storage/v1/") -> if (looking || path.startsWith("/storage/v1/object/sign/")) ViewRule.AsYourself else ViewRule.Refuse
        path.startsWith("/functions/v1/") -> ViewRule.Refuse
        else -> if (looking) ViewRule.AsYourself else ViewRule.Refuse
    }
}

internal val readOnlyView = io.ktor.client.plugins.api.createClientPlugin("PorchReadOnlyView") {
    onRequest { request, _ ->
        val view = ViewAs.now.value ?: return@onRequest
        when (viewRule(request.method.value, request.url.build().encodedPath)) {
            ViewRule.AsYourself -> Unit
            ViewRule.AsThem -> request.headers[ViewAs.HEADER] = view.session
            ViewRule.Refuse -> throw IOException("read_only_view")
        }
    }
}
