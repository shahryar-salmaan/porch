package com.porch.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.ChatSummary
import com.porch.app.data.MiniApps
import com.porch.app.data.OfflineStore
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.apps.AppIcon
import com.porch.app.ui.apps.MiniApp
import com.porch.app.ui.apps.MiniStart
import com.porch.app.ui.apps.PrayerTimes
import com.porch.app.ui.apps.QuickAdd
import com.porch.app.ui.apps.due
import com.porch.app.ui.apps.on
import com.porch.app.ui.apps.parseTime
import com.porch.app.ui.apps.untilText
import com.porch.app.ui.chats.ChatCache
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.CountBadge
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ToggleRow
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The first tab: your own Home, and the feeds beside it, one tap away. */
@Composable
fun HomeTab(
    onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onCompose: () -> Unit, onFindPeople: () -> Unit, here: Boolean,
    onChat: (String) -> Unit, onChats: () -> Unit, onApp: (MiniApp) -> Unit, topBarActions: @Composable () -> Unit,
) {
    // The owner's view starts at the feed: Home would count someone's tasks before opening them is logged.
    val hasHome = !ViewAs.on
    var at by rememberSaveable { mutableIntStateOf(0) }   // 0 is Home, then the feeds
    var feed by rememberSaveable { mutableIntStateOf(0) }
    val places = rememberSaveableStateHolder()   // each keeps its place in the list
    if (hasHome && at == 0) places.SaveableStateProvider("home") {
        MyHome(here, onOpenProfile, onChat, onChats, onApp, onCompose, onFeed = { feed = it; at = 1 }, topBarActions)
    } else places.SaveableStateProvider("feed") {
        FeedScreen(onOpenProfile, onOpenPost, onCompose, onFindPeople, here, feed, { feed = it }, if (hasHome) ({ at = 0 }) else null, topBarActions)
    }
}

/** Home, For You, Following, Friends. [feed] is -1 on Home itself. */
@Composable
internal fun HomePills(feed: Int, onHome: (() -> Unit)?, onFeed: (Int) -> Unit) {
    val first = if (onHome == null) 0 else 1
    PillTabs(listOf("Home").take(first) + tabs.map { it.second }, feed + first, { i -> if (i < first) onHome?.invoke() else onFeed(i - first) })
}

/** What can stand on Home. Everyone picks their own; kept on the phone, per profile. */
internal enum class HomePart(val label: String, val text: String) {
    Stories("Stories", "What your friends share for a day"), Chats("Chats", "New messages, without their words"),
    Today("Today", "How many tasks, events and bills"), Prayer("Prayer times", "The next one"), Add("Quick add", "A note, task, event or money"),
}
private fun homePrefs(context: android.content.Context) = context.getSharedPreferences("home", android.content.Context.MODE_PRIVATE)

@Composable
private fun MyHome(here: Boolean, onOpenProfile: (String) -> Unit, onChat: (String) -> Unit, onChats: () -> Unit, onApp: (MiniApp) -> Unit, onCompose: () -> Unit, onFeed: (Int) -> Unit, topBarActions: @Composable () -> Unit) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    var off by remember(me.id) { mutableStateOf(homePrefs(context).getStringSet(me.id, null).orEmpty().toSet()) }
    var choosing by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    // The same list the Chats tab shows, fetched once for both.
    var chats by remember(me.id) { mutableStateOf(ChatCache.list.takeIf { ChatCache.listOf == me.id } ?: OfflineStore.load(context, me.id, "chats", ListSerializer(ChatSummary.serializer()))) }
    val version by AppState.chatVersion.collectAsStateWithLifecycle()
    suspend fun loadChats() { attempt { AppState.chatList() }.onSuccess { chats = ChatCache.withReadHere(it) } }
    LaunchedEffect(version, me.id) { loadChats() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { chats = chats?.let(ChatCache::withReadHere) }   // back from a chat: read at once

    LaunchedEffect(me.id) { MiniApps.tasks.open(me.id); MiniApps.events.open(me.id); MiniApps.plans.open(me.id) }
    val tasks by MiniApps.tasks.rows.collectAsState()
    val events by MiniApps.events.rows.collectAsState()
    val plans by MiniApps.plans.rows.collectAsState()
    val trip by com.porch.app.notify.TripAlarm.now.collectAsState()
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { now = LocalDateTime.now(); delay(60_000L - System.currentTimeMillis() % 60_000L) } } }

    val date = now.toLocalDate()
    val today = remember(tasks, events, plans, now) {
        val due = tasks.filter { !it.done && it.dueOn != null && it.dueOn <= date.toString() }
        homeToday(due.size, due.count { it.dueOn!! < date.toString() }, events.filter { it.on(date) }.map { parseTime(it.startTime) }, now.toLocalTime(),
            plans.count { p -> p.kind == "bill" && p.flow == "expense" && !p.done && !p.auto && p.due()?.let { it <= date } == true })
    }
    val prayer = if (HomePart.Prayer.name in off) null else remember(now) {
        val (name, at) = PrayerTimes.next(PorchApp.instance)
        name + " " + untilText(now.atZone(ZoneId.systemDefault()).withZoneSameInstant(PrayerTimes.zoneOf(PrayerTimes.city(PorchApp.instance))).toLocalDateTime(), at)
    }

    val atTop by remember { derivedStateOf { scroll.value == 0 } }
    fun up() { scope.launch { scroll.animateScrollTo(0) } }
    HomeBack(here, atTop, ::up)
    LaunchedEffect(Unit) { com.porch.app.ui.TabReselect.events.collect { if (it == com.porch.app.ui.HomeRoute) up() } }

    Scaffold(
        topBar = { PorchTopBar(title = { Wordmark() }, actions = { topBarActions() }) },
        floatingActionButton = {
            androidx.compose.material3.ExtendedFloatingActionButton(onClick = onCompose, containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(20.dp), icon = { Icon(PorchIcons.Edit, null) }, text = { Text("Post") }, expanded = atTop)
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            HomePills(-1, {}, onFeed)
            PullToRefreshBox(refreshing, {
                refreshing = true
                scope.launch {
                    AppState.bumpChats()
                    launch { StoryTray.load(me.id, evenIfFresh = true) }
                    MiniApps.tasks.open(me.id, 0); MiniApps.events.open(me.id, 0); MiniApps.plans.open(me.id, 0)
                    loadChats(); refreshing = false
                }
            }, Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 96.dp)) {
                    com.porch.app.ui.components.SuspendedNotice()
                    AnnouncementBanner()
                    HomeHello(me.active.displayName, now) { choosing = true }
                    AddPhotoCard()
                    com.porch.app.ui.settings.GenderQuestion()
                    if (HomePart.Stories.name !in off) StoriesRow(onOpenProfile)
                    com.porch.app.ui.components.PostOnItsWay()
                    BirthdaysCard(onOpenProfile)
                    HomeBody(
                        if (HomePart.Chats.name in off) null else chats?.let { homeChats(it, Instant.now()) },
                        if (HomePart.Today.name in off) null else today, prayer, tripOn = trip?.test == false, add = HomePart.Add.name !in off,
                        onChat, onChats, onApp, onAdd = { MiniStart.app = it; onApp(it) }, onFeed = { onFeed(0) },
                    )
                }
            }
        }
    }
    if (choosing) PorchSheet("Your Home", note = "Pick what you want to see here.", onDismiss = { choosing = false }) { _ ->
        HomePart.entries.forEach { p ->
            ToggleRow(p.label, p.name !in off, p.text) { on ->
                off = if (on) off - p.name else off + p.name
                homePrefs(context).edit().putStringSet(me.id, off).apply()
            }
        }
    }
}

@Composable
internal fun HomeHello(name: String, now: LocalDateTime, onChoose: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.xs, top = Space.sm, bottom = Space.sm), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text("${greeting(now.hour)}, ${callName(name)}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    IconButton(onClick = onChoose) { Icon(PorchIcons.Settings, "Choose what's on Home", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

private val CardShape = RoundedCornerShape(22.dp)

/** Chats, the day and the way to the feed. What is null isn't shown. */
@Composable
internal fun HomeBody(chats: HomeChats?, today: List<Pair<MiniApp, String>>?, prayer: String?, tripOn: Boolean, add: Boolean, onChat: (String) -> Unit, onChats: () -> Unit, onApp: (MiniApp) -> Unit, onAdd: (MiniApp) -> Unit, onFeed: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (chats != null) Card("Chats", onChats) {
            chats.news.forEach { c ->
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open chat") { onChat(c.id) }.heightIn(min = 56.dp).padding(horizontal = Space.lg, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.picture, c.title, 42.dp, id = c.otherId)
                    // who, never what: the words wait in the chat
                    Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
                        Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (c.unread == 1L) "New message" else "${c.unread} new messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    CountBadge(c.unread.toInt())
                }
            }
            if (chats.more > 0) Quiet("${chats.more} more with something new", onChats)
            if (chats.news.isEmpty()) {
                Quiet(if (chats.recent.isEmpty()) "Say hello to someone" else "No new messages", onChats)
                if (chats.recent.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm).padding(bottom = 6.dp)) {
                    chats.recent.forEach { c ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Open chat") { onChat(c.id) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(c.picture, c.title, 48.dp, id = c.otherId)
                            Text(callName(c.title), Modifier.padding(top = 5.dp, start = 3.dp, end = 3.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(5 - chats.recent.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        if (today != null || prayer != null || tripOn) Card("Today", { onApp(MiniApp.Calendar) }) {
            if (tripOn) Line(MiniApp.Trip, "Trip alarm is on", onApp)
            if (prayer != null) Line(MiniApp.Prayer, prayer, onApp)
            today?.forEach { (app, text) -> Line(app, text, onApp) }
            if (today != null && today.isEmpty()) Quiet("Nothing planned today") { onApp(MiniApp.Tasks) }
        }
        if (add) QuickAdd(onAdd)
        Row(Modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onFeed).padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("See what people are posting", fontWeight = FontWeight.SemiBold)
                Text("Your feed, always one tap away", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(PorchIcons.Right, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Card(title: String, onOpen: () -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(bottom = 6.dp)) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open", onClick = onOpen).padding(start = Space.lg, end = Space.md, top = Space.md, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    content()
}

@Composable
private fun Line(app: MiniApp, text: String, onApp: (MiniApp) -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${app.label}") { onApp(app) }.heightIn(min = 48.dp).padding(horizontal = Space.lg, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    AppIcon(app, 30)
    Text(text, Modifier.padding(start = Space.md), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Quiet(text: String, onClick: () -> Unit) = Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
