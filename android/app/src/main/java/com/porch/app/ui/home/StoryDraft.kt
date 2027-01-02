package com.porch.app.ui.home

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.porch.app.ui.components.Cut
import com.porch.app.ui.components.PickedVideo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The small signs people put on a story: a friend, a place, the time. */
internal enum class Pill { Mention, Place, Time }

/** How words look on a story besides their colour. */
internal enum class Effect(val label: String) { Soft("Soft"), Plain("Plain"), Shadow("Shadow"), Outline("Outline"), Neon("Neon") }

/** Something put on a story: words, a sticker or a sign. Where it sits is a share of the picture's size. */
internal class StoryPiece(val id: Int, text: String = "", val sticker: String? = null, color: Color = Color.White, label: Boolean = false, val pill: Pill? = null, val post: com.porch.app.data.FeedPost? = null) {
    var text by mutableStateOf(text)
    var color by mutableStateOf(color)
    /** What is behind the words: 0 nothing, 1 a solid label, 2 a see-through one. For a sign: which of its three looks. */
    var plate by mutableIntStateOf(if (label) 1 else 0)
    var font by mutableIntStateOf(0)
    var size by mutableFloatStateOf(1f)
    /** -1 left, 0 middle, 1 right. */
    var side by mutableIntStateOf(0)
    var effect by mutableStateOf(Effect.Soft)
    var x by mutableFloatStateOf(0.5f)
    var y by mutableFloatStateOf(0.4f)
    var scale by mutableFloatStateOf(1f)
    var turn by mutableFloatStateOf(0f)
    /** Its own size on the screen, before [scale]. */
    var box = IntSize.Zero
    /** Which of a post's photos its card shows. */
    var photo by mutableIntStateOf(0)
    val isWords get() = sticker == null && pill == null && post == null
}

/** What fills the space around the photo. */
internal sealed interface Ground {
    /** The photo's own colours, or a soft blurred copy of it. */
    data object FromPhoto : Ground
    data object Blur : Ground
    data class Paint(val colors: List<Color>) : Ground
}

internal val GROUNDS = listOf(
    listOf(0xFFFFB347, 0xFFFF5E62), listOf(0xFFF857A6, 0xFF7B4DFF), listOf(0xFF36D1DC, 0xFF3A66DB), listOf(0xFF2AF598, 0xFF009EFD), listOf(0xFFFAD961, 0xFFF76B1C),
    listOf(0xFF654EA3, 0xFF0F0C29), listOf(0xFFFFDEE9, 0xFFB5FFFC), listOf(0xFFFFFFFF, 0xFFFFFFFF), listOf(0xFF000000, 0xFF000000), listOf(0xFFD9692B, 0xFFD9692B),
    listOf(0xFF2E9E5B, 0xFF2E9E5B), listOf(0xFF335577, 0xFF335577), listOf(0xFFC2417C, 0xFFC2417C),
).map { pair -> Ground.Paint(pair.map { Color(it) }) }

internal fun paintOf(colors: List<Color>): Brush = Brush.verticalGradient(if (colors.size > 1) colors else colors + colors)

internal enum class Pen(val label: String) { Pen("Pen"), Marker("Marker"), Neon("Neon"), Eraser("Eraser") }

/** One line drawn with the finger: points and thickness are shares of the picture's size, so it fits any size. */
internal class Ink(val pen: Pen, val color: Color, val width: Float) { val points = mutableStateListOf<Offset>() }

/** The story you are making. */
@Stable
internal class StoryDraft(startPhoto: Uri? = null, startPieces: List<StoryPiece> = emptyList()) {
    var media by mutableStateOf(startPhoto)
    /** A moving picture (GIF) goes up as it is, so it keeps moving: nothing can be put on it. */
    var moving by mutableStateOf(false)
    var film by mutableStateOf<PickedVideo?>(null)
    var isFilm by mutableStateOf(false)
    var cut by mutableStateOf<Cut?>(null)    
    /** While cutting: the moment under the finger, and the moment that plays. */
    var peek by androidx.compose.runtime.mutableStateOf<Long?>(null)
    var playedAt by androidx.compose.runtime.mutableLongStateOf(0L)
    val pieces = mutableStateListOf<StoryPiece>().apply { addAll(startPieces) }
    val inks = mutableStateListOf<Ink>()
    var ground by mutableStateOf<Ground>(Ground.FromPhoto)
    var own by mutableStateOf(listOf(Color(0xFF2B2B2B), Color(0xFF111111)))
    var caption by mutableStateOf("")
    var zoom by mutableFloatStateOf(1f)
    var turn by mutableFloatStateOf(0f)
    /** How far the photo was moved, as a share of the picture's size. */
    var at by mutableStateOf(Offset.Zero)
    private var last = startPieces.size

    fun add(p: (Int) -> StoryPiece): StoryPiece = p(++last).also { n ->
        // a few in a row don't lie exactly on top of each other
        n.y = 0.35f + (pieces.size % 5) * 0.07f
        pieces += n
    }
    fun open(uri: Uri, gif: Boolean, video: Boolean) {
        media = uri; moving = gif; isFilm = video; if (video) song = null; film = null; cut = null; shape = IntSize.Zero; place()
        if (gif) { pieces.clear(); inks.clear() }
        ground = Ground.FromPhoto
    }
    fun place(zoom: Float = 1f, turn: Float = 0f, at: Offset = Offset.Zero) { this.zoom = zoom; this.turn = turn; this.at = at }
    val placed get() = zoom != 1f || turn != 0f || at != Offset.Zero
    /** The photo's own size, once it is loaded. */
    var shape by mutableStateOf(IntSize.Zero)
    /** How much it must grow to fill the whole story. */
    val fill get() = film?.let { fillZoom(it.w, it.h) } ?: fillZoom(shape.width, shape.height)
    /** The post on it, unless its card was thrown away: then the story has nothing to do with it any more. */
    val postId: Long? get() = pieces.firstNotNullOfOrNull { it.post?.id }
    /** The photo of the post on it, for the colours around when the story has no photo of its own. */
    val postPhoto: String? get() = pieces.firstOrNull { it.post != null }?.let { p -> p.post!!.photoUrls.let { if (it.isEmpty()) null else it[p.photo % it.size] } }
    val started get() = media != null || pieces.isNotEmpty() || inks.isNotEmpty()
    /** A post on a story that nothing was added to yet: leaving it throws nothing away. */
    val onlyPost get() = media == null && inks.isEmpty() && caption.isBlank() && pieces.singleOrNull()?.post != null
    /** A song that plays with it; never with a video (212). */
    var song by mutableStateOf<com.porch.app.data.Song?>(null)
    fun clear() { media = null; moving = false; isFilm = false; film = null; cut = null; pieces.clear(); inks.clear(); caption = ""; song = null; place(); ground = Ground.FromPhoto }
    val paint: List<Color> get() = (ground as? Ground.Paint)?.colors ?: own
}

internal const val LEAST_ZOOM = 0.3f
internal const val MOST_ZOOM = 5f

/** How far a finger moved, seen from the picture instead of from a turned and resized piece under it. */
internal fun pieceMove(pan: Offset, scale: Float, turn: Float): Offset {
    val a = Math.toRadians(turn.toDouble())
    return Offset((pan.x * cos(a) - pan.y * sin(a)).toFloat() * scale, (pan.x * sin(a) + pan.y * cos(a)).toFloat() * scale)
}

/** Where the middle of the photo goes when two fingers around [fingers] zoom and turn: the spot between them stays under them. */
internal fun pinched(middle: Offset, fingers: Offset, pan: Offset, zoom: Float, turn: Float): Offset = fingers + pieceMove(middle - fingers, zoom, turn) + pan

/** [v], or [to] when it is nearly there: things stop exactly in the middle or straight. */
internal fun snap(v: Float, to: Float, within: Float): Float = if (abs(v - to) <= within) to else v

/** Nearly straight becomes straight. Always between -180 and 180. */
internal fun snapTurn(v: Float): Float {
    val a = ((v + 180f) % 360f + 360f) % 360f - 180f
    val near = (a / 90f).roundToInt() * 90f
    return snap(a, near, 4f)
}

/** The top-most piece under the finger. Small ones are easy to catch: at least [least] pixels each way. */
internal fun pieceAt(pieces: List<StoryPiece>, at: Offset, canvas: Size, least: Float): StoryPiece? = pieces.lastOrNull { p ->
    val d = pieceMove(Offset(at.x - p.x * canvas.width, at.y - p.y * canvas.height), 1f, -p.turn)
    abs(d.x) <= maxOf(p.box.width * p.scale / 2, least / 2) && abs(d.y) <= maxOf(p.box.height * p.scale / 2, least / 2)
}

internal fun near(a: Offset, b: Offset, within: Float) = hypot(a.x - b.x, a.y - b.y) <= within

/** How big a photo of this shape must be so that nothing of the screen (9 to 16) stays empty. */
internal fun fillZoom(w: Int, h: Int): Float {
    if (w <= 0 || h <= 0) return 1f
    val shape = w.toFloat() / h; val screen = 9f / 16f
    return maxOf(shape / screen, screen / shape).coerceIn(1f, MOST_ZOOM)
}

/** Two calm colours from the photo, its upper and its lower part, for the space around it. */
internal fun photoColors(small: Bitmap): List<Color> {
    fun part(from: Int, to: Int): Color {
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (y in from until to) for (x in 0 until small.width) {
            val c = small.getPixel(x, y)
            if (c ushr 24 < 128) continue
            r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255; n++
        }
        if (n == 0) return Color(0xFF222222)
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
        // a little stronger than the average, which is always a bit grey, and never glaring
        hsv[1] = (hsv[1] * 1.25f).coerceAtMost(0.85f); hsv[2] = hsv[2].coerceIn(0.12f, 0.8f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
    val half = maxOf(1, small.height / 2)
    return listOf(part(0, half), part(minOf(half, small.height - 1), small.height))
}

/** The caption with the people mentioned on the picture, as far as there is room: their names can be tapped there. */
internal fun withMentions(caption: String, pieces: List<StoryPiece>, most: Int = 200): String {
    var out = caption.trim()
    pieces.filter { it.pill == Pill.Mention }.map { it.text }.distinct().forEach { n ->
        if (Regex(Regex.escape(n) + "(?![A-Za-z0-9_.])", RegexOption.IGNORE_CASE).containsMatchIn(out)) return@forEach
        val more = if (out.isEmpty()) n else "$out $n"
        if (more.length <= most) out = more
    }
    return out
}

internal fun Color.hex(): String = "#%06x".format(toArgb() and 0xFFFFFF)
