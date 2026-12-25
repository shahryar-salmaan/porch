package com.porch.app.ui.profile

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.REACH_LEVELS
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.verifiedLabel
import com.porch.app.ui.theme.Space
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.Pick
import com.porch.app.ui.settings.PickRow
import com.porch.app.ui.settings.SettingsCard
import kotlinx.coroutines.launch

/**
 * Staff tools for one profile, like the website's admin box on a profile: the blue tick,
 * ban / suspend / unban, and (admins only) which profiles belong to the same person.
 * The app only hides what your role can't do; the database checks every action and logs it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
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
    // Their staff role: the list names each person's main profile, so their other profiles are looked up too
    var role by remember { mutableStateOf<String?>(null) }   // null until known, empty for none
    LaunchedEffect(reload, linked) {
        if (me.can("roles.manage")) attempt { Repo.staffList() }.onSuccess { l -> role = l.firstOrNull { s -> s.id == p.id || linked.any { it.id == s.id } }?.role.orEmpty() }
    }
    var newRole by remember { mutableStateOf<String?>(null) }
    newRole?.let { r -> com.porch.app.ui.settings.ConfirmRole(p.id, p.displayName, r, onClose = { newRole = null }) { role = r; reload++ } }
    fun act(done: String, block: suspend () -> Unit) {
        busy = true
        scope.launch {
            attempt { block() }.onSuccess { AppState.toast(done); reload++ }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    var coins by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(coining) { if (me.staffRole == "owner" && !p.isBot && !coining) attempt { Repo.coinsOf(p.id) }.onSuccess { coins = it } }

    val numbers = rememberPersonStats(p, coining)
    PorchSheet("Staff tools", "Everything you do here is logged", onDismiss = onDone) { close ->
        StaffBody(
            p, banned, linked, tick, reach, coins, busy, owner = me.staffRole == "owner", can = me::can,
            onInvestigate = { investigating = true }, onView = { viewing = true }, onEdit = { correcting = true }, onCoins = { coining = true },
            onTick = { k -> act(if (k == null) "Tick removed" else if (k == "staff") "Porch Staff badge given" else if (k == "identity") "ID badge given" else "Verified as ${verifiedLabel(k).lowercase()}") { Repo.setVerified(p.id, k); tick = k; AppState.bump() } },
            onBadges = { close(onBadges) },
            onReach = { v -> act("Reach: ${REACH_LEVELS.first { it.first == v }.second.lowercase()}") { Repo.setProfileReach(p.id, v); reach = v } },
            onMessage = { noticing = true }, onBan = { banning = true }, onUnban = { act("Unbanned") { Repo.unbanProfileOwner(p.id) } },
            role = role.takeIf { !p.isBot && !p.isPage && p.id != me.id && linked.none { it.id == me.id } }, onRole = { newRole = it }, stats = numbers,
        )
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
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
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

private val TICKS = listOf(
    Pick("", "None", "No tick"), Pick("creator", "Creator", "Blue. Known for what they make"),
    Pick("figure", "Public figure", "Blue star. Artist, athlete, writer, leader"), Pick("business", "Business", "Blue. A shop or company"),
    Pick("media", "News or media", "Red. A newspaper, channel or news site"), Pick("organization", "Organization", "Purple. A charity, school or club"),
)
/** The old blue badge can be kept or taken away here, not given. The ID badge (without a request), Government and Porch Staff are only for the owner to give. */
private fun ticks(now: String?, owner: Boolean, person: Boolean) = TICKS + listOfNotNull(
    if (owner || now == "government") Pick("government", "Government", "Grey. An office or official. Only you can give it".takeIf { owner } ?: "Grey. An office or official") else null,
    Pick("official", "Official", "Gold. Porch's own accounts"),
    if (owner && person || now == "staff") Pick("staff", "Porch Staff", "Porch's logo. Only for people with a staff role; it goes when they leave the team. Only you can give it".takeIf { owner } ?: "Porch's logo. Only the owner changes it") else null,
    if (now == "person") Pick("person", "Old blue badge", "Not given any more") else null,
    Pick("identity", "ID verified", if (now == "identity") "Green. Their official ID was checked" else if (owner) "Green. For someone whose official ID you checked yourself" else "Green. Only the owner can give it by hand. They can send an ID in Settings, under Verification"),
)
/** The owner gives the ID badge without a request: only after looking at the ID themselves. */
@Composable
private fun GiveIdBadge(name: String, onDismiss: () -> Unit, onGive: () -> Unit) = com.porch.app.ui.components.ConfirmDialog("Give $name the ID badge?",
    "It tells everyone that their official ID was checked. Only give it if you checked it yourself.", "I checked it", onConfirm = onGive, onDismiss = onDismiss)

private fun reachWords(v: Float) = when (v) {
    0f -> "Not in For You at all"; 0.1f -> "Only after everything else"; 0.5f -> "Shown less than usual"; 1f -> "Like everyone else's"; 2f -> "Shown more than usual"; else -> "Shown the most"
}

/** What the sheet shows. Only what your role can do is there; the database checks it again. */
@Composable
internal fun StaffBody(
    p: Profile, banned: Boolean?, linked: List<com.porch.app.data.LinkedProfile>, tick: String?, reach: Float, coins: Long?, busy: Boolean,
    owner: Boolean, can: (String) -> Boolean,
    onInvestigate: () -> Unit, onView: () -> Unit, onEdit: () -> Unit, onCoins: () -> Unit, onTick: (String?) -> Unit, onBadges: () -> Unit,
    onReach: (Float) -> Unit, onMessage: () -> Unit, onBan: () -> Unit, onUnban: () -> Unit, role: String? = null, onRole: (String) -> Unit = {}, stats: com.porch.app.data.PersonStats? = null,
) = Column {
    var givingId by remember { mutableStateOf(false) }
    if (givingId) GiveIdBadge(p.displayName, onDismiss = { givingId = false }) { if (!busy) onTick("identity") }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Avatar(p.avatarUrl, p.displayName, 56.dp, id = p.id)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            NameLine(p.displayName, tick, style = MaterialTheme.typography.titleMedium)
            Text("@${p.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val joined = p.createdAt?.let { runCatching { java.time.OffsetDateTime.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)) }.getOrNull() }
            val kind = if (p.isBot) "Bot" else if (p.isPage) "Page" else null
            listOfNotNull(kind, joined?.let { "Joined $it" }).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (banned != null && can("users.view")) {
            val ink = if (banned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            Text(if (banned) "Restricted" else "In good standing", style = MaterialTheme.typography.labelMedium, color = ink,
                modifier = Modifier.background(ink.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
        }
    }
    if (owner && stats != null) PersonNumbers(stats)
    if (linked.isNotEmpty()) SettingsCard("Same person also runs") {
        linked.forEach { ItemRow("@${it.username}", icon = PorchIcons.Person, value = if (it.isMain) "Main profile" else null) }
    }
    if (owner) SettingsCard("Only you, as the owner") {
        ItemRow("Investigate", "Who they chat with most, and their chats. Needs a code and a reason", PorchIcons.Search, onClick = onInvestigate)
        if (!p.isBot && !p.isPage) ItemRow("See as them", "The app as they see it. You can remove things, not change them", PorchIcons.Eye, onClick = onView)
        ItemRow("Edit profile", "Name, username, bio or photo", PorchIcons.Edit, onClick = onEdit)
        if (!p.isBot) ItemRow("Coins", "Add some or take some away", PorchIcons.Coins, value = coins?.let { com.porch.app.ui.apps.coins(it) }, onClick = onCoins)
    }
    val ticks = can("verification.review"); val badges = can("badges.manage"); val boost = can("content.boost")
    if (ticks || badges || boost) SettingsCard("Profile") {
        if (ticks) PickRow("Verified badge", PorchIcons.Verified, ticks(tick, owner, !p.isBot && !p.isPage), tick.orEmpty()) {
            if (it == "identity") { if (owner && !p.isBot && !p.isPage) givingId = true else AppState.toast("They have to send an ID first: Settings, Verification, It's really me.") } else if (!busy) onTick(it.ifEmpty { null })
        }
        if (badges) ItemRow("Badges", icon = PorchIcons.Trophy, onClick = onBadges)
        if (boost) PickRow("Reach in For You", PorchIcons.Rocket, REACH_LEVELS.map { (v, label) -> Pick(v.toString(), label, reachWords(v)) }, reach.toString(),
            "How often their posts show up for other people.") { if (!busy) onReach(it.toFloat()) }
    }
    val roles = if (role == null) emptyList() else com.porch.app.ui.settings.rolesToGive(role, can)
    if (roles.isNotEmpty()) SettingsCard("Staff") { PickRow("Staff role", PorchIcons.Shield, roles, role.orEmpty(), "What they can do in Porch. It covers all their profiles.", onRole) }
    val ban = can("users.ban") || can("users.suspend")
    if (can("users.restrict") || ban) SettingsCard("Account", footer = if (ban && banned == true) "This covers all their profiles and bots." else null) {
        if (can("users.restrict")) ItemRow("Message from Porch", "They see Porch, not your name", PorchIcons.Mail, onClick = onMessage)
        if (ban && banned == true) ItemRow("Lift the ban or suspension", "They can post and chat again", PorchIcons.Undo, enabled = !busy, onClick = onUnban)
        else if (ban) ItemRow("Ban or suspend", "All their profiles, pages and bots", PorchIcons.Block, danger = true, enabled = !busy && banned != null, onClick = onBan)
    }
}
