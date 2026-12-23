package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.porch.app.data.AppState
import com.porch.app.data.MiniApps
import com.porch.app.ui.theme.Space

/** The mini apps Porch has: where each opens, and a line about what's in it today. */
enum class MiniApp(val label: String, val icon: ImageVector, val tint: Color) {
    Notes("Notes", Icons.Outlined.StickyNote2, Color(0xFFF5B700)),
    Tasks("Tasks", Icons.Outlined.CheckCircle, Color(0xFF2F80ED)),
    Calendar("Calendar", Icons.Outlined.CalendarMonth, Color(0xFFE5484D)),
    Wallet("Wallet", Icons.Outlined.AccountBalanceWallet, Color(0xFF1FA35B)),
    Prayer("Prayer times", Icons.Outlined.Mosque, Color(0xFF0E8C8C)),
    Streaks("Streaks", Icons.Outlined.LocalFireDepartment, Color(0xFFF2711C)),
    Games("Games", Icons.Outlined.SportsEsports, Color(0xFF8E4EC6)),
}

/** The Apps tab: Porch as your digital home. Everything here works offline. */
@Composable
fun AppsScreen(onOpen: (MiniApp) -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) {
        MiniApps.notes.open(me.id); MiniApps.tasks.open(me.id); MiniApps.events.open(me.id)
        MiniApps.accounts.open(me.id); MiniApps.entries.open(me.id)
        MiniApps.streaks.open(me.id); MiniApps.streakLogs.open(me.id)
        MiniApps.cleanup()
    }
    val notes by MiniApps.notes.rows.collectAsState()
    val tasks by MiniApps.tasks.rows.collectAsState()
    val entries by MiniApps.entries.rows.collectAsState()
    val streaks by MiniApps.streaks.rows.collectAsState()
    val streakLogs by MiniApps.streakLogs.rows.collectAsState()
    val today = java.time.LocalDate.now().toString()
    val dueToday = tasks.count { !it.done && it.dueOn != null && it.dueOn <= today }
    val month = today.take(7)
    val spent = entries.filter { it.kind == "expense" && it.happenedOn.startsWith(month) }.sumOf { it.amount }

    fun line(app: MiniApp): String = when (app) {
        MiniApp.Notes -> if (notes.isEmpty()) "Ideas, lists, anything" else notes.count { !it.archived }.let { if (it == 1) "1 note" else "$it notes" }
        MiniApp.Tasks -> when { dueToday > 0 -> "$dueToday due today"; tasks.any { !it.done } -> "${tasks.count { !it.done }} to do"; else -> "Plan your day" }
        MiniApp.Calendar -> java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMM"))
        MiniApp.Wallet -> if (entries.isEmpty()) "Track your money" else "Spent ৳${money(spent)} this month"
        MiniApp.Prayer -> PrayerTimes.nextLine()
        // no names here: someone glancing at the screen shouldn't learn what you're quitting
        MiniApp.Streaks -> streaks.filter { !it.archived }.let { live ->
            if (live.isEmpty()) "Count your clean days"
            else "Best now: " + StreakMath.short(live.maxOf { StreakMath.current(it, streakLogs) })
        }
        MiniApp.Games -> "Play alone or with friends"
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Apps", fontWeight = FontWeight.Bold) })
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.md),
            verticalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            item(span = { GridItemSpan(2) }) {
                Text("Your digital home: notes, plans, money and more, all in one place. Works without internet too.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(MiniApp.entries) { app -> AppTile(app, line(app)) { onOpen(app) } }
        }
    }
}

@Composable
private fun AppTile(app: MiniApp, line: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(22.dp))
            .background(app.tint.copy(alpha = 0.12f)).clickable(onClickLabel = "Open ${app.label}", onClick = onClick).padding(Space.lg),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(app.tint), contentAlignment = Alignment.Center) {
            Icon(app.icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(app.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Row { Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** 1234.5 → "1,234.50"; whole numbers without decimals. */
fun money(v: Double): String {
    val f = java.text.DecimalFormat(if (v % 1.0 == 0.0) "#,##0" else "#,##0.00")
    return f.format(v)
}

/** A mini app that isn't ready yet. */
@Composable
fun ComingSoon(app: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            title = { Text(app.replaceFirstChar { it.uppercase() }) },
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Coming soon", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
