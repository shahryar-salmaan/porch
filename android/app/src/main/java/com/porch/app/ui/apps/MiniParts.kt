package com.porch.app.ui.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import kotlin.math.sign
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Pulled
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The row that rests open with its Delete button showing: only one at a time. */
private val openRow = mutableStateOf<Any?>(null)

/**
 * A row you can swipe. Left: a short swipe shows a Delete button to tap, a long one deletes at once (whoever uses
 * it offers Undo). Right does the good thing ([onDone]). It follows the finger, buzzes once when letting go would
 * do it, and always ends somewhere: open, closed or gone.
 */
@Composable
internal fun SwipeRow(
    modifier: Modifier = Modifier, onDelete: () -> Unit, onDone: (() -> Unit)? = null, doneLabel: String = "Done", doneColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    if (com.porch.app.data.ViewAs.on) return Box(modifier) { content() }   // the owner's view only looks
    val x = remember { Pulled() }
    val me = remember { Any() }
    var width by remember { mutableIntStateOf(1) }
    var ready by remember { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val buttonWidth = with(LocalDensity.current) { 112.dp.toPx() }
    val delete by rememberUpdatedState(onDelete)
    val done by rememberUpdatedState(onDone)
    fun glideTo(to: Float) = x.glide(scope, to, spring(dampingRatio = 0.85f, stiffness = 500f))
    fun close() { if (openRow.value === me) openRow.value = null; glideTo(0f) }
    fun remove() {
        if (gone) return
        gone = true
        if (openRow.value === me) openRow.value = null
        x.glide(scope, -width.toFloat(), tween(140)) {
            delete()
            delay(1_000)   // still here (it wasn't removed after all): show it again
            gone = false; x.put(0f)
        }
    }
    // another row was opened, or this one left the screen
    LaunchedEffect(Unit) { snapshotFlow { openRow.value }.collect { if (it !== me && !gone && x.value < 0f) glideTo(0f) } }
    DisposableEffect(Unit) { onDispose { if (openRow.value === me) openRow.value = null } }
    val drag = rememberDraggableState { by ->
        val to = (x.value + by).coerceIn(-width.toFloat(), if (done == null) 0f else width.toFloat())
        val now = abs(to) > width * 0.42f
        if (now != ready) { ready = now; if (now) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
        x.put(to)
    }
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.coerceAtLeast(1) }.semantics {
        customActions = listOfNotNull(CustomAccessibilityAction("Delete") { delete(); true }, done?.let { CustomAccessibilityAction(doneLabel) { it(); true } })
    }.draggable(drag, Orientation.Horizontal, enabled = !gone,
        onDragStarted = { x.put(x.value); openRow.value = me },
        onDragStopped = { speed ->
            val at = x.value
            val back = at != 0f && speed * at < 0 && abs(speed) > 600   // pushed back the other way
            val go = ready && !back
            ready = false
            when {
                at > 0f -> { if (go || !back && speed > 1800 && at > width * 0.12f) done?.invoke(); close() }
                go -> remove()
                !back && (at < -buttonWidth / 2 || speed < -600 && at < 0f) -> glideTo(-buttonWidth)
                else -> close()
            }
        })) {
        val side by remember { derivedStateOf { sign(x.value) } }   // not again for every step of the finger
        if (side != 0f) Row(
            Modifier.matchParentSize().background(if (side > 0) doneColor else MaterialTheme.colorScheme.error)
                .then(if (side < 0) Modifier.clickable(enabled = !gone, role = Role.Button) { remove() } else Modifier).padding(horizontal = Space.lg),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (side > 0) androidx.compose.foundation.layout.Arrangement.Start else androidx.compose.foundation.layout.Arrangement.End,
        ) {
            val big by animateFloatAsState(if (ready) 1.2f else 0.9f, spring(dampingRatio = 0.5f), label = "ready")
            val ink = if (side > 0) Color.White else MaterialTheme.colorScheme.onError
            Icon(if (side > 0) PorchIcons.Check else PorchIcons.Trash, null, Modifier.size(22.dp).graphicsLayer { scaleX = big; scaleY = big }, tint = ink)
            Text(if (side > 0) doneLabel else "Delete", Modifier.padding(start = 8.dp), color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        Box(Modifier.offset { IntOffset(x.value.roundToInt(), 0) }.background(MaterialTheme.colorScheme.background)) {
            content()
            // open: a tap on the row closes it instead of opening the entry
            if (side < 0) Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) { if (!gone) close() })
        }
    }
}

/** The round tick of tasks and steps: a little pop and a buzz when it fills. */
@Composable
internal fun TickButton(on: Boolean, color: Color, empty: Color, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pop = remember { Animatable(1f) }
    IconButton(onClick = {
        if (!on) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); scope.launch { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f)) } }
        onClick()
    }) {
        Icon(if (on) Icons.Filled.CheckCircle else PorchIcons.Circle, if (on) "Mark not done" else "Mark done", Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, tint = if (on) color else empty)
    }
}

/** Typing in the top bar: the keyboard comes by itself. */
@Composable
internal fun SearchField(query: String, hint: String, onQuery: (String) -> Unit) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.compose.foundation.text.BasicTextField(query, onQuery, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { inner -> Box { if (query.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium); inner() } })
}
