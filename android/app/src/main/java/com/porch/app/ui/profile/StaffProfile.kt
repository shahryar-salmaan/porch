package com.porch.app.ui.profile

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.REACH_LEVELS
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.verifiedLabel
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * Staff tools for one profile, like the website's admin box on a profile: the blue tick,
 * ban / suspend / unban, and (admins only) which profiles belong to the same person.
 * The app only hides what your role can't do; the database checks every action and logs it.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun StaffProfileSheet(p: Profile, onBadges: () -> Unit, onDone: () -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var banned by remember { mutableStateOf<Boolean?>(null) }
    var linked by remember { mutableStateOf<List<com.porch.app.data.LinkedProfile>>(emptyList()) }
    var tick by remember { mutableStateOf(p.verified) }
    var busy by remember { mutableStateOf(false) }
    var banning by remember { mutableStateOf(false) }
    var noticing by remember { mutableStateOf(false) }
    var reach by remember { mutableStateOf(p.reach) }
    var investigating by remember { mutableStateOf(false) }
    var correcting by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    if (viewing) OwnerViewStart(p, onClose = { viewing = false })
    var coining by remember { mutableStateOf(false) }
    if (coining) com.porch.app.ui.apps.OwnerCoins(com.porch.app.ui.chats.PickedPerson(p.id, p.displayName, p.avatarUrl, p.username, p.verified), onDismiss = { coining = false })
    if (correcting) com.porch.app.ui.components.OwnerProfileEdit(p, onDismiss = { correcting = false }) { onDone() }
    if (investigating) OwnerInvestigation(p, onClose = { investigating = false })
    val isAdmin = me.staffRole == "owner" || me.staffRole == "admin"
    LaunchedEffect(reload) {
        banned = if (me.can("users.view")) runCatching { Repo.profileIsBanned(p.id) }.getOrNull() else false
        if (isAdmin) linked = runCatching { Repo.linkedProfiles(p.id) }.getOrDefault(emptyList()).filter { it.id != p.id }
    }
    fun act(done: String, block: suspend () -> Unit) {
        busy = true
        scope.launch {
            attempt { block() }.onSuccess { AppState.toast(done); reload++ }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg).navigationBarsPadding().padding(bottom = Space.lg)) {
            Text("Staff tools", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Text("@${p.username} · everything here is logged", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (me.staffRole == "owner") {
                Spacer(Modifier.height(Space.md))
                OutlinedButton(onClick = { investigating = true }, modifier = Modifier.fillMaxWidth()) { Text("Investigate: activity and chats (owner)") }
                if (!p.isBot && !p.isPage) OutlinedButton(onClick = { viewing = true }, modifier = Modifier.fillMaxWidth()) { Text("See as them: read-only (owner)") }
                OutlinedButton(onClick = { correcting = true }, modifier = Modifier.fillMaxWidth()) { Text("Edit name, username, bio or photo (owner)") }
                if (!p.isBot) OutlinedButton(onClick = { coining = true }, modifier = Modifier.fillMaxWidth()) { Text("Add or take coins (owner)") }
            }

            if (isAdmin && linked.isNotEmpty()) {
                Spacer(Modifier.height(Space.md))
                Text("Same person also runs: " + linked.joinToString(", ") { "@${it.username}" + if (it.isMain) " (main)" else "" },
                    style = MaterialTheme.typography.bodyMedium)
            }

            if (me.can("verification.review")) {
                Spacer(Modifier.height(Space.lg))
                Text("Blue tick", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.padding(top = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    listOf(null, "person", "creator", "business", "official").forEach { k ->
                        FilterChip(selected = tick == k, enabled = !busy, onClick = {
                            if (tick != k) act(if (k == null) "Tick removed" else "Verified as ${verifiedLabel(k).lowercase()}") {
                                Repo.setVerified(p.id, k); tick = k; AppState.bump()
                            }
                        }, label = { Text(if (k == null) "None" else verifiedLabel(k)) })
                    }
                }
            }

            if (me.can("badges.manage")) {
                Spacer(Modifier.height(Space.lg))
                OutlinedButton(onClick = onBadges, modifier = Modifier.fillMaxWidth()) { Text("Badges") }
            }

            if (me.can("content.boost")) {
                Spacer(Modifier.height(Space.lg))
                Text("For You reach", style = MaterialTheme.typography.titleSmall)
                androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    REACH_LEVELS.forEach { (v, label) ->
                        FilterChip(selected = reach == v, enabled = !busy, onClick = {
                            if (reach != v) act("Reach: ${label.lowercase()}") { Repo.setProfileReach(p.id, v); reach = v }
                        }, label = { Text(label) })
                    }
                }
            }

            if (me.can("users.restrict")) {
                Spacer(Modifier.height(Space.lg))
                OutlinedButton(onClick = { noticing = true }, modifier = Modifier.fillMaxWidth()) { Text("Message from Porch") }
            }

            if (me.can("users.ban") || me.can("users.suspend")) {
                Spacer(Modifier.height(Space.lg))
                Text("Account", style = MaterialTheme.typography.titleSmall)
                when (banned) {
                    true -> {
                        Text("This person is banned or suspended (all their profiles and bots).",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(enabled = !busy, onClick = { act("Unbanned") { Repo.unbanProfileOwner(p.id) } },
                            modifier = Modifier.padding(top = Space.xs)) { Text("Unban") }
                    }
                    false -> Button(enabled = !busy, onClick = { banning = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.padding(top = Space.xs)) { Text("Ban or suspend…") }
                    null -> Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (noticing) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        PorchDialog(
            onDismissRequest = { if (!busy) noticing = false },
            title = { Text("Message from Porch") },
            text = {
                Column {
                    Text("A private message from the Porch team. They see \"From Porch\", not your name. It is saved in the audit log.",
                        style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(Space.sm))
                    OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(Space.xs))
                    OutlinedTextField(body, { body = it.take(2000) }, label = { Text("Message") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                DialogConfirm(enabled = title.isNotBlank() && body.isNotBlank() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            Repo.sendNotice(p.id, title, body)
                            noticing = false
                            AppState.toast("Message sent")
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            AppState.toast(Errors.message(e))
                        } finally { busy = false }
                    }
                }) { Text("Send") }
            },
            dismissButton = { DialogCancel(enabled = !busy, onClick = { noticing = false }) { Text("Cancel") } },
        )
    }

    if (banning) {
        var reason by remember { mutableStateOf("") }
        // 0 = for good; otherwise a suspension in days
        var days by remember { mutableIntStateOf(if (me.can("users.ban")) 0 else 7) }
        PorchDialog(
            onDismissRequest = { if (!busy) banning = false },
            title = { Text("Ban or suspend ${p.displayName}?") },
            text = {
                Column {
                    Text("This applies to every profile, page and bot of the person behind this profile. They can still look around.")
                    Spacer(Modifier.height(Space.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                        if (me.can("users.suspend")) listOf(1, 7, 30).forEach { d ->
                            FilterChip(days == d, { days = d }, { Text("$d day" + if (d > 1) "s" else "") })
                        }
                        if (me.can("users.ban")) FilterChip(days == 0, { days = 0 }, { Text("For good") })
                    }
                    Spacer(Modifier.height(Space.sm))
                    OutlinedTextField(reason, { reason = it.take(300) }, label = { Text(if (me.staffRole == "owner") "Reason (optional, they'll see it)" else "Reason (they'll see it)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                DialogConfirm(danger = true, enabled = !busy && (reason.isNotBlank() || me.staffRole == "owner"), onClick = {
                    val r = reason.trim().ifEmpty { "No reason given" }
                    banning = false
                    act(if (days == 0) "Banned" else "Suspended for $days days") {
                        if (days == 0) Repo.banProfileOwner(p.id, r) else Repo.suspendProfileOwner(p.id, r, days)
                    }
                }) { Text(if (days == 0) "Ban" else "Suspend") }
            },
            dismissButton = { DialogCancel(enabled = !busy, onClick = { banning = false }) { Text("Cancel") } },
        )
    }
}
