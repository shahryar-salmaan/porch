package com.porch.app.ui.chats

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState

/**
 * Brings row [index] to the middle of the screen (the message a reply answers, a pinned one, a search result).
 * One taller than the screen shows its beginning. Rows near either end stop where the list ends.
 */
internal suspend fun LazyListState.animateToMiddle(index: Int) {
    fun row() = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    // not on screen yet: its height isn't known, so go near the middle first
    if (row() == null) animateScrollToItem(index, -(layoutInfo.viewportEndOffset * 2 / 5))
    val r = row() ?: return
    val from = layoutInfo.viewportStartOffset
    val to = layoutInfo.viewportEndOffset
    val off = if (r.size <= to - from) r.offset + r.size / 2 - (from + to) / 2
        else if (layoutInfo.reverseLayout) r.offset + r.size - to else r.offset - from
    if (off != 0) animateScrollBy(off.toFloat())
}
