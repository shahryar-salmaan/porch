package com.porch.app.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
    sheetState: SheetState = rememberModalBottomSheetState(),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    NeverLeftUnseen(sheetState, onDismissRequest)
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest, modifier, sheetState, shape = shape, containerColor = containerColor, contentColor = contentColor,
        scrimColor = scrimColor, dragHandle = dragHandle, contentWindowInsets = contentWindowInsets, properties = properties, content = content,
    )
}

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
