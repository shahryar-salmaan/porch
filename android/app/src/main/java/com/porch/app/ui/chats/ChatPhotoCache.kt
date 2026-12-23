package com.porch.app.ui.chats

import coil3.intercept.Interceptor
import coil3.request.ImageResult
import com.porch.app.data.AppState

/**
 * A chat photo's private link is new every few minutes. Pictures are normally saved under their
 * link, so the same photo was downloaded again each time. This saves it under the photo itself
 * (and the profile looking at it, so nothing is shared between profiles).
 */
object ChatPhotoCache : Interceptor {
    /** Stands in for the link while it is being fetched: finds the saved copy, never goes online. */
    const val SAVED_ONLY = "https://porch.invalid/"

    fun key(url: String, viewer: String?): String? {
        if (viewer == null) return null
        val signed = url.startsWith(SAVED_ONLY) || "/object/sign/chat-media/" in url
        if (!signed || "chat-media/" !in url) return null
        return "chat-photo/$viewer/" + url.substringAfter("chat-media/").substringBefore('?')
    }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val key = (chain.request.data as? String)?.let { key(it, AppState.me?.id) } ?: return chain.proceed()
        return chain.withRequest(chain.request.newBuilder().diskCacheKey(key).memoryCacheKey(key).build()).proceed()
    }
}
