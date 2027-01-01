package com.porch.app.ui.apps

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchIcons
import kotlinx.coroutines.launch

/** The colours of what floats over Porch: a soft grey on dark and white on light, with a thin edge, never the loudest thing on the screen. */
internal val floatColor: Color
    @Composable get() = MaterialTheme.colorScheme.run { if (background.luminance() < 0.5f) surfaceContainerHighest else surfaceContainerLowest }
internal val floatEdge: BorderStroke
    @Composable get() = BorderStroke(0.5.dp, MaterialTheme.colorScheme.run { if (background.luminance() < 0.5f) outline else outlineVariant })

/** Where it rests: at the left or right side, [down] (0 to 1) of the way from the top. */
internal data class Side(val right: Boolean, val down: Float)

/** The top left corner for a piece of [size] resting at [side], always wholly inside [room]. */
internal fun restAt(side: Side, room: IntSize, size: IntSize) =
    Offset(if (side.right) (room.width - size.width).coerceAtLeast(0).toFloat() else 0f, (room.height * side.down).coerceIn(0f, (room.height - size.height).coerceAtLeast(0).toFloat()))

/** The nearer side for a piece let go with its middle at [middle]. */
internal fun sideFor(middle: Offset, room: IntSize, size: IntSize) =
    Side(middle.x >= room.width / 2f, ((middle.y - size.height / 2f) / room.height.coerceAtLeast(1)).coerceIn(0f, 1f))

/**
 * Something small that rests at the side of the screen, so it covers as little as possible. It goes along with a finger
 * and then back to the nearer side; let go over the cross at the bottom, it closes.
 */
@Composable
internal fun SidePiece(side: Side, onSide: (Side) -> Unit, onHeld: () -> Unit, onClose: () -> Unit, content: @Composable () -> Unit) {
    val held by rememberUpdatedState(onHeld)
    val put by rememberUpdatedState(onSide)
    val close by rememberUpdatedState(onClose)
    val scope = rememberCoroutineScope()
    val touch = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val room = IntSize(constraints.maxWidth, constraints.maxHeight)
        val near = with(LocalDensity.current) { 72.dp.toPx() }
        val cross = Offset(room.width / 2f, room.height - with(LocalDensity.current) { 56.dp.toPx() })
        var size by remember { mutableStateOf(IntSize.Zero) }
        var middle by remember { mutableStateOf<Offset?>(null) }   // under the finger, or where it was let go
        var home by remember { mutableFloatStateOf(0f) }           // 0: still there, 1: back at the side
        var dragging by remember { mutableStateOf(false) }
        var over by remember { mutableStateOf(false) }
        val whole = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val piece = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Box(Modifier.fillMaxSize().onPlaced { whole[0] = it }) {
            if (dragging) {
                val grown by animateFloatAsState(if (over) 1.2f else 1f, label = "cross")
                Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).size(56.dp).graphicsLayer { scaleX = grown; scaleY = grown }, CircleShape,
                    color = if (over) MaterialTheme.colorScheme.error else floatColor, contentColor = if (over) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface, border = floatEdge, shadowElevation = 6.dp) {
                    Box(contentAlignment = Alignment.Center) { Icon(PorchIcons.Close, null, Modifier.size(24.dp)) }
                }
            }
            Box(Modifier.offset {
                val rest = restAt(side, room, size)
                val at = middle?.let { lerp(it - Offset(size.width / 2f, size.height / 2f), rest, home) } ?: rest
                IntOffset(at.x.toInt(), at.y.toInt())
            }.onSizeChanged { size = it }.onPlaced { piece[0] = it }.pointerInput(room) {
                detectDragGestures(
                    onDragStart = { dragging = true; over = false; held() },
                    onDragCancel = { dragging = false; over = false; middle = null },
                    onDragEnd = {
                        val end = middle; dragging = false
                        if (over) { over = false; close() }
                        else if (end != null) {
                            put(sideFor(end, room, size))
                            scope.launch { animate(0f, 1f) { v, _ -> if (!dragging) home = v }; if (!dragging) middle = null }
                        }
                    },
                ) { change, _ ->
                    change.consume()
                    val w = whole[0]; val p = piece[0]
                    // the finger's own place on the screen: the piece changes its size while it is held
                    if (w != null && p != null && w.isAttached && p.isAttached) {
                        val finger = w.localPositionOf(p, change.position)
                        home = 0f; middle = finger
                        val now = (finger - cross).getDistance() < near
                        if (now != over) { over = now; if (now) touch.performHapticFeedback(HapticFeedbackType.LongPress) }
                    }
                }
            }.padding(8.dp)) { content() }
        }
    }
}
