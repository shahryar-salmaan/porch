package com.porch.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.FriendRow
import com.porch.app.ui.components.Emoji
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.components.SheetSearch
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

/** One tap instead of typing. A post says "feeling happy 😊": the word and its emoji are saved together, so every app shows both. */
internal val FEELINGS = listOf(
    "happy" to "😊", "loved" to "🥰", "excited" to "🤩", "grateful" to "🙏", "blessed" to "😇", "proud" to "😌", "chill" to "😎", "amused" to "😂",
    "in love" to "😍", "celebrating" to "🥳", "motivated" to "💪", "hopeful" to "🌱", "sad" to "😢", "heartbroken" to "💔", "lonely" to "😔", "tired" to "😴",
    "stressed" to "😩", "worried" to "😟", "angry" to "😡", "bored" to "😑", "sick" to "🤒", "hungry" to "😋", "confused" to "😕", "nostalgic" to "🥹",
)

/** What fits the typed word; words of your own are always possible. */
internal fun feelingsFor(typed: String) = typed.trim().let { t -> FEELINGS.filter { t.isEmpty() || it.first.contains(t, ignoreCase = true) } }

@Composable
internal fun FeelingSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    PorchSheet("How are you feeling?", scroll = false, onDismiss = onDismiss) { close -> FeelingBody(typed, { typed = it.take(60) }) { f -> close { onPick(f) } } }
}

@Composable
internal fun ColumnScope.FeelingBody(typed: String, onType: (String) -> Unit, onPick: (String) -> Unit) {
    SheetSearch(typed, onType, "Search, or use your own words")
    val own = typed.trim(); val found = feelingsFor(typed)
    if (own.isNotEmpty() && found.none { it.first.equals(own, ignoreCase = true) })
        Row(Modifier.fillMaxWidth().clickable { onPick(own) }.heightIn(min = 56.dp).padding(horizontal = Space.xl), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Edit, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Use \"$own\"", Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    LazyVerticalGrid(GridCells.Fixed(4), Modifier.weight(1f, false).heightIn(min = 160.dp).padding(horizontal = Space.md)) {
        items(found, key = { it.first }) { (word, emoji) ->
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onPick("$word $emoji") }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Emoji(emoji, 34.dp)
                Spacer(Modifier.height(6.dp))
                Text(word.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "Rina", "Rina and Sami", "Rina and 2 others" */
internal fun withWhom(names: List<String>) = when (names.size) { 0 -> ""; 1 -> names[0]; 2 -> names.joinToString(" and "); else -> "${names[0]} and ${names.size - 1} others" }

/** What a new post says besides its words: small pieces beside each other, above the words, so nothing moves while writing. Tap to change, the cross takes it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PostPieces(
    feeling: String, place: String, tagged: List<FriendRow>, onFeeling: () -> Unit, onPlace: () -> Unit, onTags: () -> Unit,
    noFeeling: () -> Unit, noPlace: () -> Unit, noTags: () -> Unit,
) {
    if (feeling.isBlank() && place.isBlank() && tagged.isEmpty()) return
    FlowRow(Modifier.fillMaxWidth().padding(top = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (feeling.isNotBlank()) Piece(PorchIcons.Smile, ToolYellow, "Feeling $feeling", "feeling", onFeeling, noFeeling)
        if (place.isNotBlank()) Piece(PorchIcons.Place, ToolRed, place, "location", onPlace, noPlace)
        if (tagged.isNotEmpty()) Piece(PorchIcons.People, ToolBlue, "With " + withWhom(tagged.map { it.displayName }), "tagged friends", onTags, noTags)
    }
}

@Composable
private fun Piece(icon: ImageVector, tint: Color, text: String, what: String, onChange: () -> Unit, onRemove: () -> Unit) = Row(
    Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(onClickLabel = "Change the $what", onClick = onChange).padding(start = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(18.dp), tint = tint)
    Text(text, Modifier.padding(start = 8.dp).widthIn(max = 230.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Icon(PorchIcons.Close, "Remove the $what", Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRemove).padding(start = 6.dp, end = 10.dp).padding(vertical = 12.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Nobody found among your friends: says who can be picked, and when it is somebody you know who isn't a friend (yet). */
internal fun nobodyFound(typed: String, others: List<FriendRow>): String {
    val q = typed.trim()
    val known = others.firstOrNull { it.displayName.contains(q, true) || it.username.contains(q, true) }
    return if (known != null) "${known.displayName} isn't your friend on Porch yet. Only friends can be picked." else "No friend called \"$q\". Only friends can be picked."
}
