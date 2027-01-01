package com.porch.app.data

import android.util.Log
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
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

    /** For things you did that must be saved even when you leave the screen at once (a like, a repost). */
    fun finish(work: suspend CoroutineScope.() -> Unit) = scope.launch(block = work)

    private val _status = MutableStateFlow<AppStatus>(AppStatus.Starting)
    val status: StateFlow<AppStatus> = _status.asStateFlow()

    /** True after opening a password-reset link: the app asks for a new password. */
    val passwordRecovery = MutableStateFlow(false)

    /** Counters for the navigation badges. */
    val unreadNotifications = MutableStateFlow(0)
    /** How many chats have something new (not how many messages), like the Unread filter. */
    val unreadChats = MutableStateFlow(0)
    /** You commented on a post or removed a comment: post id and how the number changed, for the posts on screen. */
    val commentChanges = kotlinx.coroutines.flow.MutableSharedFlow<Pair<Long, Int>>(extraBufferCapacity = 16)
    val incomingRequests = MutableStateFlow(0)
    /** You were told about something on this post (a comment, a reaction): it loads again if it is open. */
    val postNews = MutableSharedFlow<Long>(extraBufferCapacity = 16)

    /** Goes up whenever something changes in the database that screens may show. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()
    private val _homeFeedVersion = MutableStateFlow(0)
    val homeFeedVersion: StateFlow<Int> = _homeFeedVersion.asStateFlow()
    private val _notificationVersion = MutableStateFlow(0)
    val notificationVersion: StateFlow<Int> = _notificationVersion.asStateFlow()
    internal val notificationCache = NotificationCache()
    internal val chatAttachmentLinks = ChatAttachmentLinkCache()
    /** Goes up only when someone writes a new post (for the feed's "New posts" pill). */
    val newPosts = MutableStateFlow(0L)
    /** profile id -> status ("online", "away", "dnd", "playing") for people active in the last minute. */
    val activeNow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _chatVersion = MutableStateFlow(0)
    val chatVersion: StateFlow<Int> = _chatVersion.asStateFlow()
    private val _chatHistory = MutableStateFlow<Map<String, ChatHistoryMark>>(emptyMap())
    /** For each chat, how often its messages changed (new, edited or removed) while you're signed in. */
    val chatHistory: StateFlow<Map<String, ChatHistoryMark>> = _chatHistory.asStateFlow()

    /** Tells screens to show a short message (a "snackbar"). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val me: Me? get() = (status.value as? AppStatus.SignedIn)?.me

    /** Your own status on the screen, before the server has answered. */
    internal fun showStatus(status: String) {
        val m = me ?: return
        val active = m.active.copy(status = status)
        publishStatus(AppStatus.SignedIn(m.copy(active = active, profiles = m.profiles.map { if (it.id == active.id) active else it })))
    }

    private fun publishStatus(status: AppStatus) {
        val previousProfile = me?.id
        if (status is AppStatus.SignedIn) {
            if (previousProfile != null && status.me.id != previousProfile) {
                com.porch.app.notify.ChatHeadService.stopAll()
            }
            notificationCache.activate(status.me.accountId, status.me.id)
            chatAttachmentLinks.activate(status.me.accountId, status.me.id)
        } else {
            notificationCache.clear()
            chatAttachmentLinks.clear()
        }
        _status.value = status
    }

    /** Only for screenshot tests: pretend someone is signed in, without a server. */
    fun showForTests(status: AppStatus) { publishStatus(status) }

    private var started = false
    private var liveJob: Job? = null
    private var liveChannel: RealtimeChannel? = null

    fun start() {
        if (started) return
        started = true
        if (!Backend.isConfigured) {
            publishStatus(AppStatus.NotConfigured)
            return
        }
        // Signed out (on purpose or not): chat heads go away; a head that can't open a chat
        // would only be confusing. They come back with the next message after signing in.
        scope.launch {
            status.collect { if (it == AppStatus.SignedOut) { com.porch.app.notify.ChatHeadService.stopAll(); ViewAs.leave() } }
        }
        scope.launch {
            Backend.client.auth.sessionStatus.collect { s ->
                when (s) {
                    is SessionStatus.Authenticated -> if (!ViewAs.on) {   // (in the view the sign-in stays the owner's)
                        // Opening Porch (or a chat head) after Android closed it: show your saved
                        // profile at once, then check it with the server in the background.
                        val account = s.session.user?.id
                        // Another account took over (an email link): nothing of the one before stays on screen.
                        if (me != null && account != null && me?.accountId != account) { leaveAccount(); publishStatus(AppStatus.Starting) }
                        if (me?.accountId != account) {
                            notificationCache.clear()
                            chatAttachmentLinks.clear()
                        }
                        if (me == null && account != null) restore(account)
                        if (me?.accountId != account) reload()
                        // Woken by a push while Porch is closed: the saved profile is enough. Checked once you look.
                        else if (!checkedOnce && checkWaits.compareAndSet(false, true)) scope.launch {
                            try { com.porch.app.notify.ChatHeads.inUse.first { it }; if (!checkedOnce) recheck() } finally { checkWaits.set(false) }
                        }
                    }
                    is SessionStatus.NotAuthenticated -> {
                        // Coming back to Porch, the library reloads the saved sign-in and says
                        // "nobody" for a moment. Only show sign-in after a real sign-out, or when
                        // there truly is no saved sign-in (this used to flash the login screen).
                        if (s.isSignOut || me == null || !Backend.ensureSession(waitMillis = 3000)) {
                            stopLive(); forgetMe()
                            publishStatus(AppStatus.SignedOut)
                        }
                    }
                    is SessionStatus.RefreshFailure -> {
                        // No connection while refreshing: keep showing what we have.
                        if (me == null) publishStatus(AppStatus.LoadFailed("No internet connection. Check your connection and try again."))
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
            if (signedIn) reload() else publishStatus(AppStatus.SignedOut)
        }
    }

    /** Someone tapped "Quote" on a post: MainScreen opens the composer with it. */
    val quoteRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    fun quote(postId: Long) { quoteRequests.tryEmit(postId) }
    /** Someone tapped "Add to your story" on a post: MainScreen opens the story maker with it. */
    val storyRequests = MutableSharedFlow<FeedPost>(extraBufferCapacity = 1)
    /** Someone wants to write a post; true: starting with their photos. */
    val composeRequests = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    fun compose(photos: Boolean = false) { composeRequests.tryEmit(photos) }

    fun toast(text: String) { if (text.isNotBlank()) messages.tryEmit(text) }

    /** A message with a button ("Undo"): shown like [toast], the button runs [onAction]. */
    class Action(val text: String, val label: String, val onAction: () -> Unit)
    val actions = MutableSharedFlow<Action>(extraBufferCapacity = 4)
    fun toast(text: String, label: String, onAction: () -> Unit) { actions.tryEmit(Action(text, label, onAction)) }

    /** What you just posted, until Home put it at the top; and its number, for the short message. */
    val ownPost = MutableStateFlow<FeedPost?>(null)
    val posted = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    /** You posted: Home shows it at once, whatever order For You has. */
    fun justPosted(id: Long, inGroup: Boolean) = finish {
        if (!inGroup) attempt { Repo.post(id) }.getOrNull()?.let { if (it.authorId == me?.id) ownPost.value = it }
        bump(); posted.emit(id)
    }
    /** A post was deleted: every list it is in lets it go, not only the one it was deleted from. */
    val postsGone = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    /** A profile that turned out to be gone: its posts leave the lists that still show them. */
    val peopleGone = MutableSharedFlow<String>(extraBufferCapacity = 8)

    fun bump() = bumpGeneral(refreshHomeFeed = true)

    private fun bumpGeneral(refreshHomeFeed: Boolean) {
        _version.value++
        if (refreshHomeFeed) _homeFeedVersion.value++
    }
    fun bumpChats() { _chatVersion.value++ }

    // ---- chats: who has read what, and one shared chat list (see ChatReceipts.kt)
    private val receiptBook = ReceiptBook()
    private val sharedChats = SharedLoad<List<ChatSummary>>()
    /** Someone read or received messages, or changed their settings in a chat: the open chat shows it at once. */
    val memberRows = MutableSharedFlow<MemberRow>(extraBufferCapacity = 64, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    /** Goes up when someone joins or leaves one of your chats. */
    val chatPeopleVersion = MutableStateFlow(0)
    private val _reactionVersions = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** For each chat, how often its reactions changed. */
    val reactionVersions: StateFlow<Map<String, Int>> = _reactionVersions.asStateFlow()

    /** Your chats: everyone asking after the same change gets the same answer, fetched once. */
    suspend fun chatList(): List<ChatSummary> =
        sharedChats.get(me?.id.orEmpty(), { _chatVersion.value }) { Repo.myChats() }

    /** You read a chat here: count again from what's already on the phone, without asking the server. */
    fun readHere(chatId: String, upTo: Long) {
        receiptBook.markedHere(chatId, upTo)
        countChats()
    }

    /** The red number on Chats again, from the list already on the phone. */
    fun countChats() {
        val id = me?.id ?: return
        val known = sharedChats.latest(id) ?: return refreshChatUnread()
        unreadChats.value = com.porch.app.ui.chats.ChatBell.count(id, com.porch.app.ui.chats.ChatCache.withReadHere(known))
    }

    private val heardAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** A push says a chat has a new message. If the live connection hasn't told us by now, it's behind: catch up. */
    fun messagePushed(chatId: String?) {
        val heard = chatId?.let { heardAt[it] }
        if (heard != null && android.os.SystemClock.elapsedRealtime() - heard < 10_000) return   // (it counted the unread chats too)
        enqueueCounters(CounterRefresh.CHATS)
        if (chatId != null) _chatHistory.update { applyHistoryChanges(it, ChatHistoryChanges(setOf(chatId), emptySet(), false)) }
        bumpChats()
    }

    @Volatile private var switching = false
    @Volatile private var lastCheck = 0L

    /**
     * Back in the app: the profile in use is shared by all your devices (switching on the
     * website switches here too). Check it again, so the app and the database agree on
     * who you are; otherwise reactions and posts would be refused.
     */
    fun recheck() {
        if (me == null || System.currentTimeMillis() - lastCheck < 60_000) return
        reload()
    }

    // ---- your profile kept on the phone, so the app and chat heads open without waiting
    @Volatile private var checkedOnce = false
    private val checkWaits = AtomicBoolean(false)
    private val saveJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val mePrefs get() = com.porch.app.PorchApp.instance.getSharedPreferences("porch_me", 0)

    private fun restore(accountId: String) {
        val saved = runCatching {
            mePrefs.getString("me", null)?.let { saveJson.decodeFromString(Me.serializer(), it) }
        }.getOrNull() ?: return
        if (saved.accountId != accountId) return   // someone else's: never shown
        publishStatus(AppStatus.SignedIn(saved))
        startLive(saved.id)
    }

    private fun saveMe(m: Me) {
        runCatching { mePrefs.edit().putString("me", saveJson.encodeToString(Me.serializer(), m)).apply() }
    }

    private fun forgetMe() { runCatching { mePrefs.edit().clear().apply() } }

    @Volatile private var banCheck = 0L
    /** Suspended, or not any more, or for another reason: what is shown follows at once. [soon]: asked for by a screen, so not every time. */
    fun recheckBan(soon: Boolean = false) {
        val now = System.currentTimeMillis()
        if (ViewAs.on || me == null || soon && now - banCheck < 15_000) return
        banCheck = now
        scope.launch {
            val account = me?.accountId ?: return@launch
            attempt { Limits.mine() }.onSuccess { all ->
                val at = me?.takeIf { it.accountId == account } ?: return@onSuccess
                Limits.now.value = account to all
                val ban = all.firstNotNullOfOrNull { it.asBan() }
                if (!ViewAs.on && at.ban != ban) { val n = at.copy(ban = ban); saveMe(n); publishStatus(AppStatus.SignedIn(n)) }
            }
        }
    }

    /** Loads (or reloads) the signed-in person's profiles. */
    fun reload() {
        if (ViewAs.on) return reloadView()
        lastCheck = System.currentTimeMillis()
        scope.launch {
            // the saved sign-in may still be loading (just back in the app): wait for it first
            val accountId = Repo.accountId()
                ?: (if (Backend.ensureSession(waitMillis = 3000)) Repo.accountId() else null)
                ?: run { if (me == null) publishStatus(AppStatus.SignedOut); return@launch }
            val result = attempt {
                // all three at once (not one after another)
                kotlinx.coroutines.coroutineScope {
                    val staffQ = async { runCatching { Repo.myStaff() } }
                    val banQ = async { runCatching { Repo.myBan() }.getOrNull() }
                    val (profiles, activeId) = Repo.myProfiles(accountId)
                    Triple(profiles, activeId, staffQ.await() to banQ.await())
                }
            }
            if (ViewAs.on || (Repo.accountId() ?: accountId) != accountId) return@launch   // a view opened, or you switched accounts, meanwhile
            result.onSuccess { (profiles, activeId, extra) ->
                if (profiles.isEmpty()) {
                    publishStatus(AppStatus.NoProfile)
                    return@onSuccess
                }
                val active = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
                // The server didn't answer about the staff role: keep the one known, or the staff tools vanish for a while.
                val known = this@AppState.me?.takeIf { it.accountId == accountId }
                val staff = extra.first.getOrElse { StaffInfo(known?.staffRole, known?.staffPerms.orEmpty()) }
                val me = Me(accountId, profiles, active, staff.role, extra.second, staff.permissions)
                checkedOnce = true
                saveMe(me)
                val before = this@AppState.me
                val changedProfile = before?.id != me.id
                if (changedProfile && before != null && !switching) {
                    com.porch.app.ui.chats.ChatCache.clear(); bump(); bumpChats()
                    toast("Now using ${me.active.displayName}, as on your other device")
                }
                switching = false
                publishStatus(AppStatus.SignedIn(me))
                if (changedProfile || liveJob == null) startLive(me.id)   // also after a stop (sign-in came back)
                refreshCounters()
            }.onFailure {
                if (me == null) publishStatus(AppStatus.LoadFailed(Errors.message(it)))
            }
        }
    }

    // ---- the owner's read-only view (ViewAs.kt)
    /** Shows the app as somebody else, or as yourself again. Nothing of one person stays in memory for the other. */
    internal fun changePerson(change: () -> Unit) {
        stopLive()
        com.porch.app.notify.ChatHeadService.stopAll()
        change()
        forgetPerson()
        val view = ViewAs.now.value
        if (view != null) {
            publishStatus(AppStatus.SignedIn(Me(view.account, listOf(view.profile), view.profile, null, null)))
            startView()
            reloadView()
        } else {
            clearPictures()
            publishStatus(AppStatus.Starting)
            val account = Repo.accountId()
            if (account != null) restore(account)   // yourself again at once, then checked
            reload()
        }
        bump(); bumpChats()
        refreshCounters()
    }

    /** Everything about one person that is only in memory. */
    private fun forgetPerson() {
        MiniApps.closeAll()   // theirs never mix with yours; your own open again from the phone
        com.porch.app.ui.chats.ChatCache.clear()
        com.porch.app.ui.profile.ProfileMemory.clear()
        KnownPeople.clear()
        sharedChats.clear()
        receiptBook.clear()
        PostViews.forget()
        streaks.value = emptyMap(); pinnedChats.value = emptyMap()
        unreadNotifications.value = 0; unreadChats.value = 0; incomingRequests.value = 0
    }

    // ---- several accounts on this phone (Accounts.kt)
    /** Leaves the account in use without signing it out. What is saved for it stays on the phone, under its own profiles. A Trip alarm keeps running. */
    private fun leaveAccount() {
        stopLive()
        com.porch.app.notify.ChatHeadService.stopAll()
        forgetPerson()
        Repo.forgetChats()
        com.porch.app.ui.chats.Stickers.forget()
        com.porch.app.ui.chats.VoicePlayback.stop()
        _chatHistory.value = emptyMap(); _reactionVersions.value = emptyMap()
        checkedOnce = false; lastCheck = 0L; switching = false
        val app = runCatching { com.porch.app.PorchApp.instance }.getOrNull() ?: return
        com.porch.app.notify.Notifier.clearSocial(app)
        com.porch.app.notify.Reminders.clear(app)   // the next account's own are set when its mini apps open
    }

    /** The app becomes another account. [to]: who they are, as saved, shown at once and then checked; [take] brings in their sign-in. */
    internal suspend fun changeAccount(to: Me?, take: suspend () -> Unit) {
        val before = me
        if (before != null) kotlinx.coroutines.coroutineScope {
            // this phone gets notifications for the account in use only
            launch { kotlinx.coroutines.withTimeoutOrNull(3000) { com.porch.app.notify.PushTokens.unregister(com.porch.app.PorchApp.instance) } }
            if (MiniApps.unsent) launch { runCatching { MiniApps.flush() } }
        }
        leaveAccount()
        if (to != null) saveMe(to) else forgetMe()
        publishStatus(AppStatus.Starting)
        try { take() } catch (e: Throwable) {
            if (before != null) { saveMe(before); restore(before.accountId) }
            reload(); throw e
        }
        Outbox.flush()   // what waited for this account
    }

    /** An account left this phone while others stay: what was saved for its profiles goes. */
    internal fun wipe(who: Me) {
        val app = com.porch.app.PorchApp.instance
        val shared = Accounts.kept.value.filter { it.id != who.accountId }.flatMap { a -> a.me.profiles.map { it.id } } +
            (me?.takeIf { it.accountId != who.accountId }?.profiles?.map { it.id }.orEmpty())   // a page two accounts run
        val ids = who.profiles.map { it.id } - shared.toSet()
        Outbox.clear(ids); BackSends.clear(ids); com.porch.app.ui.chats.ChatBell.clear(ids)
        com.porch.app.ui.apps.browser.BrowserTabs.clear(app, ids)
        ids.forEach {
            OfflineStore.clear(app, it)
            com.porch.app.ui.chats.Drafts.clear(app, it)
            com.porch.app.ui.chats.Stickers.clear(app, it)
        }
    }

    /** See [Accounts.keepBeforeLink]. The app may only just be opening, so both are read from the phone. */
    internal fun keepBeforeLink() {
        val saved = me ?: runCatching { mePrefs.getString("me", null)?.let { saveJson.decodeFromString(Me.serializer(), it) } }.getOrNull()
        val session = DurableSessionManager(com.porch.app.PorchApp.instance).saved()
        Accounts.keepBeforeLink(saved, session?.takeIf { it.user?.id == saved?.accountId })
    }

    private fun reloadView() {
        val view = ViewAs.now.value ?: return
        scope.launch {
            val profile = runCatching { Repo.myProfiles(view.account).first.firstOrNull { it.id == view.profile.id } }.getOrNull() ?: view.profile
            val ban = runCatching { Repo.myBan() }.getOrNull()
            if (ViewAs.now.value === view) publishStatus(AppStatus.SignedIn(Me(view.account, listOf(profile), profile, null, ban)))
        }
    }

    /** Live updates follow your own sign-in, so in the view the app simply asks again every 20 seconds. */
    private fun startView() {
        liveJob = scope.launch {
            while (true) {
                runCatching { Repo.activeNow() }.onSuccess { activeNow.value = it }
                delay(20_000)
                if (!com.porch.app.notify.ChatHeads.appVisible) continue
                _chatHistory.update { applyHistoryChanges(it, ChatHistoryChanges(emptySet(), emptySet(), true)) }
                bumpGeneral(refreshHomeFeed = false); bumpChats(); refreshCounters()
            }
        }
    }

    /** Their private photos don't stay on this phone. */
    private fun clearPictures() {
        val app = runCatching { com.porch.app.PorchApp.instance }.getOrNull() ?: return
        scope.launch(Dispatchers.IO) { runCatching { coil3.SingletonImageLoader.get(app).run { memoryCache?.clear(); diskCache?.clear() } } }
    }

    fun switchProfile(id: String) {
        scope.launch {
            if (!com.porch.app.calls.CallFirst.ready()) return@launch
            attempt { Repo.setActiveProfile(id) }
                .onSuccess { switching = true; com.porch.app.ui.chats.ChatCache.clear(); reload(); bump(); bumpChats() }
                .onFailure { toast(Errors.message(it)) }
        }
    }

    private val pendingCounters = PendingCounterRefresh()
    private val counterWake = Channel<Unit>(Channel.CONFLATED)
    private val counterWorker by lazy {
        scope.launch {
            for (signal in counterWake) {
                // Nobody is looking: the numbers wait, and are asked for once when you come back.
                if (!com.porch.app.notify.ChatHeads.inUse.value) continue
                val mask = pendingCounters.take()
                if (mask == 0) continue
                val viewer = me ?: continue
                // Often woken in the background (a push arrived), where the sign-in isn't renewed
                // by itself: renew it first, or the server refuses all three (seen in the logs, Dec 22).
                if (!runCatching { Backend.ensureSession(waitMillis = 3000) }.getOrDefault(false)) continue
                fun stillViewing() = me?.id == viewer.id && me?.accountId == viewer.accountId
                if ((mask and CounterRefresh.NOTIFICATIONS) != 0 && stillViewing()) {
                    runCatching { Repo.unreadNotificationCount(viewer.id) }.onSuccess {
                        if (stillViewing()) unreadNotifications.value = it
                    }
                }
                if ((mask and CounterRefresh.CHATS) != 0 && stillViewing()) {
                    runCatching { com.porch.app.ui.chats.ChatBell.count(viewer.id, com.porch.app.ui.chats.ChatCache.withReadHere(chatList())) }.onSuccess {
                        if (stillViewing()) unreadChats.value = it
                    }
                }
                if ((mask and CounterRefresh.FRIENDS) != 0 && stillViewing()) {
                    runCatching { Repo.incomingRequests() }.onSuccess {
                        if (stillViewing()) incomingRequests.value = it
                    }
                }
            }
        }
    }

    private fun enqueueCounters(mask: Int) {
        if (mask == 0 || me == null || !counterWorker.isActive) return
        pendingCounters.add(mask)
        counterWake.trySend(Unit)
    }

    fun refreshCounters() = enqueueCounters(CounterRefresh.ALL)
    internal fun refreshChatUnread() = enqueueCounters(CounterRefresh.CHATS)
    /** A push says something happened: only the numbers it is about. */
    internal fun notificationPushed(kind: String) {
        enqueueCounters(CounterRefresh.forPush(kind))
        if (kind == "verified" && me != null) reload()   // the new badge shows at once
    }

    /** [gone]: the account is deleted, so there is nothing to ask any more. */
    fun signOut(gone: Boolean = false, beforeSignOut: suspend () -> Unit = {}) {
        if (ViewAs.on) return toast("This is a read-only view. Tap Exit at the top to go back to your own account.")
        scope.launch {
            if (!gone && !com.porch.app.calls.CallFirst.ready()) return@launch
            notificationCache.clear()
            chatAttachmentLinks.clear()
            runCatching { beforeSignOut() }
            runCatching { MiniApps.flush() }
            MiniApps.closeAll()
            val leaving = me; val stay = Accounts.others().isNotEmpty()
            leaving?.let { Accounts.drop(it.accountId) }
            com.porch.app.ui.chats.Stickers.forget()
            com.porch.app.ui.chats.VoicePlayback.stop(); com.porch.app.ui.chats.VoiceFiles.clear()
            com.porch.app.notify.Reminders.clear(com.porch.app.PorchApp.instance)
            com.porch.app.notify.TripAlarm.clear(com.porch.app.PorchApp.instance)
            com.porch.app.ui.chats.ChatCache.clear(); Repo.forgetChats()
            com.porch.app.ui.profile.ProfileMemory.clear()
            KnownPeople.clear()
            // nothing saved for offline, or waiting to be sent, stays for the next person
            if (stay && leaving != null) wipe(leaving)   // (other accounts stay on this phone, with their own things)
            else {
                Outbox.clear(); BackSends.clear()
                OfflineStore.clearAll(com.porch.app.PorchApp.instance)
                com.porch.app.ui.chats.Drafts.clearAll(com.porch.app.PorchApp.instance)
                com.porch.app.ui.chats.Stickers.clear()
            }
            runCatching { Repo.signOut() }
            stopLive(); forgetMe()
            publishStatus(AppStatus.SignedOut)
        }
    }

    /**
     * One live connection for the whole app, following only this profile's own
     * notifications, friendships and chats. (It used to hear about every post,
     * like and comment on Porch: the database then checked each change once per
     * open app and every app reloaded, which took the server down when many
     * people were online.) New posts are found with one small request a minute.
     */
    @OptIn(FlowPreview::class)
    private fun startLive(profileId: String) {
        stopLive()
        receiptBook.clear()
        val generalCounters = PendingCounterRefresh()
        val listChanged = Channel<Unit>(Channel.CONFLATED)
        val pendingHomeFeedRefresh = AtomicBoolean(false)
        val pendingScreens = AtomicBoolean(false)
        val historyChanges = PendingChatHistoryChange()
        // Joining or leaving a chat: connect again, following the new list of chats.
        val reconnect = Channel<Unit>(Channel.CONFLATED)
        var wasAway = false
        // Closed for two minutes, the connection is let go (pushes tell you about messages): the server can
        // hold only so many at once. Coming back, it connects again and asks once for what it missed.
        liveJob = scope.launch { whileInUse(com.porch.app.notify.ChatHeads.inUse, LiveFilters.KEEP_LIVE_MS) {
            var followed: String? = null
            var connection: Job? = null
            var ours: RealtimeChannel? = null
            try { while (true) {
                val chatIds = runCatching { Repo.myChatIds(profileId, LiveFilters.CHAT_LIMIT) }.getOrNull()
                val chats = LiveFilters.inList("chat_id", chatIds.orEmpty())
                if (chatIds != null || followed == null) {
                    if (chats != followed || ours == null) {
                        followed = chats
                        connection?.cancel()
                        ours?.let { old -> runCatching { Backend.client.realtime.removeChannel(old) } }
                        val channel = Backend.client.channel("porch-app-${System.currentTimeMillis()}")
                        ours = channel; liveChannel = channel
                        val general = merge(
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                                table = "notifications"; filter = "user_id=eq.$profileId"
                            }.onEach {
                                generalCounters.add(CounterRefresh.NOTIFICATIONS)
                                // Metadata-only updates (including our own mark-read) need no full list reload.
                                if (it is PostgresAction.Insert || it is PostgresAction.Delete) _notificationVersion.value++
                                if (it is PostgresAction.Insert && (it.record["kind"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "notice") recheckBan()
                                if (it is PostgresAction.Insert && changesScreens((it.record["kind"] as? kotlinx.serialization.json.JsonPrimitive)?.content)) pendingScreens.set(true)
                                if (it is PostgresAction.Insert) (it.record["post_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull()?.let(postNews::tryEmit)
                            },
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                                table = "friendships"; filter = "requester=eq.$profileId"
                            }.onEach { pendingScreens.set(true); generalCounters.add(CounterRefresh.FRIENDS); pendingHomeFeedRefresh.set(true) },
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                                table = "friendships"; filter = "addressee=eq.$profileId"
                            }.onEach { pendingScreens.set(true); generalCounters.add(CounterRefresh.FRIENDS); pendingHomeFeedRefresh.set(true) },
                        )
                        // Somebody calls (140): also when the notification is late, or this phone gets none.
                        val calling = channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "calls"; filter = "callee=eq.$profileId" }
                            .onEach { if (it is PostgresAction.Insert) com.porch.app.calls.Calls.heard() }
                        val mine = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                            table = "chat_members"; filter = "profile_id=eq.$profileId"
                        }.onEach {
                            if (it is PostgresAction.Update) memberChanged(it.record, profileId, listChanged) else listChanged.trySend(Unit)
                            // Joined or left a chat (not just read markers or settings): follow the new list.
                            if (it !is PostgresAction.Update) reconnect.trySend(Unit)
                        }
                        val chatFlows = if (chats == null) listOf(mine) else listOf(
                            mine,
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "messages"; filter = chats }
                                .onEach { action ->
                                    // remember which chat it was, so only that chat refreshes
                                    val row = when (action) {
                                        is PostgresAction.Insert -> action.record
                                        is PostgresAction.Update -> action.record
                                        is PostgresAction.Delete -> action.oldRecord
                                        else -> null
                                    }
                                    val chat = (row?.get("chat_id") as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                                    if (chat != null && action is PostgresAction.Insert) heardAt[chat] = android.os.SystemClock.elapsedRealtime()
                                    historyChanges.record(chat, edit = action !is PostgresAction.Insert)
                                    listChanged.trySend(Unit)
                                },
                            // Others reading your messages, and reactions, in your chats only.
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "chat_members"; filter = chats }
                                .onEach {
                                    if (it is PostgresAction.Update) memberChanged(it.record, profileId, listChanged)
                                    else { chatPeopleVersion.value++; listChanged.trySend(Unit) }
                                },
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = "message_reactions"; filter = chats }
                                .onEach { action ->
                                    val row = when (action) {
                                        is PostgresAction.Insert -> action.record
                                        is PostgresAction.Update -> action.record
                                        is PostgresAction.Delete -> action.oldRecord
                                        else -> null
                                    }
                                    // a removal doesn't say which chat it was in
                                    val chat = (row?.get("chat_id") as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content ?: ANY_CHAT
                                    _reactionVersions.update { it + (chat to (it[chat] ?: 0) + 1) }
                                },
                            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                                table = "chats"; filter = LiveFilters.inList("id", chatIds.orEmpty())
                            }.onEach { listChanged.trySend(Unit) },
                        )
                        // Act on the first change straight away, then at most twice a second. (Waiting for a
                        // quiet moment instead could hold a new message back while a chat stays busy.)
                        connection = launch {
                            calling.launchIn(this)
                            general.conflate().onEach {
                                // A notification alone must not reload Home or swallow a coalesced feed change.
                                // Nor does somebody liking a post load the profile you are looking at again.
                                if (pendingScreens.getAndSet(false)) bumpGeneral(refreshHomeFeed = pendingHomeFeedRefresh.getAndSet(false))
                                enqueueCounters(generalCounters.take())
                                delay(500)
                            }.launchIn(this)
                            merge(*chatFlows.toTypedArray()).conflate().onEach {
                                // Keep the message signal even when the conflated event was a read receipt or reaction.
                                historyChanges.consume()?.let { c -> _chatHistory.update { applyHistoryChanges(it, c) } }
                                delay(250)
                            }.launchIn(this)
                            // The chat list and the unread number: the first change at once, then once a second at most.
                            launch {
                                for (change in listChanged) {
                                    bumpChats()
                                    enqueueCounters(CounterRefresh.CHATS)
                                    // Inside a chat neither the list nor the number is on screen: less often, until you leave it.
                                    var waited = 0
                                    do { delay(1_000); waited++ } while (waited < 8 && com.porch.app.notify.ChatHeads.inAppChat != null)
                                }
                            }
                        }
                        if (wasAway) connection?.let { c -> launch(c) {
                            channel.status.first { it == RealtimeChannel.Status.SUBSCRIBED }
                            bumpChats(); enqueueCounters(CounterRefresh.CHATS or CounterRefresh.NOTIFICATIONS); _notificationVersion.value++
                            chatPeopleVersion.value++
                            com.porch.app.notify.ChatHeads.inAppChat?.let { open ->
                                _chatHistory.update { applyHistoryChanges(it, ChatHistoryChanges(setOf(open), emptySet(), false)) }
                            }
                        } }
                        wasAway = true
                        runCatching { channel.subscribe() }.onFailure { Log.w("Porch", "live updates unavailable", it) }
                    }
                }
                reconnect.receive()
                delay(1_000) // let a burst of membership changes settle
                while (reconnect.tryReceive().isSuccess) Unit
            } } finally {
                ours?.let { c -> if (liveChannel === c) liveChannel = null; scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } } }
            }
        } }
        // New posts: one small request a minute while Porch is on screen.
        newPostJob = scope.launch {
            var newest = Long.MIN_VALUE
            while (true) {
                if (com.porch.app.notify.ChatHeads.appVisible) {
                    runCatching { Repo.latestPostId() }.getOrNull()?.let { id ->
                        if (newest != Long.MIN_VALUE && id > newest) {
                            newPosts.value = id
                            _homeFeedVersion.value++
                        }
                        newest = id
                    }
                }
                delay(LiveFilters.NEW_POST_CHECK_MS)
            }
        }
        // Who's around: its own job, so a hiccup in live updates (weak internet) can't stop it.
        // While Porch is on screen: tell friends you're around and see who else is, every
        // 30 seconds (like the website), and straight away when you come back to the app.
        presenceJob = scope.launch {
            var wasVisible = false
            var next = 0L
            while (true) {
                // Porch on screen, or chatting in a chat head's window (that counts as using Porch too)
                val visible = com.porch.app.notify.ChatHeads.inUse.value
                if (visible && !wasVisible) counterWake.trySend(Unit)   // numbers that changed while Porch was closed
                if (visible && (!wasVisible || System.currentTimeMillis() >= next || refreshActive)) {
                    refreshActive = false
                    next = System.currentTimeMillis() + LiveFilters.HERE_MS
                    runCatching { Repo.imHere(me?.active?.takeIf { !it.isPage }) }.onSuccess { activeNow.value = it }
                }
                wasVisible = visible
                delay(1_000)
            }
        }
        Log.d("Porch", "live updates for $profileId")
    }

    /** A change in who has read what: shown in the open chat, and the list reloads only if it would look different. */
    private fun memberChanged(record: kotlinx.serialization.json.JsonObject, profileId: String, listChanged: Channel<Unit>) {
        val row = runCatching { saveJson.decodeFromJsonElement(MemberRow.serializer(), record) }.getOrNull()
        if (row == null) { chatPeopleVersion.value++; listChanged.trySend(Unit); return }
        memberRows.tryEmit(row)
        val changes = receiptBook.changesList(row, profileId) { chatId ->
            val chat = sharedChats.latest(profileId)?.firstOrNull { it.id == chatId }
            chat == null || (chat.lastSender == profileId && !chat.lastSeen)
        }
        if (changes) listChanged.trySend(Unit)
    }

    /** Your pinned chats (chat id to when pinned): loaded with the chat list, shown first. */
    val pinnedChats = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Your friendship streaks, by chat id: loaded with the chat list. */
    val streaks = MutableStateFlow<Map<String, Streak>>(emptyMap())

    @Volatile private var refreshActive = false
    private var presenceJob: Job? = null

    /** Look again at who's active now (opening Chats), within a second. */
    fun checkActive() { refreshActive = true }

    private var newPostJob: Job? = null

    private fun stopLive() {
        presenceJob?.cancel()
        presenceJob = null
        newPostJob?.cancel()
        newPostJob = null
        activeNow.value = emptyMap()
        liveJob?.cancel()
        liveJob = null
        val c = liveChannel ?: return
        liveChannel = null
        scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } }
    }
}
