package com.porch.app.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.porch.app.ui.chats.Stickers
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.fontNamed
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/** Everything a hand can do on the picture, told in the picture's own pixels. A quick touch is [onTap]; anything else moves. */
internal suspend fun PointerInputScope.hands(
    onDown: (Offset) -> Unit, onStart: () -> Unit, onMove: (fingers: Offset, pan: Offset, zoom: Float, turn: Float) -> Unit, onEnd: (moved: Boolean) -> Unit, onTap: (Offset) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    var moving = false; var zoomed = 1f; var turned = 0f; var panned = Offset.Zero; var most = 1; var ended = false
    onDown(down.position)
    try {
        while (true) {
            val e = awaitPointerEvent()
            most = maxOf(most, e.changes.count { it.pressed })
            val zoom = e.calculateZoom(); val turn = e.calculateRotation(); val pan = e.calculatePan()
            if (!moving) {
                zoomed *= zoom; turned += turn; panned += pan
                val spread = e.calculateCentroidSize(useCurrent = false)
                if (abs(1 - zoomed) * spread > viewConfiguration.touchSlop || abs(turned * PI / 180 * spread) > viewConfiguration.touchSlop || panned.getDistance() > viewConfiguration.touchSlop) { moving = true; onStart() }
            }
            if (moving) {
                val fingers = e.calculateCentroid(useCurrent = false)
                if (fingers != Offset.Unspecified && (zoom != 1f || turn != 0f || pan != Offset.Zero)) onMove(fingers, pan, zoom, turn)
                e.changes.forEach { if (it.positionChanged()) it.consume() }
            }
            if (e.changes.none { it.pressed }) break
        }
        ended = true
        onEnd(moving)
        if (!moving && most == 1) onTap(down.position)
    } finally { if (!ended) onEnd(false) }
}

/** What the finger is doing now, for the thin lines and the bin (which are never part of the picture). */
internal class Dragging { var on by mutableStateOf(false); var middleX by mutableStateOf(false); var middleY by mutableStateOf(false); var piece by mutableStateOf<StoryPiece?>(null); var overBin by mutableStateOf(false) }

/**
 * The picture with everything on it. [whole] records what is posted; [over] only the drawing, words and stickers,
 * for a video. [film] draws the video when there is one.
 */
@Composable
internal fun StoryCanvas(
    d: StoryDraft, chosen: StoryPiece?, onChoose: (StoryPiece?) -> Unit, onWrite: (StoryPiece) -> Unit, locked: Boolean,
    whole: GraphicsLayer, over: GraphicsLayer, drag: Dragging, hidden: StoryPiece? = null, film: (@Composable () -> Unit)? = null,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    val choose by rememberUpdatedState(onChoose); val write by rememberUpdatedState(onWrite); val picked by rememberUpdatedState(chosen)
    fun tapped(p: StoryPiece) {
        when { p.isWords -> write(p); p.pill != null && picked == p -> p.plate = (p.plate + 1) % 3; p.post != null && picked == p -> nextLook(p); else -> choose(p) }
    }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInput(locked) {
        if (locked) return@pointerInput
        val least = 52.dp.toPx(); val sticky = 7.dp.toPx(); val binSize = 58.dp.toPx()
        var held: StoryPiece? = null; var finger = Offset.Zero; var several = false
        var x = 0f; var y = 0f; var turn = 0f; var lastTap = 0L
        fun tick() = haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        hands(
            onDown = { at -> held = pieceAt(d.pieces, at, Size(size.width.toFloat(), size.height.toFloat()), least); finger = at; several = false },
            onStart = {
                val p = held
                if (p != null) { x = p.x * size.width; y = p.y * size.height; turn = p.turn; if (d.pieces.lastOrNull() != p) { d.pieces.remove(p); d.pieces.add(p) }; choose(null) }
                else { x = d.at.x * size.width; y = d.at.y * size.height; turn = d.turn }
                drag.piece = p; drag.on = p != null || d.media != null
            },
            onMove = { fingers, pan, zoom, by ->
                val p = held
                finger = fingers + pan; if (zoom != 1f || by != 0f) several = true
                val hadX = drag.middleX; val hadY = drag.middleY
                turn += by
                if (p != null) {
                    x += pan.x; y += pan.y
                    val sx = snap(x, size.width / 2f, sticky); val sy = snap(y, size.height / 2f, sticky)
                    p.x = (sx / size.width).coerceIn(0f, 1f); p.y = (sy / size.height).coerceIn(0f, 1f)
                    p.scale = (p.scale * zoom).coerceIn(0.25f, 8f); p.turn = snapTurn(turn)
                    drag.middleX = p.x == 0.5f; drag.middleY = p.y == 0.5f
                    val bin = !several && near(finger, Offset(size.width / 2f, size.height - binSize), binSize)
                    if (bin && !drag.overBin) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    drag.overBin = bin
                } else if (d.media != null) {
                    val z = (d.zoom * zoom).coerceIn(LEAST_ZOOM, MOST_ZOOM); val real = z / d.zoom
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    val to = pinched(middle + Offset(x, y), fingers, pan, real, by) - middle
                    x = to.x.coerceIn(-size.width * 1.5f, size.width * 1.5f); y = to.y.coerceIn(-size.height * 1.5f, size.height * 1.5f)
                    val sx = snap(x, 0f, sticky); val sy = snap(y, 0f, sticky)
                    d.place(z, snapTurn(turn), Offset(sx / size.width, sy / size.height))
                    drag.middleX = sx == 0f; drag.middleY = sy == 0f
                }
                if (drag.middleX && !hadX || drag.middleY && !hadY) tick()
            },
            onEnd = { moved ->
                if (moved && drag.overBin) held?.let { d.pieces.remove(it); haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                drag.on = false; drag.piece = null; drag.overBin = false; drag.middleX = false; drag.middleY = false
            },
            onTap = { at ->
                val p = pieceAt(d.pieces, at, Size(size.width.toFloat(), size.height.toFloat()), least)
                val now = System.currentTimeMillis()
                if (p != null) tapped(p)
                else if (now - lastTap < 320 && d.media != null) { lastTap = 0; d.place(if (d.placed || d.fill == 1f) 1f else d.fill) }
                else { lastTap = now; choose(null) }
            },
        )
    }) {
        Box(Modifier.fillMaxSize().drawWithContent { whole.record { this@drawWithContent.drawContent() }; drawLayer(whole) }) {
            Ground(d)
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = d.zoom; scaleY = d.zoom; rotationZ = d.turn; translationX = d.at.x * this.size.width; translationY = d.at.y * this.size.height }) {
                if (film != null) film() else if (d.media != null) AsyncImage(d.media, "Your photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), onSuccess = { d.shape = IntSize(it.result.image.width, it.result.image.height) })
            }
            Box(Modifier.fillMaxSize().drawWithContent { over.record { this@drawWithContent.drawContent() }; drawLayer(over) }) {
                StoryInk(d.inks, Modifier.fillMaxSize())
                d.pieces.forEach { p ->
                    key(p) {
                        var own by remember { mutableStateOf(IntSize.Zero) }
                        Box(
                            Modifier.offset { IntOffset((p.x * size.width - own.width / 2f).roundToInt(), (p.y * size.height - own.height / 2f).roundToInt()) }
                                .onSizeChanged { own = it; p.box = it }
                                .graphicsLayer {
                                    val small = if (drag.overBin && drag.piece == p) 0.4f else 1f
                                    scaleX = p.scale * small; scaleY = p.scale * small; rotationZ = p.turn
                                    alpha = if (p == hidden) 0f else if (small < 1f) 0.6f else 1f
                                }
                                .then(if (chosen == p) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(12.dp)) else Modifier)
                                .semantics { onClick(if (p.isWords) "Edit" else "Choose") { tapped(p); true }; if (p.sticker != null) contentDescription = "Sticker" }
                                .padding(8.dp),
                        ) {
                            if (p.sticker != null) AsyncImage(Stickers.picture(p.sticker), null, contentScale = ContentScale.Fit, modifier = Modifier.size(130.dp))
                            else if (p.pill != null) PillSign(p)
                            else if (p.post != null) StoryPostCard(p.post, lookOf(p), p.photo)
                            else if (p.text.isNotBlank()) PieceWords(p)
                        }
                    }
                }
            }
        }
        DragHelp(drag)
    }
}

/** The thin lines when something is exactly in the middle, and the bin. */
@Composable
private fun BoxScope.DragHelp(drag: Dragging) {
    if (!drag.on) return
    if (drag.middleX) Box(Modifier.align(Alignment.Center).fillMaxHeight().width(1.5.dp).background(Color(0xFF4DA3FF)))
    if (drag.middleY) Box(Modifier.align(Alignment.Center).fillMaxWidth().height(1.5.dp).background(Color(0xFF4DA3FF)))
    if (drag.piece != null) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).size(56.dp).graphicsLayer { val s = if (drag.overBin) 1.25f else 1f; scaleX = s; scaleY = s }
        .background(if (drag.overBin) Color(0xFFE5383B) else Color.Black.copy(alpha = 0.55f), CircleShape).border(1.5.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        Icon(PorchIcons.Trash, "Drop here to delete", Modifier.size(24.dp), tint = Color.White)
    }
}

@Composable
private fun Ground(d: StoryDraft) {
    val colors = d.paint
    Box(Modifier.fillMaxSize().drawBehind { drawRect(paintOf(colors)) })
    if (d.ground == Ground.Blur && !d.isFilm) StoryBackdrop(d.media ?: d.postPhoto)
}

// ------------------------------------------------------------------ words

/** The fonts for words on a story: the app's own, and those of the shop. */
internal val STORY_FONTS = listOf("Classic" to "", "Strong" to "bangers", "Elegant" to "playfair", "Soft" to "fredoka", "Hand" to "caveat", "Script" to "pacifico", "Bubble" to "cherrybomb",
    "Gothic" to "pirata", "Future" to "orbitron", "Arcade" to "pressstart", "Pixel" to "pixelify", "Lines" to "monoton", "বাংলা" to "galada")

/** What colour the letters are and what is behind them. */
internal fun inkAndPlate(p: StoryPiece): Pair<Color, Color?> {
    val bright = p.color.luminance() > 0.45f
    return when (p.plate) {
        1 -> (if (bright) Color.Black else Color.White) to p.color
        2 -> p.color to (if (bright) Color.Black else Color.White).copy(alpha = 0.5f)
        else -> p.color to null
    }
}

@Composable
internal fun pieceStyle(p: StoryPiece): TextStyle {
    val (ink, plate) = inkAndPlate(p)
    val font = fontNamed(STORY_FONTS[p.font].second)
    val big = 28f * p.size * (font?.scale ?: 1f)
    val shadow = when (p.effect) {
        // straight on a photo, a soft shadow keeps the words readable
        Effect.Soft -> if (plate == null) Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 8f) else null
        Effect.Plain, Effect.Outline -> null
        Effect.Shadow -> Shadow(if (ink.luminance() > 0.3f) Color.Black else Color.White, Offset(big / 7f, big / 7f), 0.5f)
        Effect.Neon -> Shadow(ink, Offset.Zero, big * 1.1f)
    }
    return MaterialTheme.typography.headlineSmall.copy(
        color = if (p.effect == Effect.Neon) androidx.compose.ui.graphics.lerp(ink, Color.White, 0.7f) else ink,
        fontFamily = font?.family ?: MaterialTheme.typography.headlineSmall.fontFamily, fontWeight = if (font == null) FontWeight.Bold else FontWeight.Normal,
        fontSize = big.sp, lineHeight = (big * 1.28f).sp, textAlign = when (p.side) { -1 -> TextAlign.Left; 1 -> TextAlign.Right; else -> TextAlign.Center }, shadow = shadow)
}

/** The edge around the letters: the same words underneath, drawn with a thick pen. Null when there is none. */
internal fun edgeStyle(p: StoryPiece, style: TextStyle): TextStyle? = if (p.effect != Effect.Outline) null else
    style.copy(color = if (style.color.luminance() > 0.3f) Color.Black else Color.White, drawStyle = Stroke(style.fontSize.value * 0.42f, join = StrokeJoin.Round, cap = StrokeCap.Round))

internal fun pieceLabel(p: StoryPiece): Modifier = Modifier.widthIn(max = 320.dp).then(inkAndPlate(p).second?.let { Modifier.background(it, RoundedCornerShape(12.dp)).padding(horizontal = 13.dp, vertical = 6.dp) } ?: Modifier)

@Composable
private fun PieceWords(p: StoryPiece) {
    val style = pieceStyle(p)
    Box(pieceLabel(p)) {
        edgeStyle(p, style)?.let { Text(p.text, style = it, textAlign = style.textAlign) }
        Text(p.text, style = style, textAlign = style.textAlign)
    }
}

/** A friend, a place or the time, as a small sign. Tapping it changes how it looks. */
@Composable
internal fun PillSign(p: StoryPiece) {
    val glow = when (p.pill) {
        Pill.Mention -> listOf(Color(0xFFFF8A3D), Color(0xFFE1306C))
        Pill.Place -> listOf(Color(0xFF7B4DFF), Color(0xFFC2417C))
        else -> listOf(Color(0xFF2F80ED), Color(0xFF26C6DA))
    }
    val back = when (p.plate) { 0 -> Brush.linearGradient(listOf(Color.White, Color.White)); 1 -> Brush.linearGradient(glow); else -> Brush.linearGradient(List(2) { Color.Black.copy(alpha = 0.45f) }) }
    val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 21.sp).let { if (p.plate == 0) it.copy(brush = Brush.linearGradient(glow)) else it.copy(color = Color.White) }
    Row(Modifier.widthIn(max = 300.dp).background(back, RoundedCornerShape(13.dp)).padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val icon = when (p.pill) { Pill.Place -> PorchIcons.Place; Pill.Time -> PorchIcons.Clock; else -> null }
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = if (p.plate == 0) glow[0] else Color.White); Spacer(Modifier.width(6.dp)) }
        Text(p.text, style = style, maxLines = 2)
    }
}

// ------------------------------------------------------------------ drawing

@Composable
internal fun StoryInk(inks: List<Ink>, modifier: Modifier) {
    if (inks.isEmpty()) return
    // on a layer of its own, so the eraser takes away the drawing and not the photo under it
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { inks.forEach { ink(it) } }
}

private fun DrawScope.ink(i: Ink) {
    val pts = i.points.map { Offset(it.x * size.width, it.y * size.height) }
    if (pts.isEmpty()) return
    val path = Path().apply {
        moveTo(pts[0].x, pts[0].y)
        if (pts.size == 1) lineTo(pts[0].x + 0.1f, pts[0].y)
        for (n in 1 until pts.size) { val a = pts[n - 1]; val b = pts[n]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }
        lineTo(pts.last().x, pts.last().y)
    }
    val w = i.width * size.width
    fun line(color: Color, width: Float, cap: StrokeCap = StrokeCap.Round, mode: BlendMode = BlendMode.SrcOver) = drawPath(path, color, style = Stroke(width, cap = cap, join = StrokeJoin.Round), blendMode = mode)
    when (i.pen) {
        Pen.Pen -> line(i.color, w)
        Pen.Marker -> line(i.color.copy(alpha = 0.5f), w * 2.2f, StrokeCap.Square)
        Pen.Neon -> { line(i.color.copy(alpha = 0.16f), w * 3.2f); line(i.color.copy(alpha = 0.3f), w * 2.1f); line(i.color, w * 1.25f); line(Color.White, w * 0.55f) }
        Pen.Eraser -> line(Color.Black, w * 1.8f, mode = BlendMode.Clear)
    }
}

/** Takes a colour from the picture: move the finger, the drop shows the colour, let go to take it. */
@Composable
internal fun TakeColor(picture: Bitmap, onTake: (Color?) -> Unit) {
    var at by remember { mutableStateOf<Offset?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    fun colorAt(o: Offset): Color = Color(picture.getPixel((o.x / size.width * picture.width).toInt().coerceIn(0, picture.width - 1), (o.y / size.height * picture.height).toInt().coerceIn(0, picture.height - 1)))
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(); at = down.position; down.consume()
            while (true) { val e = awaitPointerEvent(); val c = e.changes.first(); at = c.position; c.consume(); if (e.changes.none { it.pressed }) break }
            val o = at; onTake(o?.let(::colorAt))
        }
    }.drawWithContent {
        drawContent()
        val o = at ?: Offset(size.width / 2f, size.height / 2f)
        if (size.width == 0) return@drawWithContent
        val r = 26.dp.toPx(); val c = Offset(o.x.coerceIn(r, size.width - r), (o.y - r * 2).coerceAtLeast(r))
        drawCircle(Color.White, r + 4.dp.toPx(), c); drawCircle(colorAt(o), r, c)
        drawCircle(Color.White, 5.dp.toPx(), o, style = Stroke(2.dp.toPx()))
    }) {
        Text("Touch the colour you want", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp))
    }
}
