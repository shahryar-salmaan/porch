package com.porch.app.ui.apps

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.notify.PrayerAlarm
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Teal = Color(0xFF0E8C8C)

/** Today's prayer times, the next one with a countdown, and optional reminders. */
@Composable
fun PrayerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }             // settings changed
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); tick = System.currentTimeMillis() } }
    var choosingCity by remember { mutableStateOf(false) }
    var reminders by remember { mutableStateOf(PrayerAlarm.enabled(context)) }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val city = remember(version) { PrayerTimes.city(context) }
    val zone = ZoneId.of(city.zone)
    val shafi = remember(version) { PrayerTimes.shafi(context) }
    val date = LocalDate.now(zone)
    val times = remember(version, date) { PrayerTimes.forDay(date, city.lat, city.lng, zone, shafi) }
    val waqts = remember(version, date) { PrayerTimes.waqts(date, city.lat, city.lng, zone, shafi).associateBy { it.name } }
    val avoid = remember(version, date) { PrayerTimes.avoid(date, city.lat, city.lng, zone, shafi) }
    val now = remember(tick) { LocalDateTime.now(zone) }
    val current = remember(version, tick) { PrayerTimes.current(now, city.lat, city.lng, zone, shafi) }
    val (nextName, nextAt) = remember(version, tick) { PrayerTimes.next(context) }
    val left = java.time.Duration.between(LocalDateTime.now(zone), nextAt).coerceAtLeast(java.time.Duration.ZERO)
    LaunchedEffect(version) { PrayerAlarm.schedule(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Prayer times", fontWeight = FontWeight.Bold) },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF0E8C8C), Color(0xFF16507A)))).padding(Space.lg),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { choosingCity = true }) {
                        Icon(Icons.Outlined.LocationOn, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(city.name + "  ·  change", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(Space.sm))
                    Text("Next: $nextName", color = Color.White.copy(alpha = 0.9f))
                    Text(PrayerTimes.clock(nextAt.toLocalTime()), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("in " + (if (left.toHours() > 0) "${left.toHours()} h " else "") + "${left.toMinutesPart()} min",
                        color = Color.White.copy(alpha = 0.9f))
                    if (current != null) {
                        val until = java.time.Duration.between(now, current.end)
                        Text("Now: ${current.name} waqt, until ${PrayerTimes.clock(current.end.toLocalTime())} · " +
                            (if (until.toHours() > 0) "${until.toHours()} h " else "") + "${until.toMinutesPart()} min left",
                            color = Color.White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                    }
                    avoid.firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }?.let { a ->
                        Text("⚠ Avoid praying now (${a.name}) until ${PrayerTimes.clock(a.end.toLocalTime())}", color = Color(0xFFFFE08A),
                            fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Sehri ends ${PrayerTimes.clock(times[0])}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium)
                        Text("Iftar ${PrayerTimes.clock(times[4])}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelMedium)
                    }
                    Text(date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            items(PrayerTimes.names.indices.toList()) { i ->
                val name = PrayerTimes.names[i]
                val isNext = name == nextName && nextAt.toLocalDate() == date
                val canRemind = name != "Sunrise"
                val on = name in reminders
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 2.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (isNext) Teal.copy(alpha = 0.14f) else Color.Transparent).padding(horizontal = Space.md, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val w = waqts[name]
                    val inside = current?.name == name && current.start.toLocalDate() == date
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, fontWeight = if (isNext || inside) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.titleMedium)
                            if (inside) Text("  NOW", color = Teal, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        }
                        if (w != null) Text("Waqt ${PrayerTimes.clock(w.start.toLocalTime())} – ${PrayerTimes.clock(w.end.toLocalTime())}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (name == "Sunrise") Text("Fajr ends", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(PrayerTimes.clock(times[i]), fontWeight = if (isNext || inside) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.titleMedium)
                    if (canRemind) IconButton(onClick = {
                        if (!on && Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        reminders = if (on) reminders - name else reminders + name
                        PrayerAlarm.setEnabled(context, reminders)
                    }) {
                        Icon(if (on) Icons.Outlined.Notifications else Icons.Outlined.NotificationsOff,
                            if (on) "Turn off the $name reminder" else "Remind me at $name", tint = if (on) Teal else MaterialTheme.colorScheme.outline)
                    } else Spacer(Modifier.width(48.dp))
                }
            }
            item {
                        Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(Space.md)) {
                            Text("Times to avoid praying", fontWeight = FontWeight.SemiBold)
                            avoid.forEach { a ->
                                Row(Modifier.padding(top = 4.dp)) {
                                    Text(a.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    Text("${PrayerTimes.clock(a.start.toLocalTime())} – ${PrayerTimes.clock(a.end.toLocalTime())}", style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Earlier Asr (Shafi'i)", style = MaterialTheme.typography.bodyLarge)
                        Text("Off: Hanafi time, used by most mosques in Bangladesh", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(shafi, { PrayerTimes.setShafi(context, it); version++ })
                }
            }
            item {
                Text("Times are calculated on your phone (Karachi method, Fajr and Isha at 18°), so they can differ from your mosque by a minute or two. Reminders can arrive a few minutes late when the phone is saving battery.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg))
            }
        }
    }
    if (choosingCity) ModalBottomSheet(onDismissRequest = { choosingCity = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth().height(480.dp)) {
            items(PrayerTimes.cities) { c ->
                Row(Modifier.fillMaxWidth().clickable { PrayerTimes.setCity(context, c); version++; choosingCity = false }.padding(horizontal = Space.lg, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                    if (c.name == city.name) Icon(Icons.Filled.Check, "Chosen", tint = Teal)
                }
            }
        }
    }
}
