package com.porch.app.ui.apps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.SearchField
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Line(title: String, small: String?, chosen: Boolean, more: Boolean = false, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (small != null) Text(small, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chosen) Icon(PorchIcons.Check, "Chosen", tint = MaterialTheme.colorScheme.primary)
        else if (more) Icon(PorchIcons.Right, null, tint = MaterialTheme.colorScheme.outline)
    }

@Composable
private fun Head(text: String) = Text(text, Modifier.padding(horizontal = Space.lg, vertical = 8.dp),
    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Any city in the world: search, or pick the country first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CitySheet(city: PrayerTimes.City, onDismiss: () -> Unit, onPick: (PrayerTimes.City) -> Unit) {
    val context = LocalContext.current
    val all by produceState<List<WorldCities.Country>?>(null) { value = withContext(Dispatchers.IO) { runCatching { WorldCities.all(context) }.getOrDefault(emptyList()) } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CityChoices(all.orEmpty(), city, onPick)
    }
}

@Composable
internal fun CityChoices(all: List<WorldCities.Country>, city: PrayerTimes.City, onPick: (PrayerTimes.City) -> Unit) {
    var typed by remember { mutableStateOf("") }
    var land by remember { mutableStateOf<WorldCities.Country?>(null) }
    val found by produceState(emptyList<WorldCities.Found>(), typed, all) { value = withContext(Dispatchers.Default) { WorldCities.search(all, typed) } }
    val home = remember(all, city) { all.firstOrNull { it.code == city.country } }
    fun here(c: PrayerTimes.City) = c.name == city.name && c.country == city.country
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f)) {
        SearchField(typed, { typed = it.take(40) }, "Search any city or country", Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm))
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            val open = land
            if (typed.isNotBlank()) {
                items(found) { f -> Line(f.city.name, f.country, here(f.city)) { onPick(f.city) } }
                if (found.isEmpty()) item { Text("No city found. Try the nearest bigger one.", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else if (open != null) {
                item { Line("All countries", null, false) { land = null } }
                item { Head(open.name) }
                items(open.places) { p -> Line(p.city.name, null, here(p.city)) { onPick(p.city) } }
            } else {
                if (home != null) {
                    item { Head(home.name) }
                    items(home.places.take(6)) { p -> Line(p.city.name, null, here(p.city)) { onPick(p.city) } }
                    if (home.places.size > 6) item { Line("All cities in ${home.name}", null, false, more = true) { land = home } }
                }
                item { Head("All countries") }
                items(all) { c -> Line(c.name, null, false, more = true) { land = c } }
                item { Text("City list: GeoNames, CC BY 4.0", Modifier.padding(Space.lg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item { Spacer(Modifier.padding(bottom = 32.dp)) }
        }
    }
}

/** Which rule works the times out. "Automatic" follows the country. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MethodSheet(city: PrayerTimes.City, onDismiss: () -> Unit, onPick: (PrayerTimes.Method?) -> Unit) {
    val context = LocalContext.current
    val chosen = remember { PrayerTimes.chosenMethod(context) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.86f)) {
            item { Head("Calculation") }
            item { Line("Automatic", "For ${city.name}: ${PrayerTimes.methodOf(city.country).label}", chosen == null) { onPick(null) } }
            items(PrayerTimes.methods) { m -> Line(m.label, m.angles, chosen == m) { onPick(m) } }
            item { Spacer(Modifier.padding(bottom = 32.dp)) }
        }
    }
}
private val PrayerTimes.Method.angles get() = "Fajr ${num(fajr)}°, Isha " + if (ishaMinutes > 0) "$ishaMinutes minutes after Maghrib" else "${num(isha)}°"
private fun num(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()

private fun signed(n: Int) = if (n > 0) "+$n" else "$n"
/** "Fajr +2, Isha -5" */
internal fun mineSaid(mine: List<Int>): String =
    mine.withIndex().filter { it.value != 0 }.joinToString { "${PrayerTimes.names[it.index]} ${signed(it.value)}" }.ifEmpty { "Add or take away a few minutes" }

/** A mosque's own times are often a few minutes off the calculated ones: here you make them the same. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MineSheet(times: List<java.time.LocalTime>, mine: List<Int>, onDismiss: () -> Unit, onChange: (List<Int>) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { MineChoices(times, mine, onChange) }
}

@Composable
internal fun MineChoices(times: List<java.time.LocalTime>, mine: List<Int>, onChange: (List<Int>) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
    fun change(i: Int, by: Int) = onChange(mine.mapIndexed { j, n -> if (j == i) (n + by).coerceIn(-PrayerTimes.MOST_MINE, PrayerTimes.MOST_MINE) else n })
    Head("Match my mosque")
    Text("Press + or − until the times are the same as at your mosque. Reminders follow them too.", Modifier.padding(horizontal = Space.lg).padding(bottom = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    PrayerTimes.names.forEachIndexed { i, name ->
        Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(PrayerTimes.clock(times[i]), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(Space.sm))
            IconButton({ change(i, -1) }, enabled = mine[i] > -PrayerTimes.MOST_MINE) { Icon(PorchIcons.Minus, "$name one minute earlier") }
            Text(signed(mine[i]), Modifier.width(32.dp), textAlign = TextAlign.Center,
                color = if (mine[i] == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            IconButton({ change(i, 1) }, enabled = mine[i] < PrayerTimes.MOST_MINE) { Icon(PorchIcons.Plus, "$name one minute later") }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
        Text("Choosing another city or calculation starts at 0 again.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (mine.any { it != 0 }) TextButton({ onChange(PrayerTimes.NONE) }) { Text("Reset") }
    }
}
