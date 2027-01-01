package com.porch.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Material's bottom sheet, made safe. Its window covers the whole screen, and if the sheet was interrupted at an
 * awkward moment that window could stay there with the sheet out of sight: nothing to see, and no tap got through.
 * Use this one everywhere in Porch, never Material's own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    // the whole sheet at once: Material's own way stops halfway when it is long, and cut off the last choices (a group member's card, 1 Jan 2027)
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Vertical) },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    NeverLeftUnseen(sheetState, onDismissRequest)
    val keys = remember { KeyboardLift() }
    val usual = androidx.compose.material3.MaterialTheme.motionScheme
    androidx.compose.material3.MaterialTheme(motionScheme = remember(usual) { Straight(usual) }) { androidx.compose.material3.ModalBottomSheet(
        onDismissRequest, modifier.onKeyboard(keys, containerColor) { runCatching { sheetState.requireOffset() }.getOrDefault(0f) }, sheetState, shape = shape, containerColor = containerColor, contentColor = contentColor,
        scrimColor = scrimColor, dragHandle = dragHandle, contentWindowInsets = contentWindowInsets, properties = properties,
    ) {
        // asked here, inside the sheet: its window has a keyboard of its own
        val ime = WindowInsets.ime; val bars = WindowInsets.navigationBars; val top = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        SideEffect { keys.ime = ime; keys.bars = bars; keys.top = top }
        val keyboard = LocalSoftwareKeyboardController.current
        // going away: the keyboard goes down with the sheet, not after it
        LaunchedEffect(sheetState) {
            snapshotFlow { sheetState.targetValue == SheetValue.Hidden && sheetState.isAnimationRunning }.collect { if (it) keyboard?.hide() }
        }
        // what is inside moves as everywhere else
        androidx.compose.material3.MaterialTheme(motionScheme = usual) { Column(Modifier.consumeWindowInsets(ime).roomAbove(keys), content = content) }
    } }
}

/** A sheet goes straight to its place. Material's own way shoots past it and falls back: comments jumped up and down each time (the owner's video, 1 Jan 2027). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
internal class Straight(private val usual: androidx.compose.material3.MotionScheme) : androidx.compose.material3.MotionScheme by usual {
    override fun <T> defaultSpatialSpec(): androidx.compose.animation.core.FiniteAnimationSpec<T> = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 520f)
}

/** How far a sheet stands higher because of the keyboard. */
internal class KeyboardLift {
    var ime by mutableStateOf<WindowInsets?>(null)
    var bars by mutableStateOf<WindowInsets?>(null)
    var top by mutableStateOf<WindowInsets?>(null)
    /** How tall the sheet was before the keyboard came. */
    var tall = 0
    fun clock(density: Density): Int = top?.getTop(density) ?: 0
    /** How far up a sheet goes that stands at [offset]: onto the keyboard, never under the clock. */
    fun up(density: Density, offset: Float): Int = minOf(px(density), maxOf(0, offset.toInt() - clock(density)))
    fun px(density: Density): Int = maxOf(0, (ime?.getBottom(density) ?: 0) - (bars?.getBottom(density) ?: 0))
}

/**
 * The sheet stands on the keyboard and moves with it, picture by picture. Material makes the sheet taller instead, and a
 * sheet still on its way up only did that afterwards: the keyboard covered it, then it jumped (Dec 2026).
 * For Material the sheet keeps its height all the time ([roomAbove]): each new height is a new place to go to a moment later,
 * and the comments jumped under the clock and back whenever the keyboard opened (1 Jan 2027).
 */
private fun Modifier.onKeyboard(keys: KeyboardLift, color: Color, offset: () -> Float) = this
    .layout { measurable, constraints ->
        val sheet = measurable.measure(constraints)
        layout(sheet.width, sheet.height) { sheet.place(0, -keys.up(this@layout, offset())) }
    }
    .drawBehind {
        // under the sheet, behind the keyboard: some keyboards have round corners
        val up = keys.up(this, offset())
        if (up > 0) drawRect(color, Offset(0f, offset() + size.height - 1f), Size(size.width, up + 1f))
    }

/** A long sheet is shorter while the keyboard is there, so its top stays on the screen. */
private fun Modifier.roomAbove(keys: KeyboardLift) = layout { measurable, constraints ->
    val up = keys.px(this)
    if (up == 0 || !constraints.hasBoundedHeight) {
        val inside = measurable.measure(constraints)
        keys.tall = inside.height
        return@layout layout(inside.width, inside.height) { inside.place(0, 0) }
    }
    // a sheet over the whole screen keeps the clock's room itself, one that stands lower stops under the clock
    val most = maxOf(0, constraints.maxHeight - up - minOf(maxOf(0, constraints.maxHeight - keys.tall), keys.clock(this)))
    val inside = measurable.measure(constraints.copy(minHeight = minOf(constraints.minHeight, most), maxHeight = most))
    // what had to get shorter only did so for the keyboard: the sheet itself stays as tall as it was, behind the keyboard
    val height = if (inside.height >= most) maxOf(most, minOf(keys.tall, constraints.maxHeight)) else inside.height
    layout(inside.width, height) { inside.place(0, 0) }
}

/** The height of a long sheet that leaves a little of the screen free. Not `fillMaxHeight(part)`: that is a part of what the keyboard leaves, so the sheet changed its height with it and jumped. */
@Composable
fun Modifier.sheetHeight(part: Float): Modifier =
    height(with(androidx.compose.ui.platform.LocalDensity.current) { (androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height * part).toDp() })

/** Out of sight and not moving for a while: a sheet that never came up is shown again, one that went away is closed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NeverLeftUnseen(state: SheetState, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state) {
        var seen = false
        snapshotFlow { state.currentValue == SheetValue.Hidden && state.targetValue == SheetValue.Hidden && !state.isAnimationRunning }
            .collectLatest { unseen ->
                if (!unseen) { seen = true; return@collectLatest }
                delay(UNSEEN_MS)
                if (!seen) { runCatching { state.show() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }; delay(UNSEEN_MS) }
                if (state.currentValue == SheetValue.Hidden) dismiss()
            }
    }
}

private const val UNSEEN_MS = 600L
