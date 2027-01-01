package com.porch.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.Emoji

/**
 * Emojis above the comment box, for a photo that is hard to find words for (only one photo in three got a comment, Dec 2026).
 * A tap puts one in the box; they go as soon as words are written. The same list and rules as src/lib/quickEmojis.js.
 */
internal object QuickEmojis {
    val LIST = listOf("❤️", "🔥", "😂", "😍", "👏", "😮", "😢", "🙌")
    fun show(text: String) = text.none { it.isLetterOrDigit() }
    /** Where the cursor is, or in place of what is selected. */
    fun add(t: TextFieldValue, emoji: String, most: Int = 500): TextFieldValue {
        val out = t.text.replaceRange(t.selection.min, t.selection.max, emoji)
        return if (out.length > most) t else TextFieldValue(out, TextRange(t.selection.min + emoji.length))
    }
}

@Composable
internal fun QuickEmojiRow(text: TextFieldValue, shown: Boolean, onText: (TextFieldValue) -> Unit) {
    if (!shown || !QuickEmojis.show(text.text)) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        QuickEmojis.LIST.forEach { e ->
            Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClickLabel = "Add to your comment") { onText(QuickEmojis.add(text, e)) }, contentAlignment = Alignment.Center) { Emoji(e, 26.dp) }
        }
    }
}
