package com.porch.app.ui.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.porch.app.data.TableGame
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Porch's own cards: every colour has a sign of its own too, so they can be told apart without the colours.
private val CardMain = mapOf('r' to Color(0xFFE5484D), 'y' to Color(0xFFF0A400), 'g' to Color(0xFF2FA866), 'b' to Color(0xFF3E63DD))
private val CardLight = mapOf('r' to Color(0xFFFF8A7A), 'y' to Color(0xFFFFCF4D), 'g' to Color(0xFF6BD692), 'b' to Color(0xFF7D9BFF))
internal fun cardColorName(c: String?) = when (c) { "r" -> "red"; "y" -> "yellow"; "g" -> "green"; else -> "blue" }

/** What a card says, for who listens to the screen. */
internal fun cardName(card: String): String = when (card) { "w" -> "Any colour"; "wF" -> "Any colour, draw four" else -> cardColorName(card.take(1)).replaceFirstChar { it.uppercase() } + " " + when (val s = card.drop(1)) { "S" -> "wait"; "R" -> "turn round"; "D" -> "draw two"; else -> s } }

/** A colour's own sign: diamond, star, leaf or drop. */
private fun DrawScope.sign(c: Char, o: Offset, r: Float, color: Color) = drawPath(Path().apply { when (c) {
    'r' -> { moveTo(o.x, o.y - r); quadraticTo(o.x + r * 0.22f, o.y - r * 0.22f, o.x + r * 0.86f, o.y); quadraticTo(o.x + r * 0.22f, o.y + r * 0.22f, o.x, o.y + r); quadraticTo(o.x - r * 0.22f, o.y + r * 0.22f, o.x - r * 0.86f, o.y); quadraticTo(o.x - r * 0.22f, o.y - r * 0.22f, o.x, o.y - r) }
    'y' -> for (i in 0..11) { val a = -PI.toFloat() / 2 + i * PI.toFloat() / 6; val k = if (i % 2 == 0) r else r * 0.66f; if (i == 0) moveTo(o.x + k * cos(a), o.y + k * sin(a)) else lineTo(o.x + k * cos(a), o.y + k * sin(a)) }
    'g' -> { moveTo(o.x + r * 0.75f, o.y - r * 0.85f); cubicTo(o.x + r * 1.05f, o.y + r * 0.35f, o.x + r * 0.2f, o.y + r * 1.1f, o.x - r * 0.75f, o.y + r * 0.8f); cubicTo(o.x - r * 1.05f, o.y - r * 0.35f, o.x - r * 0.2f, o.y - r * 1.1f, o.x + r * 0.75f, o.y - r * 0.85f) }
    else -> { moveTo(o.x, o.y - r); cubicTo(o.x + r * 0.35f, o.y - r * 0.4f, o.x + r * 0.82f, o.y, o.x + r * 0.82f, o.y + r * 0.28f); cubicTo(o.x + r * 0.82f, o.y + r * 1.22f, o.x - r * 0.82f, o.y + r * 1.22f, o.x - r * 0.82f, o.y + r * 0.28f); cubicTo(o.x - r * 0.82f, o.y, o.x - r * 0.35f, o.y - r * 0.4f, o.x, o.y - r) }
}; close() }, color)

/** Four petals, one of each colour: the card that fits everything. */
private fun DrawScope.petals(o: Offset, r: Float) { "rygb".forEachIndexed { i, c -> rotate(i * 90f + 45f, o) { drawOval(Brush.verticalGradient(listOf(CardLight[c]!!, CardMain[c]!!), o.y - r, o.y), Offset(o.x - r * 0.34f, o.y - r), Size(r * 0.68f, r * 0.98f)) } } }

/** For the game's tile: three cards in a fan. */
internal fun DrawScope.cardsArt(o: Offset, h: Float) {
    val s = Size(h * 0.44f, h * 0.65f)
    listOf("gR" to -20f, "yS" to 0f, "w" to 20f).forEach { (c, a) -> rotate(a, o + Offset(0f, h * 0.55f)) { withTransform({ translate(o.x - s.width / 2, o.y - s.height * 0.56f) }) {
        drawRoundRect(Color.Black.copy(alpha = 0.22f), Offset(s.width * 0.05f, s.width * 0.07f), s, CornerRadius(s.width * 0.17f)); cardFace(c, s) } } }
}

private fun DrawScope.cardFace(card: String, size: Size = this.size) {
    val w = size.width; val h = size.height; val edge = w * 0.06f; val inner = Size(w - 2 * edge, h - 2 * edge)
    drawRoundRect(Color(0xFFFFFDF7), size = size, cornerRadius = CornerRadius(w * 0.17f))
    val c = card[0]; val mid = Offset(w / 2, h / 2)
    if (c == 'w') { drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A3550), Color(0xFF1E1B2C))), Offset(edge, edge), inner, CornerRadius(w * 0.12f)); petals(if (card == "w") mid else Offset(w / 2, h * 0.4f), w * (if (card == "w") 0.36f else 0.3f)); return }
    val main = CardMain[c]!!; val light = CardLight[c]!!
    drawRoundRect(Brush.linearGradient(listOf(light, main), Offset.Zero, Offset(w * 0.8f, h)), Offset(edge, edge), inner, CornerRadius(w * 0.12f))
    sign(c, mid, w * 0.37f, Color.White.copy(alpha = 0.26f))
    sign(c, Offset(w * 0.79f, h * 0.14f), w * 0.085f, Color.White); sign(c, Offset(w * 0.21f, h * 0.86f), w * 0.085f, Color.White)
    val line = Stroke(w * 0.075f, cap = StrokeCap.Round); val r = w * 0.19f
    when (card.drop(1)) {
        "S" -> for (s in listOf(-1f, 1f)) drawLine(Color.White, mid + Offset(s * w * 0.1f, -r), mid + Offset(s * w * 0.1f, r), w * 0.1f, StrokeCap.Round)   // wait
        "R" -> for (k in 0..1) rotate(k * 180f, mid) { drawArc(Color.White, 200f, 130f, false, mid - Offset(r, r), Size(2 * r, 2 * r), style = line)
            val a = 330f * PI.toFloat() / 180f; val e = mid + Offset(r * cos(a), r * sin(a)); drawPath(Path().apply { moveTo(e.x + w * 0.07f, e.y + w * 0.13f); lineTo(e.x + w * 0.12f, e.y - w * 0.07f); lineTo(e.x - w * 0.1f, e.y + w * 0.0f); close() }, Color.White) }
    }
}

private fun DrawScope.cardBack() {
    val w = size.width; val h = size.height; val edge = w * 0.06f
    drawRoundRect(Color(0xFFFFFDF7), cornerRadius = CornerRadius(w * 0.17f)); drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3A3550), Color(0xFF1E1B2C))), Offset(edge, edge), Size(w - 2 * edge, h - 2 * edge), CornerRadius(w * 0.12f))
    // a little porch: roof, door and light
    val o = Offset(w / 2, h / 2); val r = w * 0.25f
    for (i in 0..3) drawCircle(CardMain["rygb"[i]]!!.copy(alpha = 0.9f), w * 0.035f, Offset(w * (0.29f + 0.14f * i), h * 0.82f))
    drawPath(Path().apply { moveTo(o.x - r, o.y - r * 0.05f); lineTo(o.x, o.y - r * 0.95f); lineTo(o.x + r, o.y - r * 0.05f); lineTo(o.x + r * 0.78f, o.y - r * 0.05f); lineTo(o.x + r * 0.78f, o.y + r * 0.85f); lineTo(o.x - r * 0.78f, o.y + r * 0.85f); lineTo(o.x - r * 0.78f, o.y - r * 0.05f); close() }, Color(0xFFFFC53D))
    drawRoundRect(Color(0xFF2A2640), Offset(o.x - r * 0.24f, o.y + r * 0.2f), Size(r * 0.48f, r * 0.66f), CornerRadius(r * 0.22f))
}

/** One card; null shows its back. */
@Composable
internal fun PlayingCard(card: String?, width: Dp, modifier: Modifier = Modifier) = Box(modifier.size(width, width * 1.48f), contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) { if (card == null) cardBack() else cardFace(card) }
    if (card == null) return@Box
    val s = card.drop(1); val big = if (s == "D") "+2" else if (card == "wF") "+4" else s.takeIf { it.length == 1 && it[0].isDigit() }
    val sp = with(LocalDensity.current) { width.toSp() }
    if (big != null) Text(big, Modifier.padding(top = if (card == "wF") width * 0.78f else 0.dp), fontSize = sp * (if (big.length > 1) 0.4f else 0.58f), lineHeight = sp * 0.6f, fontWeight = FontWeight.Black, color = Color.White)
    if (big != null && card[0] != 'w') Text(big, Modifier.align(Alignment.TopStart).padding(start = width * 0.13f, top = width * 0.08f), fontSize = sp * 0.2f, lineHeight = sp * 0.24f, fontWeight = FontWeight.Black, color = Color.White)
}

/** A card on its way: from the hand or the pile of cards to where it belongs. */
private class Fly(val card: String?, val from: Offset, val to: Offset, val wait: Int, val n: Int)
internal const val FLY_MS = 340

/** The whole table. [me]: your place in the list. Cards fly from who plays them; what the others hold shows only its back. */
@Composable
internal fun CardsTable(g: TableGame, infos: List<LudoSeatInfo>, me: Int, headline: String, can: Boolean, said: Boolean, onSay: () -> Unit, onPlay: (String) -> Unit, onDraw: () -> Unit, onPass: () -> Unit) {
    val turn = g.turn.takeIf { g.status == "playing" }
    val playable = if (can) Cards.playable(g) else emptySet()
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val spots = remember { mutableStateMapOf<String, Offset>() }
    fun Modifier.spot(name: String) = onGloballyPositioned { c -> root?.takeIf { it.isAttached }?.let { spots[name] = it.localPositionOf(c, Offset(c.size.width / 2f, c.size.height / 2f)) } }
    val flying = remember { mutableStateListOf<Fly>() }
    val seen = remember { intArrayOf(g.moves) }
    var under by remember { mutableStateOf(g.top) }; var top by remember { mutableStateOf(g.top) }   // the card on top changes when the new one lands
    val hands = remember { arrayOf(g.hand) }
    LaunchedEffect(g.moves, g.last) {
        val l = g.last; val old = hands[0]; hands[0] = g.hand
        if (l == null || g.moves <= seen[0]) { top = g.top; seen[0] = g.moves; return@LaunchedEffect }
        seen[0] = g.moves
        val pile = spots["pile"] ?: Offset.Zero; val deck = spots["deck"] ?: Offset.Zero
        if (l.what == "play" && l.card != null) {
            GameSounds.play(GameSound.Move)
            val f = Fly(l.card, (if (l.by == me) spots["last"] else null) ?: spots["seat${l.by}"] ?: pile, pile, 0, g.moves * 10); flying += f
            kotlinx.coroutines.delay(FLY_MS.toLong()); under = top; top = g.top; flying -= f
            val more = (if (l.take > 0 && l.hit != null) List(l.take) { l.hit } else emptyList()) + (if (l.forgot) List(2) { l.by } else emptyList())
            if (more.isNotEmpty()) { GameSounds.play(GameSound.Take); val fs = more.mapIndexed { i, who -> Fly(null, deck, spots["seat$who"] ?: deck, i * 90, g.moves * 10 + 1 + i) }; flying += fs; kotlinx.coroutines.delay(FLY_MS + more.size * 90L); flying -= fs.toSet() }
        } else if (l.what == "draw") {
            GameSounds.play(GameSound.Mark); val f = Fly(null, deck, spots["seat${l.by}"] ?: deck, 0, g.moves * 10); flying += f; kotlinx.coroutines.delay(FLY_MS.toLong()); flying -= f
        }
    }
    Box(Modifier.fillMaxWidth().onGloballyPositioned { root = it }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            GameHeadline(headline)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally)) {
                // in the order they play after you
                for (k in 1 until g.players.size) { val i = (me + k) % g.players.size; Opponent(infos[i], g.counts?.getOrNull(i) ?: 0, i == turn, g.last?.let { it.by == i && it.said } == true, Modifier.weight(1f, fill = g.players.size > 2).then(if (g.players.size == 2) Modifier.width(150.dp) else Modifier).spot("seat$i")) }
            }
            Middle(g, top, under, can && !g.drew, Modifier.spot("deck"), Modifier.spot("pile"), onDraw)
            // what you can do now stands right above your cards; the row is always there, so nothing jumps
            Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                if (can && g.drew) com.porch.app.ui.components.ProfileButton("Keep the card", onPass)
                if (can && g.hand.size == 2 && playable.isNotEmpty()) SayLastCard(said, onSay)
            }
            Hand(g.hand, playable, g.drawn.takeIf { g.drew }, can, Modifier.spot("seat$me")) { card, at -> root?.let { spots["last"] = at - it.localToRootOffset() }; onPlay(card) }
        }
        flying.forEach { f -> key(f.n) { FlyingCard(f) } }
    }
}
private fun LayoutCoordinates.localToRootOffset() = localToRoot(Offset.Zero)

@Composable
private fun FlyingCard(f: Fly) {
    val t = remember { Animatable(0f) }; val w = 62.dp
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(f.wait.toLong()); t.animateTo(1f, tween(FLY_MS, easing = FastOutSlowInEasing)) }
    PlayingCard(f.card, w, Modifier.zIndex(9f).offset { val p = f.from + (f.to - f.from) * t.value; IntOffset((p.x - w.toPx() / 2).roundToInt(), (p.y - w.toPx() * 0.74f - sin(t.value * PI.toFloat()) * 24.dp.toPx()).roundToInt()) }
        .graphicsLayer { rotationZ = (1f - t.value) * -40f; val s = 1f + 0.35f * sin(t.value * PI.toFloat()); scaleX = s; scaleY = s; alpha = if (t.value == 0f) 0f else 1f })
}

/** Somebody else: picture, name, and how many cards they hold, shown as backs. */
@Composable
private fun Opponent(info: LudoSeatInfo, cards: Int, active: Boolean, said: Boolean, modifier: Modifier) {
    val glow by animateFloatAsState(if (active) 1f else 0f, label = "glow"); val color = MaterialTheme.colorScheme.onSurface
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).border(2.dp, color.copy(alpha = glow), RoundedCornerShape(22.dp)).padding(vertical = 10.dp, horizontal = 8.dp)
        .semantics { contentDescription = "${info.name}, " + if (info.out) "left" else "$cards cards" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { alpha = if (info.out) 0.4f else 1f }) {
            if (info.phone) Box(Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) { Icon(PorchIcons.Bot, null, Modifier.size(22.dp)) }
            else Avatar(info.avatarUrl, info.fullName, 38.dp)
        }
        Text(info.name, Modifier.padding(top = 4.dp, bottom = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (info.out) Text("Left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (said && cards == 1) Text("Last card!", Modifier.clip(CircleShape).background(CardMain['r']!!).padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White)
        else Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            val show = cards.coerceAtMost(6)
            Box(Modifier.width(20.dp + 7.dp * (show - 1).coerceAtLeast(0))) { repeat(show) { PlayingCard(null, 20.dp, Modifier.offset(x = 7.dp * it)) } }
            Text("$cards", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** The cards to draw from, the card that counts on its colour, and which way play goes. */
@Composable
private fun Middle(g: TableGame, top: String?, under: String?, canDraw: Boolean, deck: Modifier, pile: Modifier, onDraw: () -> Unit) {
    val main = CardMain[g.color?.firstOrNull() ?: 'b'] ?: Color.Gray; val color by androidx.compose.animation.animateColorAsState(main, tween(300), label = "color")
    val pull = canDraw && Cards.playable(g).isEmpty()      // nothing fits: the pile asks to be tapped
    val beat = if (pull) rememberInfiniteTransition(label = "pull").animateFloat(0f, 1f, infiniteRepeatable(tween(560), RepeatMode.Reverse), label = "pull") else null
    Box(Modifier.fillMaxWidth().height(206.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), color.copy(alpha = 0f))), size.width * 0.72f)
            // two arrows: the way play goes
            val r = size.width * 0.47f
            for (k in 0..1) rotate(k * 180f) { drawArc(color.copy(alpha = 0.85f), 212f, 116f, false, center - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                val a = (if (g.dir > 0) 328f else 212f) * PI.toFloat() / 180f; val e = center + Offset(r * cos(a), r * sin(a))
                rotate((if (g.dir > 0) 328f + 90f else 212f - 90f), e) { val s = 9.dp.toPx(); drawPath(Path().apply { moveTo(e.x + s * 1.3f, e.y); lineTo(e.x - s * 0.4f, e.y - s); lineTo(e.x - s * 0.4f, e.y + s); close() }, color) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(deck.graphicsLayer { translationY = -(beat?.value ?: 0f) * 7.dp.toPx() }.clickable(remember { MutableInteractionSource() }, null, enabled = canDraw, onClick = onDraw)
                .semantics { contentDescription = if (canDraw) "Draw a card" else "Cards to draw, ${g.left} left" }) {
                repeat(3) { PlayingCard(null, 66.dp, Modifier.offset(x = (-2).dp * (2 - it), y = (-2).dp * (2 - it)).shadow(3.dp, RoundedCornerShape(11.dp))) }
            }
            Box(pile) {
                under?.let { PlayingCard(it, 74.dp, Modifier.graphicsLayer { rotationZ = -9f }) }
                top?.let { PlayingCard(it, 74.dp, Modifier.graphicsLayer { rotationZ = 4f }.shadow(5.dp, RoundedCornerShape(12.dp)).semantics { contentDescription = "On the table: ${cardName(it)}" + if (it[0] == 'w') ", now ${cardColorName(g.color)}" else "" }) }
            }
        }
    }
}

@Composable
private fun SayLastCard(said: Boolean, onSay: () -> Unit) {
    val beat = if (!said) rememberInfiniteTransition(label = "say").animateFloat(1f, 1.07f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "say") else null
    Row(Modifier.graphicsLayer { val s = beat?.value ?: 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (said) MaterialTheme.colorScheme.surfaceContainerHighest else CardMain['r']!!).clickable(enabled = !said, onClick = onSay).height(44.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (said) Icon(PorchIcons.Check, null, Modifier.size(18.dp)); Text(if (said) "You said it" else "Say “Last card!”", fontWeight = FontWeight.Bold, color = if (said) MaterialTheme.colorScheme.onSurface else Color.White)
    }
}

/** Your cards, sorted by colour: one row, or two when there are many. What you can play stands up. */
@Composable
private fun Hand(hand: List<String>, playable: Set<String>, drawn: String?, can: Boolean, modifier: Modifier, onPlay: (String, Offset) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val wide = maxWidth
    val sorted = remember(hand) { hand.sortedBy { "rygbw".indexOf(it[0]) * 100 + "0123456789SRDF".indexOf(it.drop(1).ifEmpty { "0" }) } }
    val rows = if (sorted.size > 9) sorted.chunked((sorted.size + 1) / 2) else listOf(sorted); val w = if (rows.size > 1) 62.dp else 68.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        var drawnShown = false
        rows.forEachIndexed { r, row ->
            val step = if (row.size < 2) 0.dp else minOf(w + 4.dp, (wide - w - 4.dp) / (row.size - 1))
            Box(Modifier.width(w + step * (row.size - 1)).height(if (r < rows.size - 1) w * 1.05f else w * 1.48f)) {
                row.forEachIndexed { i, card ->
                    val one = drawn == null || card == drawn && !drawnShown.also { if (card == drawn) drawnShown = true }     // only the card you drew, not its twin
                    val ok = card in playable && one; val up by animateDpAsState(if (ok) 14.dp else 0.dp, tween(160), label = "up")
                    var at by remember { mutableStateOf(Offset.Zero) }
                    PlayingCard(card, w, Modifier.offset(x = step * i, y = -up).onGloballyPositioned { at = it.localToRoot(Offset(it.size.width / 2f, it.size.height / 2f)) }.shadow(4.dp, RoundedCornerShape(w * 0.17f))
                        .graphicsLayer { alpha = 1f }.then(if (can && !ok) Modifier.background(Color.Transparent) else Modifier)
                        .clickable(remember { MutableInteractionSource() }, null, enabled = ok) { onPlay(card, at) }
                        .semantics { contentDescription = cardName(card) + if (ok) ", can be played" else "" })
                    // what doesn't fit is a little darker while it is your turn
                    if (can && !ok) Box(Modifier.offset(x = step * i, y = -up).size(w, w * 1.48f).clip(RoundedCornerShape(w * 0.17f)).background(Color.Black.copy(alpha = 0.42f)))
                }
            }
        }
    }
}

/** After a card that fits everything: which colour now? */
@Composable
internal fun PickColor(hand: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) = com.porch.app.ui.components.PorchSheet("Choose a colour", onDismiss = onDismiss) { close ->
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.xl), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Cards.COLORS.forEach { c ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(CardLight[c]!!, CardMain[c]!!))).clickable { close { onPick("$c") } }.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(36.dp)) { sign(c, center, size.width * 0.46f, Color.White) }
                Text(cardColorName("$c").replaceFirstChar { it.uppercase() }, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text("${hand.count { it[0] == c }} cards".replace("1 cards", "1 card"), color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            }
        }
    }
}
