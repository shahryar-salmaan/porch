package com.porch.app.ui.components

import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.Pick
import com.porch.app.ui.settings.PickList
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.collectAsState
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
import com.porch.app.ui.components.Text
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
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import coil3.request.crossfade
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
    /** @names and #tags. Chat bubbles pass their text colour here too: blue can't be read on every bubble. */
    mentionColor: androidx.compose.ui.graphics.Color = mentionBlue(),
    onPostLink: ((Long) -> Unit)? = null,
    /** Chats: show "site.com/page", not the whole address. */
    shortLinks: Boolean = false,
) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val openProfile by androidx.compose.runtime.rememberUpdatedState(onMention)
    val openPost by androidx.compose.runtime.rememberUpdatedState(onPostLink)
    // an @username shows the person's name; the username stays in the text itself
    val who = remember(text) { tokenRegex.findAll(text).mapNotNull { it.groups[1]?.value }.distinct().toList() }
    val called = if (who.isEmpty()) emptyMap() else who.associateWith { com.porch.app.data.MentionNames.of(it) }
    val annotated: AnnotatedString = remember(text, linkColor, mentionColor, shortLinks, style.fontWeight, called) {
        // a little heavier than the words around it, never lighter (short posts are already bold)
        val weight = FontWeight(maxOf(FontWeight.SemiBold.weight, style.fontWeight?.weight ?: 0))
        val accent = SpanStyle(color = mentionColor, fontWeight = weight)
        buildAnnotatedString {
            var last = 0
            val spaces = mutableListOf<Int>()   // the ones next to an @name: a little wider, so its patch doesn't touch the words
            for (m in tokenRegex.findAll(text)) {
                append(text.substring(last, m.range.first))
                val mention = m.groups[1]?.value
                if (mention != null) {
                    val shown = called[mention] ?: m.value
                    if (text.getOrNull(m.range.first - 1) == ' ') spaces += length - 1
                    if (text.getOrNull(m.range.last + 1) == ' ') spaces += length + shown.length
                    if (mention.equals(EVERYONE, ignoreCase = true)) {   // nobody's profile
                        pushStringAnnotation(EVERYONE, ""); pushStyle(accent); append(m.value); pop(); pop()
                    } else withLink(LinkAnnotation.Clickable("m:$mention", TextLinkStyles(accent)) { openProfile(mention.lowercase()) }) { append(shown) }
                } else if (m.groups[3] != null) {
                    // #hashtag: every post with it (a number alone, like #1, is not a tag)
                    val tag = m.groups[3]!!.value
                    if (tag.all { it.isDigit() }) append(m.value)
                    else withLink(LinkAnnotation.Clickable("t:$tag", TextLinkStyles(accent)) {
                        com.porch.app.ui.PendingLink.open(context, android.net.Uri.Builder().scheme("porch").authority("tag")
                            .appendPath(tag.lowercase()).build())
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
                    }) { append(if (shortLinks) com.porch.app.data.LinkPreviews.shortLink(url) else url) }
                    append(m.value.removePrefix(url))
                }
                last = m.range.last + 1
            }
            append(text.substring(last))
            spaces.distinct().forEach { addStyle(SpanStyle(letterSpacing = 0.14.em), it, it + 1) }
        }
    }
    val (withEmoji, inline) = rememberEmojiText(annotated)
    // the soft patch behind each @name; text without one costs nothing extra
    val names = remember(withEmoji) { mentionRanges(withEmoji) }
    if (names.isEmpty()) return Text(withEmoji, style = style, modifier = modifier, inlineContent = inline, onTextLayout = onTextLayout)
    var patches by remember { mutableStateOf<List<androidx.compose.ui.geometry.Rect>>(emptyList()) }
    Text(withEmoji, style = style, inlineContent = inline,
        modifier = modifier.drawBehind { drawMentionPatches(patches, mentionColor.copy(alpha = 0.14f)) },
        onTextLayout = { patches = mentionPatches(it, names); onTextLayout(it) })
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
    /** Buttons inside the box, before and after the words (the chat's message bar). */
    barColor: Color = Color.Unspecified,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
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
        val list = @Composable {
            if (suggestions.isNotEmpty() && query != null) MentionList(suggestions, query,
                if (plain) Modifier.padding(top = Space.xs, bottom = Space.sm) else Modifier.padding(bottom = Space.xs)) { s ->
                val start = before.length - query.length - 1
                val newText = value.text.substring(0, start) + "@${s.username} " + value.text.substring(value.selection.start).removePrefix(" ")
                onValueChange(TextFieldValue(newText, TextRange(start + s.username.length + 2)))
                suggestions = emptyList()
            }
        }
        // Above a bar at the bottom of the screen; under the words when writing a post, so they don't jump down.
        if (!plain) list()
        val minLines = if (plain && suggestions.isNotEmpty() && query != null) 1 else minLines
        if (leading != null || trailing != null) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(barColor), verticalAlignment = Alignment.Bottom) {
                leading?.invoke()
                Box(Modifier.weight(1f)) {
                    ImageTextField(value, onValueChange, placeholder, minLines, maxLines, maxLength, fieldModifier, onImage ?: {}, inBar = true)
                }
                trailing?.invoke()
            }
        } else if ((pill || plain) && onImage != null) {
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
                visualTransformation = rememberMentionPaint(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = fieldModifier.fillMaxWidth().heightIn(min = 44.dp),
            )
        } else OutlinedTextField(
            value = value,
            onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
            placeholder = { Text(placeholder) },
            minLines = minLines,
            maxLines = maxLines,
            visualTransformation = rememberMentionPaint(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = fieldModifier.fillMaxWidth(),
        )
        if (plain) list()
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
    inBar: Boolean = false, // inside the chat's message bar, which draws the background itself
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
        contentPadding = if (inBar) androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 12.dp)
            else if (plain) androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)   // lines up with the picture above it
            else TextFieldDefaults.contentPaddingWithoutLabel(),
        lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(minLines, maxLines),
        inputTransformation = androidx.compose.foundation.text.input.InputTransformation.maxLength(maxLength),
        outputTransformation = rememberMentionInk(),
        shape = RoundedCornerShape(24.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = if (plain || inBar) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = if (plain || inBar) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = fieldModifier.fillMaxWidth().heightIn(min = if (inBar) 48.dp else 44.dp)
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
    "friends" -> PorchIcons.People
    "fof" -> PorchIcons.People
    "only_me" -> PorchIcons.Lock
    "custom" -> PorchIcons.Person
    else -> PorchIcons.Globe
}

private const val SHORT = 420

/** True from the first time [open] is true: a menu nobody opened isn't built, one that closes can still slide away. */
@Composable
private fun opened(open: Boolean): Boolean {
    val was = remember { booleanArrayOf(false) }
    if (open) was[0] = true
    return was[0]
}

/** Quoted posts seen lately, so scrolling back shows them at once, without a jump or another request. */
private object Quotes {
    private const val FRESH = 5 * 60_000L
    private val seen = object : LinkedHashMap<String, Pair<Long, FeedPost>>(32, 0.75f, true) {
        override fun removeEldestEntry(e: Map.Entry<String, Pair<Long, FeedPost>>) = size > 80
    }
    private fun key(id: Long) = "${AppState.me?.id}/$id"
    fun of(id: Long): FeedPost? = seen[key(id)]?.second
    fun fresh(id: Long) = seen[key(id)]?.let { android.os.SystemClock.elapsedRealtime() - it.first < FRESH } == true
    fun put(id: Long, p: FeedPost?) { if (p == null) seen.remove(key(id)) else seen[key(id)] = android.os.SystemClock.elapsedRealtime() to p }
}

/** "View as": your own posts, but not as their author. (Not one more setting of [PostCard]: see the note there.) */
val LocalAsOthersSee = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * One post in a list: author, text, photo, reactions, comments and reposts.
 * Don't make this function bigger: put new things in functions of their own. The step that shrinks the app wrote code for it
 * that phones refuse to run, and 1.0.209 closed on everyone. android/tools/smoke checks for that before anything is published.
 */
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
    followsMe: Boolean = false,
    pinned: Boolean = false,
    onPin: (() -> Unit)? = null,
    canModerate: Boolean = false, // group admins and moderators, in their group
    onHide: (() -> Unit)? = null,     // home feeds: hide this post
    onSnooze: (() -> Unit)? = null,   // home feeds: snooze the author for 30 days
    onInterest: ((Boolean) -> Unit)? = null,   // For You: interested or not
) {
    val me = AppState.me ?: return
    @Suppress("NAME_SHADOWING") val post = com.porch.app.data.PostMemory.now(me.id, post)   // with what you did since it was loaded
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    // Comments slide up over the list (the post page still has them all under the post)
    var commentsOpen by remember(post.id) { mutableStateOf(false) }
    if (commentsOpen) com.porch.app.ui.home.CommentsSheet(post, onDismiss = { commentsOpen = false }, onOpenProfile = onOpenProfile)
    var reaction by remember(post.id, post.myReaction, post.likedByMe) {
        mutableStateOf((post.myReaction ?: if (post.likedByMe) "love" else null)?.let { if (it == "like") "love" else it })
    }
    var likes by remember(post.id, post.likeCount) { mutableStateOf(post.likeCount) }
    var reposted by remember(post.id, post.repostedByMe) { mutableStateOf(post.repostedByMe) }
    var reposts by remember(post.id, post.repostCount) { mutableStateOf(post.repostCount) }
    var gifts by remember(post.id, post.giftCoins) { mutableStateOf(post.giftCoins) }
    var gifting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(false) }
    var bookmarking by remember(post.id) { mutableStateOf(false) }
    var bookmarkId by remember(post.id, post.bookmarkId) { mutableStateOf(post.bookmarkId) }
    var collectionOpen by remember(post.id) { mutableStateOf(false) }
    val toggleSave: () -> Unit = {
        if (!bookmarking) {
            bookmarking = true
            scope.launch {
                attempt { Repo.setPostSaved(post.id, me.id, bookmarkId == null) }
                    .onSuccess {
                        bookmarkId = it
                        com.porch.app.data.PostMemory.saved(me.id, post.id, it)
                        onChanged(post.copy(bookmarkId = it))
                        if (it == null) AppState.toast("Removed from saved posts")
                        else AppState.toast("Post saved", "Add to collection") { collectionOpen = true }
                    }
                    .onFailure { AppState.toast(Errors.message(it)) }
                bookmarking = false
            }
        }
    }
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
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var commentSetting by remember { mutableStateOf(false) }
    var staffRemove by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var ownerEditing by remember { mutableStateOf(false) }
    var editedBody by remember(post.id) { mutableStateOf<String?>(null) }
    var showHistory by remember(post.id) { mutableStateOf(false) }
    if (showHistory) EditHistoryDialog(post.id, editedBody ?: post.body) { showHistory = false }
    var reporting by remember { mutableStateOf(false) }
    val mine = post.authorId == me.id && !LocalAsOthersSee.current
    val canRepost = post.audience == "public" && post.communityId == null

    fun react(kind: String?) {
        if (busy) return
        val before = reaction
        busy = true
        reaction = kind
        likes += (if (kind != null) 1 else 0) - (if (before != null) 1 else 0)
        com.porch.app.data.PostMemory.reacted(me.id, post.id, kind)
        AppState.finish {
            attempt { Repo.setReaction(post.id, me.id, kind, hadOne = before != null) }.onFailure {
                reaction = before
                likes += (if (before != null) 1 else 0) - (if (kind != null) 1 else 0)
                com.porch.app.data.PostMemory.reacted(me.id, post.id, before)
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

    Column(modifier.fillMaxWidth().clickable { openPost(post, onOpenPost) }) {
        Column(Modifier.padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = Space.xs)) {
            if (pinned) WhyHere(PorchIcons.Pin, "Pinned post")
            post.repostedBy?.let { who -> WhyHere(PorchIcons.Repost, if (who.id == me.id) "You reposted" else "${who.displayName} reposted") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.authorAvatar, post.authorName, 42.dp, Modifier.pictureTap(42.dp) { onOpenProfile(post.authorUsername) }, id = post.authorId)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    // Name, then "› Group" for group posts, then a blue "· Follow" on For You.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f, fill = false).clickable { onOpenProfile(post.authorUsername) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NameLine(post.authorName, post.authorVerified, post.authorIsBot)
                            }
                        }
                        if (group != null) {
                            Icon(
                                PorchIcons.Right, contentDescription = "posted in",
                                modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                                    .clickable { com.porch.app.ui.PendingLink.uri.value = android.net.Uri.parse("porch://g/${group.slug}") },
                            )
                        }
                        val couldFollow = remember(post.id) { booleanArrayOf(false) }
                        if (canFollow && !mine) couldFollow[0] = true
                        if (couldFollow[0]) AnimatedVisibility(visible = canFollow && !mine, enter = fadeIn(), exit = fadeOut() + shrinkHorizontally()) {
                            Text(
                                if (followsMe) " · Follow back" else " · Follow", style = MaterialTheme.typography.titleSmall, color = FollowBlue, maxLines = 1,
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
                            Icon(PorchIcons.Hide, "Hidden from your profile", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                // The menu sits in the same Box as the button, so it opens right under the dots.
                // (moved out by the button's own empty edge, so the dots line up with the photo's right side)
                Box(Modifier.offset(x = 12.dp)) {
                    IconButton(onClick = { menu = true }) {
                        Icon(PorchIcons.MoreRow, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (menu) PostMenuSheet(post, pinned = pinned, onDismiss = { menu = false }, actions = PostMenuActions(
                        onCoins = { gifting = true }.takeIf { if (mine) gifts > 0 else !post.authorIsBot },
                        onCollection = { collectionOpen = true }.takeIf { bookmarkId != null },
                        onReactions = { showReactions = true }.takeIf { likes > 0 },
                        onPin = onPin.takeIf { mine && post.communityId == null && !post.hiddenFromProfile },
                        onAudience = { k: String -> changeOptions(audience = k) }.takeIf { mine && post.communityId == null },
                        onHideFromProfile = { changeOptions(hidden = !post.hiddenFromProfile) }.takeIf { mine && post.communityId == null },
                        onWhoComments = { commentSetting = true }.takeIf { mine },
                        onEdit = { editing = true }.takeIf { mine && !com.porch.app.data.ViewAs.on },
                        onDelete = { confirmDelete = true }.takeIf { mine && !com.porch.app.data.ViewAs.on },
                        onInterest = onInterest.takeIf { !mine },
                        onHide = onHide.takeIf { !mine },
                        onSnooze = onSnooze.takeIf { !mine },
                        onReport = { reporting = true }.takeIf { !mine },
                        onGroupRemove = { confirmDelete = true }.takeIf { !mine && canModerate },
                        onReach = { v: Float ->
                            scope.launch {
                                attempt { Repo.setPostBoost(post.id, v) }
                                    .onSuccess { AppState.toast("Reach: ${com.porch.app.data.REACH_LEVELS.first { it.first == v }.second.lowercase()}"); onChanged(post.copy(boost = v)) }
                                    .onFailure { AppState.toast(Errors.message(it)) }
                            }
                            Unit
                        }.takeIf { me.can("content.boost") },
                        onOwnerEdit = { ownerEditing = true }.takeIf { !mine && me.staffRole == "owner" },
                        onStaffRemove = { staffRemove = true }.takeIf { com.porch.app.data.ViewAs.on || (!mine && !canModerate && me.can("content.remove")) },
                    ))
                }
            }
            val body = editedBody ?: post.body
            if (body.isNotBlank()) {
                Spacer(Modifier.height(Space.sm))
                val long = body.length > SHORT + 40
                val shortText = post.imageUrl == null && post.quoteOf == null && post.poll == null && body.length <= 140
                RichText(if (long && !more) body.take(SHORT).trimEnd() + "…" else body, onMention = onOpenProfile,
                    modifier = Modifier.fillMaxWidth().padding(vertical = if (shortText) 4.dp else 0.dp),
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
                PostPhotos(post.id, post.photoUrls, post.video, post.authorName, reaction, likes, onLove = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (reaction == null) react("love")
                }, onReact = {
                    val next = if (reaction == null) "love" else null
                    if (next != null) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                    react(next)
                })
            }
            post.quoteOf?.let { q ->
                Spacer(Modifier.height(Space.sm))
                QuotedPost(q, onOpenPost)
            }
            Spacer(Modifier.height(Space.xs))
            if (gifts > 0) PostCoins(gifts) { gifting = true }
            // Threads-style row: each action is one round touch area with its count beside it.
            Row(Modifier.offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) {
                // Tap: love (or take your reaction away). Hold: choose another reaction.
                Box {
                    ActionPill(
                        onClick = {
                            val next = if (reaction == null) "love" else null
                            if (next != null) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                            react(next)
                        },
                        label = if (reaction == null) reactionName("love") else "Remove reaction",
                        count = likes,
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); picker = true },
                        longClickLabel = "Choose a reaction",
                    ) {
                        ReactionHeart(reaction)
                    }
                    if (opened(picker)) DropdownMenu(offset = androidx.compose.ui.unit.DpOffset(0.dp, (-108).dp), expanded = picker, onDismissRequest = { picker = false }, shape = RoundedCornerShape(28.dp)) {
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
                            ) { Icon(PorchIcons.Plus, "More emojis", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                if (allEmojis) EmojiPickerSheet(
                    selected = reaction?.let { reactionEmoji(it) },
                    onPick = { e ->
                        val key = com.porch.app.data.reactionKind(e)
                        val next = if (reaction == key) null else key
                        react(next)
                    },
                    onDismiss = { allEmojis = false },
                )
                ActionPill(onClick = { if (expanded) { com.porch.app.ui.home.CommentFocus.postId = post.id; onOpenPost(post.id) } else commentsOpen = true }, label = "Comments", count = post.commentCount) {
                    Icon(PorchIcons.Comment, null, Modifier.size(22.dp))
                }
                if (canRepost) {
                    Box {
                        ActionPill(
                            onClick = { repostMenu = true }, label = "Repost or quote", count = reposts, enabled = !busy,
                            tint = if (reposted) RepostGreen else MaterialTheme.colorScheme.onSurface,
                        ) { Icon(PorchIcons.Repost, null, Modifier.size(22.dp)) }
                        if (opened(repostMenu)) DropdownMenu(expanded = repostMenu, onDismissRequest = { repostMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (reposted) "Undo repost" else "Repost") },
                                leadingIcon = { Icon(PorchIcons.Repost, null) },
                                onClick = {
                                    repostMenu = false
                                    val want = !reposted
                                    busy = true
                                    reposted = want; reposts += if (want) 1 else -1
                                    com.porch.app.data.PostMemory.reposted(me.id, post.id, want)
                                    AppState.finish {
                                        attempt { Repo.setReposted(post.id, me.id, want) }
                                            .onSuccess { AppState.toast(if (want) "Reposted to your profile" else "Repost removed") }
                                            .onFailure {
                                                reposted = !want; reposts += if (want) -1 else 1
                                                com.porch.app.data.PostMemory.reposted(me.id, post.id, !want)
                                                AppState.toast(Errors.message(it))
                                            }
                                        busy = false
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Quote: add your own words") },
                                leadingIcon = { Icon(PorchIcons.NotePen, null) },
                                onClick = { repostMenu = false; AppState.quote(post.id) },
                            )
                            com.porch.app.ui.home.AddToStoryItem(post) { repostMenu = false }
                        }
                    }
                }
                var sending by remember { mutableStateOf(false) }
                ActionPill(onClick = { sending = true }, label = "Send to a friend", count = 0) {
                    Icon(PorchIcons.Send, null, Modifier.size(22.dp))
                }
                if (sending) SendPostSheet(post, onDismiss = { sending = false })
                SavePill(bookmarkId != null, toggleSave)
                if (gifting) GiftSheet(post, onTotal = { gifts = it; com.porch.app.data.PostMemory.gifted(me.id, post.id, it) }, onOpenProfile = onOpenProfile, onDismiss = { gifting = false })
                // Other reactions than hearts: tap the little faces to see who reacted.
                val tops = post.topReactions.map { if (it == "like") "love" else it }.distinct().filter { it != "love" }
                if (likes > 0 && tops.isNotEmpty()) {
                    Row(
                        // At the right end, only when they fit whole: a narrow phone with big numbers has no room left.
                        // (18 = this row's shift to the left and the padding here: the faces end where the photo does)
                        Modifier.weight(1f).layout { faces, room ->
                            val p = faces.measure(androidx.compose.ui.unit.Constraints(maxHeight = room.maxHeight))
                            val x = room.maxWidth + 18.dp.roundToPx() - p.width
                            layout(room.maxWidth, p.height) { if (x >= 0) p.place(x, 0) }
                        }.clip(RoundedCornerShape(50)).clickable { showReactions = true }.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy((-4).dp),
                    ) { tops.take(3).forEach { Text(reactionEmoji(it), fontSize = 14.sp) } }
                }
            }
        }
        if (!expanded) com.porch.app.ui.home.PostTalk(post, feed = onHide != null) { commentsOpen = true }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
    }

    if (showReactions) ReactionsDialog(post.id, onOpenProfile) { showReactions = false }
    if (staffRemove) {
        var reason by remember { mutableStateOf("") }
        PorchDialog(
            onDismissRequest = { staffRemove = false },
            title = { Text("Remove this post?") },
            text = {
                Column {
                    // from the read-only view its own reason is logged, and never shown to them
                    val viewing = com.porch.app.data.ViewAs.on
                    Text("It will be gone for everyone. The author gets a \"We removed your post\" notice" + (if (viewing) "" else " with your reason") + ". This is logged.")
                    if (viewing) return@Column
                    Spacer(Modifier.height(Space.sm))
                    androidx.compose.material3.OutlinedTextField(reason, { reason = it.take(300) },
                        label = { Text("Reason (the author sees it)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                DialogConfirm(danger = true, onClick = {
                    staffRemove = false
                    scope.launch {
                        attempt { Repo.modRemovePost(post.id, reason.trim()) }
                            .onSuccess { AppState.toast("Post removed"); onChanged(null) }
                            .onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Remove") }
            },
            dismissButton = { DialogCancel(onClick = { staffRemove = false }) { Text("Cancel") } },
        )
    }
    if (editing) {
        var text by remember { mutableStateOf(editedBody ?: post.body) }
        var saving by remember { mutableStateOf(false) }
        PorchDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text("Edit post") },
            text = {
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(5000) },
                    minLines = 3, maxLines = 10, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                DialogConfirm(enabled = !saving && (text.isNotBlank() || post.imageUrl != null) && text.trim() != (editedBody ?: post.body), onClick = {
                    saving = true
                    scope.launch {
                        attempt { Repo.editPost(post.id, text) }
                            .onSuccess { editedBody = text.trim(); editing = false; AppState.toast("Post updated"); onChanged(post.copy(body = text.trim(), editedAt = post.editedAt ?: "now")) }
                            .onFailure { AppState.toast(Errors.message(it)) }
                        saving = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { DialogCancel(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
    if (ownerEditing) OwnerTextEdit("post", editedBody ?: post.body, 5000, onDismiss = { ownerEditing = false }) { body, reason ->
        Repo.ownerEditPost(post.id, body, reason)
        editedBody = body; onChanged(post.copy(body = body, editedAt = post.editedAt ?: "now"))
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
                    attempt { Repo.deletePost(post.id); post.video?.let { com.porch.app.data.FileHost.videosEnded(listOf(it.name)) } }
                        .onSuccess {
                            // its pictures go too, not only the words
                            if (post.authorId == me.id) AppState.finish { Repo.deleteMyPhotos(me.id, listOfNotNull(post.imageUrl) + post.additionalImageUrls) }
                            AppState.toast("Post deleted"); onChanged(null) }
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
            .apply { if (held) networkCachePolicy(coil3.request.CachePolicy.DISABLED); if (ShownPhotos.had(url)) crossfade(false) }
            .build()
    }
    Box(modifier.combinedClickable(
        onClick = { if (held && missing) allowed = true else onOpen?.invoke() },
        onClickLabel = if (held && missing) "Load photo" else "View photo",
        onDoubleClick = onDoubleClick,
    ), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = model, contentDescription = contentDescription, contentScale = contentScale,
            onSuccess = { missing = false; ShownPhotos.add(url); onSuccess?.invoke(it) },
            onError = { if (held) missing = true },
            modifier = Modifier.matchParentSize(),
        )
        if (held && missing) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(PorchIcons.Photo, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Tap to load photo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The photos of a post, and the same ones full screen. Kept out of [PostCard]: that one is big enough (see the note there). */
@Composable
private fun PostPhotos(post: Long, photos: List<String>, video: com.porch.app.data.VideoRef?, author: String, reaction: String?, likes: Long, onLove: () -> Unit, onReact: () -> Unit) {
    var heart by remember(post) { mutableStateOf(0) }
    var viewing by remember(post) { mutableStateOf<String?>(null) }
    if (video != null) {
        Box(contentAlignment = Alignment.Center) {
            VideoCard(video, cover = photos.first(), until = true, shape = MaterialTheme.shapes.medium, auto = !LocalAsOthersSee.current) { open -> PostPhoto(photos.first(), onOpen = open, onLove = { heart++; onLove() }) }
            BigHeart(heart)
        }
        return
    }
    if (photos.size == 1) {
        Box(contentAlignment = Alignment.Center) {
            PostPhoto(photos.first(), onOpen = { viewing = photos.first() }, onLove = { heart++; onLove() })
            BigHeart(heart)
        }
        viewing?.let { FullPhotos(photos, it, author, reaction, likes, onReact, onPage = {}) { viewing = null } }
        return
    }
    val pager = rememberPagerState { photos.size }
    val scope = rememberCoroutineScope()
    var first by remember(photos.first()) { mutableStateOf(com.porch.app.ui.chats.PhotoShapes.of(photos.first())) }
    Box {
        HorizontalPager(pager, key = { photos[it] }) { index ->
            Box(contentAlignment = Alignment.Center) {
                PostPhoto(photos[index], fixedRatio = postPhotoShape(first, several = true), onShape = { if (index == 0) first = it }, onOpen = { viewing = photos[index] }, onLove = { heart++; onLove() })
                if (pager.currentPage == index) BigHeart(heart)
            }
        }
        Text("${pager.currentPage + 1} / ${photos.size}",
            color = Color.White, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 4.dp))
    }
    // closing leaves the card on the photo you were at
    viewing?.let { FullPhotos(photos, it, author, reaction, likes, onReact, onPage = { n -> scope.launch { pager.scrollToPage(n) } }) { viewing = null } }
}

/** A post's photos full screen, with its heart below them. */
@Composable
private fun FullPhotos(photos: List<String>, first: String, author: String, reaction: String?, likes: Long, onReact: () -> Unit, onPage: (Int) -> Unit, onDismiss: () -> Unit) {
    PhotoViewer(photos, photos.indexOf(first), onDismiss = onDismiss, onPage = onPage) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(CircleShape).clickable(onClick = onReact).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (reaction) {
                    null -> Icon(PorchIcons.Heart, "Love", Modifier.size(26.dp), tint = Color.White)
                    "love" -> Icon(PorchIcons.HeartFull, "Remove reaction", Modifier.size(26.dp), tint = LikeRed)
                    else -> Text(reactionEmoji(reaction), fontSize = 22.sp)
                }
                if (likes > 0) Text("  ${compactCount(likes)}", color = Color.White, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.width(8.dp))
            Text(author, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The shape a photo has in a post (its width for a height of 1). One photo shows whole up to 2:3, so 3:4 drawings and photos
 * aren't cut; longer ones (screenshots) are, until they are opened. Several stand in one frame, in the shape of the first.
 */
internal fun postPhotoShape(own: Float?, several: Boolean): Float =
    if (several) (own ?: 1f).coerceIn(0.75f, 1.5f) else (own ?: 1.33f).coerceIn(0.66f, 2.4f)

@Composable
private fun PostPhoto(url: String, fixedRatio: Float? = null, onShape: (Float) -> Unit = {}, onOpen: () -> Unit, onLove: () -> Unit) {
    var shape by remember(url) { mutableStateOf(com.porch.app.ui.chats.PhotoShapes.of(url)) }
    SaverImage(
        url = url,
        contentDescription = "Photo",
        contentScale = ContentScale.Crop,
        onSuccess = { state ->
            val size = state.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) {
                val ratio = size.width / size.height
                com.porch.app.ui.chats.PhotoShapes.remember(url, ratio)
                shape = ratio
                onShape(ratio)
            }
        },
        modifier = Modifier.fillMaxWidth().aspectRatio(fixedRatio ?: postPhotoShape(shape, several = false))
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

/**
 * The post behind a link or a quote, and whether it is gone. Posts seen before are there at once, so nothing changes size while
 * scrolling back. A request that failed is asked again: it doesn't mean the post is gone.
 */
@Composable
internal fun linkedPost(id: Long): Pair<FeedPost?, Boolean> {
    var p by remember(id) { mutableStateOf(Quotes.of(id)) }
    var gone by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (Quotes.fresh(id)) return@LaunchedEffect
        repeat(4) { n ->
            attempt { Repo.post(id) }.onSuccess { p = it; gone = it == null; Quotes.put(id, it); return@LaunchedEffect }
            kotlinx.coroutines.delay(3000L * (n + 1))
        }
        gone = p == null
    }
    return p to gone
}

/** A small box showing the post that was quoted. */
/** Opens its page, which starts with what is on the screen already. */
private fun openPost(p: FeedPost, open: (Long) -> Unit) { com.porch.app.data.PostMemory.tapped(p); open(p.id) }

@Composable
fun QuotedPost(id: Long, onOpenPost: (Long) -> Unit) {
    val (p, gone) = linkedPost(id)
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
    PorchSheet("Edit history", scroll = false, onDismiss = onDismiss) {
        val list = rows
        when {
            error != null -> SheetNote(error!!)
            list == null -> Loading(Modifier.fillMaxWidth().heightIn(min = 160.dp))
            else -> LazyColumn(Modifier.weight(1f, fill = false).padding(horizontal = Space.lg)) {
                item { HistoryVersion("Now", current, highlight = true) }
                if (list.isEmpty()) item { SheetNote("Earlier versions from before this feature weren't kept.") }
                items(list.size) { i ->
                    val e = list[i]
                    val whenText = runCatching {
                        java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT)
                            .withZone(java.time.ZoneId.systemDefault()).format(com.porch.app.data.parseInstant(e.replacedAt)!!)
                    }.getOrDefault(timeAgo(e.replacedAt))
                    HistoryVersion("${if (i == list.lastIndex) "Original · " else ""}${if (e.byPorch) "changed by Porch" else "replaced"} $whenText", e.body, highlight = false)
                }
            }
        }
    }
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
fun ReactionsDialog(postId: Long, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) =
    ReactionsSheet("post$postId", { Repo.postReactions(postId) }, onOpenProfile, onDismiss)

/** The same for anything people react to. [of] names it, [load] gets the people. */
@Composable
internal fun ReactionsSheet(of: String, load: suspend () -> List<PostReaction>, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) {
    var failed by remember(of) { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<PostReaction>?>(null) }
    var tab by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(of) { attempt { load() }.onSuccess { rows = it }.onFailure { failed = Errors.message(it) } }
    PorchSheet("Reactions", scroll = false, onDismiss = onDismiss) { close ->
        val list = rows
        when {
            failed != null -> SheetNote(failed.orEmpty())
            list == null -> Loading(Modifier.fillMaxWidth().heightIn(min = 200.dp))
            list.isEmpty() -> SheetNote("Nothing to show.")
            else -> {
                val kinds = list.groupBy { it.kind }.toList().sortedByDescending { it.second.size }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.xl), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    FilterChip(selected = tab == null, onClick = { tab = null }, label = { Text("All ${list.size}") })
                    kinds.forEach { (k, l) -> FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text("${reactionEmoji(k)} ${l.size}") }) }
                }
                // keeps its height when you pick one reaction, so the sheet doesn't jump
                LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = (minOf(list.size, 6) * 64).dp).padding(horizontal = Space.sm)) {
                    items(list.filter { tab == null || it.kind == tab }, key = { it.profileId }) { r ->
                        PersonRow(r.avatarUrl, r.displayName, r.username, r.verified, trailing = { Emoji(reactionEmoji(r.kind), 24.dp) }) { close { onOpenProfile(r.username) } }
                    }
                }
            }
        }
    }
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
    PorchSheet("Report", "Moderators will look at it. The person won't know who reported it.", onDismiss = onDismiss) { close ->
        PickList(reportCategories.map { (k, label) -> Pick(k, label) }, category) { category = it }
        OutlinedTextField(
            value = reason, onValueChange = { reason = it.take(300) }, label = { Text("More details (optional)") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm),
        )
        DialogConfirm(enabled = !busy, danger = true, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl), onClick = {
            busy = true
            scope.launch {
                send(category, reason)
                    .onSuccess { AppState.toast("Thanks. Moderators will review it."); close {} }
                    .onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }) { Text(if (busy) "Sending…" else "Send report") }
    }
}

/** The blue used for "Follow" links in the feed. */
internal val FollowBlue = androidx.compose.ui.graphics.Color(0xFF0095F6)
internal val LightMentionBlue = androidx.compose.ui.graphics.Color(0xFF0066B8)

/** Who can comment on your post: everyone, your friends, or nobody (you always can). */
@Composable
fun WhoCanCommentDialog(postId: Long, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(postId) { current = attempt { Repo.whoCanComment(postId) }.getOrNull() ?: "everyone" }
    PorchSheet("Who can comment?", "Comments already there stay. You can always comment on your own post.", onDismiss = onDismiss) { close ->
        PickList(listOf(
            Pick("everyone", "Everyone", "Anyone who can see the post", PorchIcons.Globe),
            Pick("friends", "Friends", "Only your friends", PorchIcons.People),
            Pick("off", "Nobody", "Comments are turned off", PorchIcons.Block),
        ), current.orEmpty()) { key ->
            if (current == null || saving) return@PickList
            if (key == current) { close {}; return@PickList }
            saving = true
            scope.launch {
                attempt { Repo.setWhoCanComment(postId, key) }
                    .onSuccess { current = key; AppState.toast(if (key == "off") "Comments turned off" else "Saved"); close {} }
                    .onFailure { AppState.toast(Errors.message(it)) }
                saving = false
            }
        }
    }
}


/** Pick a collection for a saved post, or make a new one. Collections are private. */
@Composable
fun CollectionDialog(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    var existing by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    LaunchedEffect(Unit) { existing = runCatching { Repo.savedCollections() }.getOrDefault(emptyList()) }
    var newName by remember { mutableStateOf("") }
    PorchSheet("Add to collection", "Only you see your collections.", onDismiss = onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.sm)) {
            existing?.forEach { (name, n) ->
                ItemRow(name, "$n post${if (n == 1) "" else "s"}", PorchIcons.Bookmark, trailing = { PickMark(name == current) },
                    onClick = { close { onPick(name) } })
            }
            if (current != null) ItemRow("Take it out of $current", icon = PorchIcons.Close, arrow = false, onClick = { close { onPick(null) } })
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newName, { newName = it.take(40) }, Modifier.weight(1f), placeholder = { Text("New collection, e.g. Recipes") }, singleLine = true)
            Spacer(Modifier.width(Space.sm))
            DialogConfirm({ close { onPick(newName.trim()) } }, enabled = newName.isNotBlank()) { Text("Create") }
        }
    }
}

/** The small grey line above a post: pinned, or who reposted it. The sign ends where the picture ends and the words start under the name's edge. */
@Composable
internal fun WhyHere(sign: androidx.compose.ui.graphics.vector.ImageVector, words: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = Space.sm)) {
        Box(Modifier.width(42.dp), contentAlignment = Alignment.CenterEnd) { Icon(sign, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.width(Space.md))
        Text(words, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
