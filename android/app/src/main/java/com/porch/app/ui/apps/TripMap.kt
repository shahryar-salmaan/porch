package com.porch.app.ui.apps

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.porch.app.BuildConfig
import com.porch.app.ui.components.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/** Where the map looks: the middle of it, and how close. */
@Stable
class MapLook(lat: Double, lng: Double, zoom: Double) {
    var x by mutableDoubleStateOf(mapX(lng)); internal set
    var y by mutableDoubleStateOf(mapY(lat)); internal set
    var zoom by mutableDoubleStateOf(zoom); internal set
    internal var size by mutableStateOf(IntSize.Zero)
    val lat get() = mapLat(y)
    val lng get() = mapLng(x)
    fun go(lat: Double, lng: Double) { x = mapX(lng); y = mapY(lat) }
    /** Close enough that a circle of [radius] metres fills most of the map. */
    fun fit(radius: Int, tile: Float) {
        val room = minOf(size.width, size.height).takeIf { it > 0 } ?: return
        zoom = closeFor(radius.toDouble(), room, tile)
    }
    private fun closeFor(metres: Double, room: Int, tile: Float) = log2(room * 0.36 / (mapSpan(metres, lat) * tile)).coerceIn(4.0, 17.0)
    /** Far enough out that a place this many metres away is on the map too. */
    fun reach(metres: Double, tile: Float): Double = minOf(size.width, size.height).takeIf { it > 0 }?.let { closeFor(metres, it, tile) } ?: zoom
    /** The ring is too small to see: a finger here is kilometres off. */
    fun tooFar(radius: Int, tile: Float) = mapSpan(radius.toDouble(), lat) * 2.0.pow(zoom) < 0.1
    /** Moves there in a moment, not with a jump. */
    suspend fun glide(toX: Double = x, toY: Double = y, to: Double = zoom) {
        val x0 = x; val y0 = y; val z0 = zoom
        animate(0f, 1f, animationSpec = tween(260)) { f, _ -> x = x0 + (toX - x0) * f; y = y0 + (toY - y0) * f; zoom = z0 + (to - z0) * f }
    }
}

private data class Tile(val z: Int, val x: Int, val y: Int)
/** Pictures of the map kept while Porch is open, so going back over it is instant. */
private val kept = mutableStateMapOf<Tile, ImageBitmap>()
private val order = ArrayDeque<Tile>()
/** For the pictures the tests draw. */
internal fun keepTileForTests(z: Int, x: Int, y: Int, picture: ImageBitmap) { kept[Tile(z, x, y)] = picture }

private val Night = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    // light and dark change places, each colour stays itself: water blue, woods green
    0.471f, -1.173f, -0.118f, 0f, 222f,
    -0.349f, -0.353f, -0.118f, 0f, 229f,
    -0.349f, -1.173f, 0.702f, 0f, 242f,
    0f, 0f, 0f, 1f, 0f)))

/** The width of one map picture on the screen. */
@Composable fun mapTile(): Float = with(LocalDensity.current) { 200.dp.toPx() }

/**
 * A small map (OpenStreetMap). With [onMoved] you drag it under the pin in the middle; without, it only shows the
 * stop. The circle is where the alarm rings, the blue dot is you.
 */
@Composable
fun TripMap(look: MapLook, radius: Int, me: Pair<Double, Double>?, modifier: Modifier = Modifier, onMoved: (() -> Unit)? = null) {
    val context = LocalContext.current
    val tile = mapTile()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = MiniApp.Trip.tint
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var gliding by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(look) {
        val loading = HashSet<Tile>()
        val few = Semaphore(4)
        val loader = SingletonImageLoader.get(context)
        snapshotFlow { inView(look, tile) }.collect { want ->
            want.filter { it !in kept && loading.add(it) }.forEach { t ->
                launch {
                    few.withPermit {
                        if (t in inView(look, tile)) {   // still looked at when its turn comes
                            val r = loader.execute(ImageRequest.Builder(context).data("https://tile.openstreetmap.org/${t.z}/${t.x}/${t.y}.png").allowHardware(false)
                                .memoryCachePolicy(coil3.request.CachePolicy.DISABLED)
                                // OpenStreetMap asks every app to say who it is
                                .httpHeaders(NetworkHeaders.Builder().set("User-Agent", "Porch/${BuildConfig.VERSION_NAME} (com.porch.app)").build()).build())
                            if (r is SuccessResult) {
                                kept[t] = r.image.toBitmap().asImageBitmap(); order.addLast(t); failed = false
                                while (order.size > 90) kept.remove(order.removeFirst())
                            } else failed = true
                        }
                    }
                    loading.remove(t)
                }
            }
        }
    }

    Box(modifier.clipToBounds().background(if (dark) Color(0xFF1D2023) else Color(0xFFE9E7E2)).onSizeChanged { look.size = it }
        .then(if (onMoved == null) Modifier else Modifier.pointerInput(look, tile) {
            detectTransformGestures { finger, pan, pinch, _ ->
                gliding?.cancel()
                val from = look.zoom
                val to = (from + log2(pinch.toDouble())).coerceIn(4.0, 18.0)
                val a = tile * 2.0.pow(from); val b = tile * 2.0.pow(to)
                // the spot between the fingers stays between them
                val fx = finger.x - size.width / 2.0; val fy = finger.y - size.height / 2.0
                look.x = (look.x + fx / a - fx / b - pan.x / b).coerceIn(0.0, 1.0)
                look.y = (look.y + fy / a - fy / b - pan.y / b).coerceIn(0.0, 1.0)
                look.zoom = to
                onMoved()
            }
        }.pointerInput(look, tile) {
            fun there(at: Offset, closer: Double) {
                val w = tile * 2.0.pow(look.zoom)
                val x = look.x + (at.x - size.width / 2.0) / w; val y = look.y + (at.y - size.height / 2.0) / w
                gliding?.cancel()
                gliding = scope.launch { look.glide(x, y, (look.zoom + closer).coerceAtMost(18.0)); onMoved() }
            }
            // far away a finger covers a whole town: go closer as well
            detectTapGestures(onDoubleTap = { there(it, 1.5) }) { there(it, if (look.zoom < 11) 2.0 else 0.0) }
        }).semantics { contentDescription = if (onMoved == null) "Map of your stop" else "Map. Drag it to put the pin on your stop" }) {
        Canvas(Modifier.fillMaxSize()) {
            val z = level(look.zoom)
            val w = tile * 2.0.pow(look.zoom - z)
            val world = w * 2.0.pow(z)
            fun sx(x: Double) = (size.width / 2 + (x - look.x) * world).toFloat()
            fun sy(y: Double) = (size.height / 2 + (y - look.y) * world).toFloat()
            for (t in inView(look, tile)) {
                val left = floor(sx(t.x / 2.0.pow(z))).toInt(); val top = floor(sy(t.y / 2.0.pow(z))).toInt()
                val right = floor(sx((t.x + 1) / 2.0.pow(z))).toInt(); val bottom = floor(sy((t.y + 1) / 2.0.pow(z))).toInt()
                val to = IntOffset(left, top); val area = IntSize(right - left, bottom - top)
                val own = kept[t]
                if (own != null) drawImage(own, dstOffset = to, dstSize = area, colorFilter = if (dark) Night else null, filterQuality = FilterQuality.Medium)
                else for (up in 1..3) {   // until it's here: the same place from further away
                    val big = kept[Tile(t.z - up, t.x shr up, t.y shr up)] ?: continue
                    val part = big.width shr up
                    drawImage(big, srcOffset = IntOffset((t.x and ((1 shl up) - 1)) * part, (t.y and ((1 shl up) - 1)) * part), srcSize = IntSize(part, part), dstOffset = to, dstSize = area, colorFilter = if (dark) Night else null, filterQuality = FilterQuality.Medium)
                    break
                }
            }
            val r = (mapSpan(radius.toDouble(), look.lat) * world).toFloat()
            drawCircle(accent.copy(alpha = 0.18f), r, center)
            drawCircle(accent, r, center, style = Stroke(2.dp.toPx()))
            me?.let { (lat, lng) ->
                val at = Offset(sx(mapX(lng)), sy(mapY(lat)))
                if (radius > 0) drawLine(Color(0xFF2F80ED).copy(alpha = 0.7f), at, center, 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
                drawCircle(Color.White, 9.dp.toPx(), at); drawCircle(Color(0xFF2F80ED), 6.5f.dp.toPx(), at)
            }
        }
        // the point of the pin is the exact middle
        Canvas(Modifier.align(Alignment.Center).offset(y = (-21).dp).size(32.dp, 42.dp)) {
            val r = size.width / 2
            val pin = Path().apply { moveTo(r, size.height); cubicTo(r * 0.8f, size.height * 0.8f, 0f, size.height * 0.62f, 0f, r); arcTo(Rect(0f, 0f, size.width, size.width), 180f, 180f, false); cubicTo(size.width, size.height * 0.62f, r * 1.2f, size.height * 0.8f, r, size.height); close() }
            drawPath(pin, accent); drawPath(pin, Color.White, style = Stroke(2.dp.toPx())); drawCircle(Color.White, r * 0.38f, Offset(r, r))
        }
        if (failed && kept.isEmpty()) Text("The map needs internet. The alarm doesn't.", Modifier.align(Alignment.TopCenter).padding(10.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
        val uri = LocalUriHandler.current
        Text("© OpenStreetMap", Modifier.align(Alignment.BottomStart).clickable { runCatching { uri.openUri("https://www.openstreetmap.org/copyright") } }.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

private fun level(zoom: Double) = zoom.roundToInt().coerceIn(3, 18)

private fun inView(look: MapLook, tile: Float): List<Tile> {
    if (look.size == IntSize.Zero) return emptyList()
    val z = level(look.zoom); val n = 1 shl z
    val world = tile * 2.0.pow(look.zoom)
    val hw = look.size.width / 2 / world; val hh = look.size.height / 2 / world
    val xs = floor((look.x - hw) * n).toInt().coerceAtLeast(0)..floor((look.x + hw) * n).toInt().coerceAtMost(n - 1)
    val ys = floor((look.y - hh) * n).toInt().coerceAtLeast(0)..floor((look.y + hh) * n).toInt().coerceAtMost(n - 1)
    return ys.flatMap { y -> xs.map { x -> Tile(z, x, y) } }
}
