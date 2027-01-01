package com.porch.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.ShopItem

/**
 * A chat bubble from the shop (update 138): a box that grows with the words, with drawings at its corners. What its
 * style and colours mean is at the top of supabase/tools/shop_bubbles.py. The website draws the same (WornBubble.jsx).
 */
class BubbleArt(item: ShopItem,
    /** Its place among messages one person sent in a row: the drawings on top belong to the first, those below to the last. */
    first: Boolean = true, last: Boolean = true) {
    class Place(val top: Boolean, val left: Boolean, val behind: Boolean, val size: Float, val x: Float, val y: Float, val art: List<FrameLayer>)
    private val parts = item.style.split('|')
    private val room = parts[0].split(' ').map { it.toFloat() * SMALLER }
    val fill = Brush.verticalGradient(item.shades.take(2).ifEmpty { listOf(Color.Gray, Color.Gray) })
    val words = item.shades.getOrElse(2) { Color.White }
    val edge = item.shades.getOrNull(3)
    private val all: List<Place> = frameArt(item).groupBy { it.group }.let { art ->
        parts.drop(1).mapIndexed { g, p ->
            val (at, size, x, y) = p.removePrefix("<").split(' ')
            Place(at[0] == 't', at[1] == 'l', p[0] == '<', size.toFloat() * SMALLER, x.toFloat() * SMALLER, y.toFloat() * SMALLER, art[g].orEmpty())
        }
    }
    val places = all.filter { if (it.top) first else last }
    /**
     * Room beside the words only where a large drawing stands in front; the small ones below (paws, a coin) fit under them.
     * A little room is the same for every message in a row, or the words jump from side to side.
     */
    private fun side(left: Boolean, room: Float): Float {
        // how far a drawing reaches in, and 4 to spare; 13 is there for every bubble
        fun need(list: List<Place>) = list.filter { it.left == left && !it.behind && (it.top || it.size >= 30 * SMALLER) }
            .maxOfOrNull { it.size + (if (left) it.x else -it.x) - 9 }?.coerceIn(minOf(room, 4f), room) ?: minOf(room, 4f)
        return need(all).takeIf { it <= SAME } ?: need(places)
    }
    val above = if (first) room[0].dp else 0.dp; val below = if (last) room[1].dp else 0.dp
    /** One line stands in the middle (the larger of these on both sides); several lines start where the others do. See [wornWords]. */
    val left = side(true, room[2]).dp; val right = side(false, room[3]).dp
    val least = if (places.isEmpty()) 0.dp else room[4].dp
    /** How far the drawings stick out at the sides: the same for all in a row, or their edges wouldn't line up. */
    val outLeft = all.filter { it.left }.maxOfOrNull { -it.x }?.coerceAtLeast(0f)?.dp ?: 0.dp
    val outRight = all.filter { !it.left }.maxOfOrNull { it.x }?.coerceAtLeast(0f)?.dp ?: 0.dp

    companion object {
        /** How large everything is, of what the shop's drawings say: at their full size they were louder than the words. */
        const val SMALLER = 0.85f
        /** Up to this much room is kept by the whole row. */
        private const val SAME = 11f
        private val known = HashMap<String, BubbleArt?>()
        /** Read once for each bubble, not for each message; null when this version can't draw it. */
        fun of(item: ShopItem?, first: Boolean = true, last: Boolean = true): BubbleArt? {
            if (item == null || item.kind != "bubble") return null
            return synchronized(known) { known.getOrPut(item.id + item.style.hashCode() + (item.artKey ?: item.art?.size) + first + last) { runCatching { BubbleArt(item, first, last) }.getOrNull() } }
        }
    }
}

/** The bubble this person writes in, null for the usual one. */
/** True for the newest message while its sender types more: the dots stand right under it, but it is still the last one
 *  in its row, so what is drawn below its bubble stays (it vanished as they began to type, the owner's video, 2 Jan 2027). */
val LocalDotsBelow = androidx.compose.runtime.compositionLocalOf { false }

@Composable
fun bubbleOf(profileId: String?, first: Boolean = true, last: Boolean = true): BubbleArt? = BubbleArt.of(wornBy(profileId)["bubble"], first, last)

val WornBubbleShape = RoundedCornerShape(18.dp)

private fun DrawScope.put(p: BubbleArt.Place) {
    val one = 1.dp.toPx()
    val x = if (p.left) p.x * one else size.width + (p.x - p.size) * one
    val y = if (p.top) p.y * one else size.height + (p.y - p.size) * one
    translate(x, y) { scale(p.size * one / 100f, Offset.Zero) {
        for (l in p.art) { l.fill?.let { drawPath(l.path, it, l.alpha) }; l.line?.let { drawPath(l.path, it, l.alpha, l.stroke) } }
    } }
}

/** The bubble round something: its room, its colours, and the drawings behind and in front. Goes before the clip. */
fun Modifier.wornBubble(art: BubbleArt, inChat: Boolean = true): Modifier {
    // in a chat the screen's own edge and the gap beside the picture already leave a little room
    val spare = if (inChat) 8.dp else 0.dp
    return padding(start = (art.outLeft - spare).coerceAtLeast(0.dp), end = (art.outRight - spare).coerceAtLeast(0.dp), top = art.above, bottom = art.below)
        .widthIn(min = art.least)
        .drawWithContent {
            art.places.forEach { if (it.behind) put(it) }
            val round = CornerRadius(18.dp.toPx())
            drawRoundRect(art.fill, cornerRadius = round)
            art.edge?.let { drawRoundRect(SolidColor(it), cornerRadius = round, style = Stroke(1.8.dp.toPx())) }
            drawContent()
            art.places.forEach { if (!it.behind) put(it) }
        }
}

/**
 * The words' room in their bubble. One line stands in the middle, with the same room on both sides. Several lines get only the room
 * each side needs: with a drawing at the right they had a wide empty stripe at the left (the owner saw both, 1 Jan 2027).
 * [centre]: not words (a voice message), always in the middle.
 */
fun Modifier.wornWords(art: BubbleArt, centre: Boolean = false): Modifier = layout { it, c ->
    val edge = 13.dp; val up = 8.dp.roundToPx()
    val l = (edge + art.left).roundToPx(); val r = (edge + art.right).roundToPx(); val both = maxOf(l, r)
    fun inside(room: Int) = c.copy(minWidth = 0, minHeight = 0, maxWidth = if (c.hasBoundedWidth) (c.maxWidth - room).coerceAtLeast(0) else c.maxWidth)
    val p = it.measure(inside(if (centre) 2 * both else l + r))
    val middle = centre || (p.height < 32.sp.roundToPx() && (!c.hasBoundedWidth || p.width + 2 * both <= c.maxWidth))
    val width = (p.width + if (middle) 2 * both else l + r).coerceAtLeast(c.minWidth)
    layout(width, p.height + 2 * up) { p.placeRelative(if (middle) (width - p.width) / 2 else l, up) }
}

/** Some words in the bubble, for the shop. [small]: how much smaller than in a chat. */
@Composable
fun BubbleWords(item: ShopItem, words: String, modifier: Modifier = Modifier, small: Float = 1f, first: Boolean = true, last: Boolean = true) {
    val art = BubbleArt.of(item, first, last) ?: return
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density * small, d.fontScale)) {
        Box(modifier.wornBubble(art, inChat = false).wornWords(art), contentAlignment = Alignment.Center) {
            Text(words, color = art.words, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A chat in which you write in this bubble. */
@Composable
fun BubbleTalk(item: ShopItem, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    listOf(false to "Cha at 5?", true to "Yes!", true to "Same place as last time? I'll bring the samosas", false to "Best news today").forEach { (mine, words) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
            if (mine) BubbleWords(item, words, Modifier.widthIn(max = 280.dp), first = words == "Yes!", last = words != "Yes!") else Plain(words)
        }
    }
}

@Composable
private fun Plain(words: String) = androidx.compose.material3.Surface(shape = WornBubbleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    Text(words, Modifier.padding(horizontal = 14.dp, vertical = 9.dp), style = MaterialTheme.typography.bodyLarge)
}
