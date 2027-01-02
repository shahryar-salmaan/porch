package com.porch.app.ui.components

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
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
    // Only one batch runs at a time. Local changes revoke that batch's right to replace the look.
    private val inFlight = HashSet<String>()
    private val askedItems = HashMap<String, Long>()
    private var loading = false
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private fun now() = System.nanoTime() / 1_000_000

    fun want(id: String) = synchronized(this) {
        val last = asked[id]
        if (id.isBlank() || (last != null && now() - last < FRESH)) return@synchronized
        asked[id] = now(); wanted += id
        if (!loading) { loading = true; scope.launch { load() } }
    }

    /** Only the things from the shop that somebody on screen wears (or a chat's theme), once each: the whole shop is big. */
    fun wantItems(ids: Collection<String>) {
        val new = synchronized(this) { ids.filter { id -> id !in items.value && askedItems[id].let { it == null || now() - it > FRESH } }.distinct().onEach { askedItems[it] = now() } }
        if (new.isEmpty()) return
        scope.launch { runCatching { new.chunked(60).flatMap { Repo.shopItems(it) } }.onSuccess(::learn)
            .onFailure { synchronized(this@Looks) { askedItems -= new.toSet() } } }
    }

    /** After buying or changing what you wear: shows at once, everywhere. */
    fun set(id: String, look: ProfileLook) = synchronized(this) {
        asked[id] = now()
        wanted.remove(id)
        inFlight.remove(id)
        worn.update { it + (id to if (look.company == null) look.copy(company = it[id]?.company) else look) }   // the company is not from the shop
    }
    /** Something about this person changed on the server: ask for it again now. */
    fun refresh(id: String) { synchronized(this) { asked.remove(id) }; want(id) }
    fun learn(list: List<ShopItem>) { items.update { it + list.associateBy { i -> i.id } } }

    private suspend fun load() {
        delay(120)
        val ids = synchronized(this) { wanted.toList().also { wanted.clear(); inFlight.addAll(it) } }
        runCatching { ids.chunked(100).flatMap { Repo.looks(it) } }.onSuccess { rows ->
            val found = synchronized(this) {
                val current = rows.filter { it.profileId in inFlight }.associateBy { it.profileId }
                worn.update { old -> old - inFlight + current }
                current
            }
            wantItems(found.values.flatMap { it.wears.values })
        }
        synchronized(this) {
            inFlight.clear()
            if (wanted.isNotEmpty()) scope.launch { load() } else loading = false
        }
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
) + mapOf(   // these files are already made to look equally big; Galada and Atma have Bangla letters too
    "pixelify" to R.font.name_pixelify, "cherrybomb" to R.font.name_cherrybomb, "chicle" to R.font.name_chicle, "museo" to R.font.name_museo, "grenze" to R.font.name_grenze, "newrocker" to R.font.name_newrocker,
    "bangers" to R.font.name_bangers, "rubikglitch" to R.font.name_rubikglitch, "monoton" to R.font.name_monoton, "pressstart" to R.font.name_pressstart, "galada" to R.font.name_galada, "atma" to R.font.name_atma,
).mapValues { NameFont(FontFamily(Font(it.value)), 1f) }
/** One of the fonts by its name, for words on a story. */
internal fun fontNamed(id: String): NameFont? = fonts[id]

/**
 * [style] in the font and colour from [look]. The line stays as tall as before. [moving]: let a shimmering colour
 * move (only on profiles and in the shop). Styled names show on profiles and in chats, never in the feed or comments.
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
    val base = Modifier.background(Brush.verticalGradient(0f to c[0].copy(alpha = 0.46f).compositeOver(bg), 0.62f to c[1].copy(alpha = 0.26f).compositeOver(bg), 1f to bg))
    if (item?.style != "aura" || still() || com.porch.app.data.SlowPhone.yes) return base
    val phase = turning(12_000, true)
    val light = remember(c[1]) { Brush.radialGradient(listOf(c[1].copy(alpha = .30f), c[1].copy(alpha = 0f)),
        center = Offset.Zero, radius = 1f) }
    return base.drawBehind {
        // Transform a unit circle so the brush stays cached as the light crosses the profile.
        if (size.width > 0f && size.height > 0f) clipRect {
            translate(size.width * wave(phase.value), size.height * .42f) {
                scale(size.width * .52f, size.height * .58f, Offset.Zero) {
                    drawCircle(light, radius = 1f, center = Offset.Zero)
                }
            }
        }
    }
}

/** Grey words are hard to read on a profile theme's colours: there they are a softer white (or black) instead. */
@Composable
fun OnWash(item: ShopItem?, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    MaterialTheme(if (item == null) c else c.copy(onSurfaceVariant = c.onSurface.copy(alpha = 0.76f)), content = content)
}

/** A frame drawn over a picture, moving when it is big enough to enjoy. */
@Composable
fun frameModifier(item: ShopItem, size: Dp): Modifier {
    val art = remember(item) { frameArt(item) }
    val moving = size >= (if (com.porch.app.data.SlowPhone.yes) 60.dp else 40.dp) && art.any { it.moves != null } && !still()
    val at = turning(FRAME_MS, moving)
    return Modifier.drawWithContent { drawContent(); drawFrame(art, if (moving) at.value else null) }   // read while drawing, so nothing is built again
}

/** Everything in a frame repeats within this time, a whole number of times each, so there is no jump at the end. */
private const val FRAME_MS = 28_000
private val rounds = mapOf("spin" to 2, "back" to 3, "twinkle" to 12, "glow" to 6, "sway" to 8, "bob" to 9, "flap" to 24, "throb" to 20, "shake" to 10)

/** One layer, ready to draw on a 100 x 100 square. */
class FrameLayer(val path: Path, val fill: Brush?, val line: Brush?, val stroke: Stroke, val alpha: Float, val moves: String?, val phase: Float, pivot: List<Float>? = null, val group: Int = 0) {
    val mid = path.getBounds().center
    val pin = if (pivot != null && pivot.size >= 2) Offset(pivot[0], pivot[1]) else mid
    val lean = pivot?.getOrNull(2) ?: 0f
}

private val square = Offset(100f, 100f)
private fun paint(v: kotlinx.serialization.json.JsonElement?): Brush? {
    val c = when (v) {
        is kotlinx.serialization.json.JsonArray -> v.map { (it as kotlinx.serialization.json.JsonPrimitive).content }
        is kotlinx.serialization.json.JsonPrimitive -> listOf(v.content)
        else -> return null
    }.mapNotNull { h -> h.removePrefix("#").toLongOrNull(16)?.let { Color(0xFF000000 or it) } }
    return if (c.isEmpty()) null else if (c.size == 1) SolidColor(c[0]) else Brush.linearGradient(c, Offset.Zero, square)
}

/** The frame's drawing from the shop, or (Starlight, and frames without one) made from its style and colours. */
fun frameArt(item: ShopItem): List<FrameLayer> {
    item.art?.let { list ->
        return list.mapNotNull { l ->
            val path = runCatching { PathParser().parsePathString(l.d).toPath() }.getOrNull() ?: return@mapNotNull null
            FrameLayer(path, paint(l.f), paint(l.s), Stroke(l.w, cap = if (l.c == 0) StrokeCap.Butt else StrokeCap.Round, join = StrokeJoin.Round), l.o, l.m, l.p, l.q, l.g)
        }
    }
    val c = item.shades.ifEmpty { return emptyList() }
    val across = if (c.size > 1) Brush.linearGradient(c, Offset.Zero, square) else SolidColor(c[0])
    fun ring(r: Float, w: Float) = FrameLayer(Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(50f, 50f), r)) }, null, across, Stroke(w), 1f, null, 0f)
    if (item.style != "stars") return listOf(ring(46.5f, 7f))
    return listOf(ring(43f, 3f)) + List(10) { i ->
        val a = i * 2 * PI / 10 - PI / 2
        val p = Offset(50f + (cos(a) * 43.5).toFloat(), 50f + (sin(a) * 43.5).toFloat())
        FrameLayer(star(p, if (i % 2 == 1) 6f else 9.5f), SolidColor(c[i % c.size]), null, Stroke(0f), 1f, "twinkle", (i * 37 % 24) / 24f)
    }
}

/** Draws [art] over the whole box, and past its edges where a hat or an ear sticks out; [at] goes from 0 to 1, null: nothing moves. The website draws the same (ShopFrame.jsx). */
fun DrawScope.drawFrame(art: List<FrameLayer>, at: Float? = null) = scale(size.minDimension / 100f, Offset.Zero) {
    for (l in art) {
        val t = ((at ?: 0f) * (rounds[l.moves] ?: 0) + l.phase) % 1f
        val w = wave(t)
        fun DrawScope.put(alpha: Float) {
            l.fill?.let { drawPath(l.path, it, alpha) }
            l.line?.let { drawPath(l.path, it, alpha, l.stroke) }
        }
        when (if (at == null) null else l.moves) {
            "sway" -> rotate(5f * sin(t * 2 * PI).toFloat(), l.pin) { put(l.alpha) }
            "bob" -> translate(0f, -1.6f * sin(t * 2 * PI).toFloat()) { put(l.alpha) }
            "flap" -> rotate(l.lean, l.pin) { scale(0.5f + 0.5f * w, 1f, l.pin) { rotate(-l.lean, l.pin) { put(l.alpha) } } }
            "spin" -> rotate(t * 360f, Offset(50f, 50f)) { put(l.alpha) }
            "back" -> rotate(-t * 360f, Offset(50f, 50f)) { put(l.alpha) }
            "twinkle" -> scale(0.5f + 0.5f * w, l.mid) { put(l.alpha * (0.25f + 0.75f * w)) }
            "glow" -> put(l.alpha * (0.45f + 0.55f * w))
            "throb" -> scale(throb(t), l.pin) { put(l.alpha) }
            "shake" -> rotate(shake(t), l.pin) { put(l.alpha) }
            else -> put(l.alpha)
        }
    }
}

private fun star(mid: Offset, r: Float) = Path().apply {
    moveTo(mid.x, mid.y - r); quadraticTo(mid.x, mid.y, mid.x + r, mid.y); quadraticTo(mid.x, mid.y, mid.x, mid.y + r)
    quadraticTo(mid.x, mid.y, mid.x - r, mid.y); quadraticTo(mid.x, mid.y, mid.x, mid.y - r); close()
}
/** How bright a flash is, [q] of its time gone: on, a quick dip, on again, then fading. The same steps as fx-flash on the website. */
private fun flicker(q: Float) = when { q < 0.1f -> q / 0.1f; q < 0.25f -> 1 - (q - 0.1f) / 0.15f * 0.7f; q < 0.4f -> 0.3f + (q - 0.25f) / 0.15f * 0.7f; else -> 1 - (q - 0.4f) / 0.6f }
/** Two quick beats like a heart's, then rest. The same steps as shop-throb on the website. */
internal fun throb(t: Float): Float = steps(t, 0f to 1f, .1f to 1.16f, .22f to 1f, .32f to 1.1f, .46f to 1f, 1f to 1f)
/** A short angry shake, then rest. The same steps as shop-shake on the website. */
internal fun shake(t: Float): Float = steps(t, 0f to 0f, .05f to -11f, .11f to 10f, .17f to -8f, .23f to 6f, .29f to -3f, .35f to 0f, 1f to 0f)
private fun steps(t: Float, vararg at: Pair<Float, Float>): Float {
    val i = at.indexOfLast { it.first <= t }.coerceIn(0, at.size - 2); val (a, x) = at[i]; val (b, y) = at[i + 1]
    return x + (y - x) * ((t - a) / (b - a)).coerceIn(0f, 1f)
}
/** 1 at the start, 0 halfway, 1 at the end. */
private fun wave(t: Float) = (1 + cos(t * 2 * PI).toFloat()) / 2

/**
 * A cover effect (rain, glow bugs, petals or stars). The same places and times as the website (ShopEffect.jsx).
 * [fall]: put in the cover, it goes on below it for this far, behind the picture, name and bio, and fades out.
 */
@Composable
fun CoverEffect(item: ShopItem, modifier: Modifier = Modifier, fall: Dp? = null) {
    if (item.style == "steed") { Steed(item, modifier, fall); return }
    val at = turning(60_000, true)   // a minute; each drop has its own time within it
    val art = remember(item) { if (item.art == null) emptyList() else frameArt(item).groupBy { it.group }.toSortedMap().values.toList() }
    val room = if (fall == null) modifier else modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(fall)
    Box(room.clipToBounds().drawBehind { drawEffect(item, at.value * 60f, fall != null, art) })
}

internal fun DrawScope.drawEffect(item: ShopItem, seconds: Float, fade: Boolean = false, art: List<List<FrameLayer>> = emptyList()) {
    val c = item.shades
    if (c.isEmpty()) return
    val n = when (item.style) { "rain" -> 26; "bugs", "petals", "drift", "rise" -> 14; "stars" -> 20; "fly" -> 5; "hover" -> 6; "glide" -> 4; "dash", "flash" -> 14; "drop" -> 18; else -> 0 } * if (fade) 2 else 1
    // A longer way down takes longer, so things fall as fast as on a small picture.
    val far = (size.height / 200.dp.toPx()).coerceAtLeast(1f)
    // Full over the cover, faint behind the words, gone at the end.
    fun seen(y: Float): Float { val p = y / size.height; return if (!fade || p < 0.35f) 1f else if (p < 0.45f) 1 - (p - 0.35f) / 0.1f * 0.65f else (0.35f * (1 - p) / 0.55f).coerceAtLeast(0f) }
    // How far drop [i] is, 0..1. Its time is rounded so a whole number of turns fits the minute: no jump at the end.
    fun part(i: Int, takes: Float): Float { val turns = (60f / takes).roundToInt().coerceAtLeast(1); return ((seconds / 60f) * turns + (if (fade) ((i * 29) % 40) / 40f else ((i * 29) % 40) / 10f / takes)) % 1f }
    repeat(n) { i ->
        val x = (i * 75.488f + 7) % 100 / 100 * size.width
        val y = (i * 56.984f + 13) % 100 / 100 * size.height
        val s = 0.6f + ((i * 7) % 10) / 14f
        val color = c[i % c.size]
        // A thing with its own drawing, around [mid], [turn]ed; [flat]: its wings are up or down.
        fun thing(mid: Offset, turn: Float, flat: Float = 1f, big: Float = 24f, show: Float = 1f) {
            val side = big.dp.toPx() * s
            val a = seen(mid.y) * show
            translate(mid.x - side / 2, mid.y - side / 2) { rotate(turn, Offset(side / 2, side / 2)) { scale(side / 100f, side / 100f * flat, Offset.Zero) {
                art[i % art.size].forEach { l -> l.fill?.let { drawPath(l.path, it, a * l.alpha) }; l.line?.let { drawPath(l.path, it, a * l.alpha, l.stroke) } }
            } } }
        }
        val across = 40.dp.toPx()
        if (art.isNotEmpty()) when (item.style) {
            "petals", "drift" -> { val p = part(i, 7f * far / s); val swing = sin(p * 2 * PI).toFloat()
                thing(Offset(x + swing * 22.dp.toPx(), -20.dp.toPx() + p * (size.height + 40.dp.toPx())), if (item.style == "petals") p * 320f else swing * 28f) }
            "rise" -> { val p = part(i, 7f * far / s); val swing = sin(p * 4 * PI).toFloat()
                thing(Offset(x + swing * 10.dp.toPx(), size.height + 20.dp.toPx() - p * (size.height + 40.dp.toPx())), swing * 12f, big = 20f) }
            "fly" -> { val p = part(i, 11f / s)
                thing(Offset(-across + p * (size.width + 2 * across), y * 0.6f + sin(p * 6 * PI).toFloat() * 12.dp.toPx()), -8f, 0.72f + 0.28f * wave(part(i, 0.5f)), 34f) }
            "hover" -> { val w = sin(part(i, 6f / s) * 2 * PI).toFloat()
                thing(Offset(x + w * 12.dp.toPx(), y * 0.7f + cos(part(i, 6f / s) * 2 * PI).toFloat() * 7.dp.toPx()), 12f + w * 9f, big = 38f) }
            // (121) straight across, without flapping
            "glide" -> { val p = part(i, 9f / s)
                thing(Offset(-across + p * (size.width + 2 * across), y * 0.65f + sin(p * 4 * PI).toFloat() * 5.dp.toPx()), 0f, big = 40f) }
            // a fast streak down to the left, then a rest
            "dash" -> { val q = part(i, 5.5f / s) / 0.3f
                if (q < 1f) { val go = q * (size.height * 0.6f + 90.dp.toPx())
                    thing(Offset(x + size.width * 0.3f + 20.dp.toPx() - go, y * 0.55f - 45.dp.toPx() + go), 0f, big = 58f, show = sin(q * PI).toFloat()) } }
            // pops up where it is, flickers and goes
            "flash" -> { val q = part(i, 4.2f / s) / 0.24f
                if (q < 1f) thing(Offset(x, y * 0.8f), 0f, big = 46f * (0.8f + 0.25f * minOf(q * 5, 1f)), show = flicker(q)) }
            "drop" -> { val p = part(i, 5f * far / s)
                thing(Offset(x, -20.dp.toPx() + p * (size.height + 40.dp.toPx())), 0f, big = 20f) }
        } else when (item.style) {
            "rain" -> {
                val top = -30.dp.toPx() + part(i, 1.5f * far / s) * (size.height + 60.dp.toPx())
                val left = x - part(i, 1.5f * far / s) * 24.dp.toPx()
                drawLine(color, Offset(left, top), Offset(left - 3.5.dp.toPx() * s, top + 26.dp.toPx() * s), 1.5.dp.toPx(), StrokeCap.Round, alpha = 0.55f * seen(top))
            }
            "petals" -> {
                val p = part(i, 6f * far / s)
                val mid = Offset(x + sin(p * 2 * PI).toFloat() * 22.dp.toPx(), -20.dp.toPx() + p * (size.height + 40.dp.toPx()))
                rotate(p * 320f, mid) { drawOval(color, mid - Offset(6.5.dp.toPx() * s, 4.dp.toPx() * s), Size(13.dp.toPx() * s, 8.dp.toPx() * s), alpha = seen(mid.y)) }
            }
            "bugs" -> {
                val w = 1 - wave(part(i, 9f / s))
                val mid = Offset(x + 26.dp.toPx() * w, y - 18.dp.toPx() * w)
                val a = (0.15f + 0.85f * (1 - abs(2 * w - 1))) * seen(mid.y)
                drawCircle(color, 8.dp.toPx() * s, mid, alpha = a * 0.25f); drawCircle(color, 3.5.dp.toPx() * s, mid, alpha = a)
            }
            "stars" -> drawPath(star(Offset(x, y), 6.5.dp.toPx() * s), color, alpha = (0.1f + 0.85f * wave(part(i, 3f / s))) * seen(y))
        }
    }
}

// Percent through a six-second cycle, opacity, translation in art units and rotation.
// Groups in migration 198 match Steed.css. Only interpolate during the active part.
private val steedTracks = listOf(
    floatArrayOf(0f, 0f, 28f, 0f, 0f,  12f, 1f, 0f, 0f, 0f,  56f, 0f, -9f, -8f, -8f),
    floatArrayOf(0f, 0f, 48f, 12f, -28f,  17f, 1f, 3f, 4f, -10f,  29f, 1f, 0f, 0f, 0f,  40f, 1f, 1f, 2f, -13f,  48f, 0f, -15f, 0f, 23f),
    floatArrayOf(0f, 0f, 38f, 11f, -15f,  12f, 1f, 7f, 6f, -10f,  27f, 1f, 0f, 0f, 0f,  39f, 1f, -1f, -3f, 6f,  48f, 0f, -17f, -16f, 22f),
    floatArrayOf(0f, 0f, 49f, 13f, -37f,  15f, 1f, 4f, 2f, -21f,  25f, 1f, 0f, 0f, 0f,  36f, 1f, -1f, -4f, 18f,  45f, 0f, -18f, -6f, 34f),
    floatArrayOf(0f, 0f, 31f, 9f, -14f,  14f, 1f, 3f, 5f, -8f,  28f, 1f, 0f, 0f, 0f,  39f, 1f, 0f, -4f, 5f,  50f, 0f, -43f, -8f, -32f),
    floatArrayOf(0f, 0f, 30f, 0f, -85f,  10f, 1f, 12f, 4f, -46f,  27f, 1f, 0f, 0f, 0f,  41f, 1f, -4f, -6f, 42f,  53f, 0f, -35f, -33f, 137f),
    floatArrayOf(33f, 0f, 48f, 16f, -69f,  44f, 1f, 14f, 5f, -28f,  52f, 1f, -9f, -3f, 8f,  63f, 0f, -68f, -31f, 62f),
    floatArrayOf(38f, 0f, 39f, 19f, 64f,  49f, 1f, 0f, 0f, 0f,  61f, 0f, -42f, -54f, -73f),
    floatArrayOf(4f, 0f, 29f, 6f, -12f,  24f, 1f, 0f, 0f, 0f,  51f, 0f, -24f, -19f, 24f),
    floatArrayOf(10f, 0f, 29f, 6f, -12f,  28f, 1f, 0f, 0f, 0f,  55f, 0f, -24f, -19f, 41f),
    floatArrayOf(16f, 0f, 29f, 6f, -12f,  32f, 1f, 0f, 0f, 0f,  59f, 0f, -24f, -19f, 58f)
)

/** On a profile the horse runs past for 6 seconds and then stays away for 12, so the name and bio can be read; in the
 *  shop's small pictures it comes again at once. Standing still (slow phones too) it is always there, so behind the
 *  words it is faint, like the other effects. As in Steed.css. */
@Composable
private fun Steed(item: ShopItem, modifier: Modifier, fall: Dp?) {
    val tall = fall != null
    val rests = still() || com.porch.app.data.SlowPhone.yes
    val turn = if (tall) 3 else 1
    val at = turning(6_000 * turn, !rests)
    val art = remember(item) { frameArt(item).groupBy { it.group }.toSortedMap().values.toList() }
    val room = if (fall == null) modifier else modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(fall)
    val fade = remember(rests) {
        if (rests) Brush.verticalGradient(0.3f to Color.Black, 0.42f to Color.Black.copy(alpha = 0.25f), 1f to Color.Transparent)
        else Brush.verticalGradient(0.86f to Color.Black, 1f to Color.Transparent)
    }
    Box(room.clipToBounds().graphicsLayer { compositingStrategy = if (tall) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawBehind {
        val time = if (rests) 27f else at.value * turn * 100f
        if (time >= 100f) return@drawBehind
        drawSteed(art, time, tall)
        if (tall) drawRect(fade, blendMode = BlendMode.DstIn)
    })
}

private fun DrawScope.drawSteed(art: List<List<FrameLayer>>, time: Float, tall: Boolean) {
    val side = size.minDimension
    val left = size.width - side
    val pin = Offset(75f, 55f)
    translate(left, 0f) {
        scale(side / 100f, Offset.Zero) {
            art.forEachIndexed { group, layers ->
                val keys = steedTracks.getOrNull(group) ?: return@forEachIndexed
                if (time < keys[0] || time >= keys[keys.size - 5]) return@forEachIndexed
                var i = 0
                while (time >= keys[i + 5]) i += 5
                val fraction = (time - keys[i]) / (keys[i + 5] - keys[i])
                fun value(j: Int) = keys[i + j] + fraction * (keys[i + j + 5] - keys[i + j])
                val opacity = value(1) * (if (tall) 0.86f else 1f)
                translate(value(2), value(3)) {
                    rotate(value(4), pin) {
                        for (layer in layers) {
                            val alpha = opacity * layer.alpha
                            layer.fill?.let { drawPath(layer.path, it, alpha) }
                            layer.line?.let { drawPath(layer.path, it, alpha, layer.stroke) }
                        }
                    }
                }
            }
        }
    }
}
