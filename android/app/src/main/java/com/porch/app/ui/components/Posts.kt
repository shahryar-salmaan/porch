package com.porch.app.ui.components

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

private val tokenRegex = Regex("(?<![A-Za-z0-9._@-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])|(https?://[^\\s]+)")

/**
 * Text where @mentions open the profile and web addresses open in the browser.
 * The database records which real profile each mention points at; here the
 * username is enough to open it.
 */
@Composable
fun RichText(
    text: String,
    onMention: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val uri = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val annotated: AnnotatedString = remember(text, linkColor) {
        buildAnnotatedString {
            var last = 0
            for (m in tokenRegex.findAll(text)) {
                append(text.substring(last, m.range.first))
                val mention = m.groups[1]?.value
                val styles = TextLinkStyles(SpanStyle(color = linkColor, fontWeight = FontWeight.Medium))
                if (mention != null) {
                    withLink(LinkAnnotation.Clickable("m:$mention", styles) { onMention(mention.lowercase()) }) { append(m.value) }
                } else {
                    val url = m.value.trimEnd('.', ',', ')', '!', '?')
                    withLink(LinkAnnotation.Clickable("u:$url", styles) { runCatching { uri.openUri(url) } }) { append(url) }
                    append(m.value.removePrefix(url))
                }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
    Text(annotated, style = style, modifier = modifier)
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
) {
    var suggestions by remember { mutableStateOf<List<MentionSuggestion>>(emptyList()) }
    // the "@word" being typed right before the cursor
    val before = value.text.take(value.selection.start)
    val query = Regex("(?:^|\\s)@([A-Za-z0-9._-]{0,20})$").find(before)?.groupValues?.get(1)

    LaunchedEffect(query, chatId) {
        if (query == null) { suggestions = emptyList(); return@LaunchedEffect }
        delay(250)
        suggestions = runCatching { Repo.mentionSuggestions(query, chatId) }.getOrDefault(emptyList())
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
        if (pill) {
            // A soft grey rounded box with no outline, like chat and comment boxes in modern apps.
            TextField(
                value = value,
                onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
                placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                minLines = minLines,
                maxLines = maxLines,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            )
        } else OutlinedTextField(
            value = value,
            onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
            placeholder = { Text(placeholder) },
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** One post in a list: author, text, photo, and like / comment / repost. */
@Composable
fun PostCard(
    post: FeedPost,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (Long) -> Unit,
    onChanged: (FeedPost?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var liked by remember(post.id, post.likedByMe) { mutableStateOf(post.likedByMe) }
    var likes by remember(post.id, post.likeCount) { mutableStateOf(post.likeCount) }
    var reposted by remember(post.id, post.repostedByMe) { mutableStateOf(post.repostedByMe) }
    var reposts by remember(post.id, post.repostCount) { mutableStateOf(post.repostCount) }
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    val mine = post.authorId == me.id
    val canRepost = !mine && post.audience == "public" && post.communityId == null

    Column(modifier.fillMaxWidth().clickable { onOpenPost(post.id) }) {
        Column(Modifier.padding(start = Space.lg, end = Space.sm, top = Space.md, bottom = Space.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.authorAvatar, post.authorName, 42.dp, Modifier.clickable { onOpenProfile(post.authorUsername) })
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f).clickable { onOpenProfile(post.authorUsername) }) {
                    NameLine(post.authorName, post.authorVerified, post.authorIsBot)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "@${post.authorUsername} · ${timeAgo(post.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            if (post.audience == "friends") Icons.Outlined.Group else Icons.Outlined.Public,
                            contentDescription = if (post.audience == "friends") "Friends only" else "Public",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // The menu sits in the same Box as the button, so it opens right under the dots.
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreHoriz, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (mine) DropdownMenuItem(text = { Text("Delete post") }, onClick = { menu = false; confirmDelete = true })
                        else DropdownMenuItem(text = { Text("Report post") }, onClick = { menu = false; reporting = true })
                    }
                }
            }
            if (post.body.isNotBlank()) {
                Spacer(Modifier.height(Space.sm))
                RichText(post.body, onMention = onOpenProfile)
            }
            if (post.imageUrl != null) {
                Spacer(Modifier.height(Space.sm))
                AsyncImage(
                    model = post.imageUrl,
                    contentDescription = "Photo",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).clip(MaterialTheme.shapes.medium),
                )
            }
            Spacer(Modifier.height(Space.xs))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                IconToggleButton(
                    checked = liked,
                    enabled = !busy,
                    onCheckedChange = { want ->
                        busy = true
                        liked = want; likes += if (want) 1 else -1   // show it straight away
                        scope.launch {
                            attempt { Repo.setLiked(post.id, me.id, want) }.onFailure {
                                liked = !want; likes += if (want) -1 else 1
                                AppState.toast(Errors.message(it))
                            }
                            busy = false
                        }
                    },
                ) {
                    Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (liked) "Unlike" else "Like",
                        tint = if (liked) LikeRed else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (likes > 0) Text("$likes", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(Space.sm))
                IconButton(onClick = { onOpenPost(post.id) }) {
                    Icon(Icons.AutoMirrored.Outlined.Comment, contentDescription = "Comments", tint = MaterialTheme.colorScheme.onSurface)
                }
                if (post.commentCount > 0) Text("${post.commentCount}", style = MaterialTheme.typography.labelLarge)
                if (canRepost) {
                    Spacer(Modifier.width(Space.sm))
                    IconToggleButton(
                        checked = reposted,
                        enabled = !busy,
                        onCheckedChange = { want ->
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
                    ) {
                        Icon(
                            Icons.Filled.Repeat,
                            contentDescription = if (reposted) "Undo repost" else "Repost",
                            tint = if (reposted) RepostGreen else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (reposts > 0) Text("$reposts", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this post?",
            text = "It will be gone for everyone, with its likes and comments.",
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

