package com.porch.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The main tabs side by side. Slide left or right to go to the next one; a tap on the bar goes straight there. */
class MainTabs(val pager: PagerState, private val scope: CoroutineScope) {
    internal val shown = Animatable(1f)

    /** Straight to a tab, without passing the ones between (each would have to be built on the way). */
    fun go(to: Int) {
        if (to == pager.currentPage && !pager.isScrollInProgress) return
        pager.requestScrollToPage(to)
        scope.launch { shown.snapTo(0f); shown.animateTo(1f, tween(160)) }
    }
}

/**
 * A row that slides sideways inside a page (stories, a post's photos) keeps the whole slide once it moved: reaching its end
 * never throws you into another tab. A slide it can't use at all, such as on past the last photo, goes to the tabs.
 */
internal class RowsFirst : NestedScrollConnection {
    var rowMoved = false
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.x != 0f) rowMoved = true
        return if (rowMoved || source != NestedScrollSource.UserInput) Offset(available.x, 0f) else Offset.Zero
    }
    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = if (rowMoved) Velocity(available.x, 0f) else Velocity.Zero
}

@Composable
internal fun MainTabsPager(tabs: MainTabs, page: @Composable (Int) -> Unit) {
    val pager = tabs.pager
    val away by remember(pager) { derivedStateOf { pager.currentPage != 0 } }
    BackHandler(enabled = away) { tabs.go(0) }   // back goes Home first; there HomeBack takes over
    val focus = LocalFocusManager.current
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { focus.clearFocus() } }
    // never left standing between two tabs
    LaunchedEffect(pager) { snapshotFlow { !pager.isScrollInProgress && pager.currentPageOffsetFraction != 0f }.collect { if (it) pager.animateScrollToPage(pager.currentPage) } }
    // no stretch at the first and last tab
    HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { alpha = tabs.shown.value }, key = { it }, overscrollEffect = null) { index ->
        val rows = remember { RowsFirst() }
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).nestedScroll(rows)
                .pointerInput(rows) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); rows.rowMoved = false } },
        ) { page(index) }
    }
}
