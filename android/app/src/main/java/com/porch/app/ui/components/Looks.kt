package com.porch.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.R
import com.porch.app.data.ProfileLook
import com.porch.app.data.Repo
import com.porch.app.data.ShopItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What people wear from the coin shop (update 109): a picture frame, a name font and colour, a profile theme and a cover effect.
 * Pictures and names on screen ask for theirs; the asks are gathered for a moment, loaded together and
 * remembered for ten minutes. The website does the same (src/lib/looks.js).
 */
object Looks {
    private const val FRESH = 10 * 60 * 1000L
    val worn = MutableStateFlow<Map<String, ProfileLook>>(emptyMap())
    val items = MutableStateFlow<Map<String, ShopItem>>(emptyMap())
    private val asked = HashMap<String, Long>()
    private val wanted = LinkedHashSet<String>()
    private var itemsAt = 0L
    private var loading = false
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private fun now() = System.nanoTime() / 1_000_000

    fun want(id: String) = synchronized(this) {
        val last = asked[id]
        if (id.isBlank() || (last != null && now() - last < FRESH)) return@synchronized
        asked[id] = now(); wanted += id
        if (!loading) { loading = true; scope.launch { load() } }
    }

    /** The shop's list (names and colours); also when a chat has a theme from the shop. */
    fun wantItems() {
        synchronized(this) { if (itemsAt != 0L && now() - itemsAt < FRESH) return; itemsAt = now() }
        scope.launch { runCatching { Repo.shopItems() }.onSuccess { l -> items.value = l.associateBy { it.id } } }
    }

    /** After buying or changing what you wear: shows at once, everywhere. */
    fun set(id: String, look: ProfileLook) { synchronized(this) { asked[id] = now() }; worn.update { it + (id to look) } }
    fun learn(list: List<ShopItem>) { items.update { it + list.associateBy { i -> i.id } } }

    private suspend fun load() {
        delay(120)
        val ids = synchronized(this) { wanted.toList().also { wanted.clear() } }
        runCatching { ids.chunked(100).flatMap { Repo.looks(it) } }.onSuccess { rows ->
            if (rows.any { it.wears.isNotEmpty() }) wantItems()
            val found = rows.associateBy { it.profileId }
            worn.update { old -> old - ids.toSet() + found }
        }
        synchronized(this) { if (wanted.isNotEmpty()) scope.launch { load() } else loading = false }
    }
}

/** What this person wears, by kind; empty when nothing. */
@Composable
fun wornBy(id: String?): Map<String, ShopItem> {
    if (id.isNullOrBlank()) return emptyMap()
    LaunchedEffect(id) { Looks.want(id) }
    val worn = Looks.worn.collectAsState()
    val items = Looks.items.collectAsState()
    // Only the pictures and names of the person whose look changed are drawn again.
    val look by remember(id) { derivedStateOf { worn.value[id]?.wears.orEmpty().mapNotNull { (k, v) -> items.value[v]?.let { k to it } }.toMap() } }
    return look
}

private val dark: Boolean @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** The phone's "remove animations" setting. */
@Composable
private fun still(): Boolean {
    val ctx = LocalContext.current
    return remember(ctx) { runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
}

/** Goes from 0 to 1 again and again, for things that move by themselves; stays 0 where people asked for less movement. */
@Composable
private fun turning(ms: Int, on: Boolean): State<Float> {
    if (!on || still()) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "look").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Restart), label = "look")
}

/** Name fonts from the shop. Letters a font doesn't have (Bangla, for one) keep the usual font by themselves. [scale]: so all look equally big. */
class NameFont(val family: FontFamily, val scale: Float)
private val fonts = mapOf(
    "pacifico" to NameFont(FontFamily(Font(R.font.name_pacifico)), 0.94f), "caveat" to NameFont(FontFamily(Font(R.font.name_caveat)), 1.22f),
    "playfair" to NameFont(FontFamily(Font(R.font.name_playfair)), 1f), "orbitron" to NameFont(FontFamily(Font(R.font.name_orbitron)), 0.9f),
    "fredoka" to NameFont(FontFamily(Font(R.font.name_fredoka)), 1.04f), "pirata" to NameFont(FontFamily(Font(R.font.name_pirata)), 1.12f),
)

/**
 * [style] in the font and colour from [look]. The line stays as tall as before. [moving]: let a shimmering colour
 * move (only on profiles and in the shop, not on every post).
 */
@Composable
fun nameStyle(style: TextStyle, look: Map<String, ShopItem>, moving: Boolean = false): TextStyle {
    var out = style
    look["font"]?.let { fonts[it.style] }?.let { f ->
        out = out.copy(fontFamily = f.family, fontWeight = FontWeight.Normal, letterSpacing = 0.sp, fontSize = style.fontSize * f.scale,
            platformStyle = PlatformTextStyle(includeFontPadding = false))
    }
    val color = look["name"] ?: return out
    val half = (color.shades.size + 1) / 2
    val c = if (dark) color.shades.drop(half) else color.shades.take(half)
    if (c.isEmpty()) return out
    if (c.size == 1) return out.copy(color = c[0])
    val shift by turning(4000, moving && color.style == "shine")
    return out.copy(brush = GradientAcross(c + c[0], shift))
}

/** Colours from the start of the text to its end and round again, moved along by [shift] (0..1). */
private data class GradientAcross(val colors: List<Color>, val shift: Float) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val w = size.width.coerceAtLeast(1f)
        return LinearGradientShader(Offset(-shift * w, 0f), Offset(w - shift * w, 0f), colors, tileMode = TileMode.Repeated)
    }
}

/** Someone's name on their own profile (and in the shop), with everything they wear. */
@Composable
fun BigName(name: String, style: TextStyle, look: Map<String, ShopItem>, modifier: Modifier = Modifier) =
    Text(name, style = nameStyle(style, look, moving = true), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier)

/** A profile theme: a wash of its two colours behind the top of a profile. */
@Composable
fun profileWash(item: ShopItem?): Modifier {
    val c = item?.shades?.takeIf { it.size >= 2 } ?: return Modifier
    val bg = MaterialTheme.colorScheme.background
    return Modifier.background(Brush.verticalGradient(0f to c[0].copy(alpha = 0.46f).compositeOver(bg), 0.62f to c[1].copy(alpha = 0.26f).compositeOver(bg), 1f to bg))
}

/** A frame around a picture, moving when it is big enough to enjoy. */
@Composable
fun frameModifier(item: ShopItem, size: Dp): Modifier {
    val moves = size >= 40.dp && (item.style.endsWith("-spin") || item.style == "glow" || item.style == "stars")
    val at = turning(if (item.style.endsWith("-spin")) 9000 else 4400, moves)
    return Modifier.drawBehind { drawFrame(item, at.value) }   // read while drawing, so nothing is built again
}

private fun star(mid: Offset, r: Float) = Path().apply {
    moveTo(mid.x, mid.y - r); quadraticTo(mid.x, mid.y, mid.x + r, mid.y); quadraticTo(mid.x, mid.y, mid.x, mid.y + r)
    quadraticTo(mid.x, mid.y, mid.x - r, mid.y); quadraticTo(mid.x, mid.y, mid.x, mid.y - r); close()
}
/** 1 at the start, 0 halfway, 1 at the end. */
private fun wave(t: Float) = (1 + cos(t * 2 * PI).toFloat()) / 2

/** A frame, drawn inside the picture's own square: the picture keeps the middle 80%. The same shapes as the website (ShopFrame.jsx). */
fun DrawScope.drawFrame(item: ShopItem, at: Float = 0f) {
    val u = size.minDimension / 100f
    val c = item.shades
    if (c.isEmpty()) return
    val mid = Offset(size.width / 2, size.height / 2)
    val across = Brush.linearGradient(if (c.size > 1) c else c + c, Offset.Zero, Offset(size.width, size.height))
    fun around(n: Int, far: Float, draw: (Int, Offset) -> Unit) = repeat(n) { i ->
        val a = i * 2 * PI / n - PI / 2
        draw(i, mid + Offset((cos(a) * far * u).toFloat(), (sin(a) * far * u).toFloat()))
    }
    val spin = item.style.endsWith("-spin")
    rotate(if (spin) at * 360f else 0f, mid) {
        when (item.style.removeSuffix("-spin")) {
            "beads" -> around(24, 46f) { i, p -> drawCircle(c[i % c.size], (if (i % 2 == 1) 2.4f else 3.8f) * u, p) }
            "petals" -> around(16, 42.5f) { i, p -> drawCircle(c[i % c.size], 7.4f * u, p) }
            "stitch" -> {
                val step = (2 * PI * 46 / 24).toFloat() * u
                drawCircle(c[0], 46 * u, mid, style = Stroke(8 * u))
                drawCircle(c.getOrElse(1) { Color.White }, 46 * u, mid, style = Stroke(2.6f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(step * 0.6f, step * 0.4f))))
                drawCircle(c.getOrElse(2) { c[0] }, 41.4f * u, mid, style = Stroke(2 * u))
            }
            "stars" -> {
                drawCircle(across, 43 * u, mid, style = Stroke(3 * u))
                around(10, 43.5f) { i, p -> val w = wave(at * 2 + i * 0.37f); drawPath(star(p, (if (i % 2 == 1) 6f else 9.5f) * u * (0.5f + 0.5f * w)), c[i % c.size], alpha = 0.25f + 0.75f * w) }
            }
            "glow" -> {
                drawCircle(across, 45.5f * u, mid, alpha = 0.15f + 0.7f * wave(at), style = Stroke(9 * u))
                drawCircle(across, 43 * u, mid, style = Stroke(4 * u))
            }
            else -> drawCircle(across, 46.5f * u, mid, style = Stroke(7 * u))
        }
    }
}

/** A cover effect (rain, glow bugs, petals or stars) over a profile's cover. The same places and times as the website (ShopEffect.jsx). */
@Composable
fun CoverEffect(item: ShopItem, modifier: Modifier = Modifier) {
    val at = turning(60_000, true)   // a minute; each drop has its own time within it
    Box(modifier.clipToBounds().drawBehind { drawEffect(item, at.value * 60f) })
}

internal fun DrawScope.drawEffect(item: ShopItem, seconds: Float) {
    val c = item.shades
    if (c.isEmpty()) return
    val n = when (item.style) { "rain" -> 26; "bugs", "petals" -> 14; "stars" -> 20; else -> 0 }
    // How far drop [i] is, 0..1. Its time is rounded so a whole number of turns fits the minute: no jump at the end.
    fun part(i: Int, takes: Float): Float { val turns = (60f / takes).roundToInt().coerceAtLeast(1); return ((seconds / 60f) * turns + ((i * 29) % 40) / 10f / takes) % 1f }
    repeat(n) { i ->
        val x = (i * 75.488f + 7) % 100 / 100 * size.width
        val y = (i * 56.984f + 13) % 100 / 100 * size.height
        val s = 0.6f + ((i * 7) % 10) / 14f
        val color = c[i % c.size]
        when (item.style) {
            "rain" -> {
                val top = -30.dp.toPx() + part(i, 1.5f / s) * (size.height + 60.dp.toPx())
                val left = x - part(i, 1.5f / s) * 24.dp.toPx()
                drawLine(color, Offset(left, top), Offset(left - 3.5.dp.toPx() * s, top + 26.dp.toPx() * s), 1.5.dp.toPx(), StrokeCap.Round, alpha = 0.55f)
            }
            "petals" -> {
                val p = part(i, 6f / s)
                val mid = Offset(x + sin(p * 2 * PI).toFloat() * 22.dp.toPx(), -20.dp.toPx() + p * (size.height + 40.dp.toPx()))
                rotate(p * 320f, mid) { drawOval(color, mid - Offset(6.5.dp.toPx() * s, 4.dp.toPx() * s), Size(13.dp.toPx() * s, 8.dp.toPx() * s)) }
            }
            "bugs" -> {
                val w = 1 - wave(part(i, 9f / s))
                val mid = Offset(x + 26.dp.toPx() * w, y - 18.dp.toPx() * w)
                val a = 0.15f + 0.85f * (1 - abs(2 * w - 1))
                drawCircle(color, 8.dp.toPx() * s, mid, alpha = a * 0.25f); drawCircle(color, 3.5.dp.toPx() * s, mid, alpha = a)
            }
            "stars" -> drawPath(star(Offset(x, y), 6.5.dp.toPx() * s), color, alpha = 0.1f + 0.85f * wave(part(i, 3f / s)))
        }
    }
}
