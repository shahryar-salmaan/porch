package com.porch.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.MentionSuggestion
import com.porch.app.ui.theme.Space

/*
 * How @names look, in one place: posts, comments, profiles, chats, and while you type.
 * Blue words on a soft rounded patch, never underlined (an underline means a web address).
 */

private val mentionRegex = Regex("(?<![A-Za-z0-9._@-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])")

/** The blue for @names and #tags: the feed's "Follow" blue, darker on a light page so it stays easy to read. */
@Composable
@ReadOnlyComposable
fun mentionBlue(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) FollowBlue else LightMentionBlue

/** Where the @names are in [text] (links made by RichText carry the tag "m:"). */
internal fun mentionRanges(text: AnnotatedString): List<IntRange> =
    text.getLinkAnnotations(0, text.length).mapNotNull { r ->
        (r.start until r.end).takeIf { (r.item as? LinkAnnotation.Clickable)?.tag?.startsWith("m:") == true }
    } + text.getStringAnnotations(EVERYONE, 0, text.length).map { it.start until it.end }

/** "@everyone" in a group: looks like a mention, but there is no profile to open. */
internal const val EVERYONE = "everyone"

/** One patch for each line a name is on: a name that wraps gets two. */
internal fun mentionPatches(layout: TextLayoutResult, ranges: List<IntRange>): List<Rect> = ranges.flatMap { r ->
    val end = minOf(r.last, layout.layoutInput.text.length - 1)
    if (r.first > end) emptyList()
    else (layout.getLineForOffset(r.first)..layout.getLineForOffset(end)).mapNotNull { line ->
        val from = maxOf(r.first, layout.getLineStart(line))
        val to = minOf(end, layout.getLineEnd(line, visibleEnd = true) - 1)
        if (from > to) return@mapNotNull null
        val a = layout.getBoundingBox(from); val b = layout.getBoundingBox(to)
        // measured from the letters, not the line, so a line with a big emoji doesn't get a tall patch
        val size = layout.layoutInput.style.fontSize.value * layout.layoutInput.density.density * layout.layoutInput.density.fontScale
        val base = layout.getLineBaseline(line)
        Rect(minOf(a.left, b.left), base - size * 0.98f, maxOf(a.right, b.right), base + size * 0.32f)
    }
}

internal fun DrawScope.drawMentionPatches(patches: List<Rect>, color: Color) {
    val side = 3.dp.toPx(); val corner = CornerRadius(6.dp.toPx())
    patches.forEach { drawRoundRect(color, Offset(it.left - side, it.top), Size(it.width + side * 2, it.height), corner) }
}

/** While you type: an @name turns blue as soon as it is long enough to be one. */
@Composable
internal fun rememberMentionInk(): OutputTransformation {
    val blue = mentionBlue()
    return remember(blue) {
        OutputTransformation {
            for (m in mentionRegex.findAll(asCharSequence())) addStyle(SpanStyle(color = blue), m.range.first, m.range.last + 1)
        }
    }
}

/** The same, for the older kind of text box (comments). */
@Composable
internal fun rememberMentionPaint(): VisualTransformation {
    val blue = mentionBlue()
    return remember(blue) {
        VisualTransformation { t ->
            TransformedText(buildAnnotatedString {
                append(t)
                for (m in mentionRegex.findAll(t)) addStyle(SpanStyle(color = blue), m.range.first, m.range.last + 1)
            }, OffsetMapping.Identity)
        }
    }
}

/** The people to choose from while typing "@name". What you typed so far is blue in their names. */
@Composable
internal fun MentionList(people: List<MentionSuggestion>, query: String, modifier: Modifier = Modifier, onPick: (MentionSuggestion) -> Unit) {
    val blue = mentionBlue()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().heightIn(max = 252.dp),
    ) {
        LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
            items(people, key = { it.id }) { s ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Mention") { onPick(s) }.padding(horizontal = Space.md, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.md),
                ) {
                    if (s.id == "chat-everyone") Box(
                        Modifier.size(40.dp).clip(CircleShape).background(blue.copy(alpha = 0.16f)), contentAlignment = Alignment.Center,
                    ) { Icon(PorchIcons.People, null, Modifier.size(22.dp), tint = blue) }
                    else Avatar(s.avatarUrl, s.displayName, 40.dp, id = s.id)
                    Column(Modifier.weight(1f)) {
                        NameLine(s.displayName, s.verified, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                        Text(typedInBlue("@${s.username}", query, blue), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (s.isFriend) Text("Friend", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun typedInBlue(name: String, query: String, blue: Color) = buildAnnotatedString {
    append(name)
    if (query.isNotEmpty() && name.startsWith("@$query", ignoreCase = true))
        addStyle(SpanStyle(color = blue, fontWeight = FontWeight.SemiBold), 0, query.length + 1)
}
