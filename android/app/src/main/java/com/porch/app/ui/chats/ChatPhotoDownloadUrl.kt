package com.porch.app.ui.chats

/** Private chat-media references require a short-lived URL. Public legacy URLs are already usable. */
internal suspend fun chatPhotoDownloadUrl(ref: String, sign: suspend (String) -> String): String =
    if (ref.startsWith("chat-media/")) sign(ref) else ref
