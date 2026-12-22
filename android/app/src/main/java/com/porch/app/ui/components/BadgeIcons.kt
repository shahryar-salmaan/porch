package com.porch.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.BadgeInfo
import com.porch.app.data.ProfileBadgesRow
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Badges (Founder, Early member…) for names on posts and comments, like the website.
 * Names on screen ask for their badges; the asks are gathered for a moment and loaded
 * together, once per person while the app is open.
 */
object BadgeCache {
    val badges = MutableStateFlow<Map<String, List<BadgeInfo>>>(emptyMap())
    private val wanted = LinkedHashSet<String>()
    private val asked = HashSet<String>()
    private var catalog: Map<String, BadgeInfo>? = null
    private var loading = false
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun want(id: String) = synchronized(this) {
        if (id.isBlank() || id in asked) return@synchronized
        asked += id; wanted += id
        if (!loading) { loading = true; scope.launch { load() } }
    }

    fun refresh(id: String) = synchronized(this) {
        asked.remove(id)
        want(id)
    }

    private suspend fun load() {
        delay(120) // gather the names on screen
        val ids = synchronized(this) { wanted.toList().also { wanted.clear() } }
        runCatching {
            val db = com.porch.app.data.Backend.client
            val rows = ids.chunked(100).flatMap { part ->
                db.from("profile_badges").select { filter { isIn("id", part) } }.decodeList<ProfileBadgesRow>()
            }
            val cat = catalog ?: db.from("badges").select(Columns.raw("key, name, description, icon"))
                .decodeList<BadgeInfo>().associateBy { it.key }.also { catalog = it }
            val found = rows.associate { r -> r.id to r.badges.distinct().mapNotNull { cat[it] } }
            badges.value = badges.value + ids.associateWith { found[it].orEmpty() }
        }.onFailure { synchronized(this) { asked -= ids.toSet() } } // try again next time they show
        synchronized(this) {
            if (wanted.isNotEmpty()) scope.launch { load() } else loading = false
        }
    }
}

/** The small badge icons after a name. */
@Composable
fun BadgeIcons(profileId: String?, size: Int = 15) {
    if (profileId.isNullOrBlank()) return
    LaunchedEffect(profileId) { BadgeCache.want(profileId) }
    val all by BadgeCache.badges.collectAsState()
    val mine = all[profileId].orEmpty()
    if (mine.isEmpty()) return
    Row(Modifier.padding(start = 4.dp)) {
        mine.take(4).forEach { b ->
            Icon(badgeIcon(b.icon), b.name, Modifier.padding(end = 2.dp).size(size.dp), tint = badgeColor(b.icon))
        }
    }
}

/** The same icon names the website uses for badges. */
fun badgeIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector = when (name) {
    "crown" -> Icons.Outlined.WorkspacePremium
    "sprout" -> Icons.Outlined.Spa
    "bot" -> Icons.Outlined.SmartToy
    "award" -> Icons.Outlined.MilitaryTech
    "trophy" -> Icons.Outlined.EmojiEvents
    "zap" -> Icons.Outlined.Bolt
    "heart" -> Icons.Outlined.FavoriteBorder
    "camera" -> Icons.Outlined.PhotoCamera
    "pen" -> Icons.Outlined.Edit
    "music" -> Icons.Outlined.MusicNote
    "code" -> Icons.Outlined.Code
    "gamepad" -> Icons.Outlined.SportsEsports
    "sparkles" -> Icons.Outlined.AutoAwesome
    "flame" -> Icons.Outlined.LocalFireDepartment
    "rocket" -> Icons.Outlined.RocketLaunch
    "shield" -> Icons.Outlined.Shield
    "verified" -> Icons.Outlined.Verified
    else -> Icons.Outlined.StarOutline
}

/** Each badge's own colour (by its icon), so badges read at a glance. */
fun badgeColor(name: String): androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(when (name) {
    "crown" -> 0xFFF5A623; "sprout" -> 0xFF34C759; "bot" -> 0xFF5E5CE6; "award" -> 0xFFFF9500
    "trophy" -> 0xFFFFB800; "zap" -> 0xFFFFCC00; "heart" -> 0xFFFF3B5C; "camera" -> 0xFF32ADE6
    "pen" -> 0xFFAF52DE; "music" -> 0xFFFF2D55; "code" -> 0xFF0A84FF; "gamepad" -> 0xFF30B0C7
    "sparkles" -> 0xFFBF5AF2; "flame" -> 0xFFFF6B1A; "rocket" -> 0xFFFF453A; "shield" -> 0xFF64D2FF
    "verified" -> 0xFF0A84FF; else -> 0xFF8E8E93
})
