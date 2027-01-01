package com.porch.app.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.MutedWords
import com.porch.app.data.Said
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text

/**
 * A notification about a comment opens the post at that comment; "Reply" ([Asked.write]) also starts answering it.
 * Kept for the next post that opens only.
 */
internal object CommentToShow {
    data class Asked(val comment: Long, val write: Boolean)
    private var post = 0L
    private var asked: Asked? = null
    fun ask(postId: Long, commentId: Long, write: Boolean = false) { post = postId; asked = Asked(commentId, write) }
    /** Which comment to show on this post, told once. */
    fun take(postId: Long): Asked? = asked.takeIf { post == postId }.also { post = 0; asked = null }
}

/** The line with a comment's words; null when it has none to show (or a word you muted). The same as saidLine in src/lib/commentNotes.js. */
internal fun saidLine(said: Said, muted: List<String>): String? = when {
    MutedWords.match(said.body, muted) != null -> null
    said.body.isNotBlank() -> said.body.trim()
    said.photo -> "📷 Photo"
    else -> null
}

/** What they wrote, and with one person a heart and Reply right there: one comment in three was never answered (Dec 2026). */
@Composable
internal fun SaidIt(said: Said, onHeart: (() -> Unit)?, onReply: (() -> Unit)?) {
    val muted by MutedWords.words.collectAsState()
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    saidLine(said, muted)?.let {
        // your own words, which you know already, stand back
        if (said.yours) Text(it, style = MaterialTheme.typography.bodySmall, color = grey, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        else Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
    if (said.yours || onHeart == null || onReply == null) return
    Row(Modifier.offset(x = (-9).dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (said.mine == null) PorchIcons.Heart else PorchIcons.HeartFull, if (said.mine == null) "Love this comment" else "Remove reaction",
            Modifier.clip(CircleShape).clickable(onClick = onHeart).padding(9.dp).size(20.dp), tint = if (said.mine == null) grey else Color(0xFFFF3040),
        )
        Text("Reply", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = grey,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onReply).padding(horizontal = 12.dp, vertical = 9.dp))
    }
}
