package com.porch.app.data

import android.util.Log
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** The signed-in person, their profiles, and what they may do. */
@kotlinx.serialization.Serializable
data class Me(
    val accountId: String,
    val profiles: List<Profile>,
    val active: Profile,
    val staffRole: String?,
    val ban: BanInfo?,
    val staffPerms: List<String> = emptyList(),
) {
    val id get() = active.id
    /** Only decides what the app shows: the database checks every staff action itself. */
    fun can(perm: String) = perm in staffPerms
}

sealed interface AppStatus {
    data object Starting : AppStatus
    data object NotConfigured : AppStatus
    data object SignedOut : AppStatus
    data class LoadFailed(val message: String) : AppStatus
    data object NoProfile : AppStatus
    data class SignedIn(val me: Me) : AppStatus
}

object AppState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _status = MutableStateFlow<AppStatus>(AppStatus.Starting)
    val status: StateFlow<AppStatus> = _status.asStateFlow()

    /** True after opening a password-reset link: the app asks for a new password. */
    val passwordRecovery = MutableStateFlow(false)

    /** Counters for the navigation badges. */
    val unreadNotifications = MutableStateFlow(0)
    val unreadChats = MutableStateFlow(0)
    val incomingRequests = MutableStateFlow(0)

    /** Goes up whenever something changes in the database that screens may show. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()
    /** Goes up only when someone writes a new post (for the feed's "New posts" pill). */
    val newPosts = MutableStateFlow(0)
    /** profile id -> status ("online", "away", "dnd", "playing") for people active in the last minute. */
    val activeNow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _chatVersion = MutableStateFlow(0)
    val chatVersion: StateFlow<Int> = _chatVersion.asStateFlow()

    /** Tells screens to show a short message (a "snackbar"). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val me: Me? get() = (status.value as? AppStatus.SignedIn)?.me

    /** Only for screenshot tests: pretend someone is signed in, without a server. */
    fun showForTests(status: AppStatus) { _status.value = status }

    val profiles = ProfileScope()
    private var reloadVersion = 0L

    private fun invalidateProfile() {
        ++reloadVersion
        profiles.activate(null)
        stopLive()
        unreadNotifications.value = 0
        unreadChats.value = 0
        incomingRequests.value = 0
        newPosts.value = 0
        com.porch.app.ui.PendingLink.uri.value = null
        com.porch.app.ui.chats.ChatCache.clear()
        com.porch.app.ui.profile.ProfileMemory.clear()
        com.porch.app.notify.ChatHeadService.stopAll()
        com.porch.app.FloatingChatActivity.closeForGood()
        com.porch.app.notify.Notifier.clearProfile(com.porch.app.PorchApp.instance)
        checkedOnce = false
        forgetMe()
    }

    private var started = false
    private var liveJob: Job? = null
    private var liveChannel: RealtimeChannel? = null

    fun start() {
        if (started) return
        started = true
        if (!Backend.isConfigured) {
            _status.value = AppStatus.NotConfigured
            return
        }
        // Signed out (on purpose or not): chat heads go away; a head that can't open a chat
        // would only be confusing. They come back with the next message after signing in.
        scope.launch {
            status.collect { if (it == AppStatus.SignedOut) com.porch.app.notify.ChatHeadService.stopAll() }
        }
        scope.launch {
            Backend.client.auth.sessionStatus.collect { s ->
                when (s) {
                    is SessionStatus.Authenticated -> {
                        // Opening Porch (or a chat head) after Android closed it: show your saved
                        // profile at once, then check it with the server in the background.
                        val account = s.session.user?.id
                        if (!switching && me == null && account != null) restore(account)
                        if (me?.accountId != account || !checkedOnce) reload()
                    }
                    is SessionStatus.NotAuthenticated -> {
                        // Coming back to Porch, the library reloads the saved sign-in and says
                        // "nobody" for a moment. Only show sign-in after a real sign-out, or when
                        // there truly is no saved sign-in (this used to flash the login screen).
                        if (s.isSignOut || me == null || !Backend.ensureSession(waitMillis = 3000)) {
                            invalidateProfile()
                            _status.value = AppStatus.SignedOut
                        }
                    }
                    is SessionStatus.RefreshFailure -> {
                        // No connection while refreshing: keep showing what we have.
                        if (me == null) _status.value = AppStatus.LoadFailed("No internet connection. Check your connection and try again.")
                    }
                    SessionStatus.Initializing -> Unit
                }
            }
        }
        // Safety net: never wait on the splash screen for more than a few seconds. If the
        // sign-in library hasn't reported in by then, read the saved sign-in ourselves.
        scope.launch {
            kotlinx.coroutines.delay(5000)
            if (_status.value != AppStatus.Starting) return@launch
            val signedIn = runCatching { Backend.ensureSession(waitMillis = 0) }.getOrDefault(false)
            if (_status.value != AppStatus.Starting) return@launch
            if (signedIn) reload() else {
                invalidateProfile()
                _status.value = AppStatus.SignedOut
            }
        }
    }

    /** Someone tapped "Quote" on a post: MainScreen opens the composer with it. */
    val quoteRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    fun quote(postId: Long) { quoteRequests.tryEmit(postId) }
    val composeRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun compose() { composeRequests.tryEmit(Unit) }

    fun toast(text: String) { if (text.isNotBlank()) messages.tryEmit(text) }

    fun bump() { _version.value++ }
    fun bumpChats() { _chatVersion.value++ }

    @Volatile private var switching = false
    @Volatile private var lastCheck = 0L

    /**
     * Back in the app: the profile in use is shared by all your devices (switching on the
     * website switches here too). Check it again, so the app and the database agree on
     * who you are; otherwise reactions and posts would be refused.
     */
    fun recheck() {
        if (me == null || switching || System.currentTimeMillis() - lastCheck < 2_000) return
        lastCheck = System.currentTimeMillis()
        reload()
    }

    // ---- your profile kept on the phone, so the app and chat heads open without waiting
    @Volatile private var checkedOnce = false
    private val saveJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val mePrefs get() = com.porch.app.PorchApp.instance.getSharedPreferences("porch_me", 0)

    private fun restore(accountId: String) {
        val saved = runCatching {
            mePrefs.getString("me", null)?.let { saveJson.decodeFromString(Me.serializer(), it) }
        }.getOrNull() ?: return
        if (saved.accountId != accountId) return   // someone else's: never shown
        // The last profile is usable offline. Push and reply actions still require public.me().
        profiles.activate(saved.id)
        _status.value = AppStatus.SignedIn(saved)
    }

    private fun saveMe(m: Me) {
        runCatching { mePrefs.edit().putString("me", saveJson.encodeToString(Me.serializer(), m)).apply() }
    }

    private fun forgetMe() { runCatching { mePrefs.edit().clear().apply() } }

    /** Loads (or reloads) the signed-in person's profiles. */
    fun reload() {
        scope.launch {
            if (switching) return@launch
            val version = ++reloadVersion
            // the saved sign-in may still be loading (just back in the app): wait for it first
            val accountId = Repo.accountId()
                ?: (if (Backend.ensureSession(waitMillis = 3000)) Repo.accountId() else null)
                ?: run {
                    if (version == reloadVersion && me == null) _status.value = AppStatus.SignedOut
                    return@launch
                }
            val result = attempt {
                // all three at once (not one after another)
                kotlinx.coroutines.coroutineScope {
                    val staffQ = async { runCatching { Repo.myStaff() }.getOrNull() }
                    val banQ = async { runCatching { Repo.myBan() }.getOrNull() }
                    val (profiles, activeId) = Repo.myProfiles(accountId)
                    Triple(profiles, activeId, staffQ.await() to banQ.await())
                }
            }
            if (version != reloadVersion || Repo.accountId() != accountId) return@launch
            result.onSuccess { (profiles, activeId, extra) ->
                if (profiles.isEmpty()) {
                    invalidateProfile()
                    _status.value = AppStatus.NoProfile
                    return@onSuccess
                }
                val active = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
                val me = Me(accountId, profiles, active, extra.first?.role, extra.second, extra.first?.permissions.orEmpty())
                val before = this@AppState.me
                val changedProfile = before == null || before.id != me.id || before.accountId != accountId
                if (changedProfile && before != null && !switching) {
                    invalidateProfile(); bump(); bumpChats()
                    toast("Now using ${me.active.displayName}, as on your other device")
                }
                checkedOnce = true
                saveMe(me)
                this@AppState.profiles.activate(me.id)
                _status.value = AppStatus.SignedIn(me)
                if (changedProfile || liveJob == null) Outbox.flush()
                if (changedProfile || liveJob == null) startLive(me.id)   // also after a stop (sign-in came back)
                refreshCounters()
            }.onFailure {
                if (me == null) _status.value = AppStatus.LoadFailed(Errors.message(it))
            }
        }
    }

    fun switchProfile(id: String) {
        scope.launch {
            if (switching || me == null || me?.id == id) return@launch
            switching = true
            invalidateProfile()
            _status.value = AppStatus.Starting
            val version = reloadVersion
            val result = attempt { Repo.setActiveProfile(id) }
            switching = false
            if (version != reloadVersion) return@launch
            result.onFailure { toast(Errors.message(it)) }
            // A timeout can mean the write succeeded. Always ask the server.
            reload()
            bump()
            bumpChats()
        }
    }

    fun refreshCounters() {
        val token = profiles.capture(me?.id) ?: return
        scope.launch {
            val notifications = runCatching { Repo.unreadNotificationCount(token.profileId) }.getOrNull()
            if (!profiles.current(token)) return@launch
            if (notifications != null) unreadNotifications.value = notifications
            val chats = runCatching { Repo.myChats().sumOf { it.unread }.toInt() }.getOrNull()
            if (!profiles.current(token)) return@launch
            if (chats != null) unreadChats.value = chats
            val requests = runCatching { Repo.friendLists().count { it.relation == "incoming" } }.getOrNull()
            if (profiles.current(token) && requests != null) incomingRequests.value = requests
        }
    }

    fun signOut(beforeSignOut: suspend () -> Unit = {}) {
        scope.launch {
            switching = true
            invalidateProfile()
            _status.value = AppStatus.Starting
            runCatching { beforeSignOut() }
            // nothing saved for offline, or waiting to be sent, stays for the next person
            Outbox.clear()
            OfflineStore.clearAll(com.porch.app.PorchApp.instance)
            runCatching { Repo.signOut() }
            switching = false
            _status.value = AppStatus.SignedOut
        }
    }

    /**
     * One live connection for the whole app. The database only sends changes
     * this person is allowed to see (row level security).
     */
    @OptIn(FlowPreview::class)
    private fun startLive(profileId: String) {
        stopLive()
        val channel = Backend.client.channel("porch-app-${System.currentTimeMillis()}")
        liveChannel = channel
        val general = merge(
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "notifications" },
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "friendships" },
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "posts" },
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "likes" },
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "comments" },
        )
        val chats = merge(
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "messages" },
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "chat_members" },
            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "message_reactions" },
        )
        liveJob = scope.launch {
            // Act on the first change straight away, then at most twice a second. (Waiting for a
            // quiet moment instead could hold a new message back while a chat stays busy.)
            general.conflate().onEach { bump(); refreshCounters(); delay(500) }.launchIn(this)
            channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") { table = "posts" }
                .debounce(800).onEach { newPosts.value++ }.launchIn(this)
            chats.conflate().onEach { bumpChats(); refreshCounters(); delay(250) }.launchIn(this)
            runCatching { channel.subscribe() }.onFailure { Log.w("Porch", "live updates unavailable", it) }
        }
        // Who's around: its own job, so a hiccup in live updates (weak internet) can't stop it.
        // While Porch is on screen: tell friends you're around and see who else is, every
        // 25 seconds (like the website), and straight away when you come back to the app.
        presenceJob = scope.launch {
            var wasVisible = false
            var next = 0L
            while (true) {
                // Porch on screen, or chatting in a chat head's window (that counts as using Porch too)
                val visible = com.porch.app.notify.ChatHeads.appVisible || com.porch.app.notify.ChatHeads.windowVisible
                if (visible && (!wasVisible || System.currentTimeMillis() >= next || refreshActive)) {
                    // A switch on another device does not necessarily emit a chat event.
                    if (runCatching { Repo.activeProfileId() }.getOrNull()?.let { it != profileId } == true) {
                        reload()
                        delay(1000)
                        continue
                    }
                    refreshActive = false
                    next = System.currentTimeMillis() + 25_000
                    val active = me?.active
                    if (active != null && !active.isPage) runCatching { Repo.savePresence(active) }
                    runCatching { Repo.activeNow() }.onSuccess { if (me?.id == profileId) activeNow.value = it }
                }
                wasVisible = visible
                delay(1_000)
            }
        }
        Log.d("Porch", "live updates for $profileId")
    }

    @Volatile private var refreshActive = false
    private var presenceJob: Job? = null

    /** Look again at who's active now (opening Chats), within a second. */
    fun checkActive() { refreshActive = true }

    private fun stopLive() {
        presenceJob?.cancel()
        presenceJob = null
        activeNow.value = emptyMap()
        liveJob?.cancel()
        liveJob = null
        val c = liveChannel ?: return
        liveChannel = null
        scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } }
    }
}
