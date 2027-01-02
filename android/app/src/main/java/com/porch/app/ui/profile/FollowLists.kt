package com.porch.app.ui.profile

import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.porch.app.ui.components.sheetHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** The tabs of the people sheet. */
enum class PeopleTab(val title: String) { Friends("Friends"), Followers("Followers"), Following("Following") }

/**
 * Friends, Followers and Following, in tabs, with a search box. Each person's privacy
 * settings decide what shows (the database enforces it; this only explains an empty list).
 * On your own profile you can remove a follower or unfollow someone right here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowListSheet(
    profile: Profile,
    start: PeopleTab,
    mine: Boolean,      // the profile you're using: remove / unfollow buttons
    owned: Boolean,     // any profile of yours: every list shows
    canSee: Boolean,    // you can see this profile at all (private profiles)
    isFriend: Boolean,
    onOpenProfile: (username: String, from: PeopleTab) -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tabs = if (profile.isPage || profile.isBot) listOf(PeopleTab.Followers, PeopleTab.Following) else PeopleTab.entries
    var tab by remember { mutableStateOf(if (start in tabs) start else PeopleTab.Followers) }
    // Each list is loaded once when its tab is first shown; missing means still loading.
    val lists = remember { mutableStateMapOf<PeopleTab, List<Profile>>() }
    val failed = remember { mutableStateMapOf<PeopleTab, Boolean>() }
    var query by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Profile?>(null) }
    var followed by remember { mutableStateOf<Set<String>?>(null) }   // whom you follow; null until known
    var busy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(mine) { if (mine) runCatching { Repo.followedIds(profile.id) }.onSuccess { followed = it } }
    val scope = rememberCoroutineScope()
    fun hidden(t: PeopleTab): Boolean {
        if (owned) return false
        if (!canSee) return true
        val v = if (t == PeopleTab.Friends) profile.friendsListVisibility else profile.followsListVisibility
        return v == "only_me" || (v == "friends" && !isFriend)
    }

    LaunchedEffect(tab) {
        if (hidden(tab) || lists.containsKey(tab)) return@LaunchedEffect
        runCatching {
            when (tab) {
                PeopleTab.Friends -> Repo.profileFriends(profile.id)
                PeopleTab.Followers -> Repo.followList(profile.id, true)
                PeopleTab.Following -> Repo.followList(profile.id, false)
            }
        }.onSuccess { lists[tab] = it; failed.remove(tab) }
            .onFailure { failed[tab] = true; AppState.toast(Errors.message(it)) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.sheetHeight(0.9f)) {
            Text(profile.displayName, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = Space.sm))
            SecondaryTabRow(selectedTabIndex = tabs.indexOf(tab), containerColor = Color.Transparent) {
                tabs.forEach { t -> Tab(tab == t, { tab = t; query = "" }, text = { Text(t.title) }) }
            }
            if (hidden(tab)) {
                Box(Modifier.weight(1f)) {
                    EmptyState(PorchIcons.Lock, "This list is private",
                        if (!canSee) "Follow ${profile.displayName} to see their connections."
                        else "${profile.displayName} chose who can see it.")
                }
                return@Column
            }
            TextField(
                query, { query = it.take(40) }, singleLine = true,
                placeholder = { Text("Search") },
                leadingIcon = { Icon(PorchIcons.Search, null) },
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).heightIn(min = 44.dp),
            )
            val all = lists[tab]
            Box(Modifier.weight(1f)) {
                when {
                    all == null && failed[tab] == true ->
                        EmptyState(PorchIcons.People, "Couldn't load this list", "Check your connection and try again.")
                    all == null -> Loading()
                    else -> {
                        val q = query.trim().lowercase()
                        val shown = if (q.isEmpty()) all else all.filter {
                            it.displayName.lowercase().contains(q) || it.username.lowercase().contains(q)
                        }
                        if (shown.isEmpty()) EmptyState(
                            PorchIcons.People,
                            when {
                                q.isNotEmpty() -> "No one found"
                                tab == PeopleTab.Friends -> "No friends to show"
                                tab == PeopleTab.Followers -> "No followers to show"
                                else -> "Not following anyone yet"
                            },
                        ) else LazyColumn(Modifier.fillMaxWidth()) {
                            items(shown, key = { it.id }) { person ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { onDismiss(); onOpenProfile(person.username, tab) }
                                        .padding(horizontal = Space.lg, vertical = Space.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Avatar(person.avatarUrl, person.displayName, 48.dp, id = person.id)
                                    Spacer(Modifier.width(Space.md))
                                    Column(Modifier.weight(1f)) {
                                        NameLine(person.displayName, person.verified, person.isBot, style = MaterialTheme.typography.bodyLarge, of = person.id)
                                        Text("@${person.username}", style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    // a follower you don't follow yet: follow them back right here (removing them becomes the small x)
                                    val back = mine && tab == PeopleTab.Followers && !person.isBot && followed?.contains(person.id) == false
                                    if (back) {
                                        com.porch.app.ui.components.ProfileButton("Follow back", {
                                            busy = person.id
                                            scope.launch {
                                                runCatching { Repo.setFollowing(profile.id, person.id, true) }
                                                    .onSuccess { followed = followed.orEmpty() + person.id; lists.remove(PeopleTab.Following); if (person.isPrivate) AppState.toast("Request sent"); onChanged() }
                                                    .onFailure { AppState.toast(Errors.message(it)) }
                                                busy = null
                                            }
                                        }, Modifier.padding(start = Space.sm), primary = true, enabled = busy != person.id)
                                        androidx.compose.material3.IconButton(onClick = { confirm = person }) {
                                            Icon(PorchIcons.Close, "Remove ${person.displayName}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    } else if (mine && tab != PeopleTab.Friends) FilledTonalButton(onClick = { confirm = person }, modifier = Modifier.padding(start = Space.sm)) {
                                        Text(if (tab == PeopleTab.Followers) "Remove" else "Following")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { person ->
        val removing = tab == PeopleTab.Followers
        val listTab = tab
        ConfirmDialog(
            if (removing) "Remove ${person.displayName}?" else "Unfollow ${person.displayName}?",
            if (removing) "They won't be told. They can follow you again later."
            else "Their posts will stop showing up in your feed.",
            if (removing) "Remove" else "Unfollow", danger = true,
            onConfirm = {
                val me = AppState.me ?: return@ConfirmDialog
                scope.launch {
                    runCatching {
                        if (removing) Repo.removeFollower(me.id, person.id) else Repo.setFollowing(me.id, person.id, false)
                    }.onSuccess {
                        lists[listTab] = lists[listTab].orEmpty().filter { it.id != person.id }
                        if (!removing) followed = followed?.minus(person.id)
                        onChanged()
                    }.onFailure { AppState.toast(Errors.message(it)) }
                }
            },
            onDismiss = { confirm = null },
        )
    }
}
