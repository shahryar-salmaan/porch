package com.porch.app.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Personality
import com.porch.app.data.ProfileDetails
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.Emoji
import com.porch.app.ui.components.HideChatHeads
import com.porch.app.ui.components.MessagesHere
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Personality.Type.ink get() = Color(android.graphics.Color.parseColor(color))

/** The coloured line in someone's About: tap it to read what the type is like. On your own, an empty place offers the test. */
@Composable
internal fun PersonalityLine(x: ProfileDetails, name: String, mine: Boolean) {
    val all = Personality.get(LocalContext.current)
    val result = remember(x.personality) { all.read(x.personality) }
    if (result == null && !mine) return
    var open by rememberSaveable(x.profileId) { mutableStateOf(false) }
    var testing by rememberSaveable(x.profileId) { mutableStateOf(false) }
    val tint = result?.type?.ink ?: Color(0xFFE2683A)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.16f))
        // nothing can be pressed in "View as"
        .then(if (com.porch.app.ui.components.LocalAsOthersSee.current) Modifier else Modifier.clickable { if (result == null) testing = true else open = true })
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Emoji(result?.type?.emoji ?: "🧩", 34.dp)
        Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
            Text(result?.type?.name ?: "Take the personality test", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(result?.let { "${it.letters} · ${it.type.line}" } ?: "${all.questions.size} short questions, about 4 minutes",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(PorchIcons.Right, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open && result != null) PorchSheet(if (mine) "Your personality" else if (name.isBlank()) "Personality" else "$name's personality", onDismiss = { open = false }) { close ->
        Column(Modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            TypePage(result)
            if (mine) MyResult(x) { close {} }
            DialogConfirm(onClick = { close { testing = true } }, modifier = Modifier.fillMaxWidth()) { Text(if (mine) "Take the test again" else "Take the test yourself") }
        }
    }
    if (testing) PersonalityTest(all) { testing = false }
}

/** On your own result: who sees it, and taking it away. */
@Composable
private fun MyResult(x: ProfileDetails, onGone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var who by remember(x.personalityFor) { mutableStateOf(x.personalityFor ?: "friends") }
    var sure by remember { mutableStateOf(false) }
    AudiencePick(who) { to ->
        val before = who
        who = to
        scope.launch { attempt { Repo.savePersonality(x.personality, to) }.onSuccess { AppState.bump() }.onFailure { who = before; AppState.toast(Errors.message(it)) } }
    }
    TextButton(onClick = { sure = true }, modifier = Modifier.fillMaxWidth()) { Text("Remove from my profile", color = MaterialTheme.colorScheme.error) }
    if (sure) ConfirmDialog("Remove your result?", "You can take the test again any time.", "Remove", onConfirm = {
        sure = false
        scope.launch { attempt { Repo.savePersonality("", who) }.onSuccess { onGone(); AppState.bump(); AppState.toast("Removed") }.onFailure { AppState.toast(Errors.message(it)) } }
    }, onDismiss = { sure = false })
}

@Composable
private fun AudiencePick(now: String, onPick: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
    Text("Who can see this", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        AUDIENCES.forEach { (key, name) ->
            val on = key == now
            val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
            Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
                .selectable(on, role = Role.RadioButton) { onPick(key) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(audienceIcon(key), null, Modifier.size(16.dp), tint = ink)
                Text(name, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TypePage(r: Personality.Result) {
    val ink = r.type.ink
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(ink.copy(alpha = 0.18f)).padding(vertical = 24.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Emoji(r.type.emoji, 76.dp)
            Text(r.type.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(r.letters, Modifier.background(ink, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp), color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, style = MaterialTheme.typography.labelLarge)
            Text(r.type.line, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        Text(r.type.about, style = MaterialTheme.typography.bodyLarge)
        r.leans.forEach { l ->
            Column(Modifier.clearAndSetSemantics { contentDescription = "${l.percent}% ${l.says}" }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    @Composable fun side(s: String, on: Boolean, align: TextAlign) = Text(s, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, textAlign = align,
                        color = if (on) MaterialTheme.colorScheme.onSurface else quiet, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    side(l.a, l.first, TextAlign.Start)
                    Text("${l.percent}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    side(l.b, !l.first, TextAlign.End)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().height(8.dp).background(ink.copy(alpha = 0.25f), CircleShape))
                    Box(Modifier.offset(x = (maxWidth - 14.dp) * ((if (l.first) 100 - l.percent else l.percent) / 100f)).size(14.dp).background(ink, CircleShape))
                }
            }
        }
        Head("What you're good at")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            r.type.good.forEach { Text(it, Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelLarge) }
        }
        Head("What to watch"); Text(r.type.careful, style = MaterialTheme.typography.bodyMedium)
        Head("As a friend"); Text(r.type.friend, style = MaterialTheme.typography.bodyMedium)
        Text("This is for fun. People are more than four letters.", style = MaterialTheme.typography.bodySmall, color = quiet)
    }
}

@Composable private fun Head(s: String) = Text(s, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

@Composable
internal fun PersonalityTest(all: Personality, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MessagesHere()
        HideChatHeads()
        val scope = rememberCoroutineScope()
        var given by rememberSaveable { mutableStateOf(listOf<Int>()) }
        var at by rememberSaveable { mutableIntStateOf(-1) }   // -1: the start; past the last one: the result
        var who by rememberSaveable { mutableStateOf("friends") }
        var busy by remember { mutableStateOf(false) }
        var going by remember { mutableStateOf<Job?>(null) }
        var leaving by remember { mutableStateOf(false) }
        val back = { going?.cancel(); at-- }
        val leave = { if (given.isEmpty()) onClose() else leaving = true }
        BackHandler { if (at >= 0) back() else leave() }
        TestStage(all, given, at, who, busy, onBack = { back() }, onClose = leave, onStart = { at = 0 }, onWho = { who = it },
            onAnswer = { v ->
                val here = at
                given = given.toMutableList().apply { if (here < size) set(here, v) else add(v) }
                going?.cancel()
                going = scope.launch { delay(220); at = here + 1 }   // a moment to see what you picked
            },
            onDont = onClose,
            onSave = { result ->
                busy = true
                scope.launch {
                    attempt { Repo.savePersonality(result, who) }.onSuccess { AppState.bump(); AppState.toast("Your result is saved"); onClose() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            })
        if (leaving) ConfirmDialog("Stop the test?", "Your answers so far are not kept.", "Stop", onConfirm = onClose, onDismiss = { leaving = false })
    }
}

/** What the test shows, one thing at a time. */
@Composable
internal fun TestStage(
    all: Personality, given: List<Int>, at: Int, who: String, busy: Boolean, onBack: () -> Unit, onClose: () -> Unit, onStart: () -> Unit,
    onWho: (String) -> Unit, onAnswer: (Int) -> Unit, onDont: () -> Unit, onSave: (String) -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                if (at >= 0) IconButton(onClick = onBack) { Icon(PorchIcons.Back, "The one before") } else Box(Modifier.size(48.dp))
                Box(Modifier.weight(1f).padding(horizontal = Space.sm)) {
                    if (at in all.questions.indices) {
                        val far by animateFloatAsState(at / all.questions.size.toFloat(), label = "far")
                        Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
                            Box(Modifier.fillMaxWidth(far).fillMaxHeight().background(MaterialTheme.colorScheme.primary, CircleShape))
                        }
                    }
                }
                IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close") }
            }
            AnimatedContent(at, Modifier.weight(1f).widthIn(max = 560.dp), label = "question", transitionSpec = {
                val on = if (targetState > initialState) 1 else -1
                (slideInHorizontally { it / 4 * on } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * on } + fadeOut())
            }) { i ->
                when {
                    i < 0 -> Start(all, onStart)
                    i in all.questions.indices -> Ask(all, i, given.getOrNull(i)) { if (i == at) onAnswer(it) }
                    else -> {
                        val code = all.resultOf(given)
                        val result = all.read(code)
                        if (code != null && result != null) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.lg)) {
                            TypePage(result)
                            AudiencePick(who, onWho)
                            Column {
                                DialogConfirm(onClick = { onSave(code) }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text(if (who == "only_me") "Keep it for myself" else "Show it on my profile") }
                                TextButton(onClick = onDont, modifier = Modifier.fillMaxWidth()) { Text("Don't save it") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Start(all: Personality, onStart: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl), horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Space.lg, Alignment.CenterVertically),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { listOf("🌙", "🧭", "🧩", "🎨", "⚓").forEach { Emoji(it, 44.dp) } }
    Text("What are you like?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text("${all.questions.size} short sentences. Say how much each one is like you. There are no wrong answers.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    DialogConfirm(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Start") }
    Text("Your answers stay on this phone. Only the result is saved, and you choose who sees it.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Ask(all: Personality, i: Int, picked: Int?, onAnswer: (Int) -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl), horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
) {
    Text("${i + 1} of ${all.questions.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // the same room for every sentence, so the answers stay under the thumb
    Box(Modifier.fillMaxWidth().heightIn(min = 150.dp), contentAlignment = Alignment.Center) {
        Text(all.questions[i].text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
    all.answers.indices.reversed().forEach { v ->
        val on = picked == v
        Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(18.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHigh)
            .selectable(on, role = Role.RadioButton) { onAnswer(v) }, contentAlignment = Alignment.Center) {
            Text(all.answers[v], style = MaterialTheme.typography.titleMedium, color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
        }
    }
}
