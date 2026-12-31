package com.porch.app.ui.profile

import com.porch.app.ui.components.LastSeen
import com.porch.app.ui.components.PorchIcons
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.Pick
import com.porch.app.ui.settings.PickRow
import com.porch.app.ui.settings.SettingsCard
import com.porch.app.ui.settings.ToggleRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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

internal val AUDIENCES = listOf("everyone" to "Everyone", "friends" to "Friends", "only_me" to "Only me")
internal fun audienceIcon(a: String) = when (a) { "everyone" -> PorchIcons.Globe; "only_me" -> PorchIcons.Lock; else -> PorchIcons.People }

/** Bangladesh's 64 districts and a few cities people often live in abroad: suggestions for city fields. */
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

/** What each About said last, for the badges above it: a test's result shows there, not in About. */
internal val abouts = androidx.compose.runtime.mutableStateMapOf<String, ProfileDetails?>()

/** Keeps what someone's About said for next time, also when they have none yet: then Edit profile needn't wait to find that out again. */
internal fun keepAbout(viewer: String?, profileId: String, d: ProfileDetails?) {
    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { abouts["$viewer/$profileId"] = d }
    LastSeen.put("$viewer/about/$profileId", d)
    LastSeen.put("$viewer/about/$profileId/none", if (d == null) true else null)
}

/** The About box on a profile. Shows only what the database lets you see (each item has its own audience). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutCard(profileId: String, onOpenProfile: (String) -> Unit, onEdit: (() -> Unit)? = null, name: String = "", mine: Boolean = false) {
    var d by com.porch.app.ui.components.rememberLast<ProfileDetails?>("about/$profileId", null)
    var partner by com.porch.app.ui.components.rememberLast<com.porch.app.data.Profile?>("partner/$profileId", null)
    val version by AppState.version.collectAsState()
    LaunchedEffect(profileId, version) {
        if (ProfileMemory.takeAsked("${AppState.me?.id}/about/$profileId")) return@LaunchedEffect
        com.porch.app.data.attempt { Repo.profileDetails(profileId) }.onSuccess { d = it; keepAbout(AppState.me?.id, profileId, it) }   // a failed try keeps what is there
        val id = d?.partner
        if (id == null) partner = null
        else {
            if (partner?.id != id) partner = null
            com.porch.app.data.attempt { Repo.profileById(id) }.onSuccess { partner = it }
        }
    }
    // your own, still empty: the box with Edit is there
    val empty = mine && d == null && LastSeen.get("${AppState.me?.id}/about/$profileId/none") == true
    (d ?: ProfileDetails(profileId).takeIf { empty })?.let { AboutBox(it, partner, onOpenProfile, onEdit, name, mine) }
}

/** How many About lines a profile shows before "See all". */
private const val ABOUT_LINES = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AboutBox(x: ProfileDetails, partner: com.porch.app.data.Profile?, onOpenProfile: (String) -> Unit, onEdit: (() -> Unit)? = null, name: String = "", mine: Boolean = false) {
    val context = LocalContext.current
    var all by androidx.compose.runtime.saveable.rememberSaveable(x.profileId) { mutableStateOf(false) }
    fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    val rows = buildList<Pair<ImageVector, @Composable () -> Unit>> {
        listOfNotNull(com.porch.app.ui.settings.genderShown(x.gender), x.pronouns.takeIf { it.isNotBlank() }).joinToString(" · ")
            .takeIf { it.isNotEmpty() }?.let { t -> add(PorchIcons.Person to { Text(t) }) }
        statusName(x.relationshipStatus)?.let { s ->
            add(PorchIcons.Heart to {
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
        if (x.work.isNotBlank()) add(PorchIcons.Work to { Text(x.work) })
        if (x.education.isNotBlank()) add(PorchIcons.School to { Text("Studied at ${x.education}") })
        if (x.currentCity.isNotBlank()) add(PorchIcons.Home to { Text("Lives in ${x.currentCity.replaceFirstChar { it.uppercase() }}") })
        if (x.hometown.isNotBlank()) add(PorchIcons.Place to { Text("From ${x.hometown.replaceFirstChar { it.uppercase() }}") })
        x.birthday?.let { b -> birthdayText(b, !x.birthYearHidden && (x.visibility == null || x.showBirthYear)).takeIf { it.isNotBlank() }?.let { t -> add(PorchIcons.Cake to { Text(t, Modifier.semantics { contentDescription = "Birthday: $t" }) }) } }
        if (x.languages.isNotEmpty()) add(PorchIcons.Language to { Text("Speaks ${joinAnd(x.languages)}") })
        if (x.website.isNotBlank()) add(PorchIcons.Link to {
            Text(shortLink(x.website), color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { open(x.website) })
        })
        if (x.places.isNotEmpty()) add(PorchIcons.Map to { Text("Lived in ${joinAnd(x.places)}") })
    }
    if (rows.isEmpty() && x.links.isEmpty() && x.hobbies.isEmpty() && !mine) return
    // Sits inside the profile header, which already has the side padding.
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(bottom = Space.md)) {
        Column(Modifier.padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = Space.md)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("About", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                // drawn small, but a whole finger's width can be pressed
                if (onEdit != null) Surface(onClick = onEdit, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.semantics { contentDescription = "Edit your About" }) {
                    Row(Modifier.padding(start = 10.dp, end = 13.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(PorchIcons.Edit, null, Modifier.size(15.dp))
                        Text("Edit", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            // one line more than fits isn't worth a "See all"
            val shown = if (all || rows.size <= ABOUT_LINES + 1) rows else rows.take(ABOUT_LINES)
            shown.forEach { (icon, content) ->
                Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(Space.md))
                    Box(Modifier.weight(1f)) {
                        androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodyMedium) { content() }
                    }
                }
            }
            if (shown.size < rows.size) Text("See all ${rows.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { all = true }.padding(vertical = 8.dp))
            if (x.links.isNotEmpty()) SocialLinks(x.links)
            if (x.hobbies.isNotEmpty()) FlowRow(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                x.hobbies.forEach { h ->
                    Text(h, style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp))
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
    var gender by mutableStateOf("")
    var website by mutableStateOf("")
    val links = mutableStateListOf<String>()
    var birthday by mutableStateOf<LocalDate?>(null)
    var showBirthYear by mutableStateOf(false)
    // relationship
    var partnerName by mutableStateOf<String?>(null)
    var partner by mutableStateOf<com.porch.app.data.Profile?>(null)
    var request by mutableStateOf<RelationshipRequest?>(null)
    var friends by mutableStateOf<List<FriendRow>>(emptyList())

    /** The part being edited (its sheet is open), or null. */
    var editing by mutableStateOf<AboutPart?>(null)

    /** It couldn't be loaded. Not the same as an empty About: nothing may be edited or saved then. */
    var failed by mutableStateOf(false)

    private var saved: ProfileDetails? = null

    /** As the server has it: the tests' results are saved on their own, not by Save. */
    var shown by mutableStateOf<ProfileDetails?>(null)

    // The same places the About box on your profile keeps what it showed, so this opens complete and checks quietly.
    private val seen = "${com.porch.app.data.AppState.me?.id}/about/$profileId"
    private val seenPartner = "${com.porch.app.data.AppState.me?.id}/partner/$profileId"

    init {
        val d = LastSeen.get(seen) as? ProfileDetails
        if (d != null || LastSeen.get("$seen/none") == true) {
            exists = d != null
            partner = (LastSeen.get(seenPartner) as? com.porch.app.data.Profile)?.takeIf { it.id == d?.partner }
            partnerName = partner?.displayName
            fill(d)
            shown = d
            loaded = true
        }
    }

    suspend fun load() {
        failed = false
        val d = com.porch.app.data.attempt { Repo.profileDetails(profileId) }.getOrElse { failed = !loaded; return }
        keepAbout(com.porch.app.data.AppState.me?.id, profileId, d)
        exists = d != null; shown = d
        if (!changed) fill(d)   // already editing: what they typed stays
        loaded = true
        val partner = d?.partner?.let { runCatching { Repo.profileById(it) }.getOrNull() }
        this.partner = partner; partnerName = partner?.displayName
        LastSeen.put(seenPartner, partner)
        request = runCatching { Repo.myRelationshipRequest(profileId) }.getOrNull()
    }

    private fun fill(d: ProfileDetails?) {
        visibility = d?.visibility ?: "friends"
        fieldVisibility.clear(); fieldVisibility.putAll(d?.fieldVisibility.orEmpty())
        status = d?.relationshipStatus
        city = d?.currentCity.orEmpty(); hometown = d?.hometown.orEmpty()
        places.clear(); places.addAll(d?.places.orEmpty())
        work = d?.work.orEmpty(); education = d?.education.orEmpty()
        hobbies.clear(); hobbies.addAll(d?.hobbies.orEmpty())
        languages.clear(); languages.addAll(d?.languages.orEmpty())
        pronouns = d?.pronouns.orEmpty(); gender = d?.gender.orEmpty()
        website = d?.website.orEmpty()
        links.clear(); links.addAll(d?.links.orEmpty())
        birthday = d?.birthday?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        showBirthYear = d?.showBirthYear ?: false
        saved = current()
    }

    /** What would be saved now. */
    fun current() = ProfileDetails(
        profileId = profileId, visibility = visibility,
        currentCity = city.trim(), hometown = hometown.trim(), places = places.toList(),
        work = work.trim(), education = education.trim(), hobbies = hobbies.toList(),
        website = cleanLink(website), birthday = birthday?.toString(), relationshipStatus = status,
        pronouns = pronouns.trim(), gender = gender, languages = languages.toList(), links = links.map(::cleanLink).filter { it.isNotEmpty() },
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
        exists = true; saved = current()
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

/** The parts of About, as rows in Edit profile. [item] is the name its audience is saved under. */
enum class AboutPart(val title: String, val hint: String, val icon: ImageVector, val item: String, val extraItem: String? = null) {
    Gender("Gender", "Add it if you like", PorchIcons.Person, "gender"),
    Pronouns("Pronouns", "Like he/him or she/her", PorchIcons.Person, "pronouns"),
    Relationship("Relationship", "Add your status", PorchIcons.Heart, "relationship"),
    Work("Work and education", "Add your work or school", PorchIcons.Work, "work", "education"),
    Places("Places", "Add your city and hometown", PorchIcons.Place, "places"),
    Birthday("Birthday", "Friends get a reminder", PorchIcons.Cake, "birthday"),
    Hobbies("Hobbies", "Add what you enjoy", PorchIcons.Smile, "hobbies"),
    Languages("Languages", "Add the languages you speak", PorchIcons.Language, "languages"),
    Links("Website and links", "Instagram, YouTube, your site…", PorchIcons.Link, "website", "links"),
}

/** What a part says now, in one line; empty when nothing is filled in. */
internal fun AboutForm.summary(part: AboutPart): String = when (part) {
    AboutPart.Gender -> com.porch.app.ui.settings.GENDER_PICKS.firstOrNull { it.key == gender }?.label.orEmpty()
    AboutPart.Pronouns -> pronouns.trim()
    AboutPart.Relationship -> statusName(status)?.let { s -> s + (partnerName ?: pick?.displayName)?.takeIf { status !in SOLO }?.let { " with $it" }.orEmpty() }.orEmpty()
    AboutPart.Work -> listOf(work, education).map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" · ")
    AboutPart.Places -> listOfNotNull(
        city.trim().takeIf { it.isNotEmpty() }?.let { "Lives in $it" }, hometown.trim().takeIf { it.isNotEmpty() }?.let { "From $it" },
        places.takeIf { it.isNotEmpty() }?.let { "Lived in ${joinAnd(it.toList())}" }).joinToString(" · ")
    AboutPart.Birthday -> birthday?.let { birthdayText(it.toString(), showBirthYear) }.orEmpty()
    AboutPart.Hobbies -> hobbies.joinToString(", ")
    AboutPart.Languages -> languages.joinToString(", ")
    AboutPart.Links -> (listOf(website).filter { it.isNotBlank() }.map { shortLink(it) } +
        links.filter { it.isNotBlank() }.map { linkName(cleanLink(it)) }).joinToString(", ")
}

/** One thing that makes a profile complete. [key]: "picture", "cover", "bio", or the name of an [AboutPart]. */
data class ProfileStep(val done: Boolean, val next: String, val key: String)

/** Everything worth filling in, most useful first. */
fun profileSteps(hasAvatar: Boolean, hasCover: Boolean, bio: String, f: AboutForm): List<ProfileStep> = listOf(
    ProfileStep(hasAvatar, "Add a profile picture", "picture"),
    ProfileStep(hasCover, "Add a cover photo", "cover"),
    ProfileStep(bio.isNotBlank(), "Write a short bio", "bio"),
    ProfileStep(f.city.isNotBlank(), "Add the city you live in", AboutPart.Places.name),
    ProfileStep(f.work.isNotBlank() || f.education.isNotBlank(), "Add your work or school", AboutPart.Work.name),
    ProfileStep(f.birthday != null, "Add your birthday so friends get a reminder", AboutPart.Birthday.name),
    ProfileStep(f.hobbies.isNotEmpty(), "Add a few hobbies", AboutPart.Hobbies.name),
    ProfileStep(f.languages.isNotEmpty(), "Add the languages you speak", AboutPart.Languages.name),
)

/** Your About details as rows; each opens from the bottom. Saved by Edit profile's Save button. */
@Composable
fun AboutEditor(form: AboutForm) {
    if (form.failed) {
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        SettingsCard("About you") { ItemRow("Couldn't load your About", "Tap to try again", PorchIcons.Refresh, onClick = { scope.launch { form.load() } }) }
    }
    if (form.failed && !form.loaded) return
    val ready = form.loaded   // still asking: the rows are already there, waiting for their words, so the page doesn't jump
    SettingsCard("About you", footer = "Things you leave empty aren't shown. The small icon says who can see each one.") {
        AboutPart.entries.forEach { part ->
            val says = if (ready) form.summary(part) else ""
            val audience = form.audience(part.item)
            ItemRow(part.title, if (ready) says.ifEmpty { part.hint } else " ", part.icon, onClick = { if (ready) form.editing = part }, trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (says.isNotEmpty()) Icon(audienceIcon(audience), "Seen by: ${audienceName(audience)}", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (ready) Icon(if (says.isEmpty()) PorchIcons.Plus else PorchIcons.Right, null, Modifier.padding(start = 6.dp).size(20.dp), tint = MaterialTheme.colorScheme.outline)
                }
            })
        }
        if (ready) TestsRow(form)
    }
    if (ready) SettingsCard {
        PickRow("Who can see your About", PorchIcons.Eye, AUDIENCES.map { (k, n) -> Pick(k, n, icon = audienceIcon(k)) }, form.visibility,
            note = "For everything above, unless you chose something else for one of them.") { form.visibility = it }
    }
    form.editing?.let { part ->
        PorchSheet(part.title, onDismiss = { form.editing = null }) { close ->
            Column(Modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                AboutFields(part, form)
                AudienceLine(part, form)
                DialogConfirm(onClick = { close {} }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            }
        }
    }
}

private fun audienceName(a: String) = AUDIENCES.firstOrNull { it.first == a }?.second ?: a

/** "Who can see this": three choices side by side. A choice made here stays, even if About's own setting changes later. */
@Composable
internal fun AudienceLine(part: AboutPart, form: AboutForm) {
    val now = form.audience(part.item)
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text("Who can see this", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            AUDIENCES.forEach { (key, name) ->
                val on = key == now
                val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
                Row(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) {
                            listOfNotNull(part.item, part.extraItem).forEach { k -> form.fieldVisibility[k] = key }
                        },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(audienceIcon(key), null, Modifier.size(16.dp), tint = ink)
                    Spacer(Modifier.width(6.dp))
                    Text(name, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
                }
            }
        }
        if (part.item in form.fieldVisibility) Text("Use the same as the rest of About (${audienceName(form.visibility)})",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { listOfNotNull(part.item, part.extraItem).forEach { form.fieldVisibility.remove(it) } }.padding(vertical = 8.dp))
    }
}

/** The person in your relationship: picture, name, how it stands, and one button. */
@Composable
private fun PartnerCard(avatar: String?, name: String, says: String, button: String, onOpen: (() -> Unit)? = null, onButton: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .then(if (onOpen != null) Modifier.clickable(onClickLabel = "Choose someone else", onClick = onOpen) else Modifier).padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        com.porch.app.ui.components.Avatar(avatar, name, 44.dp)
        Column(Modifier.weight(1f).padding(start = Space.md)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(says, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onButton) { Text(button) }
    }

/** Your friends with their pictures; type to find one. */
@Composable
internal fun ColumnScope.PartnerList(friends: List<FriendRow>, chosen: String?, onPick: (FriendRow) -> Unit) {
    var query by remember { mutableStateOf("") }
    if (friends.size > 6) com.porch.app.ui.components.SheetSearch(query, { query = it }, "Search friends")
    val q = query.trim().removePrefix("@")
    val shown = remember(friends, q) { friends.filter { !it.isBot && (q.isEmpty() || it.displayName.contains(q, true) || it.username.contains(q, true)) }.sortedBy { it.displayName.lowercase() } }
    if (shown.isEmpty()) com.porch.app.ui.components.SheetNote(if (friends.isEmpty()) "Your friends show here once you have some." else "No friend by that name.")
    else androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false)) {
        items(shown.size, key = { shown[it].id }) { i ->
            val f = shown[i]
            com.porch.app.ui.components.PersonRow(f.avatarUrl, f.displayName, f.username, f.verified, trailing = if (f.id == chosen) ({ com.porch.app.ui.components.PickMark(true) }) else null) { onPick(f) }
        }
    }
}

/** The boxes and choices of one part. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutFields(part: AboutPart, form: AboutForm) {
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val wordCase = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
    when (part) {
        AboutPart.Gender -> com.porch.app.ui.settings.GenderChoice(form.gender) { form.gender = it }

        AboutPart.Pronouns -> SuggestField(form.pronouns, { form.pronouns = it.take(24) }, "Pronouns", PRONOUN_SUGGESTIONS, shape, always = true)

        AboutPart.Relationship -> {
            var choosing by remember { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
                (listOf<Pair<String?, String>>(null to "Not saying") + STATUSES).forEach { (key, name) ->
                    val on = form.status == key
                    val back by androidx.compose.animation.animateColorAsState(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest, label = "status")
                    Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(back)
                        .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) { form.status = key }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name.removePrefix("In an ").removePrefix("In a ").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge,
                            color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            com.porch.app.ui.components.GrowIn(form.status != null && form.status !in SOLO) {
                val asked = form.request?.to
                val who = form.pick
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Text("With", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when {
                        form.partnerName != null -> PartnerCard(form.partner?.avatarUrl, form.partnerName.orEmpty(), "Shown on both your profiles", "Remove") { ending = true }
                        form.request != null -> PartnerCard(form.friends.firstOrNull { it.id == form.request?.toProfile }?.avatarUrl, asked?.displayName ?: "Them", "Waiting for them to confirm", "Cancel") {
                            scope.launch { runCatching { Repo.cancelPartnerAsk(form.profileId) }; form.load() }
                        }
                        who != null -> PartnerCard(who.avatarUrl, who.displayName, "Asked to confirm when you save", "Clear", onOpen = { choosing = true }) { form.pick = null }
                        else -> Row(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { choosing = true }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLow), contentAlignment = Alignment.Center) { Icon(PorchIcons.Plus, null, Modifier.size(20.dp)) }
                            Column(Modifier.weight(1f).padding(start = Space.md)) {
                                Text("Add someone", style = MaterialTheme.typography.bodyLarge)
                                Text("If you want to. They confirm it first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
            if (choosing) PorchSheet("Who is it?", "They are asked to confirm it before it shows.", scroll = false, onDismiss = { choosing = false }) { close ->
                PartnerList(form.friends, form.pick?.id) { f -> form.pick = f; close {} }
            }
        }

        AboutPart.Work -> {
            OutlinedTextField(form.work, { form.work = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Work") },
                placeholder = { Text("Designer at …") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
            OutlinedTextField(form.education, { form.education = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("School or university") },
                placeholder = { Text("Dhaka University") }, singleLine = true, shape = shape, keyboardOptions = wordCase)
        }

        AboutPart.Places -> {
            var finding by remember { mutableStateOf<String?>(null) }   // which one is being searched for
            PlaceField("Current city", form.city, { form.city = "" }) { finding = "Current city" }
            PlaceField("Hometown", form.hometown, { form.hometown = "" }) { finding = "Hometown" }
            LivedPlaces(form.places) { finding = "A place you've lived" }
            finding?.let { what ->
                com.porch.app.ui.home.PlacePickerSheet(null, what, onPick = { at ->
                    val name = at.take(60)
                    when (what) {
                        "Current city" -> form.city = name
                        "Hometown" -> form.hometown = name
                        else -> if (form.places.size < 10 && form.places.none { it.equals(name, true) }) form.places.add(name)
                    }
                }, onDismiss = { finding = null })
            }
        }

        AboutPart.Birthday -> Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = shape) {
            Column {
                ItemRow(form.birthday?.let { birthdayText(it.toString(), true) } ?: "Choose the date", icon = PorchIcons.Cake, onClick = { pickingDate = true },
                    trailing = if (form.birthday == null) null else ({
                        IconButton(onClick = { form.birthday = null }, modifier = Modifier.size(32.dp)) { Icon(PorchIcons.Close, "Remove birthday", Modifier.size(18.dp)) }
                    }))
                if (form.birthday != null) ToggleRow("Show the year", form.showBirthYear, "Off: people see only the day and month.", PorchIcons.Calendar) { form.showBirthYear = it }
            }
        }

        AboutPart.Hobbies -> ChipsField("Add a hobby", form.hobbies, max = 15, maxLength = 30,
            suggestions = listOf("Cricket", "Football", "Cooking", "Reading", "Travel", "Photography", "Music", "Gaming", "Drawing", "Gardening"))

        AboutPart.Languages -> ChipsField("Add a language", form.languages, max = 10, maxLength = 30, suggestions = LANGUAGE_SUGGESTIONS)

        AboutPart.Links -> {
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
                    trailingIcon = { IconButton(onClick = { form.links.removeAt(i) }) { Icon(PorchIcons.Close, "Remove link") } })
            }
            if (form.links.size < 6) SuggestionRow(listOf("Add a social link")) { form.links.add("") }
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

/** A place in your profile: tap to search for it. */
@Composable
internal fun PlaceField(label: String, value: String, onClear: () -> Unit, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClickLabel = "Search for a place", onClick = onOpen)
        .heightIn(min = 60.dp).padding(start = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(if (value.isBlank()) PorchIcons.Search else PorchIcons.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, style = if (value.isBlank()) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isNotBlank()) Text(value, style = MaterialTheme.typography.bodyLarge)
    }
    if (value.isNotBlank()) IconButton(onClick = onClear) { Icon(PorchIcons.Close, "Remove $label", Modifier.size(18.dp)) }
}

/** Other places you've lived: each one a chip, up to ten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LivedPlaces(places: MutableList<String>, onAdd: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Other places you've lived", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        places.toList().forEach { item -> Pill(item, on = true, icon = PorchIcons.Close, label = "Remove $item") { places.remove(item) } }
        if (places.size < 10) Pill("Add a place", on = false, icon = PorchIcons.Plus, label = "Add a place", onClick = onAdd)
    }
}

/** A text field that suggests matching values as you type. */
@Composable
private fun SuggestField(value: String, onChange: (String) -> Unit, label: String, suggestions: List<String>, shape: RoundedCornerShape,
    always: Boolean = false /* a short list: shown before anything is typed */) {
    var focused by remember { mutableStateOf(false) }
    val matches = remember(value) {
        if (value.isBlank()) (if (always) suggestions else emptyList()) else suggestions.filter { it.startsWith(value.trim(), true) && !it.equals(value.trim(), true) }.take(5)
    }
    Column {
        OutlinedTextField(value, onChange, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }, label = { Text(label) }, singleLine = true, shape = shape,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        if ((focused || always) && matches.isNotEmpty()) SuggestionRow(matches) { onChange(it) }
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
    // Typed something and closed the sheet without pressing "Add": it still counts.
    val leave by androidx.compose.runtime.rememberUpdatedState { add(text) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { leave() } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (items.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.toList().forEach { item ->
                Pill(item, on = true, icon = PorchIcons.Close, label = "Remove $item") { items.remove(item) }
            }
        }
        if (items.size < max) {
            OutlinedTextField(text, { v -> if (v.endsWith(",")) add(v) else text = v.take(maxLength) }, Modifier.fillMaxWidth(),
                label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add(text) }),
                trailingIcon = { if (text.isNotBlank()) IconButton(onClick = { add(text) }) { Icon(PorchIcons.Plus, "Add") } })
            val shown = suggestions.filter { s -> items.none { it.equals(s, true) } && (text.isBlank() || s.startsWith(text.trim(), true)) }.take(6)
            if (shown.isNotEmpty()) SuggestionRow(shown) { add(it) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionRow(items: List<String>, onPick: (String) -> Unit) {
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        items.forEach { s -> Pill(s, on = false, icon = PorchIcons.Plus, label = "Add $s") { onPick(s) } }
    }
}

/** A small rounded button: something you have (solid, with ×) or could add (soft, with +). */
@Composable
private fun Pill(text: String, on: Boolean, icon: ImageVector, label: String, onClick: () -> Unit) {
    val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.height(38.dp).clip(RoundedCornerShape(50))
            .background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = label, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!on) { Icon(icon, null, Modifier.size(14.dp), tint = ink); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1)
        if (on) { Spacer(Modifier.width(6.dp)); Icon(icon, null, Modifier.size(14.dp), tint = ink) }
    }
}
