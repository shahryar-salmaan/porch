package com.porch.app.ui.chats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FriendRow
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BarTitle
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PersonRow
import com.porch.app.ui.components.PersonSkeleton
import com.porch.app.ui.components.PickMark
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.ui.components.SheetHeading
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.components.SheetSearch
import com.porch.app.ui.components.rememberFriendRows
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class PickedPerson(val id: String, val name: String, val avatar: String?, val username: String = "", val verified: String? = null)

private fun FriendRow.picked() = PickedPerson(id, displayName, avatarUrl, username, verified)

/** Friends whose name (any word of it) or @username starts with, or else contains, what was typed. */
internal fun friendsMatching(friends: List<PickedPerson>, typed: String): List<PickedPerson> {
    val q = typed.trim().removePrefix("@").lowercase()
    if (q.isEmpty()) return friends
    fun PickedPerson.starts() = username.lowercase().startsWith(q) || name.lowercase().startsWith(q) || name.lowercase().split(' ').any { it.startsWith(q) }
    val (first, rest) = friends.partition { it.starts() }
    return first + rest.filter { q in it.name.lowercase() || q in it.username.lowercase() }
}

/** [people] is null while the first list loads. [searching]: more people may still be found. */
internal class PeopleFound(val people: List<PickedPerson>?, val searching: Boolean, val failed: String?)

/** Your friends at once (matched on the phone as you type), then everyone else who matches. */
@Composable
internal fun rememberPeople(typed: String, exclude: Set<String> = emptySet(), noBots: Boolean = false, withMe: Boolean = false): PeopleFound {
    val rows by rememberFriendRows()
    var others by remember { mutableStateOf<Pair<String, List<PickedPerson>>?>(null) }   // what was searched, who was found
    var failed by remember { mutableStateOf<String?>(null) }
    val q = typed.trim()
    LaunchedEffect(q) {
        failed = null
        if (q.isEmpty()) return@LaunchedEffect
        delay(250)
        attempt { Repo.search(q, "people") }
            .onSuccess { found -> others = q to found.filterNot { noBots && it.isBot }.map { PickedPerson(it.id, it.title, it.imageUrl, it.subtitle.orEmpty().removePrefix("@"), it.verified) } }
            .onFailure { failed = Errors.message(it) }
    }
    val me = AppState.me?.id
    val friends = rows?.filter { it.relation == "friends" }?.map { it.picked() }
    val everyone = if (q.isEmpty()) friends else (friendsMatching(friends.orEmpty(), q) + others?.takeIf { it.first == q }?.second.orEmpty()).distinctBy { it.id }
    // yourself on top, where that makes sense
    val self = AppState.me?.active?.takeIf { withMe }?.let { PickedPerson(it.id, com.porch.app.data.youName(it.displayName), it.avatarUrl, it.username, it.verified) }
    val you = if (self == null) emptyList() else friendsMatching(listOf(self), q)
    return PeopleFound(everyone?.filter { it.id !in exclude && it.id != me }?.let { you + it }, q.isNotEmpty() && others?.first != q && failed == null, failed)
}

/** Your friends, for a [PeoplePicker]; null while they load. */
@Composable
internal fun rememberFriends(): List<PickedPerson>? {
    val rows by rememberFriendRows()
    return rows?.filter { it.relation == "friends" }?.map { it.picked() }
}

/** The list under a search box: friends or results, or grey rows while there is nothing to show yet. */
internal fun LazyListScope.peopleRows(found: PeopleFound, typed: String, heading: Boolean = true, trailing: (@Composable (PickedPerson) -> Unit)? = null, isOn: (PickedPerson) -> Boolean = { false }, onClick: (PickedPerson) -> Unit) {
    val people = found.people
    if (heading && typed.isBlank() && !people.isNullOrEmpty()) item(key = "heading") { SheetHeading(if (people.any { it.id == AppState.me?.id }) "You and your friends" else "Your friends") }
    when {
        people == null || (people.isEmpty() && found.searching) -> items(6) { PersonSkeleton() }
        people.isEmpty() -> item { SheetNote(found.failed ?: if (typed.isBlank()) "No friends to show yet. Search for someone by name or @username." else "No one found.") }
        else -> items(people, key = { it.id }) { p ->
            PersonRow(p.avatar, p.name, p.username, p.verified, if (trailing != null) Modifier.semantics { selected = isOn(p) } else Modifier,
                trailing = trailing?.let { { it(p) } }, id = p.id) { onClick(p) }
        }
    }
}

/** Search for people (friends first, or only the ones in [from]) and pick one or several. */
@Composable
fun PeoplePicker(title: String, multi: Boolean, exclude: Set<String> = emptySet(), noBots: Boolean = false, withMe: Boolean = false, from: List<PickedPerson>? = null, onDismiss: () -> Unit, onPicked: (List<PickedPerson>) -> Unit) {
    var q by remember { mutableStateOf("") }
    val chosen = remember { mutableStateListOf<PickedPerson>() }
    PorchSheet(title, scroll = false, onDismiss = onDismiss) { close ->
        PickerBody(q, { q = it.take(40) }, if (from != null) PeopleFound(friendsMatching(from, q), false, null) else rememberPeople(q, exclude, noBots, withMe), chosen, multi, heading = from == null,
            onTap = { p -> if (!multi) close { onPicked(listOf(p)) } else if (!chosen.removeAll { it.id == p.id }) { chosen.add(p); q = "" } },
            onNext = { close { onPicked(chosen.toList()) } })
    }
}

@Composable
internal fun ColumnScope.PickerBody(q: String, onType: (String) -> Unit, found: PeopleFound, chosen: List<PickedPerson>, multi: Boolean, onTap: (PickedPerson) -> Unit, onNext: () -> Unit, heading: Boolean = true) {
    SheetSearch(q, onType, "Search by name or @username")
    // Who you picked so far, whatever you are searching for; tap one to take them out.
    AnimatedVisibility(chosen.isNotEmpty()) {
        LazyRow(contentPadding = PaddingValues(horizontal = Space.xl), horizontalArrangement = Arrangement.spacedBy(Space.md), modifier = Modifier.padding(vertical = Space.sm)) {
            items(chosen, key = { it.id }) { p ->
                Column(Modifier.animateItem().width(60.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Remove ${p.name}") { onTap(p) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Avatar(p.avatar, p.name, 52.dp, id = p.id)
                        Box(Modifier.align(Alignment.TopEnd).size(20.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape).padding(2.dp)
                            .background(MaterialTheme.colorScheme.onSurface, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(PorchIcons.Close, null, Modifier.size(10.dp), tint = MaterialTheme.colorScheme.surface)
                        }
                    }
                    Text(p.name.substringBefore(' '), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
    LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 260.dp).padding(horizontal = Space.sm)) {
        peopleRows(found, q, heading = heading, trailing = if (multi) ({ p -> PickMark(chosen.any { it.id == p.id }) }) else null, isOn = { p -> chosen.any { it.id == p.id } }, onClick = onTap)
    }
    if (multi) DialogConfirm(onNext, Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(top = Space.md), enabled = chosen.isNotEmpty()) {
        Text(if (chosen.isEmpty()) "Choose people" else "Next (${chosen.size})")
    }
}

/** Start a chat with one person, or make a group. */
@Composable
fun NewChatScreen(onBack: () -> Unit, onOpened: (String) -> Unit) {
    var group by remember { mutableStateOf(false) }
    var groupPeople by remember { mutableStateOf<List<PickedPerson>?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }   // the person whose chat is opening, or "group"
    val scope = rememberCoroutineScope()

    fun open(who: String, block: suspend () -> String) {
        if (opening != null) return
        opening = who
        scope.launch {
            attempt { block() }.onSuccess { AppState.bumpChats(); onOpened(it) }.onFailure { AppState.toast(Errors.message(it)) }
            opening = null
        }
    }

    var q by remember { mutableStateOf("") }
    val found = rememberPeople(q, withMe = true)
    Scaffold(topBar = { PorchTopBar(title = { BarTitle("New chat") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            NewChatBody(q, { q = it.take(40) }, found, opening, onGroup = { group = true }) { p -> open(p.id) { ChatCache.withPerson(AppState.me?.id.orEmpty(), p) } }
        }
    }
    if (group) PeoplePicker("New group", multi = true, onDismiss = { group = false }) { groupPeople = it }
    groupPeople?.let { people ->
        PorchSheet("Name your group", onDismiss = { groupPeople = null }) { _ ->
            GroupNameBody(people, busy = opening != null) { name -> open("group") { Repo.createGroupChat(name, people.map { it.id }) } }
        }
    }
}

@Composable
internal fun NewChatBody(q: String, onType: (String) -> Unit, found: PeopleFound, opening: String?, onGroup: () -> Unit, onPick: (PickedPerson) -> Unit) {
    OutlinedTextField(q, onType, singleLine = true, placeholder = { Text("Search by name or @username") }, shape = RoundedCornerShape(14.dp),
        leadingIcon = { Icon(PorchIcons.Search, null) }, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.sm))
    LazyColumn(contentPadding = PaddingValues(bottom = Space.xl)) {
        if (q.isBlank()) item(key = "group") {
            Row(Modifier.fillMaxWidth().clickable(onClick = onGroup).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.AddPeople, null, Modifier.size(22.dp)) }
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text("New group", style = MaterialTheme.typography.bodyLarge)
                    Text("Chat with several people at once", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
            }
        }
        peopleRows(found, q, trailing = { p ->
            if (opening == p.id) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }, onClick = onPick)
    }
}

@Composable
internal fun GroupNameBody(people: List<PickedPerson>, busy: Boolean, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.padding(vertical = Space.md), horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
            people.take(5).forEach { p ->
                Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape).padding(3.dp)) { Avatar(p.avatar, p.name, 52.dp, id = p.id) }
            }
        }
        val names = people.take(3).joinToString { it.name }
        Text(if (people.size > 3) "$names and ${people.size - 3} more" else names, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Friends come straight in. Others are asked first, in their message requests.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = Space.sm))
        Spacer(Modifier.height(Space.lg))
        OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Group name") }, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.md))
        DialogConfirm({ onCreate(name.trim()) }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && !busy) { Text(if (busy) "Creating…" else "Create group") }
    }
}
