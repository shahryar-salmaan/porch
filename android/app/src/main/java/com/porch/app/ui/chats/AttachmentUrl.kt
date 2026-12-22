package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import com.porch.app.data.AppState
import com.porch.app.data.Repo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun attachmentUrl(ref: String?): String? {
    if (ref == null || !ref.startsWith("chat-media/")) return ref
    val cache = AppState.chatAttachmentLinks
    val viewer by cache.session.collectAsState()
    val session = viewer ?: return null
    return key(session, ref) {
        // A row remount should display its existing link immediately rather than sign a
        // different URL (and create a new Coil request) every time it scrolls into view.
        produceState(cache.get(session, ref)?.url, session, ref) {
            while (cache.isActive(session)) {
                var link = cache.get(session, ref)
                if (link == null) {
                    val started = cache.startedAt()
                    val url = try {
                        Repo.chatLink(ref)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) { null }
                    if (!cache.isActive(session)) break
                    link = url?.let { cache.remember(session, ref, it, started) }
                        ?: cache.get(session, ref)
                }
                value = link?.url
                delay(link?.let { cache.remaining(it).coerceAtLeast(1) } ?: 30_000L)
            }
        }.value
    }
}
