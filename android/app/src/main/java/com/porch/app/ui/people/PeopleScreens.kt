package com.porch.app.ui.people

import com.porch.app.ui.components.PorchIcons
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box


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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FriendRow
import com.porch.app.data.Suggestion
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Incoming requests, sent requests and friends. Every action goes through a database function. */
@Composable
fun FriendsScreen(onOpenProfile: (String) -> Unit, onFindPeople: () -> Unit) {
    val viewer = AppState.me?.id ?: return
    var rows by com.porch.app.ui.components.rememberLast<List<FriendRow>?>("friend-rows", null)
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    val version by AppState.version.collectAsState()

    var suggestions by com.porch.app.ui.components.rememberLast<List<Suggestion>?>("friend-suggestions", null)
    val sent = remember(viewer) { mutableStateMapOf<String, String>() }

    suspend fun load() {
        kotlinx.coroutines.coroutineScope {
            launch { attempt { Repo.friendLists() }.onSuccess { rows = it; error = null }.onFailure { error = Errors.message(it) } }
            launch { attempt { Repo.peopleSuggestions() }.onSuccess { suggestions = it }.onFailure { if (suggestions == null) suggestions = emptyList() } }
        }
        refreshing = false
    }
    LaunchedEffect(viewer, version) { load() }

    fun act(id: String, block: suspend () -> Unit) {
        if (busy[id] == true) return
        busy[id] = true
        scope.launch {
            try {
                attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }
                load(); AppState.refreshCounters()
            } finally { busy.remove(id) }
        }
    }

    val friends = rows.orEmpty().filter { it.relation == "friends" }

    Scaffold(topBar = {
        PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Friends") }, big = true, actions = {
            // your own card to show, and the scanner for theirs
            if (!com.porch.app.data.ViewAs.on) IconButton(onClick = { com.porch.app.ui.profile.QrCard.of = AppState.me?.active }) { Icon(PorchIcons.Qr, "Add with a QR code") }
            IconButton(onClick = onFindPeople) { Icon(PorchIcons.AddPeople, "Find people") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            com.porch.app.ui.components.PillTabs(
                listOf(if (friends.isEmpty()) "Friends" else "Friends · ${friends.size}", "Suggested"), tab, { tab = it },
                badges = listOf(0, 0),
            )
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refreshing = true; scope.launch { load() } }, modifier = Modifier.fillMaxSize()) {
                when {
                    tab == 1 -> SuggestionList(
                        suggestions, sent, busy,
                        onOpen = onOpenProfile, onFindPeople = onFindPeople,
                        onAdd = { s -> act(s.id) { sent[s.id] = Repo.sendFriendRequest(s.id) } },
                        onHide = { s ->
                            suggestions = suggestions?.filterNot { it.id == s.id }
                            val me = AppState.me?.active?.id ?: return@SuggestionList
                            scope.launch { attempt { Repo.hideSuggestion(me, s.id) } }
                        },
                    )
                    error != null && rows == null -> ErrorState(error!!) { scope.launch { load() } }
                    rows == null -> Column { repeat(6) { NotificationSkeleton() } }
                    else -> {
                        val list = friends
                        val active by AppState.activeNow.collectAsState()
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                            if (list.isEmpty()) item {
                                EmptyState(PorchIcons.People, "No friends yet", "Follow each other to become friends.", "Find people", onFindPeople)
                            }
                            items(list, key = { it.id }) { f ->
                                ListItem(
                                    modifier = Modifier.clickable { onOpenProfile(f.username) },
                                    leadingContent = {
                                        Box {
                                            Avatar(f.avatarUrl, f.displayName, 48.dp, id = f.id)
                                            active[f.id]?.let { com.porch.app.ui.components.ActiveDot(it, 14.dp, Modifier.align(Alignment.BottomEnd)) }
                                        }
                                    },
                                    headlineContent = { NameLine(f.displayName, f.verified, f.isBot, of = f.id) },
                                    supportingContent = {
                                        Text(if (f.since != null) "@${f.username} · friends since ${timeAgo(f.since)}" else "@${f.username}",
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },

                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Friends with Rina", "Follows you" and the like, from the database's reason. */
internal fun suggestionReason(s: Suggestion): String? = when (s.reason) {
    "follows_you" -> "Follows you"
    "mutual" -> if (s.mutualCount > 1) "Friends with ${s.reasonName} and ${s.mutualCount - 1} more" else "Friends with ${s.reasonName}"
    "followed_by" -> "Followed by ${s.reasonName}"
    "new" -> "New on Porch"
    "posts" -> "Posts often"
    else -> null
}

@Composable
private fun SuggestionList(
    list: List<Suggestion>?,
    sent: Map<String, String>,
    busy: Map<String, Boolean>,
    onOpen: (String) -> Unit,
    onFindPeople: () -> Unit,
    onAdd: (Suggestion) -> Unit,
    onHide: (Suggestion) -> Unit,
) {
    if (list == null) { Column { repeat(6) { NotificationSkeleton() } }; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (list.isEmpty()) item {
            EmptyState(PorchIcons.AddPeople, "No suggestions right now", "Search for people you know and add them.", "Find people", onFindPeople)
        } else item {
            Text("People you may know", style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))
        }
        items(list, key = { it.id }) { s ->
            Row(
                Modifier.animateItem().fillMaxWidth().clickable { onOpen(s.username) }.padding(start = Space.lg, end = Space.sm, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(s.avatarUrl, s.displayName, 64.dp, id = s.id)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    NameLine(s.displayName, s.verified, false, style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp), of = s.id)
                    Text(suggestionReason(s) ?: "@${s.username}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(Space.sm))
                    val now = com.porch.app.data.Followed.of(s.id) ?: sent[s.id]
                    if (now != null) com.porch.app.ui.components.ProfileButton(if (now == "requested") "Requested" else "Following", {}, Modifier.fillMaxWidth(), enabled = false)
                    else com.porch.app.ui.components.ProfileButton(if (s.reason == "follows_you") "Follow back" else "Follow", { onAdd(s) }, Modifier.fillMaxWidth(), primary = true, enabled = busy[s.id] != true)
                }
                IconButton(onClick = { onHide(s) }) {
                    Icon(PorchIcons.Close, "Remove ${s.displayName} from suggestions", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

