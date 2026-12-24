package com.porch.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Before the read-only view opens: a fresh authenticator code and a written reason, every time (see [ViewAs]). */
@Composable
fun OwnerViewStart(p: Profile, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val scope = rememberCoroutineScope()
        var verified by remember { mutableStateOf(false) }
        var starting by remember { mutableStateOf(false) }
        Scaffold(topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close") } },
                title = {
                    Column {
                        Text("See as @${p.username}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Read-only · for serious matters · logged", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
            )
        }) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                when {
                    !verified -> TwoStepCheck(onVerified = { verified = true })
                    starting -> Text("Opening…", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> ReasonStep(p, onReason = { why ->
                        starting = true
                        scope.launch {
                            attempt { ViewAs.start(p, why) }.onSuccess { onClose() }.onFailure {
                                AppState.toast(Errors.message(it))
                                if ("recent_verification_required" in it.message.orEmpty()) verified = false   // the code is only good for 10 minutes
                                starting = false
                            }
                        }
                    })
                }
            }
        }
    }
}

/** One of their mini apps in the view: opening it is logged first, then what they added since the start date shows. */
@Composable
fun ViewedApp(app: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    if (!ViewAs.on) return content()
    var since by remember(app) { mutableStateOf<String?>(null) }
    var problem by remember(app) { mutableStateOf<String?>(null) }
    var tries by remember(app) { mutableIntStateOf(0) }
    LaunchedEffect(app, tries) {
        problem = null
        attempt { ViewAs.openApp(app) }.onSuccess { since = it }.onFailure { problem = Errors.message(it) }
    }
    ViewedAppFrame(app, since, problem, onBack, onRetry = { tries++ }, content)
}

@Composable
internal fun ViewedAppFrame(app: String, since: String?, problem: String?, onBack: () -> Unit, onRetry: () -> Unit, content: @Composable () -> Unit) {
    if (since == null) return Scaffold(topBar = {
        TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
            title = { Text(app.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold) })
    }) { pad ->
        Column(Modifier.padding(pad).padding(Space.lg)) {
            Text(problem ?: "Opening…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (problem != null) TextButton(onClick = onRetry) { Text("Try again") }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) { content() }
        Text(viewedSince(app, since), Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = Space.lg, vertical = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Only things added since 23 December 2026. Older ones stay private." */
internal fun viewedSince(app: String, since: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val day = runCatching { java.time.OffsetDateTime.parse(since).atZoneSameInstant(zone).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)) }.getOrNull()
    if (runCatching { java.time.OffsetDateTime.parse(since).isAfter(java.time.OffsetDateTime.now()) }.getOrDefault(false)) return "This starts on $day, as announced. Older things stay private."
    return "Only things added since ${day ?: "the start date"}. Older ones stay private" + if (app == "wallet") ", so the totals can be incomplete." else "."
}

/** The whole app under a bar that always says whose account this is, that it's read-only, and how to leave. */
@Composable
fun ViewFrame(p: Profile, app: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); ViewAs.touched() } }
    }) {
        ViewBar(p) { ViewAs.leave() }
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.statusBars)) { app() }
    }
}

@Composable
internal fun ViewBar(p: Profile, onLeave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.inverseSurface).windowInsetsPadding(WindowInsets.statusBars).padding(start = Space.lg, end = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PorchIcons.Eye, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.inverseOnSurface)
        Text("Viewing as @${p.username} · Read-only", Modifier.weight(1f).padding(start = 10.dp), color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = onLeave) { Text("Exit", color = MaterialTheme.colorScheme.inversePrimary, fontWeight = FontWeight.Bold) }
    }
}
