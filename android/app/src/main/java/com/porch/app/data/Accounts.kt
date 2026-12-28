package com.porch.app.data

import android.content.Context
import com.porch.app.PorchApp
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.exceptions.RestException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** An account kept on this phone: who it is, and its sign-in. */
@Serializable
data class SavedAccount(val id: String, val me: Me, val session: UserSession)

/** The kept accounts, written down at once (a sign-in key works only once, so the newest one must never be lost). */
internal class AccountBook(private val read: () -> String?, private val write: (String) -> Boolean, private val trouble: (Throwable) -> Unit = {}) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val list = ListSerializer(SavedAccount.serializer())

    fun all(): List<SavedAccount> = runCatching { read()?.let { json.decodeFromString(list, it) } }.onFailure { trouble(it) }.getOrNull().orEmpty()
    fun keep(a: SavedAccount) { if (!write(json.encodeToString(list, listOf(a) + all().filter { it.id != a.id }))) throw IOException("account_not_kept") }
    fun drop(id: String) { val now = all(); if (now.any { it.id == id }) write(json.encodeToString(list, now.filter { it.id != id })) }
}

/** What switching needs from the sign-in server and from the app, so it can be tried without either. */
internal interface SignIns {
    suspend fun current(): UserSession?
    /** Trades a key for a new sign-in; null when that key has ended. The one in use stays as it is. */
    suspend fun renew(key: String): UserSession?
    suspend fun signIn(email: String, password: String): UserSession
    suspend fun signOut(session: UserSession)
    /** The app becomes this account. */
    suspend fun take(session: UserSession, me: Me?)
}

/** The steps of adding, switching and removing, in an order that never leaves you without a sign-in. The website does the same (accounts.js). */
internal class AccountSteps(private val book: AccountBook, private val signIns: SignIns, private val note: (String) -> Unit = {}) {
    fun others(current: String?) = book.all().filter { it.id != current }

    suspend fun add(email: String, password: String, me: Me) {
        if (others(me.accountId).size + 1 >= Accounts.MOST) throw IllegalStateException("account_too_many")
        adopt(signIns.signIn(email, password), me)
    }

    /** Takes a sign-in made beside yours. */
    suspend fun adopt(session: UserSession, me: Me) {
        val id = session.user?.id
        if (id == null || id == me.accountId) { runCatching { signIns.signOut(session) }; throw IllegalStateException("account_same") }
        change(session, me, book.all().firstOrNull { it.id == id }?.me)
    }

    /** [me]: who you are now; null when nobody is signed in. */
    suspend fun use(id: String, me: Me?) {
        val saved = book.all().firstOrNull { it.id == id } ?: throw IllegalStateException("account_expired")
        change(renew(saved), me, saved.me)
    }

    suspend fun forget(id: String) {
        val saved = book.all().firstOrNull { it.id == id } ?: return
        runCatching { signIns.signOut(renew(saved)) }   // gone from here in any case
        book.drop(id)
    }

    /** Yours is kept first: if that fails (the phone is full, or your sign-in can't be read just now), nothing changes. */
    private suspend fun change(to: UserSession, me: Me?, their: Me?) {
        val mine = signIns.current()
        if (me != null) book.keep(SavedAccount(me.accountId, me, mine ?: throw IOException("account_not_kept")))
        note("kept yours"); signIns.take(to, their); note("changed")
    }

    private suspend fun renew(saved: SavedAccount): UserSession {
        val new = signIns.renew(saved.session.refreshToken) ?: run {
            book.drop(saved.id)
            throw IllegalStateException("account_expired")
        }
        val whole = if (new.user == null) new.copy(user = saved.session.user) else new
        book.keep(saved.copy(session = whole))   // the old key stopped working just now
        return whole
    }
}

/**
 * Several accounts on one phone: "Add another account" keeps the one you use now, and switching needs no password.
 * The sign-ins stay on this phone (never in a backup), and the server is never told which accounts are kept together.
 */
object Accounts {
    const val MOST = 5   // the one in use included

    private val prefs get() = PorchApp.instance.getSharedPreferences("porch_session", Context.MODE_PRIVATE)
    private val book = AccountBook({ prefs.getString("accounts", null) }, { prefs.edit().putString("accounts", it).commit() }, { android.util.Log.w("Porch", "accounts can't be read: ${it.javaClass.name}") })
    private val steps = AccountSteps(book, object : SignIns {
        override suspend fun current() = if (Backend.ensureSession()) Backend.client.auth.currentSessionOrNull() else null
        override suspend fun renew(key: String) = try { Backend.client.auth.refreshSession(key) }   // (only answers; the sign-in in use isn't touched)
        catch (e: RestException) { if (e.statusCode in 400..499 && e.statusCode != 429) null else throw e }   // a busy server: it may still work later
        override suspend fun signIn(email: String, password: String) = Repo.signInBeside(email, password)
        override suspend fun signOut(session: UserSession) = Repo.signOutBeside(session)
        override suspend fun take(session: UserSession, me: Me?) = AppState.changeAccount(me) { Backend.client.auth.importSession(session) }
    }, { android.util.Log.i("Porch", "switching account: $it") })

    // Not tied to a screen: the screen you switch from goes away half-way.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val one = Mutex()

    private val _kept = MutableStateFlow<List<SavedAccount>>(emptyList())
    /** Everything kept; the account in use can be among them, so screens leave it out ([others]). */
    val kept: StateFlow<List<SavedAccount>> = _kept.asStateFlow()
    fun others(all: List<SavedAccount> = _kept.value, now: Me? = AppState.me): List<SavedAccount> = if (ViewAs.on) emptyList() else all.filter { it.id != (now?.accountId ?: "") }

    private val _busy = MutableStateFlow<String?>(null)
    /** The account being opened now. */
    val busy: StateFlow<String?> = _busy.asStateFlow()
    /** "Add another account" is on screen. */
    val adding = MutableStateFlow(false)

    // (the log says how many, never who)
    fun load() { _kept.value = runCatching { book.all() }.getOrDefault(emptyList()); android.util.Log.i("Porch", "accounts kept: ${_kept.value.size}") }

    // (never call it "run": inside a coroutine Kotlin then takes its own run, and the list was not read again, Dec 2026)
    private suspend fun <T> oneAtATime(work: suspend () -> T): T = scope.async { one.withLock { try { work() } finally { load() } } }.await()

    /** Stops here when they would rather stay in their call. */
    private suspend fun afterCall() { if (!com.porch.app.calls.CallFirst.ready()) throw IllegalStateException("call_goes_on") }

    suspend fun add(email: String, password: String) { afterCall(); oneAtATime { steps.add(email, password, AppState.me ?: throw IllegalStateException("account_expired")); adding.value = false } }

    fun open(id: String) {
        if (ViewAs.on || !_busy.compareAndSet(null, id)) return
        scope.async {
            if (com.porch.app.calls.CallFirst.ready()) attempt { oneAtATime { steps.use(id, AppState.me) } }.onFailure { AppState.toast(Errors.message(it)) }
            _busy.value = null
        }
    }

    /** Takes an account off this phone, with what was saved for it. */
    suspend fun remove(a: SavedAccount) = oneAtATime {
        steps.forget(a.id)
        AppState.wipe(a.me)
    }

    /** The account in use signs out: a copy of its sign-in from an earlier switch goes too. */
    internal fun drop(id: String) { runCatching { book.drop(id) }; load() }

    /** Makes a new account beside yours. True: its email must be confirmed first. */
    suspend fun signUp(email: String, password: String, username: String, name: String, gender: String): Boolean { afterCall(); return oneAtATime {
        val me = AppState.me ?: throw IllegalStateException("account_expired")
        if (others().size + 1 >= MOST) throw IllegalStateException("account_too_many")
        val session = Repo.signUpBeside(email, password, username, name, gender)
        if (session == null) { prefs.edit().putString("accounts_link", me.accountId).commit(); true }
        else { steps.adopt(session, me); adding.value = false; false }
    } }

    suspend fun confirmSignup(email: String, code: String) {
        afterCall()
        oneAtATime {
            val me = AppState.me ?: error("account_expired")
            if (others().size + 1 >= MOST) error("account_too_many")
            val session = Repo.verifySignupBeside(email, code)
            steps.adopt(session, me)
            prefs.edit().remove("accounts_link").commit()
            adding.value = false
        }
    }

    /** The link that confirms that new account was tapped: it replaces the sign-in, so yours is kept first. */
    internal fun keepBeforeLink(me: Me?, session: UserSession?) {
        val waiting = prefs.getString("accounts_link", null) ?: return
        prefs.edit().remove("accounts_link").commit()
        if (me == null || session == null || me.accountId != waiting) return
        runCatching { book.keep(SavedAccount(me.accountId, me, session)) }
        load()
    }

    /** A profile of an account that is kept here but not in use: its unsent messages wait until you switch back. */
    fun belongsToAnother(profileId: String): Boolean {
        val me = AppState.me ?: return false
        return me.profiles.none { it.id == profileId } && _kept.value.any { a -> a.id != me.accountId && a.me.profiles.any { it.id == profileId } }
    }
}
