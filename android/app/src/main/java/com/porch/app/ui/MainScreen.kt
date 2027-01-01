package com.porch.app.ui

import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.compose.foundation.background
import com.porch.app.ui.components.CountBadge
import com.porch.app.ui.components.NavTab
import com.porch.app.ui.components.PorchTabBar
import com.porch.app.ui.components.TabBarHeight
import kotlinx.coroutines.flow.MutableSharedFlow
import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.AppStatus
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.notify.Notifier
import com.porch.app.notify.PushTokens
import com.porch.app.ui.auth.AuthScreen
import com.porch.app.ui.auth.NewPasswordScreen
import com.porch.app.ui.chats.ChatScreen
import com.porch.app.ui.chats.ChatsScreen
import com.porch.app.ui.chats.NewChatScreen
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.cleanUsername
import com.porch.app.ui.components.validUsername
import com.porch.app.ui.home.ComposeScreen
import com.porch.app.ui.home.FeedScreen
import com.porch.app.ui.home.PostScreen
import com.porch.app.ui.home.SavedPostsScreen
import com.porch.app.ui.people.FriendsScreen
import com.porch.app.ui.people.NotificationsScreen
import com.porch.app.ui.people.SearchScreen
import com.porch.app.ui.profile.CreateGroupScreen
import com.porch.app.ui.profile.EditProfileScreen
import com.porch.app.ui.profile.GroupScreen
import com.porch.app.ui.profile.GroupsScreen
import com.porch.app.ui.profile.MeScreen
import com.porch.app.ui.profile.ProfileScreen
import com.porch.app.ui.settings.SettingsScreen
import com.porch.app.ui.settings.SettingsSectionScreen
import com.porch.app.ui.settings.UpdateDialog
import com.porch.app.ui.theme.Space
import com.porch.app.update.UpdateChecker
import com.porch.app.update.UpdateInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A porch:// link waiting to be opened (from a notification or another app). */
object PendingLink {
    val uri = MutableStateFlow<Uri?>(null)

    /** Opens a porch:// link from any window. A chat head or bubble is a window of its own, so there the app itself is brought to the front. */
    fun open(context: android.content.Context, link: Uri) {
        var at: android.content.Context? = context
        while (at is android.content.ContextWrapper && at !is android.app.Activity) at = at.baseContext
        if (at is com.porch.app.MainActivity) uri.value = link
        else context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, link, context, com.porch.app.MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Tapping the tab you're already on: that screen scrolls back to the top (or refreshes). */
object TabReselect {
    val events = MutableSharedFlow<Any>(extraBufferCapacity = 4)
    /** Chats was just opened from the bar: start at your chats, not at Message requests left open earlier. */
    private var chatsOpened = false
    fun opened(key: Any) { if (key == ChatsRoute) chatsOpened = true }
    fun takeChatsOpened() = chatsOpened.also { chatsOpened = false }
}

private data class Tab(val route: Any, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, "Home", PorchIcons.Home, PorchIcons.HomeFull),
    Tab(FriendsRoute, "Friends", PorchIcons.People, PorchIcons.PeopleFull),
    Tab(ChatsRoute, "Chats", PorchIcons.Message, PorchIcons.MessageFull),
    Tab(AppsRoute, "Apps", PorchIcons.Apps, PorchIcons.AppsFull),
    Tab(MeRoute, "Profile", PorchIcons.Person, PorchIcons.PersonFull),
)

/** Decides what to show: sign in, a loading screen, or the app. */
@Composable
fun PorchRoot() {
    val status by AppState.status.collectAsState()
    val recovering by AppState.passwordRecovery.collectAsState()
    // Everything sits on the theme's background, so text is never black on dark.
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    when {
        recovering && status is AppStatus.SignedIn -> NewPasswordScreen()
        else -> when (val s = status) {
            AppStatus.Starting -> Loading()
            AppStatus.NotConfigured -> Box(Modifier.fillMaxSize().safeDrawingPadding().padding(Space.xl), contentAlignment = Alignment.Center) {
                Text("This copy of Porch was built without its server address (SUPABASE_URL and SUPABASE_ANON_KEY). " +
                    "See ANDROID.md in the Porch code for how to build it.", textAlign = TextAlign.Center)
            }
            AppStatus.SignedOut -> AuthScreen()
            is AppStatus.LoadFailed -> Box(Modifier.safeDrawingPadding()) { ErrorState(s.message) { AppState.reload() } }
            AppStatus.NoProfile -> FirstProfileScreen()
            is AppStatus.SignedIn -> {
                // the owner's read-only view: the same app, started fresh as the other person
                val view by com.porch.app.data.ViewAs.now.collectAsState()
                androidx.compose.runtime.key(view?.session, s.me.accountId) {   // another account starts fresh too: "Starting" can pass too quickly to be drawn, and its open menu stayed (Dec 2026)
                    view?.let { v -> com.porch.app.ui.profile.ViewFrame(v.profile) { MainScreen() } } ?: com.porch.app.ui.home.WelcomeFirst { MainScreen() }
                }
                // "Add another account": over the app, which waits underneath
                val adding by com.porch.app.data.Accounts.adding.collectAsState()
                if (adding && view == null) {
                    fun back() { com.porch.app.data.Accounts.adding.value = false }
                    androidx.activity.compose.BackHandler(onBack = ::back)
                    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AuthScreen(adding = s.me.active.displayName, onCancel = ::back)
                    }
                }
            }
        }
    }
    }
}

/** Signed in, but the account has no profile yet (rare: e.g. its profile was deleted). */
@Composable
private fun FirstProfileScreen() {
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md, Alignment.CenterVertically)) {
        Text("Make your profile", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(name, { name = it.take(50) }, label = { Text("Your name") }, singleLine = true)
        OutlinedTextField(username, { username = cleanUsername(it) }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true,
            isError = username.isNotEmpty() && !validUsername(username))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        BusyButton("Continue", busy, enabled = name.isNotBlank() && validUsername(username), onClick = {
            busy = true
            scope.launch {
                attempt { Repo.createProfile(username, name.trim()) }.onSuccess { AppState.reload() }.onFailure { error = Errors.message(it) }
                busy = false
            }
        })
        TextButton(onClick = { AppState.signOut() }) { Text("Sign out") }
    }
}

@Composable
fun MainScreen() {
    val nav = rememberNavController()
    val context = LocalContext.current
    fun write(to: ComposeRoute) { if (com.porch.app.data.ViewAs.on) AppState.toast("This is a read-only view: you can't post here.") else nav.navigate(to) }
    if (!com.porch.app.ui.home.Welcome.isNew(AppState.me, days = 1)) com.porch.app.notify.BackgroundRunPrompt()   // the first day asks for nothing more
    val entry by nav.currentBackStackEntryAsState()
    val dest = entry?.destination
    val onTab = dest == null || dest.hasRoute(HomeRoute::class)
    val unreadChats by AppState.unreadChats.collectAsState()
    val requests by AppState.incomingRequests.collectAsState()
    val unreadNotes by AppState.unreadNotifications.collectAsState()
    val link by PendingLink.uri.collectAsState()
    val joining by com.porch.app.ui.chats.JoinChat.code.collectAsState()
    joining?.let { code -> com.porch.app.ui.chats.JoinChatSheet(code, onDismiss = { com.porch.app.ui.chats.JoinChat.code.value = null }, onOpen = { nav.navigate(ChatRoute(it)) { launchSingleTop = true } }) }
    // Tasks, events and notes are opened once you're signed in, so their reminders are set even if you never open those apps.
    val meId = AppState.me?.id
    LaunchedEffect(meId) {
        if (meId != null) { com.porch.app.data.MiniApps.tasks.open(meId, com.porch.app.data.MiniTable.AWHILE); com.porch.app.data.MiniApps.events.open(meId, com.porch.app.data.MiniTable.AWHILE); com.porch.app.data.MiniApps.notes.open(meId, com.porch.app.data.MiniTable.AWHILE)
            com.porch.app.data.MiniApps.plans.open(meId, com.porch.app.data.MiniTable.AWHILE)
            com.porch.app.data.MiniApps.streaks.open(meId, com.porch.app.data.MiniTable.AWHILE); com.porch.app.data.MiniApps.streakLogs.open(meId, com.porch.app.data.MiniTable.AWHILE)
            com.porch.app.notify.Reminders.openCards(meId) }
    }
    val scope = rememberCoroutineScope()
    val pager = androidx.compose.foundation.pager.rememberPagerState { tabs.size }
    val mainTabs = remember(pager) { MainTabs(pager) }
    /** To one of the main tabs, closing what is open over them. */
    fun goTab(route: Any) { mainTabs.go(tabs.indexOfFirst { it.route == route }); nav.popBackStack(HomeRoute, false) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    // a version you closed with "Later" isn't offered again until the app restarts
    var skipped by remember { mutableStateOf(0L) }
    fun checkForUpdate() = scope.launch {
        if (update != null || System.currentTimeMillis() - PorchApp.settings.current().lastUpdateCheck < 3600_000L) return@launch
        runCatching { UpdateChecker.check() }.getOrNull()?.takeIf { it.versionCode != skipped }?.let { update = it }
    }
    var askNotifications by remember { mutableStateOf(false) }

    // you posted: Home shows it itself, anywhere else a tap does
    LaunchedEffect(Unit) { AppState.posted.collect { id ->
        if (pager.currentPage == 0 && nav.currentDestination?.hasRoute(HomeRoute::class) == true) AppState.toast("Posted")
        else AppState.toast("Posted", "View") { nav.navigate(PostRoute(id)) }
    } }
    // Came back from "Display over other apps" after allowing it: chat heads go on.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (com.porch.app.ui.components.Setup.finishPending(context)) AppState.toast("Chat heads are on")
        AppState.recheck(); AppState.recheckBan(soon = true)
        AppState.bumpChats()   // catch up on messages that came while away
        checkForUpdate()       // each time the app opens, at most once an hour
    }
    LaunchedEffect(Unit) { AppState.quoteRequests.collect { write(ComposeRoute(quoteOf = it)) } }
    com.porch.app.ui.home.PostToStory()
    com.porch.app.ui.settings.StatusClock()
    com.porch.app.ui.components.ShareIntoPorch(onPost = { write(ComposeRoute()) })
    com.porch.app.ui.profile.QrCardHere()
    LaunchedEffect(Unit) { AppState.composeRequests.collect { write(ComposeRoute(photos = it)) } }

    // Push: save this phone's address, and ask for permission once, after sign-in (not at first launch).
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PushTokens.register(context) }
    // your own reaction set (Settings > Your reactions), shared with the website
    LaunchedEffect(AppState.me?.id) { AppState.me?.id?.let { com.porch.app.data.MyReactions.load(it) } }
    LaunchedEffect(AppState.me?.accountId) {
        PushTokens.register(context)
        val s = PorchApp.settings.current()
        // Notifications and chat heads: offered together, only while one is off (a few times at most).
        kotlinx.coroutines.delay(1500)
        if (!com.porch.app.data.ViewAs.on && !com.porch.app.ui.home.Welcome.isNew(AppState.me, days = 1) && com.porch.app.ui.components.Setup.shouldShow(context)) {
            com.porch.app.ui.components.Setup.markShown(context)
            askNotifications = true
        }
        // Updates: also checked in the background; quietly skipped if the server can't be reached.
        UpdateChecker.schedule(context)
    }

    // Open links from notifications: porch://u/<username>, p/<post>, c/<chat>, g/<group>, tag/<hashtag>, notifications, update.
    LaunchedEffect(link) {
        val uri = link ?: return@LaunchedEffect
        PendingLink.uri.value = null
        val id = uri.pathSegments.firstOrNull()
        when (uri.host) {
            "u" -> id?.let { nav.navigate(ProfileRoute(it)) }
            "p" -> id?.toLongOrNull()?.let { nav.navigate(PostRoute(it)) }
            "c" -> id?.let { nav.navigate(ChatRoute(it)) { launchSingleTop = true } }
            "game" -> id?.let { nav.navigate(GameRoute(it)) }
            "g" -> id?.let { nav.navigate(GroupRoute(it)) }
            "j" -> id?.let { com.porch.app.ui.chats.JoinChat.code.value = it }
            "tag" -> id?.let { nav.navigate(TagRoute(it)) }
            "apps" -> id?.takeIf { it in setOf("notes", "tasks", "calendar", "wallet", "prayer", "games", "streaks", "coins", "shop", "trip", "browser") }?.let { if (it == "browser") com.porch.app.ui.apps.browser.PorchLinks.fromHome(context, uri.getQueryParameter("open")); nav.navigate(MiniAppRoute(it)) { launchSingleTop = true } }
            "notifications" -> nav.navigate(NotificationsRoute) { launchSingleTop = true }
            "friends" -> goTab(FriendsRoute)
            "chats" -> goTab(ChatsRoute)
            "update" -> update = runCatching { UpdateChecker.check() }.getOrNull().also { if (it == null) AppState.toast("You have the newest version.") }
        }
    }

    Scaffold(
        snackbarHost = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // No internet: say so, quietly, at the top under the title bar, so it never covers
                // the message box. It waits 2 seconds, so a quick wifi ↔ data switch shows nothing.
                val online by com.porch.app.data.Connectivity.online.collectAsState()
                var showOffline by remember { mutableStateOf(false) }
                LaunchedEffect(online) {
                    if (online) showOffline = false else { kotlinx.coroutines.delay(2000); showOffline = true }
                }
                val slow by com.porch.app.data.ServerPace.slow.collectAsState()
                if (showOffline || (slow && online)) {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val top = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density) + with(density) { 68.dp.roundToPx() }
                    androidx.compose.ui.window.Popup(
                        alignment = Alignment.TopCenter,
                        offset = androidx.compose.ui.unit.IntOffset(0, top),
                        properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                    ) {
                        androidx.compose.material3.Surface(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.inverseSurface,
                            shadowElevation = 4.dp,
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (showOffline) PorchIcons.CloudOff else PorchIcons.Clock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.inverseOnSurface)
                                Spacer(Modifier.width(8.dp))
                                Text(if (showOffline) "No internet · messages you send will wait" else "Porch is slow right now · it will catch up", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.inverseOnSurface)
                            }
                        }
                    }
                }
                com.porch.app.ui.components.MainMessages(when {
                    dest?.hasRoute(ChatRoute::class) == true -> Modifier.imePadding().padding(bottom = com.porch.app.ui.components.ABOVE_BOX)
                    // the Browser's bar is at the bottom
                    dest?.hasRoute(MiniAppRoute::class) == true && entry?.toRoute<MiniAppRoute>()?.app == "browser" -> Modifier.imePadding().padding(bottom = com.porch.app.ui.components.ABOVE_BOX)
                    // over the round button on Home and Chats, not on top of it
                    onTab && tabs[pager.currentPage].route.let { it == HomeRoute || it == ChatsRoute } -> Modifier.padding(bottom = 76.dp)
                    else -> Modifier
                })
            }
        },
        bottomBar = {
            // Slides away (instead of fading) when a screen opens on top, so nothing jumps.
            // Starts visible, so it doesn't slide in when the app opens.
            val barState = remember { MutableTransitionState(true) }
            // out of a chat everything is there at once, the bar too
            val fromChat = remember { booleanArrayOf(false) }
            if (!onTab) fromChat[0] = dest?.hasRoute(ChatRoute::class) == true
            barState.targetState = onTab
            AnimatedVisibility(
                barState,
                enter = if (fromChat[0]) androidx.compose.animation.EnterTransition.None else slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it },
                exit = slideOutVertically(tween(200, easing = FastOutLinearInEasing)) { it },
            ) {
                val current = tabs[pager.currentPage].route
                PorchTabBar(
                    tabs.map { t ->
                        NavTab(t.route, t.label, t.icon, t.selectedIcon, when (t.route) { ChatsRoute -> unreadChats; FriendsRoute -> requests; else -> 0 })
                    },
                    selected = current,
                    avatarFor = MeRoute,
                    onSelect = { t ->
                        if (t.key == current) TabReselect.events.tryEmit(t.key) else { TabReselect.opened(t.key); goTab(t.key) }
                    },
                )
            }
        },
    ) { _ ->  // each tab page keeps its own room for the tab bar (see TabPage)
        val back: () -> Unit = { if (!nav.popBackStack()) goTab(HomeRoute) }
        val profile: (String) -> Unit = { nav.navigate(ProfileRoute(it)) }
        val post: (Long) -> Unit = { nav.navigate(PostRoute(it)) }
        val chat: (String) -> Unit = { nav.navigate(ChatRoute(it)) { launchSingleTop = true } }
        val group: (String) -> Unit = { nav.navigate(GroupRoute(it)) }
        // The bottom bar's space is kept by each tab screen itself, so opening a screen
        // on top never makes the page underneath jump while the bar slides away.
        com.porch.app.ui.apps.browser.LinksInBrowser { nav.navigate(MiniAppRoute("browser")) { launchSingleTop = true } }
        val tabPad = TabBarHeight + 0.5.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        NavHost(
            nav, startDestination = HomeRoute,
            // Push and pop use the same easing and reverse each other's direction, with opaque page surfaces.
            enterTransition = { slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it } },
            exitTransition = { slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -(it * 0.15f).toInt() } },
            // Leaving a chat has no movement at all, like Messenger (the owner's wish).
            popEnterTransition = { if (leavesChat()) androidx.compose.animation.EnterTransition.None else slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -(it * 0.15f).toInt() } },
            popExitTransition = { if (leavesChat()) androidx.compose.animation.ExitTransition.None else slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it } },
            // Swiping back: the page follows your finger off to the side, the same way as the back arrow.
            // (Without these the library shrinks the page into a small floating box.)
            predictivePopEnterTransition = { _ -> if (leavesChat()) androidx.compose.animation.EnterTransition.None else slideInHorizontally(tween(240, easing = LinearEasing)) { -(it * 0.15f).toInt() } },
            predictivePopExitTransition = { _ -> if (leavesChat()) androidx.compose.animation.ExitTransition.None else slideOutHorizontally(tween(240, easing = LinearEasing)) { it } },
        ) {
            page<HomeRoute> { MainTabsPager(mainTabs) { n -> TabPage(tabPad) { when (tabs[n].route) {
                HomeRoute -> {
                    val open by nav.currentBackStackEntryAsState()
                    val here = pager.currentPage == 0 && open?.destination?.hasRoute(HomeRoute::class) == true
                    FeedScreen(profile, post, onCompose = { write(ComposeRoute()) }, onFindPeople = { nav.navigate(SearchRoute) }, here = here, topBarActions = {
                        IconButton(onClick = { nav.navigate(SearchRoute) }) {
                            Icon(PorchIcons.Search, "Search", Modifier.size(26.dp))
                        }
                        IconButton(onClick = { nav.navigate(SavedPostsRoute) }) {
                            Icon(PorchIcons.Bookmark, "Saved posts", Modifier.size(26.dp))
                        }
                        IconButton(onClick = { nav.navigate(NotificationsRoute) }) {
                            Box {
                                Icon(PorchIcons.Bell, "Notifications" + if (unreadNotes > 0) ", $unreadNotes new" else "", Modifier.size(26.dp))
                                if (unreadNotes > 0) CountBadge(unreadNotes, Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp))
                            }
                        }
                    })
                }
                FriendsRoute -> FriendsScreen(profile, onFindPeople = { nav.navigate(SearchRoute) })
                ChatsRoute -> {
                    com.porch.app.ui.chats.ChatBell.Looked(here = pager.settledPage == n)
                    ChatsScreen(chat, onNewChat = { nav.navigate(NewChatRoute) }, onNotificationSettings = { nav.navigate(SettingsSectionRoute("notifications")) }, onOpenProfile = profile)
                }
                AppsRoute -> {
                    com.porch.app.ui.apps.AppsScreen(onOpen = { app ->
                        if (app == com.porch.app.ui.apps.MiniApp.Notes) nav.navigate(MiniAppRoute("notes"))
                        else nav.navigate(MiniAppRoute(app.name.lowercase()))
                    })
                }
                MeRoute -> {
                    MeScreen(profile, post, onEditAbout = { nav.navigate(EditProfileRoute(about = true)) { launchSingleTop = true } }, onEditProfile = { nav.navigate(EditProfileRoute()) { launchSingleTop = true } }, onOpenShop = { nav.navigate(MiniAppRoute("shop")) { launchSingleTop = true } },
                        onOpenSettings = { s -> nav.navigate(if (s == null) SettingsRoute else SettingsSectionRoute(s)) },
                        onOpenGroups = { nav.navigate(GroupsRoute) }, onOpenNotifications = { nav.navigate(NotificationsRoute) },
                        onPreview = { nav.navigate(ProfilePreviewRoute) { launchSingleTop = true } })
                }
            } } } }
            // The tabs were screens of their own once: a place saved by an older version, or a link, still finds them.
            page<FriendsRoute> { LaunchedEffect(Unit) { goTab(FriendsRoute) } }
            page<ChatsRoute> { LaunchedEffect(Unit) { goTab(ChatsRoute) } }
            page<AppsRoute> { LaunchedEffect(Unit) { goTab(AppsRoute) } }
            page<MeRoute> { LaunchedEffect(Unit) { goTab(MeRoute) } }
            page<SearchRoute> { SearchScreen(profile, post, group, onBack = back) }
            page<MiniAppRoute> {
                when (it.toRoute<MiniAppRoute>().app) {
                    "notes" -> com.porch.app.ui.profile.ViewedApp("notes", back) { com.porch.app.ui.apps.NotesScreen(back) }
                    "tasks" -> com.porch.app.ui.profile.ViewedApp("tasks", back) { com.porch.app.ui.apps.TasksScreen(back, onCalendar = { nav.navigate(MiniAppRoute("calendar")) { launchSingleTop = true } }) }
                    "wallet" -> com.porch.app.ui.profile.ViewedApp("wallet", back) { com.porch.app.ui.apps.WalletScreen(back) }
                    "coins" -> com.porch.app.ui.apps.CoinsScreen(back, onOpenPost = { id -> nav.navigate(PostRoute(id)) }, onShop = { nav.navigate(MiniAppRoute("shop")) { launchSingleTop = true } },
                        onGo = { goal -> when (goal) {   // where a quest can be done
                            "play" -> nav.navigate(MiniAppRoute("games")) { launchSingleTop = true }
                            "talk" -> goTab(ChatsRoute)
                            "picture" -> nav.navigate(EditProfileRoute()) { launchSingleTop = true }
                            "follow" -> nav.navigate(SearchRoute) { launchSingleTop = true }
                            else -> goTab(HomeRoute)
                        } })
                    "shop" -> com.porch.app.ui.apps.ShopScreen(back, onCoins = { nav.navigate(MiniAppRoute("coins")) { launchSingleTop = true } })
                    "browser" -> com.porch.app.ui.apps.browser.BrowserScreen(back)
                    "trip" -> com.porch.app.ui.apps.TripScreen(back)
                    "prayer" -> com.porch.app.ui.apps.PrayerScreen(back)
                    "streaks" -> com.porch.app.ui.apps.StreaksScreen(back, onOpenChats = { goTab(ChatsRoute) })
                    "games" -> com.porch.app.ui.apps.GamesScreen(back, onOpen = { id -> nav.navigate(GameRoute(id)) })
                    "calendar" -> com.porch.app.ui.profile.ViewedApp("calendar", back) { com.porch.app.ui.apps.CalendarScreen(back, onTasks = { nav.navigate(MiniAppRoute("tasks")) { launchSingleTop = true } }, onOpenProfile = profile) }
                    else -> com.porch.app.ui.apps.ComingSoon(it.toRoute<MiniAppRoute>().app, back)
                }
            }
            page<GameRoute> { entry ->
                com.porch.app.ui.apps.GameScreen(entry.toRoute<GameRoute>().id, back, onOpenProfile = profile,
                    onOpenGame = { id -> nav.navigate(GameRoute(id)) {
                        // a game opened from the Coin match page goes back there; any other takes the place of the one before
                        if (!com.porch.app.ui.apps.isCoinsPage(entry.toRoute<GameRoute>().id)) popUpTo<GameRoute> { inclusive = true }
                        launchSingleTop = id == com.porch.app.ui.apps.COINS_PAGE
                    } })
            }
            page<NoteRoute> { com.porch.app.ui.apps.NoteEditor(it.toRoute<NoteRoute>().id, onBack = back) }
            page<ProfileRoute> {
                val r = it.toRoute<ProfileRoute>()
                ProfileScreen(r.username, back, profile, post, chat, onEditAbout = { nav.navigate(EditProfileRoute(about = true)) { launchSingleTop = true } }, onEditProfile = { nav.navigate(EditProfileRoute()) { launchSingleTop = true } }, onOpenShop = { nav.navigate(MiniAppRoute("shop")) { launchSingleTop = true } },
                    onOpenSettings = { s -> nav.navigate(SettingsSectionRoute(s)) }, onPreview = { nav.navigate(ProfilePreviewRoute) { launchSingleTop = true } })
            }
            page<ProfilePreviewRoute> { com.porch.app.ui.profile.ProfilePreviewScreen(back) }
            page<SavedPostsRoute> { SavedPostsScreen(back, profile, post) }
            page<TagRoute> { com.porch.app.ui.home.TagScreen(it.toRoute<TagRoute>().tag, back, profile, post) }
            page<PostRoute> { PostScreen(it.toRoute<PostRoute>().id, back, profile, post) }
            page<ChatRoute> { ChatScreen(it.toRoute<ChatRoute>().chatId, back, profile, onOpenPost = post, onOpenSettings = { s -> nav.navigate(SettingsSectionRoute(s)) }, onOpenChat = { id -> nav.navigate(ChatRoute(id)) }) }
            page<GroupRoute> { GroupScreen(it.toRoute<GroupRoute>().slug, back, profile, post, onCompose = { id -> write(ComposeRoute(id)) }) }
            page<ComposeRoute> { val r = it.toRoute<ComposeRoute>(); ComposeScreen(r.communityId, onDone = back, quoteOf = r.quoteOf, photosFirst = r.photos) }
            page<NewChatRoute> {
                NewChatScreen(back, onOpened = { id -> nav.navigate(ChatRoute(id)) { popUpTo<NewChatRoute> { inclusive = true } } })
            }
            page<NotificationsRoute> {
                NotificationsScreen(back, profile, post, chat, onOpenFriends = { goTab(FriendsRoute) },
                    onOpenSettings = { nav.navigate(SettingsSectionRoute("notifications")) },
                    onOpenVerification = { nav.navigate(SettingsSectionRoute("verification")) }, onOpenCoins = { nav.navigate(MiniAppRoute("coins")) })
            }
            page<EditProfileRoute> { EditProfileScreen(back, atAbout = it.toRoute<EditProfileRoute>().about, onOpenShop = { nav.navigate(MiniAppRoute("shop")) { launchSingleTop = true } }) }
            page<GroupsRoute> { GroupsScreen(back, group, onCreate = { nav.navigate(CreateGroupRoute) }) }
            page<CreateGroupRoute> {
                CreateGroupScreen(back, onCreated = { slug -> nav.navigate(GroupRoute(slug)) { popUpTo<CreateGroupRoute> { inclusive = true } } })
            }
            page<SettingsRoute> { SettingsScreen(back, onOpen = { s -> nav.navigate(SettingsSectionRoute(s)) }) }
            page<SettingsSectionRoute> {
                SettingsSectionScreen(it.toRoute<SettingsSectionRoute>().section, back, onEditProfile = { nav.navigate(EditProfileRoute()) { launchSingleTop = true } }, onOpenProfile = profile)
            }
        }
    }

    com.porch.app.ui.apps.browser.BrowserBubble { nav.navigate(MiniAppRoute("browser")) { launchSingleTop = true } }
    com.porch.app.ui.apps.GameSearchBubble { nav.navigate(GameRoute(it)) }
    update?.let { u -> UpdateDialog(u, onDismiss = { skipped = u.versionCode; update = null }) }
    if (askNotifications) com.porch.app.ui.components.SetupSheet(onDismiss = {
        askNotifications = false
        scope.launch { PorchApp.settings.setAskedNotifications() }
    })
}

/** A main tab's page: leaves room for the tab bar, which the page's own bars then don't add again. */
@Composable
private fun TabPage(bottom: Dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(bottom = bottom).consumeWindowInsets(WindowInsets.navigationBars)) { content() }
}

/** A screen in the app: drawn on a solid background, so screens sliding over each other never show through. */
private inline fun <reified T : Any> NavGraphBuilder.page(
    noinline content: @Composable androidx.compose.animation.AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable<T> { entry ->
        val anim = this
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { anim.content(entry) }
    }
}

/** Going back out of a conversation: the page underneath shows at once. */
internal fun androidx.compose.animation.AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.leavesChat() =
    initialState.destination.hasRoute(ChatRoute::class)
