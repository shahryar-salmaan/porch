package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import com.porch.app.data.Repo
import kotlinx.coroutines.delay

@Composable
internal fun attachmentUrl(ref: String?): String? {
    if (ref == null || !ref.startsWith("chat-media/")) return ref
    return key(ref) {
        produceState<String?>(null, ref) {
            while (true) {
                val url = runCatching { Repo.chatLink(ref) }.getOrNull()
                if (url != null) value = url
                delay(if (url == null) 30_000L else 540_000L)
            }
        }.value
    }
}
