package com.porch.app.ui.components

import androidx.compose.foundation.BorderStroke
import kotlinx.coroutines.delay
import com.porch.app.data.attempt
import com.porch.app.data.Repo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
 * Blue words on a soft rounded patch, never underlined (an underline means a web address). In messages: "@Name", bold, no patch.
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

/**
 * While you type: an @name turns blue as soon as it is long enough to be one, and a finished one ([names]: username to name)
 * shows the person's name, as it will look once sent. The words themselves keep the username.
 */
@Composable
internal fun rememberMentionInk(names: Map<String, String> = emptyMap(), chat: Boolean = false): OutputTransformation {
    val blue = mentionBlue()
    return remember(blue, names, chat) {
        OutputTransformation {
            val all = mentionRegex.findAll(asCharSequence().toString()).toList()
            for (m in all.asReversed()) {
                val name = names[m.groupValues[1].lowercase()]?.let { if (chat && !it.startsWith("@")) "@$it" else it }
                if (name == null) addStyle(SpanStyle(color = blue), m.range.first, m.range.last + 1)
                else {
                    replace(m.range.first, m.range.last + 1, name)
                    addStyle(SpanStyle(color = blue, fontWeight = FontWeight.SemiBold), m.range.first, m.range.first + name.length)
                }
            }
        }
    }
}

/** Backspace right behind a finished @name takes the whole name, never one letter of it. */
internal class WholeNames(private val known: () -> Set<String>) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        val old = originalText; val at = originalSelection.start - 1
        if (!originalSelection.collapsed || at < 0 || length != old.length - 1) return
        val from = com.porch.app.data.Mentioning.wholeBefore(old.toString(), at + 1, known()) ?: return
        if (asCharSequence().toString() != old.removeRange(at, at + 1).toString()) return
        replace(from, at, "")
        placeCursorBeforeCharAt(from)
    }
}

/** The people offered while an @name is being typed: made with [rememberMentions], shown by [MentionsOver] or [MentionList]. */
@Stable
internal class Mentions {
    var people by mutableStateOf<List<MentionSuggestion>>(emptyList())
    var typed by mutableStateOf<String?>(null)
    /** Finished names in the box: username (small letters) to what is shown. */
    var names by mutableStateOf<Map<String, String>>(emptyMap())
    /** Chosen from the list in this box. */
    val chosen = HashMap<String, String>()
    var pick: (MentionSuggestion) -> Unit = {}
    val open get() = typed != null && people.isNotEmpty()
}

/** What the server answered lately, so the same letters need no second question. */
private object AskedMentions {
    private val kept = object : LinkedHashMap<String, List<MentionSuggestion>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MentionSuggestion>>?) = size > 40
    }
    fun get(key: String) = kept[key]
    fun put(key: String, people: List<MentionSuggestion>) { kept[key] = people }
}

private val EVERYONE_ROW = MentionSuggestion("chat-everyone", EVERYONE, "Everyone in this chat")

/**
 * Who to offer for the text in a box. [localPeople] are on the phone already (a chat's members): nobody else is asked for.
 * [nearby] are the people of this conversation (who commented): offered first, before the server's answer.
 */
@Composable
internal fun rememberMentions(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, chatId: String? = null, allowEveryone: Boolean = false,
    localPeople: List<MentionSuggestion>? = null, nearby: List<MentionSuggestion> = emptyList(),
): Mentions {
    val m = remember { Mentions() }
    val now by rememberUpdatedState(value); val change by rememberUpdatedState(onValueChange)
    m.pick = { s ->
        val typed = m.typed
        if (typed != null) {
            val end = now.selection.start.coerceAtMost(now.text.length); val start = (end - typed.length - 1).coerceAtLeast(0)
            m.chosen[s.username.lowercase()] = if (s.id == EVERYONE_ROW.id) "@$EVERYONE" else s.displayName.ifBlank { "@${s.username}" }
            change(TextFieldValue(now.text.substring(0, start) + "@${s.username} " + now.text.substring(end).removePrefix(" "), TextRange(start + s.username.length + 2)))
            m.people = emptyList(); m.typed = null
        }
    }
    // the names to show: chosen ones, and others once something stands behind them
    val names = if ('@' !in value.text) emptyMap() else buildMap {
        for (f in mentionRegex.findAll(value.text)) {
            val u = f.groupValues[1].lowercase(); val next = value.text.getOrNull(f.range.last + 1)
            val name = m.chosen[u] ?: if (next == null || !(next.isWhitespace() || next in ",!?)")) null
                else if (u == EVERYONE) "@$EVERYONE".takeIf { allowEveryone }
                else localPeople?.firstOrNull { it.username.equals(u, true) }?.displayName ?: com.porch.app.data.MentionNames.of(u)
            if (!name.isNullOrBlank()) put(u, name)
        }
    }
    val typed = com.porch.app.data.Mentioning.typing(value.text, value.selection.start)?.takeIf { value.selection.collapsed && it.lowercase() !in names }
    SideEffect { if (m.names != names) m.names = names; if (m.typed != typed) m.typed = typed }
    LaunchedEffect(typed, chatId, allowEveryone, localPeople, nearby) {
        if (typed == null) { m.people = emptyList(); return@LaunchedEffect }
        val everyone = if (allowEveryone && EVERYONE.startsWith(typed, ignoreCase = true)) listOf(EVERYONE_ROW) else emptyList()
        fun fit(list: List<MentionSuggestion>) = everyone + com.porch.app.data.Mentioning.fitting(typed, list)
        if (!localPeople.isNullOrEmpty()) { m.people = fit(localPeople).take(60); return@LaunchedEffect }
        val key = "${com.porch.app.data.AppState.me?.id}/$chatId/${typed.lowercase()}"
        val known = AskedMentions.get(key)
        // who still fits stays in sight while the server looks: the list never goes away between two letters
        m.people = fit((nearby + known.orEmpty() + m.people.filter { it.id != EVERYONE_ROW.id }).distinctBy { it.id }).take(20)
        if (known != null) return@LaunchedEffect
        delay(180)
        attempt { Repo.mentionSuggestions(typed, chatId) }.onSuccess { found ->
            AskedMentions.put(key, found)
            val near = com.porch.app.data.Mentioning.fitting(typed, nearby).map { n -> found.firstOrNull { it.id == n.id } ?: n }
            m.people = (everyone + near + found.filterNot { allowEveryone && it.username == EVERYONE }).distinctBy { it.id }
        }
    }
    return m
}

/**
 * The people to choose from, above [content] (the row with the box) and over what stands there: the box keeps its place and its
 * size, and nothing behind moves. In a chat heads window with the keyboard up the list once covered the box itself.
 */
@Composable
internal fun MentionsOver(mentions: Mentions, modifier: Modifier = Modifier, color: Color = Color.Unspecified, content: @Composable () -> Unit) = Layout(modifier = modifier, content = {
    Box { content() }
    if (mentions.open) MentionList(mentions.people, mentions.typed.orEmpty(), Modifier.padding(horizontal = Space.sm), color, mentions.pick)
}) { parts, c ->
    val row = parts[0].measure(c)
    val room = if (c.hasBoundedHeight) c.maxHeight - row.height else Int.MAX_VALUE
    val list = parts.getOrNull(1)?.measure(Constraints(minWidth = row.width, maxWidth = row.width, maxHeight = room.coerceIn(56.dp.roundToPx(), 264.dp.roundToPx())))
    layout(row.width, row.height) { row.place(0, 0); list?.place(0, -list.height) }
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

/** The people to choose from while typing "@name", each on one line. What you typed so far is blue in their usernames. */
@Composable
internal fun MentionList(people: List<MentionSuggestion>, query: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, onPick: (MentionSuggestion) -> Unit) {
    val blue = mentionBlue()
    val place = rememberLazyListState()
    LaunchedEffect(query) { place.scrollToItem(0) }   // other letters, other people: start at the best one
    Surface(
        color = color.takeOrElse { MaterialTheme.colorScheme.surfaceContainerHigh },
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().heightIn(max = 264.dp),
    ) {
        LazyColumn(state = place, contentPadding = PaddingValues(vertical = 6.dp)) {
            items(people, key = { it.id }) { s ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Mention") { onPick(s) }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.md),
                ) {
                    val all = s.id == "chat-everyone"
                    if (all) Box(
                        Modifier.size(36.dp).clip(CircleShape).background(blue.copy(alpha = 0.16f)), contentAlignment = Alignment.Center,
                    ) { Icon(PorchIcons.People, null, Modifier.size(20.dp), tint = blue) }
                    else Avatar(s.avatarUrl, s.displayName, 36.dp, id = s.id)
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        Box(Modifier.weight(1f, fill = false)) { NameLine(s.displayName, s.verified, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), of = s.id.takeIf { !all }) }
                        Text(typedInBlue("@${s.username}", query, blue), Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodyMedium,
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
