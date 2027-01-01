package com.porch.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.porch.app.data.Comment
import com.porch.app.data.FeedPost
import com.porch.app.data.MentionSuggestion

/** The people of a post's conversation: who commented last, then the post's author. They are offered first when writing "@". */
@Composable
internal fun rememberThreadPeople(post: FeedPost?, comments: List<Comment>?, meId: String): List<MentionSuggestion> = remember(post?.id, comments, meId) {
    (comments.orEmpty().asReversed().mapNotNull { it.author }.map { MentionSuggestion(it.id, it.username, it.displayName.ifBlank { it.username }, it.avatarUrl, it.verified) } +
        listOfNotNull(post?.authorId?.let { MentionSuggestion(it, post.authorUsername, post.authorName.ifBlank { post.authorUsername }, post.authorAvatar) }))
        .filter { it.id != meId && it.username.isNotBlank() }.distinctBy { it.id }.take(12)
}
