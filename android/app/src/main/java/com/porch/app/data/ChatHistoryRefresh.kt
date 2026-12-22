package com.porch.app.data

import java.util.concurrent.atomic.AtomicBoolean

/** A message event must not be lost if a later non-message event wins conflation. */
internal class PendingChatHistoryChange {
    private val pending = AtomicBoolean(false)

    fun record() { pending.set(true) }
    fun consume(): Boolean = pending.getAndSet(false)
}

internal fun shouldRefreshChatHistory(
    loaded: Boolean,
    revision: Int,
    checkedRevision: Int,
    resumes: Int,
    checkedResume: Int,
): Boolean = loaded && (revision != checkedRevision || (resumes > 1 && resumes != checkedResume))
