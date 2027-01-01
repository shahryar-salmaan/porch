package com.porch.app.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.porch.app.data.AppState
import com.porch.app.data.Brain
import com.porch.app.data.Errors
import com.porch.app.data.Feelings
import com.porch.app.data.Personality
import com.porch.app.data.ProfileDetails
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.BadgeArt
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

private val BLUE = Color(0xFF2468C8)
private val ORANGE = Color(0xFFE2683A)
private val Feelings.Part.ink get() = Color(android.graphics.Color.parseColor(color))

/** One coloured line: a result, or a test to take. */
@Composable
internal fun TestLine(picture: @Composable () -> Unit, title: String, text: String, tint: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.16f))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        picture()
        Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(PorchIcons.Right, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One result, opened from its badge or in Edit profile: all of it, on your own who sees it and how you changed, and the test itself. */
@Composable
internal fun TestResultSheet(test: String, x: ProfileDetails, name: String, mine: Boolean, onClose: () -> Unit) {
    var testing by rememberSaveable { mutableStateOf(false) }
    if (testing) { OneTest(test, onClose); return }
    val context = LocalContext.current
    val code = when (test) { "personality" -> x.personality; "brain" -> x.brain; else -> x.feelings }
    val audience = when (test) { "personality" -> x.personalityFor; "brain" -> x.brainFor; else -> x.feelingsFor }
    val what = NAMES.getValue(test)
    PorchSheet(if (mine || name.isBlank()) what else "$name's ${if (test == "feelings") "EQ test" else what.lowercase()}", onDismiss = onClose) { close ->
        Column(Modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            val tint = when (test) {
                "personality" -> Personality.get(context).read(code)?.let { TypePage(it); Color(android.graphics.Color.parseColor(it.type.color)) }
                "brain" -> Brain.get(context).read(code)?.let { BrainPage(it); BLUE }
                else -> Feelings.get(context).read(code)?.let { FeelingsPage(it); it.best.ink }
            }
            if (mine) OverTime(test, tint ?: BLUE)
            if (mine) MyResult(audience, { who, gone -> Repo.saveTest(test, if (gone) "" else code, who) }) { close {} }
            DialogConfirm(onClick = { testing = true }, modifier = Modifier.fillMaxWidth()) { Text(if (mine) "Take the test again" else "Take the test yourself") }
        }
    }
}

@Composable
private fun OneTest(test: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    when (test) {
        "personality" -> PersonalityTest(Personality.get(context), onClose)
        "brain" -> BrainTest(Brain.get(context), onClose)
        "feelings" -> FeelingsTest(Feelings.get(context), onClose)
    }
}

/** The last line under "About you" in Edit profile: the only place the tests are offered (the owner's wish: people take them a few times). */
@Composable
internal fun TestsRow(form: AboutForm) {
    var open by rememberSaveable { mutableStateOf(false) }
    val version by AppState.version.collectAsState()
    val first = remember { version }
    LaunchedEffect(version) { if (version != first) form.load() }   // a result was saved: it also made your About, if there was none
    val x = form.shown ?: ProfileDetails(form.profileId)
    val h = rememberTestHistory()
    val says = listOf("personality" to x.personality, "brain" to x.brain, "feelings" to x.feelings).filter { it.second.isNotEmpty() }.joinToString(" · ") { (t, r) -> h.name(t, r).substringBefore(" · ") }
    com.porch.app.ui.settings.ItemRow("Tests", says.ifEmpty { "Personality, brain and EQ, for fun" }, PorchIcons.Puzzle, onClick = { open = true }, trailing = {
        Icon(if (says.isEmpty()) PorchIcons.Plus else PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
    })
    if (open) PorchSheet("Tests", "Just for fun. Each result is a badge on your profile. Your answers stay on this phone.", onDismiss = { open = false }) { Column(Modifier.padding(horizontal = Space.xl)) { TestsBody(x, rememberTestResults().orEmpty()) } }
}

@Composable
internal fun TestsBody(x: ProfileDetails, before: List<com.porch.app.data.TestResult>) {
    var testing by rememberSaveable { mutableStateOf<String?>(null) }
    var past by rememberSaveable { mutableStateOf<String?>(null) }
    val left = listOfNotNull("personality".takeIf { x.personality.isEmpty() }, "brain".takeIf { x.brain.isEmpty() }, "feelings".takeIf { x.feelings.isEmpty() })
    val h = rememberTestHistory()
    var seeing by rememberSaveable { mutableStateOf<String?>(null) }
    h.badges(x).forEach { b -> TestLine({ BadgeArt(b.icon, 40.dp) }, b.name, NAMES.getValue(b.key.removePrefix("test_")), MaterialTheme.colorScheme.outline) { seeing = b.key.removePrefix("test_") } }
    TestChoices(left) { testing = it }
    // taken off the profile, but not forgotten
    left.forEach { t ->
        val last = before.firstOrNull { it.test == t } ?: return@forEach
        TestLine({ h.badge(t, last.result)?.let { BadgeArt(it.icon, 40.dp) } }, "${NAMES.getValue(t)}: earlier results", "Last on ${testDay(last.takenAt)}, only for you", MaterialTheme.colorScheme.outline) { past = t }
    }
    seeing?.let { t -> TestResultSheet(t, x, "", mine = true) { seeing = null } }
    past?.let { t -> PorchSheet(NAMES.getValue(t), onDismiss = { past = null }) { Column(Modifier.padding(horizontal = Space.xl)) { OverTime(t, BLUE) } } }
    OneTest(testing) { testing = null }
}

private val NAMES = mapOf("personality" to "Personality test", "brain" to "Brain test", "feelings" to "EQ test")

@Composable
internal fun TestChoices(left: List<String>, onTake: (String) -> Unit) {
    if ("personality" in left) TestLine({ Emoji("🧩", 34.dp) }, "Personality test", "32 short sentences, about 4 minutes", ORANGE) { onTake("personality") }
    if ("brain" in left) TestLine({ Emoji("🧠", 34.dp) }, "Brain test", "20 puzzles like in an IQ test, about 10 minutes", BLUE) { onTake("brain") }
    if ("feelings" in left) TestLine({ Emoji("💛", 34.dp) }, "EQ test", "How you handle feelings: 20 questions, about 4 minutes", Color(0xFFB85900)) { onTake("feelings") }
}

@Composable
private fun Hero(badge: String, title: String, ink: Color, under: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(ink.copy(alpha = 0.18f)).padding(vertical = 24.dp, horizontal = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    BadgeArt(badge, 104.dp)
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    under()
}

@Composable
private fun PartBar(name: String, says: String, share: Float, ink: Color) = Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(says, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
    Box(Modifier.fillMaxWidth().height(8.dp).background(ink.copy(alpha = 0.25f), CircleShape)) { Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(ink, CircleShape)) }
}

@Composable private fun Quiet(s: String) = Text(s, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun BrainPage(r: Brain.Result) = Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
    Hero("test_brain_${r.from}", r.name, BLUE) {
        Text("${r.right} of ${r.all} puzzles", Modifier.background(BLUE, CircleShape).padding(horizontal = 12.dp, vertical = 4.dp), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
    }
    r.parts.forEach { PartBar(it.name, "${it.right}/${it.all}", it.right / it.all.toFloat(), BLUE) }
    Quiet("This is for fun and is not an IQ number. Everyone has better and worse days.")
}

@Composable
internal fun FeelingsPage(r: Feelings.Result) = Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
    Hero("test_feelings_${r.best.key}", r.best.title, r.best.ink) { Text(r.best.line, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
    Text(r.best.about, style = MaterialTheme.typography.bodyLarge)
    r.percents.forEach { (n, p) -> PartBar(n, "$p%", p / 100f, r.best.ink) }
    Text("A small tip", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Text(r.best.tip, style = MaterialTheme.typography.bodyMedium)
    Quiet("This is for fun. It shows how you see yourself today.")
}

/** What the tests have in common: the whole screen, how far you are, and a question before everything is lost. */
@Composable
private fun TestDialog(at: Int, of: Int, canGoBack: Boolean, onBack: () -> Unit, onClose: () -> Unit, content: @Composable (Int) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MessagesHere()
        HideChatHeads()
        var leaving by remember { mutableStateOf(false) }
        val leave = { if (at < 0) onClose() else leaving = true }
        BackHandler { if (canGoBack && at >= 0) onBack() else leave() }
        TestFrame(at, of, if (canGoBack && at >= 0) onBack else null, leave, content)
        if (leaving) ConfirmDialog("Stop the test?", "Your answers so far are not kept.", "Stop", onConfirm = onClose, onDismiss = { leaving = false })
    }
}

@Composable
internal fun TestFrame(at: Int, of: Int, onBack: (() -> Unit)?, onClose: () -> Unit, content: @Composable (Int) -> Unit) = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.safeDrawingPadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(PorchIcons.Back, "The one before") } else Box(Modifier.size(48.dp))
            Box(Modifier.weight(1f).padding(horizontal = Space.sm)) {
                if (at in 0 until of) {
                    val far by animateFloatAsState(at / of.toFloat(), label = "far")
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
        }) { content(it) }
    }
}

@Composable
private fun Middle(space: Dp, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = Space.sm), horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(space, Alignment.CenterVertically), content = content,
)

@Composable
internal fun TestStart(faces: List<String>, title: String, text: String, onStart: () -> Unit) = Middle(Space.lg) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { faces.forEach { Emoji(it, 44.dp) } }
    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    DialogConfirm(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Start") }
    Text("Your answers stay on this phone. Only the result is saved, and you choose who sees it.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TestEnd(test: String, code: String, onClose: () -> Unit, page: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var who by rememberSaveable { mutableStateOf("friends") }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.lg)) {
        page()
        AudiencePick(who) { who = it }
        Column {
            DialogConfirm(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true
                scope.launch {
                    attempt { Repo.saveTest(test, code, who, new = true) }.onSuccess { AppState.bump(); AppState.toast("Your result is saved"); onClose() }.onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            }) { Text(if (who == "only_me") "Keep it for myself" else "Show it on my profile") }
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Don't save it") }
        }
    }
}

private fun List<Int>.with(at: Int, v: Int) = toMutableList().apply { if (at < size) set(at, v) else add(v) }

@Composable
private fun BrainTest(all: Brain, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val puzzles = rememberSaveable { all.pick() }
    var given by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var at by rememberSaveable { mutableIntStateOf(-1) }
    var left by remember { mutableIntStateOf(all.seconds) }
    var going by remember { mutableStateOf<Job?>(null) }
    fun answer(here: Int, v: Int) {
        given = given.with(here, v)
        going?.cancel()
        going = scope.launch { if (v >= 0) delay(260); at = here + 1 }
    }
    LaunchedEffect(at) {
        val here = at
        if (here !in puzzles.indices) return@LaunchedEffect
        // by the clock, so leaving Porch for a moment doesn't give more time
        val end = android.os.SystemClock.elapsedRealtime() + all.seconds * 1000L
        while (true) {
            left = ((end - android.os.SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            if (left == 0) break
            delay(250)
        }
        if (at == here && going?.isActive != true) answer(here, -1)
    }
    TestDialog(at, puzzles.size, false, {}, onClose) { i ->
        when {
            i < 0 -> TestStart(listOf("🧩", "🔢", "🧠", "🔷", "💡"), "How sharp are you?",
                "${puzzles.size} puzzles with patterns, numbers, shapes and logic. They start easy and get harder. You have ${all.seconds} seconds for each.") { at = 0 }
            i < puzzles.size -> PuzzlePage(all.bank[puzzles[i]], i, puzzles.size, if (i == at) left else 0, given.getOrNull(i)) { if (i == at) answer(i, it) }
            else -> { val code = all.resultOf(puzzles, given); all.read(code)?.let { r -> TestEnd("brain", code, onClose) { BrainPage(r) } } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PuzzlePage(q: Brain.Puzzle, i: Int, of: Int, left: Int, picked: Int?, onPick: (Int) -> Unit) = Middle(14.dp) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row {
        Text("${i + 1} of $of · ", style = MaterialTheme.typography.labelLarge, color = quiet)
        Text("$left s left", style = MaterialTheme.typography.labelLarge, color = if (left <= 10) MaterialTheme.colorScheme.error else quiet)
    }
    Text(when (q.kind) { "pattern" -> "Which one is missing?"; "number" -> "What comes next?"; "turn" -> "Which one is the same shape, only turned?"; else -> q.ask },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    when (q.kind) {
        "pattern" -> {
            Column(Modifier.widthIn(max = 270.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0..2) Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        q.cells.getOrNull(r * 3 + c)?.let { CellArt(it) } ?: Text("?", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = ORANGE)
                    }
                }
            }
            Column(Modifier.widthIn(max = 330.dp).padding(top = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                q.options.indices.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) { row.forEach { v -> Choice(v, picked, onPick, Modifier.weight(1f).height(76.dp)) { CellArt(q.cell(v)) } } } }
            }
        }
        "turn" -> {
            Box(Modifier.size(160.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) { BlockArt(q.shape) }
            Row(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) { q.options.indices.forEach { v -> Choice(v, picked, onPick, Modifier.weight(1f).aspectRatio(0.9f)) { BlockArt(q.blocks(v)) } } }
        }
        "number" -> {
            FlowRow(Modifier.padding(vertical = Space.lg), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
                q.row.forEach { Text("$it", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                Text("?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = ORANGE)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                q.options.indices.forEach { v -> Choice(v, picked, onPick, Modifier.width(92.dp).height(58.dp), null) { Text(q.word(v), style = MaterialTheme.typography.titleMedium) } }
            }
        }
        else -> {
            Text(q.text, Modifier.fillMaxWidth().padding(vertical = Space.sm), style = MaterialTheme.typography.bodyLarge)
            q.options.indices.forEach { v -> Choice(v, picked, onPick, Modifier.fillMaxWidth().heightIn(min = 52.dp), null) { Text(q.word(v), style = MaterialTheme.typography.titleMedium) } }
        }
    }
    TextButton(onClick = { onPick(-1) }) { Text("Skip") }
}

/** One answer. [says]: for drawings, what a screen reader reads. */
@Composable
private fun Choice(v: Int, picked: Int?, onPick: (Int) -> Unit, modifier: Modifier, says: String? = "Answer ${v + 1}", content: @Composable () -> Unit) {
    val on = picked == v
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHigh)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
        .selectable(on, role = Role.RadioButton) { onPick(v) }.then(if (says == null) Modifier else Modifier.semantics { contentDescription = says }), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface) { content() }
    }
}

// Tests.jsx draws the same: the points of a square, triangle, diamond and arrow around the middle
private val POINTS = listOf(
    emptyList(), listOf(-23f, -23f, 23f, -23f, 23f, 23f, -23f, 23f), listOf(0f, -27f, 27f, 22f, -27f, 22f), listOf(0f, -29f, 24f, 0f, 0f, 29f, -24f, 0f),
    listOf(0f, -28f, 26f, 2f, 11f, 2f, 11f, 27f, -11f, 27f, -11f, 2f, -26f, 2f),
)

@Composable
private fun CellArt(cell: List<Int>) {
    val ink = LocalContentColor.current
    Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
        val (shape, many, fill, turned) = cell
        val (size, places) = when (many) { 1 -> 1f to listOf(50f); 2 -> 18f / 28 to listOf(28f, 72f); else -> 13f / 28 to listOf(18f, 50f, 82f) }
        val u = this.size.minDimension / 100
        places.forEach { x ->
            withTransform({ translate(x * u, 50 * u); rotate(turned.toFloat(), Offset.Zero); scale(size * u, size * u, Offset.Zero) }) { drawFigure(shape, fill, ink, 4f / size) }
        }
    }
}

private fun DrawScope.drawFigure(shape: Int, fill: Int, ink: Color, line: Float) {
    val stroke = Stroke(line, join = StrokeJoin.Round)
    val path = Path().apply { POINTS[shape].chunked(2).forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
    if (fill > 0) { val c = if (fill == 1) ink.copy(alpha = 0.3f) else ink; if (shape == 0) drawCircle(c, 25f, Offset.Zero, style = Fill) else drawPath(path, c) }
    if (shape == 0) drawCircle(ink, 25f, Offset.Zero, style = stroke) else drawPath(path, ink, style = stroke)
}

@Composable
private fun BlockArt(at: List<List<Int>>) {
    val ink = LocalContentColor.current
    Canvas(Modifier.fillMaxSize()) {
        val u = size.minDimension / 100
        val w = at.maxOf { it[0] } + 1; val h = at.maxOf { it[1] } + 1
        at.forEach { (x, y) ->
            drawRoundRect(ink, Offset(center.x + ((x - w / 2f) * 22 + 1) * u, center.y + ((y - h / 2f) * 22 + 1) * u), Size(20 * u, 20 * u), CornerRadius(4 * u))
        }
    }
}

@Composable
private fun FeelingsTest(all: Feelings, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var given by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var at by rememberSaveable { mutableIntStateOf(-1) }
    var going by remember { mutableStateOf<Job?>(null) }
    TestDialog(at, all.questions.size, true, { going?.cancel(); at-- }, onClose) { i ->
        when {
            i < 0 -> TestStart(all.parts.map { it.emoji }, "How do you handle feelings?", "${all.questions.size} short questions about you and other people. Pick what you would really do, not what sounds best.") { at = 0 }
            i < all.questions.size -> FeelingsAsk(all, i, given.getOrNull(i)) { v ->
                if (i == at) { given = given.with(i, v); going?.cancel(); going = scope.launch { delay(220); at = i + 1 } }
            }
            else -> all.resultOf(given)?.let { code -> all.read(code)?.let { r -> TestEnd("feelings", code, onClose) { FeelingsPage(r) } } }
        }
    }
}

@Composable
internal fun FeelingsAsk(all: Feelings, i: Int, picked: Int?, onAnswer: (Int) -> Unit) = Middle(10.dp) {
    val q = all.questions[i]
    Text("${i + 1} of ${all.questions.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().heightIn(min = 130.dp), contentAlignment = Alignment.Center) {
        Text(q.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
    val answers = if (q.options.isEmpty()) all.answers.mapIndexed { v, a -> a to v }.reversed() else q.options.mapIndexed { v, o -> o.text to v }
    answers.forEach { (words, v) ->
        Choice(v, picked, onAnswer, Modifier.fillMaxWidth().heightIn(min = 54.dp), null) { Text(words, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
    }
}
