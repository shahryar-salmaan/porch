package com.porch.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-memory notification lists for one account. Accessed on the main thread. */
internal class NotificationCache {
    // A new activation gets a new identity, even when switching away and back.
    class Session(val accountId: String, val profileId: String)
    class Request(val session: Session)

    private val active = MutableStateFlow<Session?>(null)
    val session = active.asStateFlow()
    private val lists = mutableMapOf<String, List<NotificationRow>>()
    private var latest: Request? = null

    fun activate(accountId: String, profileId: String) {
        val previous = active.value
        if (previous != null && previous.accountId == accountId && previous.profileId == profileId) return
        if (previous?.accountId != accountId) lists.clear()
        latest = null
        active.value = Session(accountId, profileId)
    }

    fun clear() {
        latest = null
        lists.clear()
        active.value = null
    }

    fun isActive(session: Session): Boolean = active.value === session

    fun rows(session: Session): List<NotificationRow>? =
        if (isActive(session)) lists[session.profileId] else null

    fun begin(session: Session): Request? {
        if (!isActive(session)) return null
        return Request(session).also { latest = it }
    }

    fun complete(request: Request, result: Result<List<NotificationRow>>): Boolean {
        if (latest !== request) return false
        result.onSuccess { lists[request.session.profileId] = it }
        return true
    }

    fun markRead(request: Request): Boolean {
        if (latest !== request) return false
        val rows = lists[request.session.profileId] ?: return false
        lists[request.session.profileId] = rows.map { it.copy(read = true) }
        return true
    }

    fun update(session: Session, transform: (List<NotificationRow>) -> List<NotificationRow>): Boolean {
        if (!isActive(session)) return false
        // A response that started before this local mutation must not restore removed rows.
        latest = null
        lists[session.profileId] = transform(lists[session.profileId].orEmpty())
        return true
    }
}
