package com.porch.app.ui.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FriendRow
import com.porch.app.data.ProfileDetails
import com.porch.app.data.RelationshipRequest
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private val STATUSES = listOf(
    "single" to "Single", "in_relationship" to "In a relationship", "engaged" to "Engaged", "married" to "Married",
    "civil_union" to "In a civil union", "domestic_partnership" to "In a domestic partnership", "open" to "In an open relationship",
    "complicated" to "It's complicated", "separated" to "Separated", "divorced" to "Divorced", "widowed" to "Widowed",
)
private val SOLO = setOf("single", "divorced", "widowed", "separated")
private fun statusName(s: String?) = STATUSES.firstOrNull { it.first == s }?.second

/** Birthday like "12 March" (the year stays private), from "1998-03-12". */
private fun birthdayText(d: String): String = runCatching {
    val date = java.time.LocalDate.parse(d.take(10))
    "${date.dayOfMonth} ${date.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}"
}.getOrDefault("")

/** The About box on a profile, like the website. Shows only what the database lets you see. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutCard(profileId: String, onOpenProfile: (String) -> Unit) {
    var d by remember(profileId) { mutableStateOf<ProfileDetails?>(null) }
    var partner by remember(profileId) { mutableStateOf<com.porch.app.data.Profile?>(null) }
    val version by AppState.version.collectAsState()
    LaunchedEffect(profileId, version) {
        d = runCatching { Repo.profileDetails(profileId) }.getOrNull()
        partner = d?.partner?.let { id -> runCatching { Repo.profileById(id) }.getOrNull() }
    }
    val x = d ?: return
    val context = LocalContext.current
    val rows = buildList<Pair<ImageVector, @Composable () -> Unit>> {
        statusName(x.relationshipStatus)?.let { s ->
            add(Icons.Outlined.FavoriteBorder to {
                Row {
                    Text(s)
                    val p = partner
                    if (p != null && x.relationshipStatus !in SOLO) {
                        Text(" with ")
                        Text(p.displayName, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onOpenProfile(p.username) })
                    }
                }
            })
        }
        if (x.currentCity.isNotBlank()) add(Icons.Outlined.Home to { Text("Lives in ${x.currentCity}") })
        if (x.hometown.isNotBlank()) add(Icons.Outlined.Place to { Text("From ${x.hometown}") })
        if (x.work.isNotBlank()) add(Icons.Outlined.Work to { Text(x.work) })
        if (x.education.isNotBlank()) add(Icons.Outlined.School to { Text(x.education) })
        x.birthday?.let { b -> birthdayText(b).takeIf { it.isNotBlank() }?.let { t -> add(Icons.Outlined.Cake to { Text(t) }) } }
        if (x.website.isNotBlank()) add(Icons.Outlined.Link to {
            Text(x.website.removePrefix("https://").removePrefix("http://"), color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(x.website))) } })
        })
        if (x.places.isNotEmpty()) add(Icons.Outlined.Map to { Text("Lived in ${x.places.joinToString(", ")}") })
    }
    if (rows.isEmpty() && x.hobbies.isEmpty()) return
    // Sits inside the profile header, which already has the side padding.
    Column(Modifier.fillMaxWidth().padding(bottom = Space.md)) {
        Text("About", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = Space.xs))
        rows.forEach { (icon, content) ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(Space.md))
                Box(Modifier.weight(1f)) { content() }
            }
        }
        if (x.hobbies.isNotEmpty()) FlowRow(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            x.hobbies.forEach { h ->
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(h, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
    }
}

/** Editing your About details (with its own Save), and naming your partner, who confirms it. */
@Composable
fun AboutEditor() {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var exists by remember { mutableStateOf(false) }
    var partnerId by remember { mutableStateOf<String?>(null) }
    var partnerName by remember { mutableStateOf<String?>(null) }
    var request by remember { mutableStateOf<RelationshipRequest?>(null) }
    var friends by remember { mutableStateOf<List<FriendRow>>(emptyList()) }
    var pick by remember { mutableStateOf<FriendRow?>(null) }
    var visibility by remember { mutableStateOf("friends") }
    var status by remember { mutableStateOf<String?>(null) }
    var city by remember { mutableStateOf("") }
    var hometown by remember { mutableStateOf("") }
    var places by remember { mutableStateOf("") }
    var work by remember { mutableStateOf("") }
    var education by remember { mutableStateOf("") }
    var hobbies by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var birthday by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var ending by remember { mutableStateOf(false) }

    suspend fun load() {
        val d = runCatching { Repo.profileDetails(me.id) }.getOrNull()
        exists = d != null
        visibility = d?.visibility ?: "friends"; status = d?.relationshipStatus
        city = d?.currentCity.orEmpty(); hometown = d?.hometown.orEmpty(); places = d?.places.orEmpty().joinToString(", ")
        work = d?.work.orEmpty(); education = d?.education.orEmpty(); hobbies = d?.hobbies.orEmpty().joinToString(", ")
        website = d?.website.orEmpty(); birthday = d?.birthday?.take(10).orEmpty()
        partnerId = d?.partner
        partnerName = d?.partner?.let { runCatching { Repo.profileById(it)?.displayName }.getOrNull() }
        request = runCatching { Repo.myRelationshipRequest(me.id) }.getOrNull()
        loaded = true
    }
    LaunchedEffect(me.id) {
        load()
        friends = runCatching { Repo.friendLists().filter { it.relation == "friends" } }.getOrDefault(emptyList())
    }
    if (!loaded) return

    fun list(s: String, max: Int) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(max)
    fun save() {
        val site = website.trim().let { if (it.isNotEmpty() && !it.startsWith("http://") && !it.startsWith("https://")) "https://$it" else it }
        val day = birthday.trim().takeIf { it.isNotEmpty() }
        if (day != null && runCatching { java.time.LocalDate.parse(day) }.isFailure) { note = "Birthday should look like 1998-03-12."; return }
        busy = true; note = null
        scope.launch {
            attempt {
                Repo.saveProfileDetails(ProfileDetails(
                    me.id, visibility, city.trim(), hometown.trim(), list(places, 10), work.trim(), education.trim(),
                    list(hobbies, 15), site, day, status,
                ), exists)
                val p = pick
                if (p != null && status != null && status !in SOLO) { Repo.askPartner(me.id, p.id); pick = null }
            }.onSuccess { note = "Saved"; load(); AppState.bump() }
                .onFailure { note = Errors.message(it) }
            busy = false
        }
    }

    val shape = RoundedCornerShape(14.dp)
    val wordCase = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("About you", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Text("Shown in the About box on your profile. Leave anything blank to keep it off.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Choice("Who can see these", listOf("everyone" to "Everyone", "friends" to "Friends", "only_me" to "Only me"), visibility) { visibility = it ?: "friends" }
        Choice("Relationship", listOf<Pair<String?, String>>(null to "Not saying") + STATUSES, status) { status = it }
        if (status != null && status !in SOLO) {
            when {
                partnerName != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("With $partnerName", Modifier.weight(1f))
                    TextButton(onClick = { ending = true }) { Text("Remove") }
                }
                request != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Waiting for ${request?.to?.displayName ?: "them"} to confirm", Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { scope.launch { runCatching { Repo.cancelPartnerAsk(me.id) }; load() } }) { Text("Cancel") }
                }
                else -> Choice("With whom (they confirm it)", listOf<Pair<FriendRow?, String>>(null to "No one named") +
                    friends.map { it to it.displayName }, pick) { pick = it }
            }
        }
        OutlinedTextField(city, { city = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Current city") }, placeholder = { Text("Dhaka") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        OutlinedTextField(hometown, { hometown = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Hometown") }, placeholder = { Text("Chattogram") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        OutlinedTextField(places, { places = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Places you've lived") }, placeholder = { Text("Sylhet, Kuala Lumpur") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        OutlinedTextField(work, { work = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Work") }, placeholder = { Text("Designer at …") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        OutlinedTextField(education, { education = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Education") }, placeholder = { Text("Dhaka University") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        OutlinedTextField(hobbies, { hobbies = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Hobbies") }, placeholder = { Text("Cricket, cooking, books") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        OutlinedTextField(website, { website = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Website") }, placeholder = { Text("https://") }, singleLine = true, shape = shape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        OutlinedTextField(birthday, { birthday = it.filter { c -> c.isDigit() || c == '-' }.take(10) }, Modifier.fillMaxWidth(),
            label = { Text("Birthday") }, placeholder = { Text("1998-03-12") }, singleLine = true, shape = shape,
            supportingText = { Text("Year-month-day. Only the day and month are shown.") })
        note?.let { Text(it, color = if (it == "Saved") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
        Button(onClick = { save() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save details") }
    }
    if (ending) ConfirmDialog("Remove your partner?", "Both profiles stop showing it.", "Remove", danger = true,
        onConfirm = { scope.launch { runCatching { Repo.endRelationship() }; load() } }, onDismiss = { ending = false })
}

@Composable
private fun <T> Choice(label: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), shape = RoundedCornerShape(14.dp)) {
                Text(options.firstOrNull { it.first == value }?.second ?: options.first().second, Modifier.weight(1f))
                Text("▾")
            }
            DropdownMenu(open, { open = false }) {
                options.forEach { (v, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(v) }) }
            }
        }
    }
}
