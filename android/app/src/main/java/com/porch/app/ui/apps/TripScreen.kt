package com.porch.app.ui.apps

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBoat
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Train
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.data.AppState
import com.porch.app.notify.BackgroundRun
import com.porch.app.notify.SavedTrip
import com.porch.app.notify.TripAlarm
import com.porch.app.notify.TripNow
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF4C5BD4)

/** The towns and stations inside the app, read once. */
private var places: List<TripPlace>? = null
internal suspend fun allPlaces(c: Context) = places ?: withContext(Dispatchers.IO) {
    runCatching { readPlaces(c.assets.open("places_bd.tsv").bufferedReader().use { it.readText() }) }.getOrDefault(emptyList())
}.also { if (it.isNotEmpty()) places = it }

/** The phone's own place search (needs internet), or null if it didn't answer. */
internal suspend fun placesOnline(c: Context, q: String): List<TripPlace>? = withContext(Dispatchers.IO) {
    @Suppress("DEPRECATION") runCatching { Geocoder(c).getFromLocationName(q, 8) }.getOrNull()
}?.filter { it.hasLatitude() && it.hasLongitude() }?.map { a ->
    TripPlace(a.featureName?.takeIf { f -> f.any(Char::isLetter) } ?: q, listOfNotNull(a.subLocality, a.locality, a.subAdminArea, a.countryName).distinct().filter { it != a.featureName }.take(3).joinToString(", "), a.latitude, a.longitude, 'w')
}

/** Something on this phone that could keep the alarm from working, and the way to put it right. */
internal class TripWarning(val icon: ImageVector, val text: String, val button: String, val onFix: () -> Unit)

/** "Wake me when I'm there": choose a stop, start, and sleep. */
@Composable
fun TripScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val now by TripAlarm.now.collectAsState()
    val on = now?.takeIf { !it.test }
    var checks by remember { mutableIntStateOf(0) }   // looked at again whenever the person comes back from a setting
    val may = remember(checks) { TripAlarm.mayLocate(context) }
    val me = myPlace(may)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { checks++ } }
    val always = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checks++; TripAlarm.again(context) }
    val warnings = remember(checks, on != null) { warnings(context) { always.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) } }
    LaunchedEffect(Unit) { TripAlarm.goOn(context, "open") }

    if (on != null) { TripOnBody(on, me, warnings, onBack, onStop = { TripAlarm.stop(context) }); return }

    var place by remember { mutableStateOf<TripPlace?>(null) }
    var radius by rememberSaveable { mutableIntStateOf(0) }   // 0: not chosen, the one that suits the distance
    var latest by rememberSaveable { mutableStateOf<String?>(null) }   // ring at this time whatever happens
    var searching by rememberSaveable { mutableStateOf(false) }
    var recent by remember { mutableStateOf(TripAlarm.recent(context)) }
    val look = remember { MapLook(23.7, 90.4, 7.0) }
    var byHand by remember { mutableStateOf(false) }   // the pin was put there by moving the map
    val list by produceState(places ?: emptyList()) { value = allPlaces(context) }
    val scope = rememberCoroutineScope()
    val tile = mapTile()
    val away = place?.let { p -> me?.let { metresBetween(it.first, it.second, p.lat, p.lng) } }
    val r = if (radius == 0) suggestedRadius(away) else radius

    fun choose(p: TripPlace, own: Int = 0) { place = p; byHand = false; radius = own; searching = false; look.go(p.lat, p.lng); look.fit(if (own > 0) own else suggestedRadius(me?.let { metresBetween(it.first, it.second, p.lat, p.lng) }), tile) }
    fun trip() = place!!.let { SavedTrip(it.name, it.area, it.lat, it.lng, r) }
    fun begin() { if (!TripAlarm.start(context, trip(), latestAt(latest, java.time.ZonedDateTime.now()))) AppState.toast("Your phone didn't let the alarm start. Please try again."); recent = TripAlarm.recent(context) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        checks++
        if (TripAlarm.mayLocate(context)) begin()
        else AppState.toast(if (got[Manifest.permission.ACCESS_COARSE_LOCATION] == true) "The alarm needs your precise location. Choose \"Precise\" when Android asks." else "The alarm can't work without your location. You can allow it in your phone's settings for Porch.")
    }
    fun start() {
        val need = buildList {
            if (!TripAlarm.mayLocate(context)) { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION) }
            if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled()) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (need.isEmpty()) begin() else ask.launch(need.toTypedArray())
    }

    val findMe = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checks++ }
    fun showMe() {
        val at = me
        when {
            !may -> findMe.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            at == null -> AppState.toast(if (TripAlarm.locationOn(context)) "Still finding you. Try near a window." else "Location is off on this phone")
            // the pin is the middle of the map: with a stop chosen, look from further away instead of moving it
            place != null -> scope.launch { look.glide(to = look.reach(maxOf(away ?: 0.0, r.toDouble()), tile)) }
            else -> scope.launch { look.glide(mapX(at.second), mapY(at.first), 12.0) }
        }
    }

    if (searching) TripSearch(recent, me, onBack = { searching = false }, onForget = { TripAlarm.forget(context, it); recent = TripAlarm.recent(context) },
        onPick = { p, own -> choose(p, own) })
    else TripPickBody(place, look, r, away, me, recent, warnings, onBack, onSearch = { searching = true }, onRadius = { radius = it; look.fit(it, tile) },
        onMoved = {
            // a stop that was searched for keeps its name while the pin is put right
            val p = place?.takeIf { !byHand && metresBetween(it.lat, it.lng, look.lat, look.lng) < 4_000 }
            if (p == null) byHand = true
            place = p?.copy(lat = look.lat, lng = look.lng, kind = 'p') ?: placeAt(list, look.lat, look.lng)
        },
        onRecent = { choose(TripPlace(it.name, it.area, it.lat, it.lng), it.radius) }, onTest = { TripAlarm.test(context, trip()) }, onStart = ::start,
        rough = byHand && look.tooFar(r, tile), onCloser = { scope.launch { look.glide(to = maxOf(look.zoom + 1, look.reach(r.toDouble(), tile))) } },
        onZoom = { by -> scope.launch { look.glide(to = (look.zoom + by).coerceIn(4.0, 18.0)) } }, onShowMe = ::showMe,
        popular = remember(list) { Popular.mapNotNull { n -> list.firstOrNull { it.name == n } } }, onPopular = { choose(it) }, latest = latest?.let(java.time.LocalTime::parse), onLatest = { latest = it?.toString() })
}

/** The next time the clock shows [time], in milliseconds; 0 for none. */
internal fun latestAt(time: String?, now: java.time.ZonedDateTime): Long {
    val t = now.with(java.time.LocalTime.parse(time ?: return 0))
    return (if (t.isAfter(now)) t else t.plusDays(1)).toInstant().toEpochMilli()
}

private fun warnings(c: Context, onAlways: () -> Unit): List<TripWarning> = buildList {
    fun open(vararg tries: Intent) { for (i in tries) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return }
    if (!TripAlarm.locationOn(c)) add(TripWarning(PorchIcons.Place, "Location is off on this phone", "Turn on") { open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) })
    if (TripAlarm.saverStopsGps(c)) add(TripWarning(PorchIcons.Battery, "Battery saver can stop the alarm", "Turn off") { open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), Intent(Settings.ACTION_SETTINGS)) })
    if (Build.VERSION.SDK_INT >= 34 && c.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == false)
        add(TripWarning(PorchIcons.BellRing, "Let the alarm fill the screen when it rings", "Allow") { open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}"))) })
    if (TripAlarm.mayLocate(c) && !TripAlarm.mayAlways(c)) add(TripWarning(PorchIcons.Place, "Choose \"Allow all the time\", so the alarm goes on if your phone closes Porch", "Allow", onAlways))
    if (!BackgroundRun.allowed(c)) add(TripWarning(PorchIcons.Bolt, "Let Porch run while you sleep", "Allow") { BackgroundRun.ask(c) })
    // Android can't tell whether this is on, so it is asked once
    if (BackgroundRun.hasAutoStart && !TripAlarm.sawAutoStart(c)) add(TripWarning(PorchIcons.Bolt, "Turn on Auto-start for Porch, or this phone may close the alarm", "Open") { TripAlarm.sawAutoStart(c, true); BackgroundRun.openAutoStart(c) })
}

/** One tap for the trips most people make, until there are trips of your own to go again. */
private val Popular = listOf("Dhaka", "Chattogram", "Sylhet", "Cox's Bazar", "Rajshahi", "Khulna", "Barishal", "Rangpur", "Mymensingh")

/** Where the phone is, while the screen is looked at. */
@SuppressLint("MissingPermission")
@Composable
private fun myPlace(may: Boolean): Pair<Double, Double>? {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    return produceState<Pair<Double, Double>?>(null, may, owner) {
        val lm = context.getSystemService(LocationManager::class.java)
        if (!may || lm == null) return@produceState
        var best: Location? = null
        val hear = object : LocationListener {
            override fun onLocationChanged(l: Location) {
                val b = best
                // a rough place from the network doesn't push aside a fresh one from GPS
                if (b != null && l.accuracy > b.accuracy * 2 && l.elapsedRealtimeNanos - b.elapsedRealtimeNanos < 60_000_000_000L) return
                best = l; value = l.latitude to l.longitude
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val from = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { it in lm.allProviders }
            runCatching { from.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.elapsedRealtimeNanos }?.let { if (best == null) hear.onLocationChanged(it) } }
            from.forEach { p -> runCatching { lm.requestLocationUpdates(p, 5_000, 0f, hear, Looper.getMainLooper()) } }
            try { awaitCancellation() } finally { runCatching { lm.removeUpdates(hear) } }
        }
    }.value
}

@Composable
private fun TripBar(onBack: () -> Unit) = TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { Text("Trip alarm", fontWeight = FontWeight.Bold) })

/** Choosing: the map under a pin, how early to ring, and Start. */
@Composable
internal fun TripPickBody(
    place: TripPlace?, look: MapLook, radius: Int, away: Double?, me: Pair<Double, Double>?, recent: List<SavedTrip>, warnings: List<TripWarning>,
    onBack: () -> Unit, onSearch: () -> Unit, onRadius: (Int) -> Unit, onMoved: () -> Unit, onRecent: (SavedTrip) -> Unit, onTest: () -> Unit, onStart: () -> Unit,
    rough: Boolean = false, onCloser: () -> Unit = {}, onZoom: (Double) -> Unit = {}, onShowMe: () -> Unit = {}, popular: List<TripPlace> = emptyList(), onPopular: (TripPlace) -> Unit = {},
    latest: java.time.LocalTime? = null, onLatest: (java.time.LocalTime?) -> Unit = {},
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        TripBar(onBack)
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button, onClick = onSearch).heightIn(min = 52.dp).padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Search, null, Modifier.size(20.dp), tint = quiet)
            Text(place?.let { it.name + if (it.area.isBlank()) "" else ", ${it.area}" } ?: "Where are you going?", Modifier.padding(start = 12.dp), color = if (place == null) quiet else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().heightIn(min = 140.dp).padding(horizontal = Space.lg, vertical = 12.dp).clip(RoundedCornerShape(22.dp))) {
            TripMap(look, if (place == null) 0 else radius, me, Modifier.fillMaxSize(), onMoved)
            val roomy = maxHeight > 230.dp   // on a small phone the map itself comes first
            val hint = when { !roomy -> null; place == null -> "Search, or move the map to your stop"; rough -> "Zoom in to put the pin on your stop"; place.kind == 'c' -> "Drag the map to put the pin on your stop"; else -> null }
            if (hint != null) Text(hint, Modifier.align(Alignment.TopCenter).padding(10.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            Column(Modifier.align(Alignment.BottomEnd).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onShowMe, Modifier.size(44.dp).background(MaterialTheme.colorScheme.surface, CircleShape)) { Icon(Icons.Outlined.MyLocation, "Show where I am", Modifier.size(22.dp), tint = Color(0xFF2F80ED)) }
                if (roomy) Column(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface)) {
                    IconButton({ onZoom(1.0) }, Modifier.size(44.dp)) { Icon(PorchIcons.Plus, "Zoom in", Modifier.size(22.dp)) }
                    IconButton({ onZoom(-1.0) }, Modifier.size(44.dp)) { Icon(Icons.Outlined.Remove, "Zoom out", Modifier.size(22.dp)) }
                }
            }
        }
        Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (place == null) {
                if (recent.isNotEmpty()) Text("Go again", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                recent.take(3).forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onRecent(t) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(PorchIcons.History, null, Modifier.size(20.dp), tint = quiet)
                        Text(t.name, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(kmText(t.radius.toDouble()) + " before", style = MaterialTheme.typography.bodySmall, color = quiet)
                    }
                }
                if (recent.isEmpty() && popular.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    popular.forEach { p ->
                        Text(p.name, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { onPopular(p) }.padding(horizontal = 14.dp, vertical = 11.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
                Text("Sleep on the bus or train. Your phone rings when your stop is near, also with the screen off and without internet.", color = quiet, style = MaterialTheme.typography.bodyMedium)
            } else {
                if (place.kind == 'u') Text("The pin is in the middle of ${place.name} upazila. Drag the map to put it on your stop.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Wake me", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (away != null) Text("${kmText(away)} from you", style = MaterialTheme.typography.bodySmall, color = quiet)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TripRadii.forEach { m ->
                        val chosen = m == radius
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (chosen) Ink else MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.RadioButton) { onRadius(m) }.semantics { selected = chosen }.heightIn(min = 54.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(kmText(m.toDouble()), color = if (chosen) Color.White else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                                Text(minutesText(m).replace("under ", "<"), color = if (chosen) Color.White.copy(alpha = 0.85f) else quiet, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                val inside = away != null && away <= radius
                Text(if (inside) "You're already this close. Choose a shorter distance, or another place." else "before your stop, going 50 km an hour",
                    style = MaterialTheme.typography.bodySmall, color = if (inside) MaterialTheme.colorScheme.error else quiet)
                TripLatest(latest, onLatest)
                TripWarnings(warnings)
                Button(if (rough) onCloser else onStart, Modifier.fillMaxWidth().height(54.dp), enabled = rough || !inside, colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White)) { Text(if (rough) "Zoom in to your stop" else "Start the alarm", style = MaterialTheme.typography.titleMedium) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Your location stays on this phone.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = quiet)
                    TextButton(onTest) { Text("Hear the alarm") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** A time to ring at in any case: it needs no location at all. */
@Composable
private fun TripLatest(latest: java.time.LocalTime?, onLatest: (java.time.LocalTime?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(role = Role.Button) { picking = true }.heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(PorchIcons.BellRing, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("Also ring at a set time", style = MaterialTheme.typography.bodyLarge)
            Text("Works even if your phone can't find its location", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(latest?.let(PrayerTimes::clock) ?: "Off", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
    if (picking) PickTime(latest, { picking = false }) { onLatest(it); picking = false }
}

/** What could keep it from ringing, all in one box. */
@Composable
private fun TripWarnings(all: List<TripWarning>) {
    if (all.isEmpty()) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFF5B700).copy(alpha = 0.14f)).padding(vertical = 4.dp)) {
        if (all.size > 1) Text("To be sure it rings", Modifier.padding(start = 14.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        all.forEach { TripWarningRow(it) }
    }
}

@Composable
private fun TripWarningRow(w: TripWarning) = Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(w.icon, null, Modifier.size(20.dp), tint = Color(0xFFD29A00))
    Text(w.text, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
    TextButton(w.onFix) { Text(w.button) }
}

/** On the way. */
@Composable
internal fun TripOnBody(n: TripNow, me: Pair<Double, Double>?, warnings: List<TripWarning>, onBack: () -> Unit, onStop: () -> Unit) {
    val t = n.trip
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val look = remember(t) { MapLook(t.lat, t.lng, 11.0) }
    val tile = mapTile()
    // the stop in the middle, and from far enough away to see yourself coming closer
    val far = maxOf(t.radius.toDouble(), me?.let { metresBetween(it.first, it.second, t.lat, t.lng) } ?: 0.0)
    LaunchedEffect(look, look.size, far) { look.reach(far, tile).let { if (kotlin.math.abs(it - look.zoom) > 0.3) look.zoom = it } }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        TripBar(onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Ink).padding(Space.lg)) {
                Text(if (n.ringing != null) "Ringing" else "Alarm on for", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                Text(t.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (t.area.isNotBlank()) Text(t.area, color = Color.White.copy(alpha = 0.85f))
                Spacer(Modifier.height(Space.md))
                Text(if (n.metres == null) "Finding you…" else "${kmText(n.metres)} to go", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (n.metres != null && !n.alreadyThere) {
                    val whole = n.longest - t.radius
                    val done = if (whole <= 0) 0f else (1 - (n.metres - t.radius) / whole).toFloat().coerceIn(0f, 1f)
                    Box(Modifier.padding(vertical = 12.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f))) {
                        Box(Modifier.fillMaxWidth(maxOf(done, 0.03f)).height(8.dp).clip(CircleShape).background(Color.White))
                    }
                    n.minutes?.let { left ->
                        val at = java.time.LocalTime.now().plusMinutes(left.toLong())
                        Text("${leftText(left).replaceFirstChar { it.uppercase() }}, near ${PrayerTimes.clock(at)}", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(when {
                    n.metres == null -> "Go near a window or outside until this shows a distance, then you can sleep. Without internet it can take a few minutes."
                    n.alreadyThere -> "You're already this close. It rings after you leave and come back."
                    n.latest > 0 -> "Rings ${kmText(t.radius.toDouble())} before, and at ${PrayerTimes.clock(java.time.Instant.ofEpochMilli(n.latest).atZone(java.time.ZoneId.systemDefault()).toLocalTime())} in any case. You can lock your phone and sleep."
                    else -> "Rings ${kmText(t.radius.toDouble())} before. You can lock your phone and sleep."
                }, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
            }
            TripWarnings(warnings)
            TripMap(look, t.radius, me, Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(22.dp)))
            Text("Keep your phone charged and near a window if you can. If it loses your location for long, it rings to be safe. If your phone closes Porch, the alarm starts again by itself, or tells you loudly when it can't.",
                style = MaterialTheme.typography.bodySmall, color = quiet)
        }
        Button(onStop, Modifier.fillMaxWidth().padding(Space.lg).height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface)) { Text("Stop the alarm", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun TripSearch(recent: List<SavedTrip>, me: Pair<Double, Double>?, onBack: () -> Unit, onForget: (SavedTrip) -> Unit, onPick: (TripPlace, Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    var typed by rememberSaveable { mutableStateOf("") }
    val all by produceState(places ?: emptyList()) { value = allPlaces(context) }
    val found by produceState(emptyList<TripPlace>(), typed, all) {
        value = withContext(Dispatchers.Default) { placeInText(typed)?.let { (a, b) -> listOf(TripPlace("Pinned place", "$a, $b", a, b)) } ?: searchPlaces(all, typed) }
    }
    var wider by remember(typed) { mutableStateOf<List<TripPlace>?>(null) }
    var busy by remember(typed) { mutableStateOf(false) }
    fun searchWider() {
        val q = typed.trim(); busy = true
        scope.launch {
            val r = placesOnline(context, q)
            if (q != typed.trim()) return@launch
            busy = false
            if (r == null) AppState.toast("That search needs internet. You can also find the place on the map.")
            else wider = r
        }
    }
    TripSearchBody(typed, { typed = it }, recent, found, wider, busy, me, onBack, onForget, onPick, if (Geocoder.isPresent()) ::searchWider else null)
}

@Composable
internal fun TripSearchBody(
    typed: String, onType: (String) -> Unit, recent: List<SavedTrip>, found: List<TripPlace>, wider: List<TripPlace>?, busy: Boolean, me: Pair<Double, Double>?,
    onBack: () -> Unit, onForget: (SavedTrip) -> Unit, onPick: (TripPlace, Int) -> Unit, onWider: (() -> Unit)?,
) = Column(Modifier.fillMaxSize()) {
    TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { SearchField(typed, "Town, station or area", onType) },
        actions = { if (typed.isNotEmpty()) IconButton({ onType("") }) { Icon(PorchIcons.Close, "Clear") } })
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding()) {
        if (typed.isBlank()) {
            items(recent) { t ->
                Row(Modifier.fillMaxWidth().clickable { onPick(TripPlace(t.name, t.area, t.lat, t.lng), t.radius) }.heightIn(min = 60.dp).padding(start = Space.lg, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PorchIcons.History, null, Modifier.size(22.dp), tint = quiet)
                    PlaceWords(t.name, t.area, Modifier.weight(1f).padding(horizontal = 14.dp))
                    IconButton({ onForget(t) }) { Icon(PorchIcons.Close, "Remove ${t.name}", Modifier.size(18.dp), tint = quiet) }
                }
            }
            item { Text("Type in English or Bangla. You can also paste a spot copied from a map, like 23.81, 90.41.\n\nPlaces from GeoNames, bus terminals from OpenStreetMap.", Modifier.padding(Space.lg), color = quiet, style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(found) { p -> PlaceRow(p, me) { onPick(p, 0) } }
            if (wider != null) {
                item { Text(if (wider.isEmpty()) "Nothing more found. Try another spelling, or find it on the map." else "More places", Modifier.padding(horizontal = Space.lg, vertical = 12.dp), color = quiet, style = MaterialTheme.typography.labelLarge) }
                items(wider) { p -> PlaceRow(p, me) { onPick(p, 0) } }
            } else if (onWider != null) item {
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = onWider).heightIn(min = 60.dp).padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PorchIcons.Globe, null, Modifier.size(22.dp), tint = Ink)
                    PlaceWords(if (busy) "Searching…" else "Search online for \"${typed.trim()}\"", "Villages, roads, other countries", Modifier.weight(1f).padding(horizontal = 14.dp))
                }
            }
        }
    }
}

@Composable
internal fun PlaceRow(p: TripPlace, me: Pair<Double, Double>?, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Space.lg), verticalAlignment = Alignment.CenterVertically) {
    Icon(when (p.kind) { 'a' -> PorchIcons.Send; 'b' -> Icons.Outlined.DirectionsBus; 'r' -> Icons.Outlined.Train; 'f' -> Icons.Outlined.DirectionsBoat; 's' -> PorchIcons.Rows; else -> PorchIcons.Place }, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    PlaceWords(p.name, p.area, Modifier.weight(1f).padding(horizontal = 14.dp))
    if (me != null) Text(kmText(metresBetween(me.first, me.second, p.lat, p.lng)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun PlaceWords(name: String, area: String, modifier: Modifier) = Column(modifier.padding(vertical = 8.dp)) {
    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
    if (area.isNotBlank()) Text(area, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The screen that wakes you: few words, big buttons. */
@Composable
internal fun TripRingBody(n: TripNow, onAwake: () -> Unit, onLater: () -> Unit) = Column(Modifier.fillMaxSize().background(Ink).safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Spacer(Modifier.weight(1f))
    Box(Modifier.size(112.dp).background(Color.White.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.BellRing, null, Modifier.size(56.dp), tint = Color.White) }
    Text(TripAlarm.ringTitle(n.ringing ?: TripRing.Near, n.trip.name), Modifier.padding(top = 28.dp), color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
    Text(TripAlarm.ringText(n), Modifier.padding(top = 10.dp), color = Color.White.copy(alpha = 0.9f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.weight(1f))
    Button(onAwake, Modifier.fillMaxWidth().height(72.dp), shape = RoundedCornerShape(24.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink)) { Text(if (n.test) "Stop" else "I'm awake", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
    if (n.test) Spacer(Modifier.height(68.dp)) else TextButton(onLater, Modifier.fillMaxWidth().padding(top = 8.dp).height(60.dp)) { Text("Ring again in 2 minutes", color = Color.White, style = MaterialTheme.typography.titleMedium) }
}
