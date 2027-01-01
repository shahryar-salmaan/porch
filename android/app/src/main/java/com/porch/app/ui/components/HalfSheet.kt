package com.porch.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How much of the screen stays free above such a sheet at first: the post is still seen there. */
internal const val FREE_ABOVE = 0.34f

/** Where a half sheet goes when the finger lets go: [free] is the room above it now, [most] the room it had at first. Up is a [speed] below zero. */
internal fun restsAt(free: Float, most: Float, speed: Float): Float = when {
    speed < -400f -> 0f
    speed > 400f -> most
    else -> if (free < most * 0.6f) 0f else most
}

/** The room above the sheet: only ever read while placing things, so nothing is a picture late. */
internal class HalfSheetRoom(private val scope: CoroutineScope) : NestedScrollConnection {
    /** The room at first, known once the sheet is measured. */
    private var most = 0f
    private var left by mutableFloatStateOf(1f)   // how much of it is left, 1 to 0
    var free: Float
        get() = most * left
        private set(now) { left = if (most > 0f) (now / most).coerceIn(0f, 1f) else 1f }

    /** [low]: a phone on its side has no room to give away. */
    fun measured(height: Int, low: Boolean) { most = if (low) 0f else height * FREE_ABOVE }

    private var moving: Job? = null

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        val to = when {
            available.y < 0 && free > 0f -> maxOf(0f, free + available.y)
            available.y > 0 && free > 0f && free < most -> minOf(most, free + available.y)   // not let go yet: back down with the finger
            else -> return Offset.Zero
        }
        moving?.cancel()
        val moved = to - free; free = to
        return Offset(0f, moved)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (free <= 0f || free >= most) return Velocity.Zero
        val to = restsAt(free, most, available.y)
        moving?.cancel()
        moving = scope.launch { animate(free, to, available.y, spring(Spring.DampingRatioNoBouncy, 520f)) { now, _ -> free = now } }
        return if (to == 0f) Velocity.Zero else available   // upwards the list goes on
    }
}

/**
 * A sheet over two thirds of the screen, like Instagram's comments (the owner's wish, 1 Jan 2027): what it is about stays in sight
 * above it, what stands at the bottom of it is there from the start, sliding up makes it cover the screen, and pulling down closes it.
 *
 * For Material the sheet always covers the whole screen and never changes its height; only what is drawn inside starts lower.
 * With the keyboard it goes up by as much as the keyboard takes, until it stands under the clock.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HalfSheet(title: String, onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val color = BottomSheetDefaults.ContainerColor
    val room = remember { HalfSheetRoom(scope) }
    fun close() { scope.launch { runCatching { state.hide() }; onDismiss() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state, shape = RectangleShape, containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface, dragHandle = null,
        // the room for the phone's buttons belongs to the sheet: kept inside it, the keyboard took it away and covered the box
        contentWindowInsets = { WindowInsets.navigationBars },
    ) {
        val ime = WindowInsets.ime; val bars = WindowInsets.navigationBars; val top = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        fun Density.keyboard(): Int = maxOf(0, ime.getBottom(this) - bars.getBottom(this))
        fun Density.start(): Int = maxOf(top.getTop(this), room.free.toInt() - keyboard())
        Box(
            Modifier.fillMaxSize()
                .pointerInput(room) { detectTapGestures { if (it.y < start()) close() } }   // beside the sheet
                .layout { measurable, constraints ->
                    val whole = constraints.maxHeight + keyboard() + bars.getBottom(this)
                    room.measured(whole, low = whole < 480.dp.toPx())
                    val from = minOf(start(), constraints.maxHeight)
                    val inside = measurable.measure(constraints.copy(minHeight = constraints.maxHeight - from, maxHeight = constraints.maxHeight - from))
                    layout(constraints.maxWidth, constraints.maxHeight) { inside.place(0, from) }
                }
                // further down than it goes: also behind the phone's buttons and the keyboard
                .drawBehind { drawRoundRect(color, size = Size(size.width, size.height * 4), cornerRadius = CornerRadius(20.dp.toPx())) }
                .nestedScroll(room),
        ) {
            Column(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
                val nothing = rememberScrollableState { 0f }   // the title moves the sheet as the list does
                Column(Modifier.fillMaxWidth().scrollable(nothing, Orientation.Vertical), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { close() }.padding(horizontal = 24.dp, vertical = 10.dp)) {
                        Box(Modifier.size(width = 36.dp, height = 4.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth(), content = content)
            }
        }
    }
}

/** Comments while they load: the same shape as comments, filling the sheet. */
@Composable
fun CommentSkeletons() {
    val round = RoundedCornerShape(6.dp)
    Column(Modifier.padding(horizontal = 16.dp)) {
        for (wide in listOf(0.9f, 0.6f, 0.8f, 0.5f, 0.85f, 0.65f)) androidx.compose.foundation.layout.Row(Modifier.padding(vertical = 12.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).shimmer())
            Column(Modifier.padding(start = 12.dp, top = 3.dp).weight(1f)) {
                Box(Modifier.size(110.dp, 11.dp).clip(round).shimmer())
                Box(Modifier.padding(top = 9.dp).fillMaxWidth(wide).height(11.dp).clip(round).shimmer())
            }
        }
    }
}
