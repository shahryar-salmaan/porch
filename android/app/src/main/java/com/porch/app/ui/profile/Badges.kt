package com.porch.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.BadgeInfo
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.BadgeArt
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.CardButton
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** How many stand in the row on a profile before "+3". */
private const val IN_ROW = 6

/** The badges on a profile, side by side in one small pill like a collection; a tap shows them all with what they mean. */
@Composable
internal fun ProfileBadges(profileId: String, name: String, preview: Boolean = false) {
    val viewer = AppState.me?.id ?: return
    val version by AppState.version.collectAsState()
    var badges by remember(viewer, profileId) { mutableStateOf(ProfileMemory.badges(viewer, profileId)) }
    LaunchedEffect(viewer, profileId, version) {
        if (ProfileMemory.takeAsked("$viewer/badges/$profileId")) return@LaunchedEffect
        runCatching { Repo.profileBadges(profileId) }.onSuccess {
            if (AppState.me?.id == viewer) { badges = it; ProfileMemory.putBadges(viewer, profileId, it) }
        }
    }
    val mine = viewer == profileId && !preview
    var open by remember(viewer, profileId) { mutableStateOf(false) }
    var choosing by remember(viewer, profileId) { mutableStateOf(false) }
    if (choosing) BadgeVisibility(profileId, badges) { choosing = false }
    if (open) PorchSheet(if (mine) "Your badges" else "$name's badges", onDismiss = { open = false }) { close ->
        BadgeCollection(badges, if (mine) ({ close { choosing = true } }) else null)
    }
    // Your own badges may all be hidden: then a line stays, so you can show them again.
    var hidden by com.porch.app.ui.components.rememberLast("hidden-badges/$profileId", false)
    LaunchedEffect(viewer, profileId, badges.isEmpty()) {
        if (mine && badges.isEmpty()) runCatching { Repo.badgeKeys(profileId) }.onSuccess { hidden = it.isNotEmpty() }
    }
    if (badges.isNotEmpty()) BadgeStrip(badges) { if (!preview) open = true }
    else if (mine && hidden) Row(Modifier.clip(RoundedCornerShape(6.dp)).clickable { choosing = true }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(PorchIcons.Hide, null, Modifier.size(15.dp), tint = quiet)
        Spacer(Modifier.width(6.dp))
        Text("Your badges are hidden · ", style = MaterialTheme.typography.bodySmall, color = quiet)
        Text("Manage", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun BadgeStrip(badges: List<BadgeInfo>, onOpen: () -> Unit) = Row(
    Modifier.padding(top = Space.xs, bottom = Space.sm).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(onClickLabel = "See badges", role = Role.Button, onClick = onOpen).padding(horizontal = 10.dp, vertical = 7.dp),
    horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically,
) {
    badges.take(IN_ROW).forEach { BadgeArt(it.icon, 24.dp, it.name) }
    if (badges.size > IN_ROW) Text("+${badges.size - IN_ROW}", style = MaterialTheme.typography.labelLarge)
}

/** Every badge on a tile of its own; the picked one says what it stands for. */
@Composable
internal fun BadgeCollection(badges: List<BadgeInfo>, onChoose: (() -> Unit)?) = Column(Modifier.padding(horizontal = Space.lg).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    var picked by remember(badges) { mutableStateOf(badges.firstOrNull()?.key) }
    badges.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { b ->
                val on = b.key == picked
                Column(Modifier.weight(1f).aspectRatio(0.92f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .then(if (on) Modifier.border(1.5.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(18.dp)) else Modifier)
                    .clickable { picked = b.key }.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    BadgeArt(b.icon, 52.dp)
                    Text(b.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    badges.firstOrNull { it.key == picked }?.takeIf { it.description.isNotBlank() }?.let {
        Text(it.description, Modifier.fillMaxWidth().padding(vertical = Space.xs), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (onChoose != null) CardButton("Choose what shows", Modifier.fillMaxWidth(), onClick = onChoose)
}

/**
 * Which of your badges show on your profile. Badges are given, not chased: never list ones the person doesn't have.
 * Hiding a badge only hides it: it stays theirs, and verification is never touched.
 */
@Composable
private fun BadgeVisibility(id: String, visible: List<BadgeInfo>, close: () -> Unit) {
    var shown by remember(visible) { mutableStateOf(visible.map { it.key }.toSet()) }
    var earned by remember { mutableStateOf<List<BadgeInfo>?>(null) }
    var busy by remember { mutableStateOf(setOf<String>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id) {
        attempt { val keys = Repo.badgeKeys(id); Repo.allBadges().filter { it.key in keys } }
            .onSuccess { earned = it }.onFailure { AppState.toast(Errors.message(it)); close() }
    }
    fun set(badge: BadgeInfo, show: Boolean) {
        if (badge.key in busy) return
        busy = busy + badge.key
        shown = if (show) shown + badge.key else shown - badge.key   // at once; put back if it fails
        scope.launch {
            attempt { Repo.displayBadge(id, badge.key, show) }.onSuccess { AppState.bump() }
                .onFailure { shown = if (show) shown - badge.key else shown + badge.key; AppState.toast(Errors.message(it)) }
            busy = busy - badge.key
        }
    }
    PorchSheet("Your badges", "Choose which ones show on your profile. Hidden badges stay yours.", onDismiss = close) {
        val list = earned
        if (list == null) Loading(Modifier.fillMaxWidth().height(120.dp))
        else Column(Modifier.verticalScroll(rememberScrollState())) {
            if (list.isEmpty()) SheetNote("You don't have any badges.")
            list.forEach { b -> BadgeRow(b, b.key in shown, b.key !in busy) { set(b, it) } }
        }
    }
}

/** A badge with its meaning and a switch. */
@Composable
internal fun BadgeRow(b: BadgeInfo, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) =
    ItemRow(b.name, b.description.ifBlank { null }, enabled = enabled, leading = { BadgeArt(b.icon, 36.dp) }, trailing = { Switch(on, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange))
