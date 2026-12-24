package com.porch.app.ui.chats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatSummary
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar

/** Does this chat fit what was typed? Looks at its name, the person's own name (behind a nickname) and @username. */
internal fun ChatSummary.matches(query: String): Boolean {
    val q = query.trim().removePrefix("@").lowercase()
    return q.isEmpty() || listOfNotNull(title, otherName.takeIf { kind == "direct" }, otherUsername).any { q in it.lowercase() }
}

/** People who fit what was typed and have no chat in the list yet: friends first, then everyone on Porch. */
@Composable
internal fun rememberPeopleFor(query: String, meId: String, chats: List<ChatSummary>?): List<PickedPerson> {
    val q = query.trim().removePrefix("@")
    var friends by remember(meId) { mutableStateOf<List<PickedPerson>?>(null) }
    var found by remember(meId) { mutableStateOf(emptyList<PickedPerson>()) }
    LaunchedEffect(q, meId) {
        if (q.isEmpty()) { found = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        if (friends == null) attempt { Repo.friendLists() }.onSuccess { list ->
            friends = list.filter { it.relation == "friends" }.map { PickedPerson(it.id, it.displayName, it.avatarUrl) }
        }
        found = if (q.length < 2) emptyList()
            else attempt { Repo.search(q, "people") }.getOrNull()?.map { PickedPerson(it.id, it.title, it.imageUrl) } ?: emptyList()
    }
    if (q.isEmpty()) return emptyList()
    val have = chats.orEmpty().mapNotNullTo(HashSet()) { it.otherId }
    return (friends.orEmpty().filter { q.lowercase() in it.name.lowercase() } + found)
        .filter { it.id != meId && it.id !in have }.distinctBy { it.id }.take(20)
}

internal fun LazyListScope.peopleResults(people: List<PickedPerson>, onOpen: (PickedPerson) -> Unit) {
    if (people.isEmpty()) return
    item(key = "people-title") {
        Text("More people", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
    }
    items(people, key = { "person-${it.id}" }) { p ->
        Row(Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.avatar, p.name, 48.dp, id = p.id)
            Spacer(Modifier.width(14.dp))
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
