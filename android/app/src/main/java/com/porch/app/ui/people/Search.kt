package com.porch.app.ui.people

import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Groups
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import com.porch.app.PorchApp
import com.porch.app.data.Suggestion
import com.porch.app.data.SearchResult
import com.porch.app.ui.components.NameBadges
import com.porch.app.ui.components.SmallLoading
import kotlinx.coroutines.delay
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

private fun SearchResult.extraText(key: String) = extra?.get(key)?.jsonPrimitive?.contentOrNull

/** The words around the first match, on one line, so you see why a post was found. */
internal fun searchSnippet(body: String, query: String, around: Int = 90): String {
    val flat = body.replace(Regex("\\s+"), " ").trim()
    val at = flat.indexOf(query.trim().trimStart('@', '#'), ignoreCase = true)
    if (at <= around / 2 || flat.length <= around) return flat
    val from = flat.lastIndexOf(' ', at - around / 3).coerceAtLeast(0)
    return "…" + flat.substring(from).trim()
}

/** The text with every place that fits what was typed in bold. */
@Composable
internal fun marked(text: String, query: String): androidx.compose.ui.text.AnnotatedString {
    val q = query.trim().trimStart('@', '#')
    val ink = MaterialTheme.colorScheme.onSurface
    return remember(text, q, ink) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            if (q.isEmpty()) return@buildAnnotatedString
            var at = text.indexOf(q, ignoreCase = true)
            while (at >= 0) {
                addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = ink), at, at + q.length)
                at = text.indexOf(q, at + q.length, ignoreCase = true)
            }
        }
    }
}

private val searchKinds = listOf("all" to "All", "people" to "People", "posts" to "Posts", "groups" to "Groups", "pages" to "Pages")
private val kindOf = mapOf("people" to "person", "posts" to "post", "groups" to "group", "pages" to "page")

/** One search box for posts, people, pages and groups. The database decides what you may see. */
@Composable
fun SearchScreen(onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit, onOpenGroup: (String) -> Unit, onBack: (() -> Unit)? = null) {
    val profile = com.porch.app.data.AppState.me?.id ?: return
    androidx.compose.runtime.key(profile, com.porch.app.data.ViewAs.on) {
        ProfileSearch(profile, onOpenProfile, onOpenPost, onOpenGroup, onBack)
    }
}

@Composable
private fun ProfileSearch(profile: String, onOpenProfile: (String) -> Unit, onOpenPost: (Long) -> Unit,
                          onOpenGroup: (String) -> Unit, onBack: (() -> Unit)?) {
    val settings = PorchApp.settings
    val recent = remember(profile) { settings.searches(profile) }
    val history by recent.collectAsState(initial = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("all") }
    var tries by remember { mutableStateOf(0) }
    val term = query.trim()
    // Changing the query detaches the old rows and footer before the debounce starts.
    var results by remember(term, kind, tries) { mutableStateOf<List<SearchResult>?>(null) }
    var loading by remember(term, kind, tries) { mutableStateOf(false) }
    var error by remember(term, kind, tries) { mutableStateOf<String?>(null) }
    var end by remember(term, kind, tries) { mutableStateOf(false) }
    var offset by remember(term, kind, tries) { mutableStateOf(0) }
    var moreError by remember(term, kind, tries) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // ready to type at once, but not again when coming back to the results
    LaunchedEffect(Unit) { if (onBack != null && query.isEmpty()) runCatching { focus.requestFocus() } }

    // Search as the person types, after a short pause.
    LaunchedEffect(term, kind, tries) {
        val q = term
        if (q.isEmpty()) { results = null; error = null; loading = false; return@LaunchedEffect }
        delay(300)
        loading = true
        attempt {
            val found = Repo.search(q, kind)
            // many people with this name can push every post off the first page
            if (kind == "all" && found.size >= 20 && found.none { it.kind == "post" }) found + Repo.search(q, "posts").take(5) else found
        }
            .onSuccess {
                results = it.distinctBy { row -> row.kind to row.id }
                offset = it.size
                end = kind == "all" || it.size < 20
            }
            .onFailure { error = Errors.message(it) }
        loading = false
    }

    fun remember(q: String) { scope.launch { if (q.isNotBlank()) settings.addSearch(profile, q) } }
    fun open(r: SearchResult) {
        remember(query)
        when (r.kind) {
            "person", "page" -> onOpenProfile(r.extraText("username") ?: r.subtitle.orEmpty().removePrefix("@"))
            "post" -> r.id.toLongOrNull()?.let(onOpenPost)
            "group" -> r.extraText("slug")?.let(onOpenGroup)
        }
    }

    val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, androidx.compose.animation.core.tween(240)) }
    Scaffold(topBar = {
        PorchTopBar(big = onBack == null, navigationIcon = { if (onBack != null) com.porch.app.ui.components.BackButton(onBack) }, title = {
            com.porch.app.ui.components.SearchField(query, { query = it.take(80) }, "Search Porch", Modifier.fillMaxWidth().padding(end = Space.lg).graphicsLayer {
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
                scaleX = .82f + .18f * reveal.value
                alpha = reveal.value
            },
                onSearch = { remember(query); keyboard?.hide() }, focusRequester = focus)
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (query.isNotBlank()) com.porch.app.ui.components.PillTabs(searchKinds.map { it.second }, searchKinds.indexOfFirst { it.first == kind }, {
                if (kind != searchKinds[it].first) { kind = searchKinds[it].first; results = null }
            })
            // a thin line while searching, instead of a spinner jumping around
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                androidx.compose.animation.AnimatedVisibility(loading, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                }
            }
            val found = results
            when {
                query.isBlank() -> SearchStart(history.takeUnless { com.porch.app.data.ViewAs.on }.orEmpty(), onPick = { query = it }, onRemove = { q -> scope.launch { settings.removeSearch(profile, q) } },
                    onClear = { scope.launch { settings.clearSearchHistory(profile) } }, onOpenProfile)
                error != null && found == null -> ErrorState(error!!) { error = null; tries++ }
                found == null -> Column { repeat(6) { NotificationSkeleton() } }
                found.isEmpty() -> EmptyState(PorchIcons.Search, "Nothing for \"${query.trim()}\"",
                    if (kind == "all") "Check the spelling, or try fewer words." else "Try the All filter, or other words.")
                else -> SearchResults(query, kind, found, ::open, onSeeAll = { kind = it; results = null }, onTag = { tag -> remember(query); openTag(tag) }) {
                    if (!end) item {
                        if (moreError != null) {
                            ErrorState(moreError!!) { moreError = null }
                        } else {
                            val start = offset
                            LaunchedEffect(term, kind, start) {
                                attempt { Repo.search(term, kind, start) }
                                    .onSuccess { more ->
                                        results = (found + more).distinctBy { it.kind to it.id }
                                        offset = start + more.size
                                        end = more.size < 20
                                    }
                                    .onFailure { moreError = Errors.message(it) }
                            }
                            SmallLoading()
                        }
                    }
                }
            }
        }
    }
}

private fun openTag(tag: String) {
    com.porch.app.ui.PendingLink.uri.value = android.net.Uri.Builder().scheme("porch").authority("tag").appendPath(tag).build()
}

/** Results. "All" shows a few of each kind under its own heading; a single filter shows one long list. */
@Composable
internal fun SearchResults(
    query: String, kind: String, results: List<SearchResult>, onOpen: (SearchResult) -> Unit, onSeeAll: (String) -> Unit, onTag: (String) -> Unit,
    more: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {},
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        val asTag = query.trim().takeIf { it.length > 1 && it.startsWith("#") && it.none(Char::isWhitespace) }
        if (asTag != null) item(key = "tag") {
            Row(Modifier.fillMaxWidth().clickable { onTag(asTag.removePrefix("#").lowercase()) }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Tag, null, Modifier.size(22.dp)) }
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(asTag, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                    Text("See posts with this tag", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
            }
        }
        if (kind == "all") searchKinds.drop(1).forEach { (key, title) ->
            val some = results.filter { it.kind == kindOf[key] }
            if (some.isEmpty()) return@forEach
            val few = if (key == "posts") 10 else 3
            item(key = "h-$key") {
                Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                    // only when there can be more than what is shown here
                    if (some.size > few || results.size >= 20) TextButton(onClick = { onSeeAll(key) }) { Text("See all") }
                }
            }
            items(some.take(few), key = { it.kind + it.id }) { r -> SearchRow(r, query) { onOpen(r) } }
        } else {
            items(results, key = { it.kind + it.id }) { r -> SearchRow(r, query) { onOpen(r) } }
            more()
        }
    }
}

/** Before typing: what you searched lately, what people talk about, and people you may know. */
@Composable
private fun SearchStart(past: List<String>, onPick: (String) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit, onOpenProfile: (String) -> Unit) {
    var trending by com.porch.app.ui.components.rememberLast<List<com.porch.app.data.TrendingTag>>("search-tags", emptyList())
    LaunchedEffect(Unit) { attempt { Repo.trendingTags() }.onSuccess { trending = it } }
    var suggested by com.porch.app.ui.components.rememberLast<List<com.porch.app.data.Suggestion>>("search-people", emptyList())
    LaunchedEffect(Unit) { attempt { Repo.peopleSuggestions() }.onSuccess { suggested = it.take(8) } }
    if (past.isEmpty() && trending.isEmpty() && suggested.isEmpty()) {
        EmptyState(PorchIcons.FindPerson, "Find people, posts, pages and groups", "Type a name, a @username, a #tag or a few words.")
        return
    }
    @Composable
    fun heading(text: String, action: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        action?.invoke()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (past.isNotEmpty()) item(key = "h-past") { heading("Recent") { TextButton(onClick = onClear) { Text("Clear") } } }
        items(past, key = { "h-$it" }) { q ->
            Row(Modifier.animateItem().fillMaxWidth().clickable { onPick(q) }.padding(start = Space.lg, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.History, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Space.lg))
                Text(q, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { onRemove(q) }) {
                    Icon(PorchIcons.Close, "Remove $q from recent searches", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (trending.isNotEmpty()) {
            item(key = "h-tags") { heading("Trending this week") }
            items(trending, key = { "t-${it.tag}" }) { t ->
                Row(Modifier.fillMaxWidth().clickable { openTag(t.tag) }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("#${t.tag}", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (t.people == 1L) "1 person" else "${t.people} people", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
                }
            }
        }
        // people you may know, so the empty search has somewhere to go
        if (suggested.isNotEmpty()) item(key = "h-people") { heading("People you may know") }
        items(suggested, key = { "s-${it.id}" }) { p ->
            ResultRow({ onOpenProfile(p.username) }, { Avatar(p.avatarUrl, p.displayName, 48.dp, id = p.id) }) {
                Text(p.displayName, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (p.mutualCount > 0) "${p.mutualCount} mutual friend${if (p.mutualCount == 1) "" else "s"}" else "@${p.username}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ResultRow(onClick: () -> Unit, leading: @Composable () -> Unit, image: String? = null, text: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) { text() }
        if (image != null) coil3.compose.AsyncImage(image, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.padding(start = Space.md).size(60.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}

@Composable
private fun SearchRow(r: SearchResult, query: String, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    val bot = r.extra?.get("is_bot")?.jsonPrimitive?.booleanOrNull == true
    if (r.kind == "post") {
        // who and when on top, then the words that fit, and the photo on the right
        ResultRow(onClick, { Avatar(r.extraText("avatar_url"), r.title, 40.dp) }, r.imageUrl) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                NameBadges(r.verified, bot)
                Text(" · " + timeAgo(r.createdAt), style = small, color = soft, maxLines = 1)
            }
            Text(marked(searchSnippet(r.body.orEmpty(), query), query), style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
        }
        return
    }
    val second = when (r.kind) {
        "group" -> (r.extra?.get("members")?.jsonPrimitive?.longOrNull ?: 0).let { if (it == 1L) "1 member" else "$it members" } + " · " + if (r.subtitle == "private") "Private" else "Public"
        "page" -> listOfNotNull(r.subtitle, r.extraText("category")?.takeIf { it.isNotBlank() }).joinToString(" · ")
        else -> r.subtitle.orEmpty()
    }
    ResultRow(onClick, { Avatar(r.imageUrl, r.title, 48.dp) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            NameBadges(r.verified, bot, of = r.id.takeIf { r.kind == "person" })
        }
        Text(marked(second, query), style = small, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        r.body?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() && r.kind != "page" }?.let { Text(it, style = small, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
