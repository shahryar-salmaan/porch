package com.porch.app.ui.home

import android.location.Geocoder
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.ui.apps.PlaceRow
import com.porch.app.ui.apps.PlaceWords
import com.porch.app.ui.apps.TripPlace
import com.porch.app.ui.apps.allPlaces
import com.porch.app.ui.apps.placeLabel
import com.porch.app.ui.apps.placesOnline
import com.porch.app.ui.apps.searchPlaces
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.components.SheetSearch
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shown before anything is typed. The website has the same (`FIRST` in places.js). */
internal val FirstPlaces = listOf("Dhaka", "Chattogram", "Sylhet", "Rajshahi", "Khulna", "Barishal", "Rangpur", "Mymensingh", "Cox's Bazar")

/** Cities abroad where many people from Bangladesh live or travel. The website has the same (`WORLD` in places.js). */
internal val WorldPlaces = listOf(
    "London" to "United Kingdom", "Birmingham" to "United Kingdom", "Manchester" to "United Kingdom", "New York" to "United States", "Los Angeles" to "United States",
    "Toronto" to "Canada", "Sydney" to "Australia", "Melbourne" to "Australia", "Dubai" to "United Arab Emirates", "Abu Dhabi" to "United Arab Emirates",
    "Riyadh" to "Saudi Arabia", "Jeddah" to "Saudi Arabia", "Makkah" to "Saudi Arabia", "Madinah" to "Saudi Arabia", "Doha" to "Qatar",
    "Kuwait City" to "Kuwait", "Muscat" to "Oman", "Manama" to "Bahrain", "Kuala Lumpur" to "Malaysia", "Singapore" to "Singapore",
    "Tokyo" to "Japan", "Seoul" to "South Korea", "Kolkata" to "India", "Delhi" to "India", "Mumbai" to "India",
    "Rome" to "Italy", "Paris" to "France", "Berlin" to "Germany", "Istanbul" to "Türkiye",
).map { (name, country) -> TripPlace(name, country, 0.0, 0.0, 'c') }

/** The places your last posts were at, on this phone only. */
internal object RecentPlaces {
    private val prefs get() = com.porch.app.PorchApp.instance.getSharedPreferences("porch_post_places", 0)
    fun all(profile: String): List<String> = runCatching { prefs.getString(profile, "").orEmpty().split('\n').filter { it.isNotBlank() } }.getOrDefault(emptyList())
    fun add(profile: String, name: String) { runCatching { prefs.edit().putString(profile, (listOf(name.replace('\n', ' ')) + all(profile).filter { it != name }).take(4).joinToString("\n")).apply() } }
}

/**
 * Search towns, areas and stations and pick one, or use your own words. Your real position is never asked for.
 * For a post [profile] says whose last places to show; for your profile it is null: no stations, and nothing remembered.
 */
@Composable
internal fun PlacePickerSheet(profile: String?, title: String = "Add location", onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    val all by produceState(emptyList<TripPlace>()) { value = allPlaces(context).filter { profile != null || it.kind !in "abrf" } + WorldPlaces }
    val found by produceState(emptyList<TripPlace>(), typed, all) { value = withContext(Dispatchers.Default) { searchPlaces(all, typed) } }
    var wider by remember(typed) { mutableStateOf<List<TripPlace>?>(null) }
    var busy by remember(typed) { mutableStateOf(false) }
    val recent = remember(profile) { profile?.let(RecentPlaces::all).orEmpty() }
    PorchSheet(title, scroll = false, onDismiss = onDismiss) { close ->
        val pick: (String) -> Unit = { if (profile != null) RecentPlaces.add(profile, it); close { onPick(it) } }
        PlacePickerBody(typed, { typed = it.take(80) }, recent, all.filter { it.kind == 'c' && it.name in FirstPlaces }.sortedBy { FirstPlaces.indexOf(it.name) }, found, wider, busy, pick, if (profile == null) "Pick a town or area, or write it yourself." else "Only the name is added to your post, never where you really are.",
            if (!Geocoder.isPresent()) null else ({
                val q = typed.trim(); busy = true
                scope.launch {
                    val r = placesOnline(context, q)
                    if (q != typed.trim()) return@launch
                    busy = false
                    if (r == null) AppState.toast("That search needs internet.") else wider = r
                }
            }))
    }
}

@Composable
internal fun ColumnScope.PlacePickerBody(
    typed: String, onType: (String) -> Unit, recent: List<String>, first: List<TripPlace>, found: List<TripPlace>, wider: List<TripPlace>?, busy: Boolean,
    onPick: (String) -> Unit, note: String, onWider: (() -> Unit)?,
) {
    SheetSearch(typed, onType, "Search for a place")
    val words = typed.trim()
    LazyColumn(Modifier.weight(1f, false).heightIn(min = 340.dp)) {
        if (words.isEmpty()) {
            items(recent) { r -> Line(PorchIcons.History, r, "") { onPick(r) } }
            items(first.filter { placeLabel(it) !in recent }) { p -> PlaceRow(p, null) { onPick(placeLabel(p)) } }
            item { SheetNote(note) }
        } else {
            items(found) { p -> PlaceRow(p, null) { onPick(placeLabel(p)) } }
            if (found.none { placeLabel(it).equals(words, ignoreCase = true) }) item { Line(PorchIcons.Edit, "Use \"$words\"", "In your own words, like a café or home") { onPick(words) } }
            if (wider != null) {
                items(wider) { p -> PlaceRow(p, null) { onPick(placeLabel(p)) } }
                if (wider.isEmpty()) item { SheetNote("Nothing more found. Try another spelling.") }
            } else if (onWider != null) item { Line(PorchIcons.Globe, if (busy) "Searching…" else "Search online for \"$words\"", "Cafés, roads, other countries", !busy, onWider) }
        }
    }
}

@Composable
private fun Line(icon: ImageVector, name: String, note: String, on: Boolean = true, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = on, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        PlaceWords(name, note, Modifier.weight(1f).padding(horizontal = 14.dp))
    }
