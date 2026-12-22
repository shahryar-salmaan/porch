package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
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

/**
 * The most special badge first: next to a name only that one shows (the profile shows them all),
 * so a badge stays something to notice instead of a row of little icons on every post.
 */
private val BadgeRank = listOf("founder", "porch_staff", "legend", "creator", "bug_hunter", "bot_developer")
fun topBadges(badges: List<BadgeInfo>): List<BadgeInfo> = badges.sortedBy { b ->
    when (val i = BadgeRank.indexOf(b.key)) { -1 -> if (b.key == "early_supporter") 100 else 50; else -> i }
}

/** The one badge after a name. */
@Composable
fun BadgeIcons(profileId: String?, size: Int = 16) {
    if (profileId.isNullOrBlank()) return
    LaunchedEffect(profileId) { BadgeCache.want(profileId) }
    val all by BadgeCache.badges.collectAsState()
    val best = topBadges(all[profileId].orEmpty()).firstOrNull() ?: return
    BadgeMedal(best.icon, size.dp, Modifier.padding(start = 4.dp), label = best.name)
}

/** A badge's metal: light at the top, deep at the bottom, and the symbol's colour. */
class BadgeTone(top: Long, bottom: Long, glyph: Long = 0xFFFFFFFF) {
    val top = Color(top); val bottom = Color(bottom); val glyph = Color(glyph)
}

/** Only metals and Porch's orange, so badges sit well together and beside the blue tick; the metal says how rare it is. */
fun badgeTone(icon: String): BadgeTone = when (icon) {
    "trophy" -> BadgeTone(0xFF45413A, 0xFF14120F, 0xFFF0CB6B)                                   // black and gold: the rarest
    "crown" -> BadgeTone(0xFFF7DC8B, 0xFFC08A2B, 0xFF4A3208)                                    // gold
    "shield" -> BadgeTone(0xFFF08A55, 0xFFC04A1C)                                               // Porch orange: the team
    "sparkles", "pen", "heart", "music", "camera" -> BadgeTone(0xFFF1F3F7, 0xFFA4ACBA, 0xFF343A46) // silver
    "zap", "award", "flame", "rocket" -> BadgeTone(0xFFD9A67F, 0xFF8A5433)                      // bronze
    else -> BadgeTone(0xFF7B8290, 0xFF424854)                                                   // graphite
}

/** A six-sided medal with soft corners (the website draws the same one). */
private val MedalShape = GenericShape { size, _ ->
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val pts = List(6) { i ->
        val a = Math.toRadians(-90.0 + 60 * i)
        Offset(c.x + (r * kotlin.math.cos(a)).toFloat(), c.y + (r * kotlin.math.sin(a)).toFloat())
    }
    for (i in 0..5) {
        val p = pts[i]; val before = pts[(i + 5) % 6]; val after = pts[(i + 1) % 6]
        val from = p + (before - p) * 0.28f; val to = p + (after - p) * 0.28f
        if (i == 0) moveTo(from.x, from.y) else lineTo(from.x, from.y)
        quadraticTo(p.x, p.y, to.x, to.y)
    }
    close()
}

/** One badge as a medal. [locked]: not earned yet, a quiet grey one with a padlock. */
@Composable
fun BadgeMedal(icon: String, size: Dp, modifier: Modifier = Modifier, label: String? = null, locked: Boolean = false) {
    val tone = badgeTone(icon)
    val grey = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        modifier.size(size).clip(MedalShape)
            .background(if (locked) Brush.verticalGradient(listOf(grey, grey)) else Brush.linearGradient(listOf(tone.top, tone.bottom)))
            .then(if (locked) Modifier else Modifier.border(size * 0.05f,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.05f))), MedalShape)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (locked) Icons.Filled.Lock else badgeIcon(icon), label, Modifier.size(size * if (locked) 0.42f else 0.6f),
            tint = if (locked) MaterialTheme.colorScheme.onSurfaceVariant else tone.glyph)
    }
}

/** The website's crown (Lucide), which Android's own icons don't have. */
private val Crown: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    val ink = androidx.compose.ui.graphics.SolidColor(Color.Black)
    androidx.compose.ui.graphics.vector.ImageVector.Builder("Crown", 24.dp, 24.dp, 24f, 24f)
        .addPath(androidx.compose.ui.graphics.vector.addPathNodes("M11.562 3.266a.5.5 0 0 1 .876 0L15.39 8.87a1 1 0 0 0 1.516.294L21.183 5.5a.5.5 0 0 1 .798.519l-2.834 10.246a1 1 0 0 1-.956.734H5.81a1 1 0 0 1-.957-.734L2.02 6.02a.5.5 0 0 1 .798-.519l4.276 3.664a1 1 0 0 0 1.516-.294z"), fill = ink)
        .addPath(androidx.compose.ui.graphics.vector.addPathNodes("M5 21h14"), stroke = ink, strokeLineWidth = 2.4f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
        .build()
}

/** The same icon names the website uses for badges; solid, so they stay clear when small. */
fun badgeIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector = when (name) {
    "crown" -> Crown
    "sprout" -> Icons.Filled.Spa
    "bot" -> Icons.Filled.SmartToy
    "award" -> Icons.Filled.MilitaryTech
    "trophy" -> Icons.Filled.EmojiEvents
    "zap" -> Icons.Filled.Bolt
    "heart" -> Icons.Filled.Favorite
    "camera" -> Icons.Filled.PhotoCamera
    "pen" -> Icons.Filled.Edit
    "music" -> Icons.Filled.MusicNote
    "code" -> Icons.Filled.Code
    "gamepad" -> Icons.Filled.SportsEsports
    "sparkles" -> Icons.Filled.AutoAwesome
    "flame" -> Icons.Filled.LocalFireDepartment
    "rocket" -> Icons.Filled.RocketLaunch
    "shield" -> Icons.Filled.Shield
    "verified" -> Icons.Filled.Verified
    else -> Icons.Filled.Star
}
