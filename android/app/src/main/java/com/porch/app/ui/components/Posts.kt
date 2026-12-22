package com.porch.app.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.LocalTextStyle
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.porch.app.data.PostReaction
import com.porch.app.data.MyReactions
import com.porch.app.data.reactionEmoji
import com.porch.app.data.reactionName
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import com.porch.app.ui.theme.RepostGreen
import com.porch.app.ui.theme.LikeRed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.MentionSuggestion
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val tokenRegex = Regex("(?<![A-Za-z0-9._@-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])|(https?://[^\\s]+)|(?<![\\p{L}\\p{N}_&/#])#([\\p{L}\\p{M}\\p{N}_]{1,50})")

/**
 * @mentions and recognized Porch share links open in-app; other web addresses open in the browser.
 * The database records which real profile each mention points at; here the
 * username is enough to open it.
 */
@Composable
fun RichText(
    text: String,
    onMention: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
    onTextLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit = {},
    // chat bubbles pass their text colour: the theme colour can be the bubble's own colour (white on white)
    linkColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    mentionAccent: androidx.compose.ui.graphics.Color? = null,
    onPostLink: ((Long) -> Unit)? = null,
) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val openProfile by androidx.compose.runtime.rememberUpdatedState(onMention)
    val openPost by androidx.compose.runtime.rememberUpdatedState(onPostLink)
    val annotated: AnnotatedString = remember(text, linkColor, mentionAccent) {
        buildAnnotatedString {
            var last = 0
            for (m in tokenRegex.findAll(text)) {
                append(text.substring(last, m.range.first))
                val mention = m.groups[1]?.value
                if (mention != null) {
                    val styles = TextLinkStyles(SpanStyle(
                        color = mentionAccent ?: linkColor,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (mentionAccent != null) androidx.compose.ui.text.style.TextDecoration.Underline else null,
                    ))
                    withLink(LinkAnnotation.Clickable("m:$mention", styles) { openProfile(mention.lowercase()) }) { append(m.value) }
                } else if (m.groups[3] != null) {
                    // #hashtag: every post with it (a number alone, like #1, is not a tag)
                    val tag = m.groups[3]!!.value
                    if (tag.all { it.isDigit() }) append(m.value)
                    else withLink(LinkAnnotation.Clickable("t:$tag", TextLinkStyles(SpanStyle(color = mentionAccent ?: linkColor, fontWeight = FontWeight.Bold))) {
                        com.porch.app.ui.PendingLink.uri.value = android.net.Uri.Builder().scheme("porch").authority("tag")
                            .appendPath(tag.lowercase()).build()
                    }) { append(m.value) }
                } else {
                    val url = m.value.trimEnd('.', ',', ')', '!', '?')
                    val linkStyles = TextLinkStyles(SpanStyle(color = linkColor, fontWeight = FontWeight.Bold,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
                    withLink(LinkAnnotation.Clickable("u:$url", linkStyles) {
                        val target = com.porch.app.ui.porchWebLink(url, com.porch.app.BuildConfig.SITE_URL)
                        when {
                            target == null -> runCatching { uri.openUri(url) }
                            target.type == "u" -> openProfile(target.id)
                            target.type == "p" && openPost != null -> openPost?.invoke(target.id.toLong())
                            else -> {
                                val intent = android.content.Intent(context, com.porch.app.MainActivity::class.java)
                                    .setAction(android.content.Intent.ACTION_VIEW)
                                    .setData(android.net.Uri.parse(target.appUri()))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                        }
                    }) { append(url) }
                    append(m.value.removePrefix(url))
                }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
    val (withEmoji, inline) = rememberEmojiText(annotated)
    Text(withEmoji, style = style, modifier = modifier, inlineContent = inline, onTextLayout = onTextLayout)
}

/**
 * Text that wraps onto several lines is as wide as its longest line, not the whole space it
 * was given, so a chat bubble hugs its words like Messenger's. [content] draws the text and
 * reports its layout.
 */
@Composable
fun HugLines(content: @Composable (onLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit) -> Unit) {
    androidx.compose.ui.layout.SubcomposeLayout { c ->
        var widest = 0f
        var lines = 1
        val probe = subcompose("probe") {
            content { r -> lines = r.lineCount; widest = (0 until r.lineCount).maxOf { r.getLineRight(it) - r.getLineLeft(it) } }
        }.map { it.measure(c.copy(minWidth = 0)) }
        val full = probe.maxOfOrNull { it.width } ?: 0
        val w = kotlin.math.ceil(widest).toInt() + 1
        val placeables = if (lines > 1 && w < full) {
            subcompose("tight") { content {} }.map { it.measure(c.copy(minWidth = w, maxWidth = w)) }
        } else probe
        val width = placeables.maxOfOrNull { it.width } ?: 0
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, height) { placeables.forEach { it.place(0, 0) } }
    }
}

/**
 * A text box that suggests people while typing "@name". Choosing one puts
 * "@username " in the text. [chatId] limits suggestions to a chat's members.
 */
@Composable
fun MentionTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    chatId: String? = null,
    minLines: Int = 1,
    maxLines: Int = 6,
    maxLength: Int = 4000,
    pill: Boolean = false,
    fieldModifier: Modifier = Modifier,
    plain: Boolean = false,   // no box at all: just text on the page (the post writer)
    /** Pictures from the keyboard (GIFs, stickers) or pasted: the chat box takes them as a photo. */
    onImage: ((android.net.Uri) -> Unit)? = null,
    allowEveryone: Boolean = false,
    /** People already on the phone (a chat's members): suggestions come from them at once, with no trip to the server. */
    localPeople: List<MentionSuggestion>? = null,
) {
    var suggestions by remember { mutableStateOf<List<MentionSuggestion>>(emptyList()) }
    // the "@word" being typed right before the cursor
    val before = value.text.take(value.selection.start)
    val query = Regex("(?:^|\\s)@([A-Za-z0-9._-]{0,20})$").find(before)?.groupValues?.get(1)

    LaunchedEffect(query, chatId, allowEveryone) {
        if (query == null) { suggestions = emptyList(); return@LaunchedEffect }
        val everyone = if (allowEveryone && "everyone".startsWith(query, ignoreCase = true)) {
            listOf(MentionSuggestion("chat-everyone", "everyone", "Everyone in this chat"))
        } else emptyList()
        if (!localPeople.isNullOrEmpty()) {
            val q = query.lowercase()
            val starts = localPeople.filter { it.username.lowercase().startsWith(q) || it.displayName.lowercase().split(' ').any { w -> w.startsWith(q) } }
            val contains = if (q.isEmpty()) emptyList() else localPeople.filter { it !in starts && (q in it.username.lowercase() || q in it.displayName.lowercase()) }
            suggestions = everyone + (starts + contains).take(8)
            return@LaunchedEffect
        }
        suggestions = everyone
        delay(250)
        val people = attempt { Repo.mentionSuggestions(query, chatId) }.getOrDefault(emptyList())
        suggestions = everyone + people.filterNot { allowEveryone && it.username == "everyone" }
    }

    Column(modifier) {
        if (suggestions.isNotEmpty() && query != null) {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).padding(bottom = Space.xs),
            ) {
                LazyColumn {
                    items(suggestions, key = { it.id }) { s ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                val start = before.length - query.length - 1
                                val newText = value.text.substring(0, start) + "@${s.username} " + value.text.substring(value.selection.start)
                                val cursor = start + s.username.length + 2
                                onValueChange(TextFieldValue(newText, TextRange(cursor)))
                                suggestions = emptyList()
                            }.padding(horizontal = Space.md, vertical = Space.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(s.avatarUrl, s.displayName, 32.dp)
                            Spacer(Modifier.width(Space.sm))
                            Column(Modifier.weight(1f)) {
                                NameLine(s.displayName, s.verified, style = MaterialTheme.typography.bodyMedium)
                                Text("@${s.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (s.isFriend) Text("Friend", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        if ((pill || plain) && onImage != null) {
            ImageTextField(value, onValueChange, placeholder, minLines, maxLines, maxLength, fieldModifier, onImage, plain)
        } else if (pill || plain) {
            // A soft grey rounded box with no outline, like chat and comment boxes in modern apps.
            TextField(
                value = value,
                onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
                placeholder = { Text(placeholder, maxLines = if (plain) 3 else 1, overflow = TextOverflow.Ellipsis) },
                textStyle = if (plain) MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp) else LocalTextStyle.current,
                minLines = minLines,
                maxLines = maxLines,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = if (plain) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = if (plain) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = fieldModifier.fillMaxWidth().heightIn(min = 44.dp),
            )
        } else OutlinedTextField(
            value = value,
            onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
            placeholder = { Text(placeholder) },
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = fieldModifier.fillMaxWidth(),
        )
    }
}

/**
 * The chat box that also takes GIFs and stickers from the keyboard (and pasted pictures).
 * Keyboards only offer pictures to the newer kind of text box, which keeps its own text;
 * this keeps it in step with [value] both ways.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImageTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    minLines: Int,
    maxLines: Int,
    maxLength: Int,
    fieldModifier: Modifier,
    onImage: (android.net.Uri) -> Unit,
    plain: Boolean = false, // the post box: big text, no grey background
) {
    val state = androidx.compose.foundation.text.input.rememberTextFieldState(value.text, value.selection)
    val current by androidx.compose.runtime.rememberUpdatedState(value)
    val change by androidx.compose.runtime.rememberUpdatedState(onValueChange)
    val take by androidx.compose.runtime.rememberUpdatedState(onImage)
    // What this box sent out lately: when one of those comes back (maybe a little late, while
    // you type fast) it is not a change from outside and must not undo your typing.
    val sent = remember { ArrayDeque<TextFieldValue>() }
    LaunchedEffect(value) {
        if (sent.any { it === value }) return@LaunchedEffect
        if (state.text.toString() != value.text || state.selection != value.selection)
            state.edit { replace(0, length, value.text); selection = value.selection }
    }
    LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.text.toString() to state.selection }.collect { (t, sel) ->
            val v = current
            if (t != v.text || sel != v.selection) {
                val out = TextFieldValue(t, sel)
                sent.addLast(out); if (sent.size > 16) sent.removeFirst()
                change(out)
            }
        }
    }
    TextField(
        state = state,
        placeholder = { Text(placeholder, maxLines = if (plain) 3 else 1, overflow = TextOverflow.Ellipsis) },
        textStyle = if (plain) MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp) else LocalTextStyle.current,
        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(minLines, maxLines),
        inputTransformation = androidx.compose.foundation.text.input.InputTransformation.maxLength(maxLength),
        shape = RoundedCornerShape(24.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = if (plain) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = if (plain) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = fieldModifier.fillMaxWidth().heightIn(min = 44.dp)
            .contentReceiver { content ->
                if (!content.hasMediaType(MediaType.Image)) return@contentReceiver content
                var got = false
                content.consume { item ->
                    val uri = item.uri
                    if (uri != null && !got) { got = true; take(uri); true } else uri != null
                }
            },
    )
}

/** Who can see a post, with its icon and words. */
val AUDIENCES = listOf(
    "public" to "Public", "friends" to "Friends", "fof" to "Friends of friends",
    "only_me" to "Only me", "custom" to "Specific friends",
)
fun audienceLabel(a: String) = AUDIENCES.firstOrNull { it.first == a }?.second ?: "Public"
fun audienceIcon(a: String): ImageVector = when (a) {
    "friends" -> Icons.Outlined.Group
    "fof" -> Icons.Outlined.Groups
    "only_me" -> Icons.Outlined.Lock
    "custom" -> Icons.Outlined.Person
    else -> Icons.Outlined.Public
}

private const val SHORT = 420

/** One post in a list: author, text, photo, reactions, comments and reposts. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PostCard(
    post: FeedPost,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onChanged: (FeedPost?) -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    group: com.porch.app.data.Community? = null,
    canFollow: Boolean = false,
    onFollowed: () -> Unit = {},
    pinned: Boolean = false,
    onPin: (() -> Unit)? = null,
    canModerate: Boolean = false, // group admins and moderators, in their group
    onHide: (() -> Unit)? = null,     // home feeds: hide this post
    onSnooze: (() -> Unit)? = null,   // home feeds: snooze the author for 30 days
) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    // Comments slide up over the list (the post page still has them all under the post)
    var commentsOpen by remember(post.id) { mutableStateOf(false) }
    if (commentsOpen) com.porch.app.ui.home.CommentsSheet(post.id, onDismiss = { commentsOpen = false }, onOpenProfile = onOpenProfile)
    var reaction by remember(post.id, post.myReaction, post.likedByMe) {
        mutableStateOf((post.myReaction ?: if (post.likedByMe) "love" else null)?.let { if (it == "like") "love" else it })
    }
    var likes by remember(post.id, post.likeCount) { mutableStateOf(post.likeCount) }
    var reposted by remember(post.id, post.repostedByMe) { mutableStateOf(post.repostedByMe) }
    var reposts by remember(post.id, post.repostCount) { mutableStateOf(post.repostCount) }
    var busy by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(false) }
    var bookmarking by remember(post.id) { mutableStateOf(false) }
    var bookmarkId by remember(post.id, post.bookmarkId) { mutableStateOf(post.bookmarkId) }
    var collectionOpen by remember(post.id) { mutableStateOf(false) }
    if (collectionOpen) CollectionDialog(post.collection, onDismiss = { collectionOpen = false }) { name ->
        collectionOpen = false
        scope.launch {
            attempt { Repo.setSavedCollection(post.id, name) }
                .onSuccess { onChanged(post.copy(bookmarkId = bookmarkId, collection = name)); AppState.toast(if (name == null) "Taken out of the collection" else "Added to $name") }
                .onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    var menu by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var allEmojis by remember { mutableStateOf(false) }
    var repostMenu by remember { mutableStateOf(false) }
    var showReactions by remember { mutableStateOf(false) }
    var more by remember(post.id) { mutableStateOf(expanded) }
    var pop by remember { mutableStateOf(0) }
    var heart by remember { mutableStateOf(0) }
    var viewing by remember(post.id) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var commentSetting by remember { mutableStateOf(false) }
    var staffRemove by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var editedBody by remember(post.id) { mutableStateOf<String?>(null) }
    var showHistory by remember(post.id) { mutableStateOf(false) }
    if (showHistory) EditHistoryDialog(post.id, editedBody ?: post.body) { showHistory = false }
    var reporting by remember { mutableStateOf(false) }
    val mine = post.authorId == me.id
    val canRepost = post.audience == "public" && post.communityId == null

    fun react(kind: String?) {
        if (busy) return
        val before = reaction
        busy = true
        reaction = kind
        likes += (if (kind != null) 1 else 0) - (if (before != null) 1 else 0)
        scope.launch {
            attempt { Repo.setReaction(post.id, me.id, kind, hadOne = before != null) }.onFailure {
                reaction = before
                likes += (if (before != null) 1 else 0) - (if (kind != null) 1 else 0)
                AppState.toast(Errors.message(it))
            }
            busy = false
        }
    }

    fun changeOptions(audience: String? = null, hidden: Boolean? = null) {
        scope.launch {
            attempt { Repo.setPostOptions(post.id, audience, hidden) }
                .onSuccess {
                    onChanged(post.copy(audience = audience ?: post.audience, hiddenFromProfile = hidden ?: post.hiddenFromProfile))
                    AppState.toast(if (hidden != null) (if (hidden) "Hidden from your profile" else "Shown on your profile") else "Saved")
                }
                .onFailure { AppState.toast(Errors.message(it)) }
        }
    }

    Column(modifier.fillMaxWidth().clickable { onOpenPost(post.id) }) {
        Column(Modifier.padding(start = Space.lg, end = Space.sm, top = Space.md, bottom = Space.xs)) {
            if (pinned) Text("Pinned post", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            post.repostedBy?.let { who ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 28.dp, bottom = Space.xs)) {
                    Icon(Icons.Outlined.Repeat, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(if (who.id == me.id) "You reposted" else "${who.displayName} reposted",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.authorAvatar, post.authorName, 42.dp, Modifier.clip(CircleShape).clickable { onOpenProfile(post.authorUsername) })
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    // Name, then "› Group" for group posts, then a blue "· Follow" on For You.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f, fill = false).clickable { onOpenProfile(post.authorUsername) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NameLine(post.authorName, post.authorVerified, post.authorIsBot)
                                BadgeIcons(post.authorId)
                            }
                        }
                        if (group != null) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "posted in",
                                modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                                    .clickable { com.porch.app.ui.PendingLink.uri.value = android.net.Uri.parse("porch://g/${group.slug}") },
                            )
                        }
                        AnimatedVisibility(visible = canFollow && !mine, enter = fadeIn(), exit = fadeOut() + shrinkHorizontally()) {
                            Text(
                                " · Follow", style = MaterialTheme.typography.titleSmall, color = FollowBlue, maxLines = 1,
                                modifier = Modifier.clickable(enabled = !following) {
                                    following = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        attempt { Repo.setFollowing(me.id, post.authorId, true) }
                                            .onSuccess { onFollowed(); AppState.toast("You follow ${post.authorName} now") }
                                            .onFailure { AppState.toast(Errors.message(it)) }
                                        following = false
                                    }
                                },
                            )
                        }
                    }
                    // one line: a long username is cut with "…" instead of pushing things down
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "@${post.authorUsername}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            " · ${timeAgo(post.createdAt)} · ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        if (post.editedAt != null || editedBody != null) {
                            // tap "Edited" to see what the post said before
                            Text(
                                "Edited",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                                maxLines = 1,
                                modifier = Modifier.clickable(onClickLabel = "See edit history") { showHistory = true },
                            )
                            Text(" · ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            audienceIcon(post.audience), contentDescription = audienceLabel(post.audience),
                            modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (mine && post.hiddenFromProfile) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.VisibilityOff, "Hidden from your profile", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                // The menu sits in the same Box as the button, so it opens right under the dots.
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreHoriz, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (bookmarkId == null) "Save post" else "Remove from saved posts") },
                            leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, null) },
                            enabled = !bookmarking,
                            onClick = {
                                menu = false
                                bookmarking = true
                                scope.launch {
                                    attempt { Repo.setPostSaved(post.id, me.id, bookmarkId == null) }
                                        .onSuccess {
                                            bookmarkId = it
                                            onChanged(post.copy(bookmarkId = it))
                                            if (it == null) AppState.toast("Removed from saved posts")
                                            else AppState.toast("Post saved", "Add to collection") { collectionOpen = true }
                                        }
                                        .onFailure { AppState.toast(Errors.message(it)) }
                                    bookmarking = false
                                }
                            },
                        )
                        if (bookmarkId != null) DropdownMenuItem(
                            text = { Text(if (post.collection == null) "Add to collection" else "Move to another collection") },
                            leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, null) },
                            onClick = { menu = false; collectionOpen = true },
                        )
                        if (likes > 0) {
                            DropdownMenuItem(text = { Text("See reactions") }, leadingIcon = { Icon(Icons.Outlined.FavoriteBorder, null) },
                                onClick = { menu = false; showReactions = true })
                        }
                        if (mine) {
                            if (post.communityId == null) {
                                if (onPin != null && !post.hiddenFromProfile) DropdownMenuItem(
                                    text = { Text(if (pinned) "Unpin from profile" else "Pin to profile") },
                                    onClick = { menu = false; onPin() })
                                Text("Who can see this", style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs))
                                AUDIENCES.filter { it.first != "custom" || post.audience == "custom" }.forEach { (key, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        leadingIcon = { Icon(audienceIcon(key), null) },
                                        trailingIcon = { if (post.audience == key) Icon(Icons.Filled.Check, "Chosen") },
                                        onClick = { menu = false; if (key != post.audience) changeOptions(audience = key) },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (post.hiddenFromProfile) "Show on my profile" else "Hide from my profile") },
                                    leadingIcon = { Icon(if (post.hiddenFromProfile) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null) },
                                    onClick = { menu = false; changeOptions(hidden = !post.hiddenFromProfile) },
                                )
                            }
                            DropdownMenuItem(text = { Text("Who can comment") }, leadingIcon = { Icon(Icons.Outlined.ChatBubbleOutline, null) },
                                onClick = { menu = false; commentSetting = true })
                            DropdownMenuItem(text = { Text("Edit post") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                onClick = { menu = false; editing = true })
                            DropdownMenuItem(text = { Text("Delete post") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                onClick = { menu = false; confirmDelete = true })
                        } else {
                            if (onHide != null) DropdownMenuItem(text = { Text("Hide post") }, leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
                                onClick = { menu = false; onHide() })
                            if (onSnooze != null) DropdownMenuItem(text = { Text("Snooze ${post.authorName} for 30 days") },
                                leadingIcon = { Icon(Icons.Outlined.Schedule, null) }, onClick = { menu = false; onSnooze() })
                            DropdownMenuItem(text = { Text("Report post") }, leadingIcon = { Icon(Icons.Outlined.Flag, null) },
                                onClick = { menu = false; reporting = true })
                            if (canModerate) DropdownMenuItem(
                                text = { Text("Remove from group", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; confirmDelete = true })
                            else if (me.can("content.remove")) DropdownMenuItem(
                                text = { Text("Remove (staff)", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; staffRemove = true })
                        }
                        if (me.can("content.boost")) {
                            HorizontalDivider()
                            Text("For You reach", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs))
                            com.porch.app.data.REACH_LEVELS.forEach { (v, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    trailingIcon = { if (post.boost == v) Icon(Icons.Filled.Check, "Chosen") },
                                    onClick = {
                                        menu = false
                                        scope.launch {
                                            attempt { Repo.setPostBoost(post.id, v) }
                                                .onSuccess { AppState.toast("Reach: ${label.lowercase()}"); onChanged(post.copy(boost = v)) }
                                                .onFailure { AppState.toast(Errors.message(it)) }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            val body = editedBody ?: post.body
            if (body.isNotBlank()) {
                Spacer(Modifier.height(Space.sm))
                val long = body.length > SHORT + 40
                val shortText = post.imageUrl == null && post.quoteOf == null && post.poll == null && body.length <= 140
                RichText(if (long && !more) body.take(SHORT).trimEnd() + "…" else body, onMention = onOpenProfile,
                    modifier = Modifier.fillMaxWidth().padding(vertical = if (shortText) 12.dp else 0.dp),
                    mentionAccent = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) FollowBlue else LightMentionBlue,
                    style = if (shortText) MaterialTheme.typography.titleLarge.copy(lineHeight = 30.sp) else MaterialTheme.typography.bodyLarge)
                if (long) {
                    Text(
                        if (more) "Show less" else "Show more",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { more = !more }.padding(vertical = Space.xs),
                    )
                }
            }
            post.poll?.let { PollCard(post.id, it) }
            if (body.isNotBlank() && post.imageUrl == null && post.quoteOf == null && post.poll == null) LinkPreviewCard(body)
            PostExtras(post, onOpenProfile)
            if (post.imageUrl != null) {
                Spacer(Modifier.height(Space.sm))
                val photos = post.photoUrls
                if (photos.size == 1) {
                    Box(contentAlignment = Alignment.Center) {
                        PostPhoto(photos.first(), onOpen = { viewing = photos.first() }, onLove = {
                            heart++
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (reaction == null) { pop++; react(MyReactions.quickKind) }
                        })
                        BigHeart(heart)
                    }
                } else {
                    val pager = rememberPagerState { photos.size }
                    Box {
                        HorizontalPager(pager, key = { photos[it] }) { index ->
                            Box(contentAlignment = Alignment.Center) {
                                PostPhoto(photos[index], fixedRatio = 1f, onOpen = { viewing = photos[index] }, onLove = {
                                    heart++
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (reaction == null) { pop++; react(MyReactions.quickKind) }
                                })
                                if (pager.currentPage == index) BigHeart(heart)
                            }
                        }
                        Text("${pager.currentPage + 1} / ${photos.size}",
                            color = Color.White, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                viewing?.let { url ->
                    PhotoViewer(url, onDismiss = { viewing = null }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.clip(CircleShape).clickable {
                                    val next = if (reaction == null) MyReactions.quickKind else null
                                    if (next != null) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); pop++ }
                                    react(next)
                                }.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                when (val r = reaction) {
                                    null -> if (MyReactions.quickKind == "love") Icon(Icons.Outlined.FavoriteBorder, "Love", Modifier.size(26.dp), tint = Color.White)
                                        else Text(MyReactions.quickEmoji, fontSize = 22.sp)
                                    "love" -> Icon(Icons.Filled.Favorite, "Remove reaction", Modifier.size(26.dp), tint = LikeRed)
                                    else -> Text(reactionEmoji(r), fontSize = 22.sp)
                                }
                                if (likes > 0) Text("  ${compactCount(likes)}", color = Color.White, style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(post.authorName, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            post.quoteOf?.let { q ->
                Spacer(Modifier.height(Space.sm))
                QuotedPost(q, onOpenPost)
            }
            Spacer(Modifier.height(Space.xs))
            // Threads-style row: each action is one round touch area with its count beside it.
            Row(Modifier.offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) {
                // Tap: love (or take your reaction away). Hold: choose another reaction.
                Box {
                    ActionPill(
                        onClick = {
                            val next = if (reaction == null) MyReactions.quickKind else null
                            if (next != null) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); pop++ }
                            react(next)
                        },
                        label = if (reaction == null) reactionName(MyReactions.quickKind) else "Remove reaction",
                        count = likes,
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); picker = true },
                        longClickLabel = "Choose a reaction",
                        pop = pop,
                    ) {
                        Crossfade(reaction, animationSpec = tween(150), label = "reaction") { r ->
                            when (r) {
                                null -> if (MyReactions.quickKind == "love") Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(22.dp))
                                    // your quick reaction, greyed until you use it
                                    else Text(MyReactions.quickEmoji, fontSize = 18.sp, modifier = Modifier.graphicsLayer { alpha = 0.55f })
                                "love" -> Icon(Icons.Filled.Favorite, null, Modifier.size(22.dp), tint = LikeRed)
                                else -> Text(reactionEmoji(r), fontSize = 18.sp)
                            }
                        }
                    }
                    DropdownMenu(offset = androidx.compose.ui.unit.DpOffset(0.dp, (-108).dp), expanded = picker, onDismissRequest = { picker = false }, shape = RoundedCornerShape(28.dp)) {
                        Row(Modifier.padding(horizontal = Space.sm)) {
                            MyReactions.set.forEachIndexed { i, (key, emoji) ->
                                // each emoji pops in a moment after the one before
                                val appear = remember { Animatable(0f) }
                                LaunchedEffect(Unit) { delay(i * 35L); appear.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)) }
                                val src = remember { MutableInteractionSource() }
                                val press = pressedScale(src, 1.25f)
                                Box(
                                    Modifier.size(if (MyReactions.set.size > 5) 42.dp else 48.dp).graphicsLayer { scaleX = appear.value * press; scaleY = appear.value * press; alpha = appear.value.coerceIn(0f, 1f) }
                                        .clip(CircleShape)
                                        .background(if (reaction == key) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                                        .clickable(interactionSource = src, indication = null) {
                                            picker = false
                                            val next = if (reaction == key) null else key
                                            if (next != null) pop++
                                            react(next)
                                        }
                                        .semantics { contentDescription = reactionName(key) },
                                    contentAlignment = Alignment.Center,
                                ) { Text(emoji, fontSize = 26.sp) }
                            }
                            // + : every emoji
                            Box(
                                Modifier.size(if (MyReactions.set.size > 5) 42.dp else 48.dp).padding(5.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .clickable { picker = false; allEmojis = true },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Filled.Add, "More emojis", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                if (allEmojis) EmojiPickerSheet(
                    selected = reaction?.let { reactionEmoji(it) },
                    onPick = { e ->
                        val key = com.porch.app.data.reactionKind(e)
                        val next = if (reaction == key) null else key
                        if (next != null) pop++
                        react(next)
                    },
                    onDismiss = { allEmojis = false },
                )
                ActionPill(onClick = { if (expanded) { com.porch.app.ui.home.CommentFocus.postId = post.id; onOpenPost(post.id) } else commentsOpen = true }, label = "Comments", count = post.commentCount) {
                    Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(21.dp))
                }
                if (canRepost) {
                    Box {
                        ActionPill(
                            onClick = { repostMenu = true }, label = "Repost or quote", count = reposts, enabled = !busy,
                            tint = if (reposted) RepostGreen else MaterialTheme.colorScheme.onSurface,
                        ) { Icon(Icons.Outlined.Repeat, null, Modifier.size(22.dp)) }
                        DropdownMenu(expanded = repostMenu, onDismissRequest = { repostMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (reposted) "Undo repost" else "Repost") },
                                leadingIcon = { Icon(Icons.Outlined.Repeat, null) },
                                onClick = {
                                    repostMenu = false
                                    val want = !reposted
                                    busy = true
                                    reposted = want; reposts += if (want) 1 else -1
                                    scope.launch {
                                        attempt { Repo.setReposted(post.id, me.id, want) }
                                            .onSuccess { AppState.toast(if (want) "Reposted to your profile" else "Repost removed") }
                                            .onFailure {
                                                reposted = !want; reposts += if (want) -1 else 1
                                                AppState.toast(Errors.message(it))
                                            }
                                        busy = false
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Quote: add your own words") },
                                leadingIcon = { Icon(Icons.Outlined.EditNote, null) },
                                onClick = { repostMenu = false; AppState.quote(post.id) },
                            )
                        }
                    }
                }
                var sending by remember { mutableStateOf(false) }
                ActionPill(onClick = { sending = true }, label = "Send to a friend", count = 0) {
                    Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(20.dp))
                }
                if (sending) SendPostSheet(post, onDismiss = { sending = false })
                // Other reactions than hearts: tap the little faces to see who reacted.
                val tops = post.topReactions.map { if (it == "like") "love" else it }.distinct().filter { it != "love" }
                if (likes > 0 && tops.isNotEmpty()) {
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).clickable { showReactions = true }.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy((-4).dp),
                    ) { tops.take(3).forEach { Text(reactionEmoji(it), fontSize = 14.sp) } }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
    }

    if (showReactions) ReactionsDialog(post.id, onOpenProfile) { showReactions = false }
    if (staffRemove) {
        var reason by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { staffRemove = false },
            title = { Text("Remove this post?") },
            text = {
                Column {
                    Text("It will be gone for everyone. The author gets a \"We removed your post\" notice with your reason. This is logged.")
                    Spacer(Modifier.height(Space.sm))
                    androidx.compose.material3.OutlinedTextField(reason, { reason = it.take(300) },
                        label = { Text("Reason (the author sees it)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    staffRemove = false
                    scope.launch {
                        attempt { Repo.modRemovePost(post.id, reason.trim()) }
                            .onSuccess { AppState.toast("Post removed"); onChanged(null) }
                            .onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { staffRemove = false }) { Text("Cancel") } },
        )
    }
    if (editing) {
        var text by remember { mutableStateOf(editedBody ?: post.body) }
        var saving by remember { mutableStateOf(false) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text("Edit post") },
            text = {
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(5000) },
                    minLines = 3, maxLines = 10, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                androidx.compose.material3.TextButton(enabled = !saving && (text.isNotBlank() || post.imageUrl != null) && text.trim() != (editedBody ?: post.body), onClick = {
                    saving = true
                    scope.launch {
                        attempt { Repo.editPost(post.id, text) }
                            .onSuccess { editedBody = text.trim(); editing = false; AppState.toast("Post updated"); onChanged(post.copy(body = text.trim(), editedAt = post.editedAt ?: "now")) }
                            .onFailure { AppState.toast(Errors.message(it)) }
                        saving = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
    if (commentSetting) WhoCanCommentDialog(post.id) { commentSetting = false }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this post?",
            text = "It will be gone for everyone, with its reactions and comments.",
            confirm = "Delete",
            danger = true,
            onConfirm = {
                scope.launch {
                    attempt { Repo.deletePost(post.id) }
                        .onSuccess { AppState.toast("Post deleted"); onChanged(null) }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (reporting) ReportDialog(onDismiss = { reporting = false }) { category, reason ->
        attempt { Repo.report(me.id, postId = post.id, category = category, reason = reason) }
    }
}

/** "feeling happy · at Dhaka · with Rina and Sami" under the text. */
@OptIn(ExperimentalFoundationApi::class)
/** Data saver is on and the phone is on mobile data: feed photos wait for a tap. */
@Composable
fun holdPhotos(): Boolean {
    val settings by com.porch.app.PorchApp.settings.flow.collectAsState(initial = com.porch.app.data.DeviceSettings())
    val metered by com.porch.app.data.Connectivity.metered.collectAsState()
    return settings.dataSaver && metered
}

/**
 * A feed photo. With Data saver on mobile data, only a photo already on the phone shows;
 * the rest show "Tap to load photo" and download when tapped.
 */
@Composable
fun SaverImage(
    url: String,
    contentDescription: String,
    contentScale: ContentScale,
    modifier: Modifier,
    onSuccess: ((coil3.compose.AsyncImagePainter.State.Success) -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
) {
    val hold = holdPhotos()
    var allowed by remember(url) { mutableStateOf(false) }
    var missing by remember(url, hold) { mutableStateOf(false) }
    val context = LocalContext.current
    val held = hold && !allowed
    val model = remember(url, held) {
        coil3.request.ImageRequest.Builder(context).data(url)
            .apply { if (held) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }
            .build()
    }
    Box(modifier.combinedClickable(
        onClick = { if (held && missing) allowed = true else onOpen?.invoke() },
        onClickLabel = if (held && missing) "Load photo" else "View photo",
        onDoubleClick = onDoubleClick,
    ), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = model, contentDescription = contentDescription, contentScale = contentScale,
            onSuccess = { missing = false; onSuccess?.invoke(it) },
            onError = { if (held) missing = true },
            modifier = Modifier.matchParentSize(),
        )
        if (held && missing) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Tap to load photo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PostPhoto(url: String, fixedRatio: Float? = null, onOpen: () -> Unit, onLove: () -> Unit) {
    var shape by remember(url) { mutableStateOf(com.porch.app.ui.chats.PhotoShapes.of(url)) }
    SaverImage(
        url = url,
        contentDescription = "Photo",
        contentScale = ContentScale.Crop,
        onSuccess = { state ->
            val size = state.painter.intrinsicSize
            if (fixedRatio == null && size.width > 0f && size.height > 0f) {
                val ratio = size.width / size.height
                com.porch.app.ui.chats.PhotoShapes.remember(url, ratio)
                shape = ratio
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(fixedRatio ?: (shape ?: 1.33f).coerceIn(0.8f, 2.4f))
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        onOpen = onOpen,
        onDoubleClick = onLove,
    )
}

@Composable
private fun PostExtras(post: FeedPost, onOpenProfile: (String) -> Unit) {
    val feeling = post.feeling?.takeIf { it.isNotBlank() }
    val place = post.location?.takeIf { it.isNotBlank() }
    if (feeling == null && place == null && post.tagged.isEmpty()) return
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val strong = MaterialTheme.colorScheme.onSurface
    val text = buildAnnotatedString {
        val parts = mutableListOf<() -> Unit>()
        if (feeling != null) parts += { append("feeling "); withStyle(SpanStyle(color = strong, fontWeight = FontWeight.Medium)) { append(feeling) } }
        if (place != null) parts += { append("at "); withStyle(SpanStyle(color = strong, fontWeight = FontWeight.Medium)) { append(place) } }
        if (post.tagged.isNotEmpty()) parts += {
            append("with ")
            post.tagged.forEachIndexed { i, t ->
                if (i > 0) append(if (i == post.tagged.lastIndex) " and " else ", ")
                withLink(LinkAnnotation.Clickable("t:${t.username}", TextLinkStyles(SpanStyle(color = strong, fontWeight = FontWeight.Medium))) {
                    onOpenProfile(t.username)
                }) { append(t.displayName) }
            }
        }
        parts.forEachIndexed { i, p -> if (i > 0) append(" · "); p() }
    }
    Spacer(Modifier.height(Space.xs))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = grey)
}

/** A small box showing the post that was quoted. */
@Composable
fun QuotedPost(id: Long, onOpenPost: (Long) -> Unit) {
    var p by remember(id) { mutableStateOf<FeedPost?>(null) }
    var gone by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        runCatching { Repo.post(id) }.onSuccess { p = it; gone = it == null }.onFailure { gone = true }
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(enabled = p != null) { onOpenPost(id) },
    ) {
        Column(Modifier.padding(Space.md)) {
            val q = p
            when {
                gone -> Text("This post isn't available", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                q == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(q.authorAvatar, q.authorName, 20.dp)
                        Spacer(Modifier.width(Space.xs))
                        Text(q.authorName, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Text(" · ${timeAgo(q.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (q.body.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(q.body, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    if (q.imageUrl != null) {
                        Spacer(Modifier.height(Space.xs))
                        if (holdPhotos()) SaverImage(q.imageUrl, "Photo", ContentScale.Crop,
                            Modifier.fillMaxWidth().height(160.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                        else AsyncImage(q.imageUrl, "Photo", contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).clip(MaterialTheme.shapes.small))
                    }
                }
            }
        }
    }
}

/** What a post said before each edit, newest first; the current text is at the top. */
@Composable
fun EditHistoryDialog(postId: Long, current: String?, onDismiss: () -> Unit) {
    var rows by remember(postId) { mutableStateOf<List<com.porch.app.data.PostEdit>?>(null) }
    var error by remember(postId) { mutableStateOf<String?>(null) }
    LaunchedEffect(postId) {
        com.porch.app.data.attempt { com.porch.app.data.Repo.postEdits(postId) }
            .onSuccess { rows = it }.onFailure { error = Errors.message(it) }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit history") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Close") } },
        text = {
            val list = rows
            when {
                error != null -> Text(error!!)
                list == null -> Box(Modifier.fillMaxWidth().padding(Space.lg), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
                else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    item {
                        HistoryVersion("Now", current, highlight = true)
                    }
                    if (list.isEmpty()) item {
                        Text("Earlier versions from before this feature weren't kept.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.sm))
                    }
                    items(list.size) { i ->
                        val e = list[i]
                        val whenText = runCatching {
                            java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT)
                                .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.parse(normalizeIso(e.replacedAt)))
                        }.getOrDefault(timeAgo(e.replacedAt))
                        HistoryVersion("${if (i == list.lastIndex) "Original · " else ""}replaced $whenText", e.body, highlight = false)
                    }
                }
            }
        },
    )
}

@Composable
private fun HistoryVersion(label: String, body: String?, highlight: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = Space.xs).clip(MaterialTheme.shapes.small)
        .background(if (highlight) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
        .padding(Space.md)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(body?.takeIf { it.isNotBlank() } ?: "(no text)", style = MaterialTheme.typography.bodyMedium)
    }
}

/** Everyone who reacted, with a tab per reaction. */
@Composable
fun ReactionsDialog(postId: Long, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) {
    var rows by remember { mutableStateOf<List<PostReaction>?>(null) }
    var tab by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(postId) { rows = runCatching { Repo.postReactions(postId) }.getOrDefault(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reactions") },
        text = {
            Column {
                val list = rows
                if (list == null) { SmallLoading(); return@Column }
                if (list.isEmpty()) { Text("Nothing to show"); return@Column }
                val kinds = list.groupBy { it.kind }.toList().sortedByDescending { it.second.size }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    FilterChip(selected = tab == null, onClick = { tab = null }, label = { Text("All ${list.size}") })
                    kinds.forEach { (k, l) -> FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text("${reactionEmoji(k)} ${l.size}") }) }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(list.filter { tab == null || it.kind == tab }, key = { it.profileId }) { r ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onDismiss(); onOpenProfile(r.username) }.padding(vertical = Space.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box {
                                Avatar(r.avatarUrl, r.displayName, 38.dp)
                                Text(reactionEmoji(r.kind), fontSize = 13.sp, modifier = Modifier.align(Alignment.BottomEnd))
                            }
                            Spacer(Modifier.width(Space.md))
                            Column(Modifier.weight(1f)) {
                                NameLine(r.displayName, r.verified, style = MaterialTheme.typography.bodyLarge)
                                Text("@${r.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private val reportCategories = listOf(
    "spam" to "Spam", "harassment" to "Bullying or harassment", "hate" to "Hate",
    "violence" to "Violence or threats", "nudity" to "Nudity", "misinformation" to "False information",
    "impersonation" to "Pretending to be someone", "self_harm" to "Self-harm", "other" to "Something else",
)

/** Asks why something is being reported, then sends it to the moderators. */
@Composable
fun ReportDialog(onDismiss: () -> Unit, send: suspend (String, String) -> Result<Unit>) {
    var category by remember { mutableStateOf("spam") }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report") },
        text = {
            Column {
                Text("Moderators will look at it. The person won't know who reported it.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(Space.sm))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    reportCategories.forEach { (k, label) ->
                        FilterChip(selected = category == k, onClick = { category = k }, label = { Text(label) })
                    }
                }
                OutlinedTextField(
                    value = reason, onValueChange = { reason = it.take(300) },
                    label = { Text("More details (optional)") }, modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    send(category, reason)
                        .onSuccess { AppState.toast("Thanks. Moderators will review it."); onDismiss() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            }) { Text("Send report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The blue used for "Follow" links in the feed. */
private val FollowBlue = androidx.compose.ui.graphics.Color(0xFF0095F6)
private val LightMentionBlue = androidx.compose.ui.graphics.Color(0xFF0066B8)

/** Who can comment on your post: everyone, your friends, or nobody (you always can). */
@Composable
fun WhoCanCommentDialog(postId: Long, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(postId) { current = attempt { Repo.whoCanComment(postId) }.getOrNull() ?: "everyone" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Who can comment?") },
        text = {
            Column {
                Text("Comments already there stay. You can always comment on your own post.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.sm))
                listOf(
                    "everyone" to "Everyone who can see the post",
                    "friends" to "Only your friends",
                    "off" to "Nobody (turn comments off)",
                ).forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .clickable(enabled = current != null && !saving) {
                                if (key == current) { onDismiss(); return@clickable }
                                saving = true
                                scope.launch {
                                    attempt { Repo.setWhoCanComment(postId, key) }
                                        .onSuccess { AppState.toast(if (key == "off") "Comments turned off" else "Saved"); onDismiss() }
                                        .onFailure { AppState.toast(Errors.message(it)) }
                                    saving = false
                                }
                            }
                            .padding(vertical = Space.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == key, onClick = null)
                        Spacer(Modifier.width(Space.sm))
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}


/** Pick a collection for a saved post, or make a new one. Collections are private. */
@Composable
fun CollectionDialog(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    var existing by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(Unit) { existing = runCatching { Repo.savedCollections() }.getOrDefault(emptyList()) }
    var newName by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to collection") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                existing?.forEach { (name, n) ->
                    androidx.compose.material3.ListItem(
                        headlineContent = { Text(name) },
                        supportingContent = { Text("$n post${if (n == 1) "" else "s"}") },
                        trailingContent = { if (name == current) Icon(Icons.Filled.Check, "In this collection") },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.clickable { onPick(name) },
                    )
                }
                androidx.compose.material3.OutlinedTextField(
                    newName, { newName = it.take(40) }, Modifier.fillMaxWidth().padding(top = 8.dp),
                    placeholder = { Text("New collection, e.g. Recipes") }, singleLine = true,
                )
                if (current != null) androidx.compose.material3.TextButton(onClick = { onPick(null) }) { Text("Take it out of $current") }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onPick(newName.trim()) }, enabled = newName.isNotBlank()) { Text("Create") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
