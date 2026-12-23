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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.FriendRow
import com.porch.app.data.ProfileDetails
import com.porch.app.data.RelationshipRequest
import com.porch.app.data.Repo
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneOffset

private val STATUSES = listOf(
    "single" to "Single", "in_relationship" to "In a relationship", "engaged" to "Engaged", "married" to "Married",
    "civil_union" to "In a civil union", "domestic_partnership" to "In a domestic partnership", "open" to "In an open relationship",
    "complicated" to "It's complicated", "separated" to "Separated", "divorced" to "Divorced", "widowed" to "Widowed",
)
private val SOLO = setOf("single", "divorced", "widowed", "separated")
private fun statusName(s: String?) = STATUSES.firstOrNull { it.first == s }?.second

private val AUDIENCES = listOf("everyone" to "Everyone", "friends" to "Friends", "only_me" to "Only me")
private fun audienceIcon(a: String) = when (a) { "everyone" -> Icons.Outlined.Public; "only_me" -> Icons.Outlined.Lock; else -> Icons.Outlined.Group }

/** Bangladesh's 64 districts and a few cities people often live in abroad: suggestions for city fields. */
internal val PLACE_SUGGESTIONS = listOf(
    "Dhaka", "Chattogram", "Sylhet", "Rajshahi", "Khulna", "Barishal", "Rangpur", "Mymensingh", "Cumilla", "Gazipur",
    "Narayanganj", "Bogura", "Cox's Bazar", "Jashore", "Noakhali", "Feni", "Brahmanbaria", "Tangail", "Dinajpur", "Pabna",
    "Kushtia", "Faridpur", "Narsingdi", "Sirajganj", "Habiganj", "Moulvibazar", "Sunamganj", "Kishoreganj", "Jamalpur",
    "Sherpur", "Netrokona", "Manikganj", "Munshiganj", "Madaripur", "Gopalganj", "Shariatpur", "Rajbari", "Chandpur",
    "Lakshmipur", "Khagrachhari", "Rangamati", "Bandarban", "Naogaon", "Natore", "Chapai Nawabganj", "Joypurhat",
    "Gaibandha", "Kurigram", "Lalmonirhat", "Nilphamari", "Panchagarh", "Thakurgaon", "Satkhira", "Bagerhat", "Magura",
    "Narail", "Jhenaidah", "Chuadanga", "Meherpur", "Patuakhali", "Pirojpur", "Jhalokati", "Bhola", "Barguna",
    "London", "New York", "Toronto", "Sydney", "Dubai", "Riyadh", "Doha", "Kuala Lumpur", "Singapore", "Tokyo", "Kolkata",
)
private val LANGUAGE_SUGGESTIONS = listOf("Bangla", "English", "Hindi", "Urdu", "Arabic", "Chittagonian", "Sylheti", "Chinese", "Japanese", "Korean", "French", "German", "Spanish", "Malay")
private val PRONOUN_SUGGESTIONS = listOf("he/him", "she/her", "they/them")

/** A friendly name for a social link: "Instagram", "YouTube"… or the site's own name. */
internal fun linkName(url: String): String {
    val host = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("").removePrefix("www.").removePrefix("m.").lowercase()
    return when {
        host.endsWith("facebook.com") || host == "fb.com" -> "Facebook"
        host.endsWith("instagram.com") -> "Instagram"
        host.endsWith("youtube.com") || host == "youtu.be" -> "YouTube"
        host.endsWith("tiktok.com") -> "TikTok"
        host == "x.com" || host.endsWith("twitter.com") -> "X"
        host.endsWith("linkedin.com") -> "LinkedIn"
        host.endsWith("github.com") -> "GitHub"
        host.endsWith("behance.net") -> "Behance"
        host.endsWith("threads.net") -> "Threads"
        host.endsWith("snapchat.com") -> "Snapchat"
        host.endsWith("spotify.com") -> "Spotify"
        host.endsWith("t.me") || host.endsWith("telegram.me") -> "Telegram"
        else -> host.ifBlank { url }
    }
}
/** "instagram.com/ann" from "https://www.instagram.com/ann/". */
private fun shortLink(url: String) = url.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
internal fun cleanLink(s: String): String {
    val t = s.trim()
    if (t.isEmpty()) return ""
    return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
}
internal fun looksLikeLink(s: String) = Regex("^https?://[^\\s/]+\\.[^\\s]+$", RegexOption.IGNORE_CASE).matches(cleanLink(s))

/** "12 March", or "12 March 1998" when the year may be shown. */
private fun birthdayText(d: String, withYear: Boolean): String = runCatching {
    val date = LocalDate.parse(d.take(10))
    val month = date.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
    if (withYear) "${date.dayOfMonth} $month ${date.year}" else "${date.dayOfMonth} $month"
}.getOrDefault("")

/** "Bangla, English and Hindi". */
private fun joinAnd(list: List<String>) = when (list.size) {
    0 -> ""; 1 -> list[0]; else -> list.dropLast(1).joinToString(", ") + " and " + list.last()
}

/** The About box on a profile. Shows only what the database lets you see (each item has its own audience). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutCard(profileId: String, onOpenProfile: (String) -> Unit) {
    var d by com.porch.app.ui.components.rememberLast<ProfileDetails?>("about/$profileId", null)
    var partner by com.porch.app.ui.components.rememberLast<com.porch.app.data.Profile?>("partner/$profileId", null)
    val version by AppState.version.collectAsState()
    LaunchedEffect(profileId, version) {
        com.porch.app.data.attempt { Repo.profileDetails(profileId) }.onSuccess { d = it }   // a failed try keeps what is there
        val id = d?.partner
        if (id == null) partner = null
        else {
            if (partner?.id != id) partner = null
            com.porch.app.data.attempt { Repo.profileById(id) }.onSuccess { partner = it }
        }
    }
    val x = d ?: return
    val context = LocalContext.current
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    val rows = buildList<Pair<ImageVector, @Composable () -> Unit>> {
        if (x.pronouns.isNotBlank()) add(Icons.Outlined.Person to { Text(x.pronouns) })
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
        if (x.work.isNotBlank()) add(Icons.Outlined.Work to { Text(x.work) })
        if (x.education.isNotBlank()) add(Icons.Outlined.School to { Text("Studied at ${x.education}") })
        if (x.currentCity.isNotBlank()) add(Icons.Outlined.Home to { Text("Lives in ${x.currentCity}") })
        if (x.hometown.isNotBlank()) add(Icons.Outlined.Place to { Text("From ${x.hometown}") })
        x.birthday?.let { b -> birthdayText(b, !x.birthYearHidden && (x.visibility == null || x.showBirthYear)).takeIf { it.isNotBlank() }?.let { t -> add(Icons.Outlined.Cake to { Text("Birthday: $t") }) } }
        if (x.languages.isNotEmpty()) add(Icons.Outlined.Translate to { Text("Speaks ${joinAnd(x.languages)}") })
        if (x.website.isNotBlank()) add(Icons.Outlined.Language to {
            Text(shortLink(x.website), color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { open(x.website) })
        })
        x.links.forEach { url ->
            add(Icons.Outlined.Link to {
                Row {
                    Text("${linkName(url)} · ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(shortLink(url), color = MaterialTheme.colorScheme.primary, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.clickable { open(url) })
                }
            })
        }
        if (x.places.isNotEmpty()) add(Icons.Outlined.Map to { Text("Lived in ${joinAnd(x.places)}") })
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

/**
 * Everything in your About section while you edit it. Edit profile owns it, so its one Save button
 * saves your name, picture and About together, and "Discard changes?" knows about all of it.
 */
@Stable
class AboutForm(val profileId: String) {
    var loaded by mutableStateOf(false)
    var exists by mutableStateOf(false)
    var visibility by mutableStateOf("friends")
    val fieldVisibility = mutableStateMapOf<String, String>()
    var status by mutableStateOf<String?>(null)
    var pick by mutableStateOf<FriendRow?>(null)
    var city by mutableStateOf("")
    var hometown by mutableStateOf("")
    val places = mutableStateListOf<String>()
    var work by mutableStateOf("")
    var education by mutableStateOf("")
    val hobbies = mutableStateListOf<String>()
    val languages = mutableStateListOf<String>()
    var pronouns by mutableStateOf("")
    var website by mutableStateOf("")
    val links = mutableStateListOf<String>()
    var birthday by mutableStateOf<LocalDate?>(null)
    var showBirthYear by mutableStateOf(false)
    // relationship
    var partnerName by mutableStateOf<String?>(null)
    var request by mutableStateOf<RelationshipRequest?>(null)
    var friends by mutableStateOf<List<FriendRow>>(emptyList())

    private var saved: ProfileDetails? = null

    suspend fun load() {
        val d = runCatching { Repo.profileDetails(profileId) }.getOrNull()
        exists = d != null
        visibility = d?.visibility ?: "friends"
        fieldVisibility.clear(); fieldVisibility.putAll(d?.fieldVisibility.orEmpty())
        status = d?.relationshipStatus
        city = d?.currentCity.orEmpty(); hometown = d?.hometown.orEmpty()
        places.clear(); places.addAll(d?.places.orEmpty())
        work = d?.work.orEmpty(); education = d?.education.orEmpty()
        hobbies.clear(); hobbies.addAll(d?.hobbies.orEmpty())
        languages.clear(); languages.addAll(d?.languages.orEmpty())
        pronouns = d?.pronouns.orEmpty()
        website = d?.website.orEmpty()
        links.clear(); links.addAll(d?.links.orEmpty())
        birthday = d?.birthday?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        showBirthYear = d?.showBirthYear ?: false
        partnerName = d?.partner?.let { runCatching { Repo.profileById(it)?.displayName }.getOrNull() }
        request = runCatching { Repo.myRelationshipRequest(profileId) }.getOrNull()
        saved = current()
        loaded = true
    }

    /** What would be saved now. */
    fun current() = ProfileDetails(
        profileId = profileId, visibility = visibility,
        currentCity = city.trim(), hometown = hometown.trim(), places = places.toList(),
        work = work.trim(), education = education.trim(), hobbies = hobbies.toList(),
        website = cleanLink(website), birthday = birthday?.toString(), relationshipStatus = status,
        pronouns = pronouns.trim(), languages = languages.toList(), links = links.map(::cleanLink).filter { it.isNotEmpty() },
        showBirthYear = showBirthYear, fieldVisibility = fieldVisibility.toMap(),
    )

    val changed: Boolean get() = loaded && (current() != saved || pick != null)

    /** Something the person must fix before saving, or null. */
    fun problem(): String? = when {
        website.isNotBlank() && !looksLikeLink(website) -> "The website doesn't look like a web address."
        links.any { it.isNotBlank() && !looksLikeLink(it) } -> "One of your links doesn't look like a web address."
        else -> null
    }

    suspend fun save() {
        if (!changed) return
        Repo.saveProfileDetails(current(), exists)
        val p = pick
        if (p != null && status != null && status !in SOLO) Repo.askPartner(profileId, p.id)
        pick = null
        load()
    }

    fun audience(item: String) = fieldVisibility[item] ?: visibility
}

@Composable
fun rememberAboutForm(profileId: String): AboutForm {
    val form = remember(profileId) { AboutForm(profileId) }
    LaunchedEffect(profileId) {
        form.load()
        form.friends = runCatching { Repo.friendLists().filter { it.relation == "friends" } }.getOrDefault(emptyList())
    }
    return form
}

/** How much of the profile is filled in, and the next thing worth adding. */
fun profileCompletion(hasAvatar: Boolean, hasCover: Boolean, bio: String, f: AboutForm): Pair<Float, String?> {
    val steps = listOf(
        hasAvatar to "Add a profile picture",
        hasCover to "Add a cover photo",
        bio.isNotBlank() to "Write a short bio",
        f.city.isNotBlank() to "Add the city you live in",
        (f.work.isNotBlank() || f.education.isNotBlank()) to "Add your work or school",
        (f.birthday != null) to "Add your birthday so friends get a reminder",
        f.hobbies.isNotEmpty() to "Add a few hobbies",
        f.languages.isNotEmpty() to "Add the languages you speak",
    )
    return steps.count { it.first } / steps.size.toFloat() to steps.firstOrNull { !it.first }?.second
}

/** Editing your About details. Saved by Edit profile's Save button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutEditor(form: AboutForm) {
    if (!form.loaded) return
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val wordCase = KeyboardOptions(capitalization = KeyboardCapitalization.Words)

    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("About you", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Text("Shown in the About box on your profile. Leave anything blank to keep it off. The icon next to each item sets who can see it.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Choice("Who can see your About (unless an item says otherwise)", AUDIENCES, form.visibility) { form.visibility = it }

        Section("Basics", "pronouns", form) {
            SuggestField(form.pronouns, { form.pronouns = it.take(24) }, "Pronouns", PRONOUN_SUGGESTIONS, shape)
        }

        Section("Relationship", "relationship", form) {
            Choice("Status", listOf<Pair<String?, String>>(null to "Not saying") + STATUSES, form.status) { form.status = it }
            if (form.status != null && form.status !in SOLO) {
                when {
                    form.partnerName != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("With ${form.partnerName}", Modifier.weight(1f))
                        TextButton(onClick = { ending = true }) { Text("Remove") }
                    }
                    form.request != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Waiting for ${form.request?.to?.displayName ?: "them"} to confirm", Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { scope.launch { runCatching { Repo.cancelPartnerAsk(form.profileId) }; form.load() } }) { Text("Cancel") }
                    }
                    else -> Choice("With whom (they confirm it)", listOf<Pair<FriendRow?, String>>(null to "No one named") +
                        form.friends.map { it to it.displayName }, form.pick) { form.pick = it }
                }
            }
        }

        Section("Work and education", "work", form, extraItem = "education") {
            OutlinedTextField(form.work, { form.work = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Work") },
                placeholder = { Text("Designer at …") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
            OutlinedTextField(form.education, { form.education = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("School or university") },
                placeholder = { Text("Dhaka University") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        }

        Section("Places", "places", form) {
            SuggestField(form.city, { form.city = it.take(60) }, "Current city", PLACE_SUGGESTIONS, shape)
            SuggestField(form.hometown, { form.hometown = it.take(60) }, "Hometown", PLACE_SUGGESTIONS, shape)
            ChipsField("Other places you've lived", form.places, max = 10, maxLength = 60, suggestions = PLACE_SUGGESTIONS)
        }

        Section("Birthday", "birthday", form) {
            OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth(), shape = shape) {
                Icon(Icons.Outlined.Cake, null, Modifier.size(18.dp))
                Spacer(Modifier.width(Space.sm))
                Text(form.birthday?.let { birthdayText(it.toString(), true) } ?: "Add your birthday", Modifier.weight(1f))
                if (form.birthday != null) IconButton(onClick = { form.birthday = null }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Outlined.Close, "Remove birthday", Modifier.size(18.dp))
                }
            }
            if (form.birthday != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show the year")
                    Text("Off: people see only the day and month.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(form.showBirthYear, { form.showBirthYear = it })
            }
        }

        Section("Hobbies", "hobbies", form) {
            ChipsField("Add a hobby", form.hobbies, max = 15, maxLength = 30,
                suggestions = listOf("Cricket", "Football", "Cooking", "Reading", "Travel", "Photography", "Music", "Gaming", "Drawing", "Gardening"))
        }

        Section("Languages", "languages", form) {
            ChipsField("Add a language", form.languages, max = 10, maxLength = 30, suggestions = LANGUAGE_SUGGESTIONS)
        }

        Section("Website and links", "website", form, extraItem = "links") {
            OutlinedTextField(form.website, { form.website = it.take(200).trim() }, Modifier.fillMaxWidth(), label = { Text("Website") },
                placeholder = { Text("example.com") }, singleLine = true, shape = shape,
                isError = form.website.isNotBlank() && !looksLikeLink(form.website),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            form.links.forEachIndexed { i, link ->
                OutlinedTextField(link, { form.links[i] = it.take(200).trim() }, Modifier.fillMaxWidth(),
                    label = { Text(if (looksLikeLink(link)) linkName(cleanLink(link)) else "Link") },
                    placeholder = { Text("instagram.com/yourname") }, singleLine = true, shape = shape,
                    isError = link.isNotBlank() && !looksLikeLink(link),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = { IconButton(onClick = { form.links.removeAt(i) }) { Icon(Icons.Outlined.Close, "Remove link") } })
            }
            if (form.links.size < 6) TextButton(onClick = { form.links.add("") }) {
                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Add a social link (Instagram, YouTube, LinkedIn…)")
            }
        }
    }
    if (pickingDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (form.birthday ?: LocalDate.of(2000, 1, 1)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = 1900..LocalDate.now().year,
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val day = java.time.Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (!day.isAfter(LocalDate.now())) form.birthday = day else AppState.toast("A birthday can't be in the future.")
                    }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    if (ending) ConfirmDialog("Remove your partner?", "Both profiles stop showing it.", "Remove", danger = true,
        onConfirm = { scope.launch { runCatching { Repo.endRelationship() }; form.load() } }, onDismiss = { ending = false })
}

/** A titled group of items with its own "who can see this" button. */
@Composable
private fun Section(title: String, item: String, form: AboutForm, extraItem: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            AudienceButton(form.audience(item), own = form.fieldVisibility.containsKey(item), sectionDefault = form.visibility) { v ->
                listOfNotNull(item, extraItem).forEach { k -> if (v == null) form.fieldVisibility.remove(k) else form.fieldVisibility[k] = v }
            }
        }
        content()
    }
}

/** Shows who can see an item; tap to choose Everyone / Friends / Only me / the section's choice. */
@Composable
private fun AudienceButton(value: String, own: Boolean, sectionDefault: String, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = AUDIENCES.firstOrNull { it.first == value }?.second ?: value
    Box {
        AssistChip(onClick = { open = true }, label = { Text(name) },
            leadingIcon = { Icon(audienceIcon(value), null, Modifier.size(16.dp)) },
            modifier = Modifier.height(32.dp))
        DropdownMenu(open, { open = false }) {
            AUDIENCES.forEach { (v, n) ->
                DropdownMenuItem(text = { Text(n) }, leadingIcon = { Icon(audienceIcon(v), null) },
                    trailingIcon = { if (own && v == value) Text("✓") },
                    onClick = { open = false; onPick(v) })
            }
            val def = AUDIENCES.firstOrNull { it.first == sectionDefault }?.second ?: sectionDefault
            DropdownMenuItem(text = { Text("Same as About ($def)") }, trailingIcon = { if (!own) Text("✓") }, onClick = { open = false; onPick(null) })
        }
    }
}

/** A text field that suggests matching values as you type. */
@Composable
private fun SuggestField(value: String, onChange: (String) -> Unit, label: String, suggestions: List<String>, shape: RoundedCornerShape) {
    var focused by remember { mutableStateOf(false) }
    val matches = remember(value) {
        if (value.isBlank()) emptyList() else suggestions.filter { it.startsWith(value.trim(), true) && !it.equals(value.trim(), true) }.take(5)
    }
    Column {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }, label = { Text(label) }, singleLine = true, shape = shape,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        if (focused && matches.isNotEmpty()) SuggestionRow(matches) { onChange(it) }
    }
}

/** Typed values become chips; tap × to remove one. Suggestions help fill it quickly. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipsField(label: String, items: MutableList<String>, max: Int, maxLength: Int, suggestions: List<String>) {
    var text by remember { mutableStateOf("") }
    fun add(v: String) {
        val t = v.trim().trimEnd(',').trim().take(maxLength)
        if (t.isNotEmpty() && items.size < max && items.none { it.equals(t, true) }) items.add(t)
        text = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (items.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.toList().forEach { item ->
                InputChip(selected = false, onClick = { items.remove(item) }, label = { Text(item) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Remove $item", Modifier.size(16.dp)) })
            }
        }
        if (items.size < max) {
            OutlinedTextField(text, { v -> if (v.endsWith(",")) add(v) else text = v.take(maxLength) }, Modifier.fillMaxWidth(),
                label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add(text) }),
                trailingIcon = { if (text.isNotBlank()) IconButton(onClick = { add(text) }) { Icon(Icons.Outlined.Add, "Add") } })
            val shown = suggestions.filter { s -> items.none { it.equals(s, true) } && (text.isBlank() || s.startsWith(text.trim(), true)) }.take(6)
            if (shown.isNotEmpty()) SuggestionRow(shown) { add(it) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionRow(items: List<String>, onPick: (String) -> Unit) {
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { s ->
            AssistChip(onClick = { onPick(s) }, label = { Text(s) }, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(14.dp)) })
        }
    }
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
