package com.porch.app.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Followed
import com.porch.app.data.Me
import com.porch.app.data.Repo
import com.porch.app.data.Suggestion
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.data.parseInstant
import com.porch.app.notify.Notifier
import com.porch.app.notify.PushTokens
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.MessagesHere
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.Setup
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.people.suggestionReason
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * Somebody's first minutes in Porch: a picture, a few people, and notifications, one thing at a time and each can be
 * skipped. Of the people who followed nobody on their first day few came back (Dec 2026); of those who followed three, most.
 * Everything else that asks for something (gender, battery, chat heads) waits until later.
 */
internal object Welcome {
    enum class Step { Picture, People, Notify }
    private const val DAY = 24 * 3600_000L

    /** Made in the last [days] days, and the only profile here: somebody's second profile isn't a new person. */
    fun isNew(me: Me?, days: Int = 3, now: Long = System.currentTimeMillis()): Boolean {
        val p = me?.active ?: return false
        if (p.isPage || p.isBot || me.profiles.count { !it.isPage && !it.isBot } != 1) return false
        val made = p.createdAt?.let { parseInstant(it) }?.toEpochMilli() ?: return false
        return kotlin.math.abs(now - made) < days * DAY   // a phone's clock can be wrong in both directions
    }

    /** What to show: nothing at all when a picture is there and people are followed (done on the website, or another phone). */
    fun steps(picture: Boolean, following: Long, notifies: Boolean): List<Step> = buildList {
        if (!picture) add(Step.Picture)
        if (following < 3) add(Step.People)
        if (isNotEmpty() && !notifies) add(Step.Notify)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("welcome", Context.MODE_PRIVATE)
    fun done(context: Context, id: String) = prefs(context).getBoolean(id, false)
    fun finish(context: Context, id: String) = prefs(context).edit().putBoolean(id, true).apply()
    fun saidHello(context: Context, id: String) = prefs(context).getBoolean("hello-$id", false)
    fun noHello(context: Context, id: String) = prefs(context).edit().putBoolean("hello-$id", true).apply()
}

/** Stands in the app's place for somebody new, until it is done or skipped: the app is built only then. */
@Composable
internal fun WelcomeFirst(app: @Composable () -> Unit) {
    val context = LocalContext.current
    val me = AppState.me
    var closed by remember { mutableStateOf(me == null || ViewAs.on || !Welcome.isNew(me) || Welcome.done(context, me.id)) }
    if (closed || me == null) { app(); return }
    var steps by rememberSaveable { mutableStateOf<ArrayList<Welcome.Step>?>(null) }
    fun close() { Welcome.finish(context, me.id); closed = true }
    LaunchedEffect(Unit) {
        if (steps != null) return@LaunchedEffect
        val following = attempt { Repo.followCounts(me.id) }.getOrNull()?.following ?: 0
        val list = Welcome.steps(me.active.avatarUrl != null, following, Notifier.canNotify(context))
        if (list.isEmpty()) close() else steps = ArrayList(list)
    }
    Box(Modifier.fillMaxSize()) { steps?.let { WelcomeSteps(me, it, ::close) } ?: Loading(); MessagesHere() }
}

@Composable
private fun WelcomeSteps(me: Me, steps: List<Welcome.Step>, onDone: () -> Unit) {
    var at by rememberSaveable { mutableIntStateOf(0) }
    fun next() { if (at >= steps.lastIndex) onDone() else at++ }
    BackHandler { if (at > 0) at-- else onDone() }
    when (steps[at]) {
        Welcome.Step.Picture -> {
            val face = rememberFacePick(me)
            PictureStep(me.active.displayName, me.active.avatarUrl, face.busy, at, steps.size, face.choose, ::next)
        }
        Welcome.Step.People -> PeopleStep(me, at, steps.size, ::next)
        Welcome.Step.Notify -> NotifyStep(at, steps.size, ::next)
    }
}

/** One step: what it is about, the thing itself, and one button that always stands in the same place. */
@Composable
internal fun WelcomePage(at: Int, of: Int, title: String, text: String, button: String, onButton: () -> Unit, onSkip: (() -> Unit)?, busy: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = Space.xl)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (of > 1) repeat(of) { n ->
                Box(Modifier.padding(end = 6.dp).size(width = if (n == at) 22.dp else 7.dp, height = 7.dp).clip(CircleShape)
                    .background(if (n == at) com.porch.app.ui.theme.PorchOrange else MaterialTheme.colorScheme.outlineVariant))
            }
            Spacer(Modifier.weight(1f))
            if (onSkip != null) TextButton(onClick = onSkip) { Text("Skip", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(title, Modifier.padding(top = Space.md), style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onBackground)
        Text(text, Modifier.padding(top = Space.xs, bottom = Space.lg), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).fillMaxWidth(), content = content)
        BusyButton(button, busy, onButton, Modifier.fillMaxWidth().padding(vertical = Space.md))
    }
}

@Composable
internal fun PictureStep(name: String, picture: String?, busy: Boolean, at: Int, of: Int, onChoose: () -> Unit, onNext: () -> Unit) {
    val there = picture != null
    WelcomePage(at, of, "Welcome, ${name.trim().substringBefore(' ')}", "Porch is where your friends are, with the small things of every day beside them. First, a picture, so people know it's you.",
        if (there) "Continue" else "Choose a picture", if (there) onNext else onChoose, if (there) null else onNext, busy) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.clip(CircleShape).clickable(enabled = !busy, onClickLabel = "Choose a picture", onClick = onChoose)) { Avatar(picture, name, 148.dp) }
            if (there) TextButton(onClick = onChoose, enabled = !busy, modifier = Modifier.padding(top = Space.sm)) { Text("Choose another") }
        }
    }
}

@Composable
private fun PeopleStep(me: Me, at: Int, of: Int, onNext: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<Suggestion>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Suggestion>?>(null) }
    val sent = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(failed) { if (!failed) attempt { Repo.peopleToStart() }.onSuccess { people = it }.onFailure { failed = true } }
    LaunchedEffect(typed) {
        val q = typed.trim()
        if (q.length < 2) { found = null; return@LaunchedEffect }
        delay(350)
        attempt { Repo.search(q, "people") }.onSuccess { r ->
            found = r.filter { it.id != me.id && !it.isBot }.map { Suggestion(it.id, it.subtitle.orEmpty().removePrefix("@"), it.title, it.imageUrl, it.verified) }
        }
    }
    PeopleStepBody(at, of, if (found != null) found else people, failed, typed, { typed = it }, searching = found != null,
        sent + (found ?: people).orEmpty().mapNotNull { s -> Followed.of(s.id)?.let { s.id to it } },
        onFollow = { s ->
            if (sent[s.id] == null) {
                sent[s.id] = "busy"
                scope.launch { attempt { Repo.sendFriendRequest(s.id) }.onSuccess { sent[s.id] = it }.onFailure { sent.remove(s.id); AppState.toast(Errors.message(it)) } }
            }
        }, onRetry = { failed = false }, onInvite = { invite(context, me.active.username) }, onNext = onNext)
}

private fun invite(context: Context, username: String) {
    val text = "I'm on Porch. Come find me: ${BuildConfig.SITE_URL.trimEnd('/')}/@$username"
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Invite a friend")) }
}

@Composable
internal fun PeopleStepBody(
    at: Int, of: Int, people: List<Suggestion>?, failed: Boolean, typed: String, onType: (String) -> Unit, searching: Boolean, sent: Map<String, String>,
    onFollow: (Suggestion) -> Unit, onRetry: () -> Unit, onInvite: () -> Unit, onNext: () -> Unit,
) {
    val followed = sent.count { it.value != "busy" }
    WelcomePage(at, of, "Find your people", "Follow a few, and Home fills with what they share.", "Continue", onNext, if (followed == 0) onNext else null) {
        OutlinedTextField(typed, onType, Modifier.fillMaxWidth(), placeholder = { Text("Search for someone you know") }, singleLine = true,
            leadingIcon = { Icon(PorchIcons.Search, null) }, shape = RoundedCornerShape(14.dp),
            trailingIcon = if (typed.isEmpty()) null else { { IconButton(onClick = { onType("") }) { Icon(PorchIcons.Close, "Clear") } } })
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = Space.sm)) {
            when {
                searching && people?.isEmpty() == true -> item { Text("Nobody found with that name.", Modifier.padding(vertical = Space.md), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                people == null && failed -> item { TextButton(onClick = onRetry) { Text("Couldn't load people. Try again") } }
                people == null -> item { Box(Modifier.fillMaxWidth().height(160.dp)) { Loading() } }
            }
            if (!searching && !people.isNullOrEmpty()) item { Text("People on Porch", Modifier.padding(top = Space.sm, bottom = Space.xs), style = MaterialTheme.typography.titleSmall) }
            items(people.orEmpty(), key = { it.id }) { s -> PersonToFollow(s, sent[s.id]) { onFollow(s) } }
            if (!searching) item {
                Row(Modifier.fillMaxWidth().clickable(onClick = onInvite).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundSign(PorchIcons.Share, 46.dp)
                    Column(Modifier.padding(start = Space.md)) {
                        Text("Invite a friend", style = MaterialTheme.typography.titleSmall)
                        Text("Send them your link", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundSign(icon: ImageVector, size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
    Icon(icon, null, Modifier.size(size * 0.46f), tint = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun PersonToFollow(s: Suggestion, now: String?, onFollow: () -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Avatar(s.avatarUrl, s.displayName, 46.dp, id = s.id)
    Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
        NameLine(s.displayName, s.verified, false, style = MaterialTheme.typography.titleSmall, of = s.id)
        Text(suggestionReason(s) ?: "@${s.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (now != null && now != "busy") ProfileButton(if (now == "requested") "Requested" else "Following", {}, enabled = false)
    else ProfileButton(if (s.reason == "follows_you") "Follow back" else "Follow", onFollow, primary = true, enabled = now == null)
}

@Composable
private fun NotifyStep(at: Int, of: Int, onNext: () -> Unit) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { PushTokens.register(context); onNext() }
    NotifyStepBody(at, of, { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else { Setup.openNotificationSettings(context); onNext() } }, onNext)
}

@Composable
internal fun NotifyStepBody(at: Int, of: Int, onTurnOn: () -> Unit, onNext: () -> Unit) =
    WelcomePage(at, of, "Know when friends write", "Messages, calls, and when somebody answers you. You choose which in Settings.", "Turn on notifications", onTurnOn, onNext) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { RoundSign(PorchIcons.BellRing, 120.dp) }
    }

/** Home, the first days: one small thing to do, until the first post. */
@Composable
internal fun SayHello(onCompose: () -> Unit) {
    val context = LocalContext.current
    val me = AppState.me ?: return
    if (ViewAs.on || !Welcome.isNew(me)) return
    val version by AppState.homeFeedVersion.collectAsState()
    var show by remember(me.id) { mutableStateOf(false) }
    LaunchedEffect(me.id, version) {
        show = !Welcome.saidHello(context, me.id) && attempt { Repo.profilePosts(me.id) }.getOrNull()?.isEmpty() == true
    }
    if (show) SayHelloCard(onCompose) { Welcome.noHello(context, me.id); show = false }
}

@Composable
internal fun SayHelloCard(onCompose: () -> Unit, onClose: () -> Unit) = Surface(
    onClick = onCompose, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm),
) {
    Row(Modifier.padding(start = Space.lg, top = Space.sm, bottom = Space.sm, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text("👋", style = MaterialTheme.typography.headlineMedium)
        Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
            Text("Say hello", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            Text("One line about you is enough.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Not now", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

internal class FacePick(val busy: Boolean, val choose: () -> Unit)

/** Choosing your profile picture: pick, place it in the circle (moving ones stay as they are), save. */
@Composable
internal fun rememberFacePick(me: Me): FacePick {
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var cropping by remember { mutableStateOf<Uri?>(null) }
    fun upload(uri: Uri) {
        busy = true
        scope.launch {
            attempt {
                val (bytes, gif) = withContext(Dispatchers.IO) { readPhoto(context, uri, 512) }
                val url = Repo.uploadPhoto(me.id, bytes, gif)
                Repo.updateProfile(me.id, buildJsonObject { put("avatar_url", JsonPrimitive(url)) })
            }.onSuccess { AppState.toast("Looking good! Your picture is saved."); AppState.reload() }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (com.porch.app.ui.components.isGif(context, uri)) upload(uri) else cropping = uri
    }
    cropping?.let { u -> com.porch.app.ui.components.PhotoCropDialog(u, onDone = { cropping = null; upload(it) }, onCancel = { cropping = null }) }
    return FacePick(busy) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
