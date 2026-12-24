package com.porch.app.ui.profile

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Community
import com.porch.app.data.Errors
import com.porch.app.data.GroupMember
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * Running a group, like on the website: people asking to join, the members (roles and
 * removing), and the group's name, description and privacy (admins only).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupManageSheet(g: Community, myRole: String, onDismiss: () -> Unit, onChanged: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val admin = myRole == "admin"
    val tabs = listOfNotNull("Requests", "Members", if (admin) "Details" else null)
    var tab by remember { mutableIntStateOf(0) }
    var requests by remember { mutableStateOf<List<GroupMember>?>(null) }
    var answers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var members by remember { mutableStateOf<List<GroupMember>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<GroupMember?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        problem = null
        attempt { Repo.groupMembers(g.id, "requested") }.onSuccess { requests = it }.onFailure { problem = Errors.message(it) }
        attempt { Repo.joinAnswers(g.id) }.onSuccess { answers = it }
        attempt { Repo.groupMembers(g.id) }.onSuccess { members = it }.onFailure { problem = Errors.message(it) }
    }
    LaunchedEffect(g.id) { load() }
    fun act(block: suspend () -> Unit) {
        scope.launch {
            attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }
            load(); onChanged()
        }
    }

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(bottom = Space.lg)) {
            Text("Manage group", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(horizontal = Space.lg))
            PillTabs(tabs, tab, { tab = it }, badges = listOf(requests?.size ?: 0))
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 480.dp)) {
                val notLoaded = (tabs[tab] == "Requests" && requests == null) || (tabs[tab] == "Members" && members == null)
                if (notLoaded && problem != null) com.porch.app.ui.components.ErrorState(problem!!) { scope.launch { load() } }
                else when (tabs[tab]) {
                    "Requests" -> PeopleList(requests, "No one is waiting to join.", onOpenProfile,
                        note = { m -> answers[m.profile!!.id]?.let { a -> if (g.joinQuestion.isNotBlank()) "“$a”" else a } }) { m ->
                        Button(onClick = { act { Repo.approveMember(g.id, m.profile!!.id, true) } }) { Text("Approve") }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(onClick = { act { Repo.approveMember(g.id, m.profile!!.id, false) } }) { Text("Decline") }
                    }
                    "Members" -> PeopleList(members, "No members yet.", onOpenProfile) { m ->
                        val p = m.profile!!
                        val canChange = p.id != me.id && (admin || (myRole == "moderator" && m.role == "member"))
                        if (canChange) {
                            var open by remember { mutableStateOf(false) }
                            Box {
                                TextButton(onClick = { open = true }) { Text(roleName(m.role)) }
                                DropdownMenu(open, { open = false }) {
                                    if (admin) listOf("member", "moderator", "admin").filter { it != m.role }.forEach { r ->
                                        DropdownMenuItem(text = { Text("Make ${roleName(r).lowercase()}") }, onClick = { open = false; act { Repo.setMemberRole(g.id, p.id, r) } })
                                    }
                                    DropdownMenuItem(text = { Text("Remove from group", color = MaterialTheme.colorScheme.error) }, onClick = { open = false; removing = m })
                                }
                            }
                        } else if (m.role != "member") Text(roleName(m.role), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = Space.sm))
                    }
                    "Details" -> GroupDetails(g) { name, about, privacy, rules, question ->
                        act {
                            Repo.updateCommunity(g.id, name, about, privacy, null)
                            if (rules != g.rules || question != g.joinQuestion) Repo.setGroupRules(g.id, rules, question)
                            AppState.toast("Saved")
                        }
                    }
                }
            }
        }
    }
    removing?.let { m ->
        ConfirmDialog("Remove ${m.profile?.displayName}?", "They can ask to join again.", "Remove", danger = true,
            onConfirm = { act { Repo.removeMember(g.id, m.profile!!.id) } }, onDismiss = { removing = null })
    }
}

private fun roleName(r: String) = when (r) { "admin" -> "Admin"; "moderator" -> "Moderator"; else -> "Member" }

@Composable
private fun PeopleList(list: List<GroupMember>?, empty: String, onOpenProfile: (String) -> Unit, note: (GroupMember) -> String? = { null }, actions: @Composable (GroupMember) -> Unit) {
    when {
        list == null -> Loading(Modifier.fillMaxWidth().height(160.dp))
        list.isEmpty() -> Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Space.xl))
        else -> LazyColumn {
            items(list, key = { it.profile!!.id }) { m ->
                val p = m.profile!!
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable { onOpenProfile(p.username) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.avatarUrl, p.displayName, 40.dp, id = p.id)
                        Spacer(Modifier.width(Space.md))
                        Column {
                            Text(p.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@${p.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            note(m)?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)) }
                        }
                    }
                    actions(m)
                }
            }
        }
    }
}

@Composable
private fun GroupDetails(g: Community, onSave: (String, String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf(g.name) }
    var about by remember { mutableStateOf(g.description) }
    var privacy by remember { mutableStateOf(g.privacy) }
    var rules by remember { mutableStateOf(g.rules) }
    var question by remember { mutableStateOf(g.joinQuestion) }
    Column(Modifier.padding(horizontal = Space.lg).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(14.dp))
        OutlinedTextField(about, { about = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("About") }, minLines = 3, shape = RoundedCornerShape(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(privacy == "public", { privacy = "public" }, label = { Text("Public") })
            FilterChip(privacy == "private", { privacy = "private" }, label = { Text("Private") })
        }
        Text(if (privacy == "public") "Anyone can see posts and join." else "Only members see posts. People ask to join and you approve them.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(rules, { rules = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text("Group rules") },
            placeholder = { Text("One rule per line, e.g. Be kind. No selling.") }, minLines = 3, shape = RoundedCornerShape(14.dp),
            supportingText = { Text("Shown on the group's page and to people joining.") })
        if (privacy == "private") OutlinedTextField(question, { question = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Question for people asking to join") },
            placeholder = { Text("e.g. Which batch are you from?") }, shape = RoundedCornerShape(14.dp),
            supportingText = { Text("Only you and the group's moderators see the answers.") })
        Button(onClick = { onSave(name.trim(), about.trim(), privacy, rules.trim(), if (privacy == "private") question.trim() else g.joinQuestion) },
            enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Save") }
    }
}
