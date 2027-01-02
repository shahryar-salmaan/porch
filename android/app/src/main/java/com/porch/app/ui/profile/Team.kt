package com.porch.app.ui.profile

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Company
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.TeamMember
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.chats.PeoplePicker
import com.porch.app.ui.components.CompanyLogo
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.Looks
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PersonRow
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.hasTeam
import com.porch.app.ui.settings.ListLoading
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

// A company's page has a team (update 211): it invites people, and when they say yes its logo stands beside their name.

/** On a page's profile: its team for the page itself, the invitation for somebody it asked. Nothing for everyone else. */
@Composable
internal fun TeamPart(page: Profile, mine: Boolean, onOpenProfile: (String) -> Unit) {
    if (!hasTeam(page.isPage, page.verified) || ViewAs.on) return
    if (mine) {
        var open by remember { mutableStateOf(false) }
        ProfileButton("Your team", { open = true }, Modifier.fillMaxWidth().padding(bottom = Space.md), icon = PorchIcons.People)
        if (open) TeamSheet(page, onOpenProfile) { open = false }
        return
    }
    val me = AppState.me?.active ?: return
    if (me.isPage || me.isBot) return
    val scope = rememberCoroutineScope()
    var state by remember(page.id) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(page.id, me.id) { attempt { Repo.teamWith(page.id) }.onSuccess { state = it } }
    fun answer(yes: Boolean) {
        busy = true
        scope.launch {
            attempt { Repo.teamAnswer(page.id, yes) }.onSuccess {
                val was = state
                state = if (yes) "member" else null
                Looks.refresh(me.id)
                if (yes) AppState.toast("The logo of ${page.displayName} now stands beside your name") else if (was == "member") AppState.toast("You left the team")
            }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }
    when (state) {
        "invited" -> TeamAsk(page, me, busy, ::answer)
        "member" -> ProfileButton("You're on the team", { leaving = true }, Modifier.fillMaxWidth().padding(bottom = Space.md), icon = PorchIcons.Check)
    }
    if (leaving) ConfirmDialog("Leave the team?", "The logo of ${page.displayName} goes from beside your name.", "Leave", danger = true, onConfirm = { answer(false) }, onDismiss = { leaving = false })
}

/** "Tea Works wants you on its team", with how your name will look. */
@Composable
internal fun TeamAsk(page: Profile, me: Profile, busy: Boolean, onAnswer: (Boolean) -> Unit) = Surface(
    shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth().padding(bottom = Space.md),
) {
    Column(Modifier.padding(Space.lg)) {
        Text("${page.displayName} says you're on its team", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("If you say yes, its logo stands beside your name for everyone. You can leave any time.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(vertical = Space.md), verticalAlignment = Alignment.CenterVertically) {
            NameLine(me.displayName, me.verified, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), of = null)
            CompanyLogo(Company(page.id, page.username, page.displayName, page.avatarUrl), 17.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            ProfileButton("Yes, show it", { onAnswer(true) }, Modifier.weight(1f), primary = true, enabled = !busy)
            ProfileButton("No thanks", { onAnswer(false) }, Modifier.weight(1f), enabled = !busy)
        }
    }
}

@Composable
private fun TeamSheet(page: Profile, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var team by remember { mutableStateOf<List<TeamMember>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<TeamMember?>(null) }
    suspend fun load() { attempt { Repo.pageTeam() }.onSuccess { team = it; failed = null }.onFailure { failed = Errors.message(it) } }
    LaunchedEffect(page.id) { load() }
    fun act(done: (Int) -> String, block: suspend () -> Int) {
        scope.launch { attempt { block() }.onSuccess { AppState.toast(done(it)) }.onFailure { AppState.toast(Errors.message(it)) }; load() }
    }
    PorchSheet("Your team", "Your logo stands beside their name once they say yes.", scroll = false, onDismiss = onDismiss) { close ->
        val error = failed
        if (team == null && error != null) ErrorState(error) { scope.launch { load() } }
        else TeamBody(team, onInvite = { picking = true }, onOpen = { u -> close { onOpenProfile(u) } }, onRemove = { removing = it })
    }
    if (picking) PeoplePicker("Invite people", multi = true, exclude = team.orEmpty().mapTo(HashSet()) { it.id }, noBots = true, onDismiss = { picking = false }) { people ->
        act({ n -> if (n == 0) "Nobody new to invite" else if (n == 1) "Invited 1 person" else "Invited $n people" }) { Repo.teamInvite(people.map { it.id }) }
    }
    removing?.let { m ->
        ConfirmDialog(if (m.joined) "Take ${m.displayName} off the team?" else "Take the invitation back?", if (m.joined) "Your logo goes from beside their name." else "${m.displayName} can't say yes to it any more.",
            if (m.joined) "Remove" else "Take back", danger = true, onConfirm = { act({ "Done" }) { Repo.teamRemove(m.id); 0 } }, onDismiss = { removing = null })
    }
}

@Composable
internal fun TeamBody(team: List<TeamMember>?, onInvite: () -> Unit, onOpen: (String) -> Unit, onRemove: (TeamMember) -> Unit) = Column {
    ProfileButton("Invite people", onInvite, Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm), primary = true, icon = PorchIcons.AddPeople)
    if (team == null) ListLoading(4)
    else if (team.isEmpty()) SheetNote("Nobody yet. Invite the people who work with you, as many as you like.")
    else LazyColumn(Modifier.heightIn(min = 200.dp)) {
        items(team, key = { it.id }) { m ->
            PersonRow(m.avatarUrl, m.displayName, m.username, m.verified, id = m.id.takeIf { m.joined }, trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!m.joined) { Text("Waiting", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(4.dp)) }
                    TextButton(onClick = { onRemove(m) }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
            }) { onOpen(m.username) }
        }
    }
}
