package com.porch.app.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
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
object PendingLink { val uri = MutableStateFlow<Uri?>(null) }

private data class Tab(val route: Any, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(SearchRoute, "Search", Icons.Outlined.Search, Icons.Filled.Search),
    Tab(FriendsRoute, "Friends", Icons.Outlined.Group, Icons.Filled.Group),
    Tab(ChatsRoute, "Chats", Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    Tab(MeRoute, "Profile", Icons.Outlined.Person, Icons.Filled.Person),
)

/** Decides what to show: sign in, a loading screen, or the app. */
@Composable
fun PorchRoot() {
    val status by AppState.status.collectAsState()
    val recovering by AppState.passwordRecovery.collectAsState()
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
            is AppStatus.SignedIn -> MainScreen()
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
    val snackbar = remember { SnackbarHostState() }
    val entry by nav.currentBackStackEntryAsState()
    val dest = entry?.destination
    val onTab = tabs.any { t -> dest?.hasRoute(t.route::class) == true }
    val unreadChats by AppState.unreadChats.collectAsState()
    val requests by AppState.incomingRequests.collectAsState()
    val unreadNotes by AppState.unreadNotifications.collectAsState()
    val link by PendingLink.uri.collectAsState()
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var askNotifications by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { AppState.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { AppState.quoteRequests.collect { nav.navigate(ComposeRoute(quoteOf = it)) } }
    LaunchedEffect(Unit) { AppState.composeRequests.collect { nav.navigate(ComposeRoute()) } }

    // Push: save this phone's address, and ask for permission once, after sign-in (not at first launch).
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PushTokens.register(context) }
    LaunchedEffect(AppState.me?.accountId) {
        PushTokens.register(context)
        val s = PorchApp.settings.current()
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(context) && !s.askedNotifications && PushTokens.available(context)) askNotifications = true
        // Updates: check at most every 12 hours; quietly skip if the server can't be reached.
        UpdateChecker.schedule(context)
        if (System.currentTimeMillis() - s.lastUpdateCheck > 12 * 3600_000L) update = runCatching { UpdateChecker.check() }.getOrNull()
    }

    // Open links from notifications: porch://u/<username>, p/<post>, c/<chat>, g/<group>, notifications, update.
    LaunchedEffect(link) {
        val uri = link ?: return@LaunchedEffect
        PendingLink.uri.value = null
        val id = uri.pathSegments.firstOrNull()
        when (uri.host) {
            "u" -> id?.let { nav.navigate(ProfileRoute(it)) }
            "p" -> id?.toLongOrNull()?.let { nav.navigate(PostRoute(it)) }
            "c" -> id?.let { nav.navigate(ChatRoute(it)) { launchSingleTop = true } }
            "g" -> id?.let { nav.navigate(GroupRoute(it)) }
            "notifications" -> nav.navigate(NotificationsRoute) { launchSingleTop = true }
            "friends" -> nav.navigate(FriendsRoute) { launchSingleTop = true }
            "update" -> update = runCatching { UpdateChecker.check() }.getOrNull().also { if (it == null) AppState.toast("You have the newest version.") }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AnimatedVisibility(onTab, enter = fadeIn(), exit = fadeOut()) {
                NavigationBar {
                    tabs.forEach { t ->
                        val selected = dest?.hasRoute(t.route::class) == true
                        val badge = when (t.route) { ChatsRoute -> unreadChats; FriendsRoute -> requests; else -> 0 }
                        NavigationBarItem(
                            selected = selected,
                            onClick = { nav.goTab(t.route) },
                            icon = {
                                BadgedBox(badge = { if (badge > 0) Badge { Text(if (badge > 99) "99+" else "$badge") } }) {
                                    Icon(if (selected) t.selectedIcon else t.icon, contentDescription = t.label)
                                }
                            },
                            label = { Text(t.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        val back: () -> Unit = { if (!nav.popBackStack()) nav.goTab(HomeRoute) }
        val profile: (String) -> Unit = { nav.navigate(ProfileRoute(it)) }
        val post: (Long) -> Unit = { nav.navigate(PostRoute(it)) }
        val chat: (String) -> Unit = { nav.navigate(ChatRoute(it)) { launchSingleTop = true } }
        val group: (String) -> Unit = { nav.navigate(GroupRoute(it)) }
        NavHost(
            nav, startDestination = HomeRoute,
            modifier = Modifier.padding(bottom = if (onTab) pad.calculateBottomPadding() else androidx.compose.ui.unit.Dp(0f)),
            enterTransition = { fadeIn() + slideInHorizontally { it / 12 } },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() + slideOutHorizontally { it / 12 } },
        ) {
            composable<HomeRoute> {
                FeedScreen(profile, post, onCompose = { nav.navigate(ComposeRoute()) }, topBarActions = {
                    IconButton(onClick = { nav.navigate(NotificationsRoute) }) {
                        BadgedBox(badge = { if (unreadNotes > 0) Badge { Text(if (unreadNotes > 99) "99+" else "$unreadNotes") } }) {
                            Icon(Icons.Outlined.Notifications, "Notifications")
                        }
                    }
                })
            }
            composable<SearchRoute> { SearchScreen(profile, post, group) }
            composable<FriendsRoute> { FriendsScreen(profile, onFindPeople = { nav.goTab(SearchRoute) }) }
            composable<ChatsRoute> { ChatsScreen(chat, onNewChat = { nav.navigate(NewChatRoute) }) }
            composable<MeRoute> {
                MeScreen(profile, post, onEditProfile = { nav.navigate(EditProfileRoute) },
                    onOpenSettings = { s -> nav.navigate(if (s == null) SettingsRoute else SettingsSectionRoute(s)) },
                    onOpenGroups = { nav.navigate(GroupsRoute) }, onOpenNotifications = { nav.navigate(NotificationsRoute) })
            }
            composable<ProfileRoute> {
                val r = it.toRoute<ProfileRoute>()
                ProfileScreen(r.username, back, profile, post, chat, onEditProfile = { nav.navigate(EditProfileRoute) },
                    onOpenSettings = { s -> nav.navigate(SettingsSectionRoute(s)) })
            }
            composable<PostRoute> { PostScreen(it.toRoute<PostRoute>().id, back, profile) }
            composable<ChatRoute> { ChatScreen(it.toRoute<ChatRoute>().chatId, back, profile) }
            composable<GroupRoute> { GroupScreen(it.toRoute<GroupRoute>().slug, back, profile, post, onCompose = { id -> nav.navigate(ComposeRoute(id)) }) }
            composable<ComposeRoute> { val r = it.toRoute<ComposeRoute>(); ComposeScreen(r.communityId, onDone = back, quoteOf = r.quoteOf) }
            composable<NewChatRoute> {
                NewChatScreen(back, onOpened = { id -> nav.navigate(ChatRoute(id)) { popUpTo<NewChatRoute> { inclusive = true } } })
            }
            composable<NotificationsRoute> {
                NotificationsScreen(back, profile, post, chat, onOpenFriends = { nav.goTab(FriendsRoute) },
                    onOpenSettings = { nav.navigate(SettingsSectionRoute("verification")) })
            }
            composable<EditProfileRoute> { EditProfileScreen(back) }
            composable<GroupsRoute> { GroupsScreen(back, group, onCreate = { nav.navigate(CreateGroupRoute) }) }
            composable<CreateGroupRoute> {
                CreateGroupScreen(back, onCreated = { slug -> nav.navigate(GroupRoute(slug)) { popUpTo<CreateGroupRoute> { inclusive = true } } })
            }
            composable<SettingsRoute> { SettingsScreen(back, onOpen = { s -> nav.navigate(SettingsSectionRoute(s)) }) }
            composable<SettingsSectionRoute> {
                SettingsSectionScreen(it.toRoute<SettingsSectionRoute>().section, back, onEditProfile = { nav.navigate(EditProfileRoute) }, onOpenProfile = profile)
            }
        }
    }

    update?.let { u -> UpdateDialog(u, onDismiss = { update = null }, onDownload = { UpdateChecker.openDownload(context, u); update = null }) }
    if (askNotifications) AlertDialog(
        onDismissRequest = { askNotifications = false; scope.launch { PorchApp.settings.setAskedNotifications() } },
        title = { Text("Turn on notifications?") },
        text = { Text("Porch can tell you about new messages, friend requests and replies. You can choose exactly what in Settings.") },
        confirmButton = {
            Button(onClick = {
                askNotifications = false
                scope.launch { PorchApp.settings.setAskedNotifications() }
                if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text("Turn on") }
        },
        dismissButton = { TextButton(onClick = { askNotifications = false; scope.launch { PorchApp.settings.setAskedNotifications() } }) { Text("Not now") } },
    )
}

/** Switch bottom tabs the usual Android way (each tab keeps its own place). */
private fun NavHostController.goTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
