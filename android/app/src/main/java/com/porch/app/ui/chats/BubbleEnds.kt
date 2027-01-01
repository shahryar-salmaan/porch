package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import com.porch.app.data.LinkPreviews
import com.porch.app.data.Message

/**
 * The drawings on top of a shop bubble belong to the first message in a row, those below to the last. What comes before or after
 * and wears no bubble doesn't count: typing dots, a photo, a sticker, a card. The drawings vanished with them (the owner's video,
 * 2 Jan 2027). The website does the same (bubbleEnds.js, same examples in both tests).
 */
data class BubbleEnds(val above: Boolean = false, val below: Boolean = false)
val LocalBubbleEnds = compositionLocalOf { BubbleEnds() }

@Composable
fun bubbleEnds(prev: Message?, next: Message?): BubbleEnds = remember(prev, next) { BubbleEnds(!wearsBubble(prev), !wearsBubble(next)) }

/** Words and voice messages wear a bubble; photos, cards and big emoji have a look of their own. */
fun wearsBubble(m: Message?): Boolean {
    if (m == null || m.kind == "system" || m.deletedAt != null || m.poll != null || m.call != null || m.coins != null) return false
    if (m.audioUrl != null) return true
    val words = if (m.imageUrl == null) NoteReply.parse(m.body)?.reply ?: m.body else com.porch.app.data.Videos.words(m)
    if (m.imageUrl != null) return words.isNotBlank()   // the words under a photo
    if (onlyEmoji(words) || LinkPreviews.isOnlyLink(words) || GameInvite.parse(words) != null) return false
    return m.replyTo != null || (com.porch.app.ui.components.sharedPostId(words) == null && com.porch.app.ui.components.sharedProfileName(words) == null &&
        com.porch.app.ui.components.sharedGroup(words) == null)
}
