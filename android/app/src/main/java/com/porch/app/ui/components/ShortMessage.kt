package com.porch.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.ui.apps.floatColor
import com.porch.app.ui.apps.floatEdge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** What a short message is about: done gets a tick, trouble a small alert sign. The website does the same (shortSign.js). */
internal enum class Sign { None, Done, Trouble }

private val trouble = Regex("""n['’]t\b|\bcannot\b|\bnot\b|\bno\b|\bfailed\b|went wrong|\btoo \w+""", RegexOption.IGNORE_CASE)
private val done = Regex("""\b(posted|deleted|removed|saved|copied|sent|shared|added|hidden|pinned|unpinned|reposted|bookmarked|joined|verified|confirmed|turned (on|off)|taken (off|away)|done|kept|snoozed|here|on|back)\b""", RegexOption.IGNORE_CASE)

internal fun signOf(text: String): Sign = when {
    trouble.containsMatchIn(text) -> Sign.Trouble
    text.length <= 45 && done.containsMatchIn(text) -> Sign.Done
    else -> Sign.None
}

/** How long it stays: long enough to read, longer when there is something to press. */
internal fun staysFor(text: String, button: Boolean): Long = (1800L + text.length * 55L).coerceIn(2400L, 6500L).let { if (button) maxOf(it, 6000L) else it }

/** One of Porch's short messages: a small pill only as wide as its words, in the colour of everything that floats. A tap takes it away. */
@Composable
internal fun MessagePill(text: String, button: String? = null, onButton: () -> Unit = {}, onAway: () -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    val sign = signOf(text)
    Surface(Modifier.widthIn(max = 420.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(24.dp), color = floatColor, contentColor = scheme.onSurface, border = floatEdge, shadowElevation = 6.dp) {
        Row(Modifier.clickable(onClickLabel = "Close", onClick = onAway).heightIn(min = 46.dp).padding(start = if (sign == Sign.None) 18.dp else 12.dp, end = if (button == null) 18.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (sign == Sign.Done) Box(Modifier.padding(end = 10.dp).size(24.dp).background(scheme.onSurface, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Check, null, Modifier.size(14.dp), tint = floatColor) }
            if (sign == Sign.Trouble) Icon(PorchIcons.Alert, null, Modifier.padding(end = 10.dp).size(24.dp), tint = scheme.error)
            Text(text, Modifier.weight(1f, fill = false).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (button != null) Box(Modifier.padding(start = 6.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onButton).heightIn(min = 38.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text(button, color = scheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** What is up now, and until when. The newest takes the place of the one before at once, instead of waiting behind it. */
internal class MessageShown {
    var now by mutableStateOf<AppState.Action?>(null)
    var shows by mutableStateOf(false)
    suspend fun listen(mine: () -> Boolean) =
        merge(AppState.messages.map { AppState.Action(it, "") {} }, AppState.actions).collectLatest {
            if (!mine()) return@collectLatest
            now = it; shows = true
            delay(staysFor(it.text, it.label.isNotEmpty()))
            shows = false
        }
}

@Composable
internal fun MessageMoves(at: MessageShown, modifier: Modifier = Modifier, fromTop: Boolean = false) =
    Box(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(at.shows, enter = fadeIn(tween(120)) + scaleIn(spring(0.8f, Spring.StiffnessMediumLow), 0.86f) + slideInVertically { if (fromTop) -it / 2 else it / 2 }, exit = fadeOut(tween(140)) + scaleOut(tween(140), 0.94f)) {
            at.now?.let { a -> MessagePill(a.text, a.label.ifEmpty { null }, { at.shows = false; a.onAction() }) { at.shows = false } }
        }
    }

/** The main screen's place for them, above the bar at the bottom. */
@Composable
internal fun MainMessages(modifier: Modifier) {
    val at = remember { MessageShown() }
    LaunchedEffect(at) { at.listen { MessagePlaces.none } }
    MessageMoves(at, modifier)
}
