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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.data.ShopItem

/**
 * A chat bubble from the shop (update 138): a box that grows with the words, with drawings at its corners. What its
 * style and colours mean is at the top of supabase/tools/shop_bubbles.py. The website draws the same (WornBubble.jsx).
 */
class BubbleArt(item: ShopItem) {
    class Place(val top: Boolean, val left: Boolean, val behind: Boolean, val size: Float, val x: Float, val y: Float, val art: List<FrameLayer>)
    private val parts = item.style.split('|')
    private val room = parts[0].split(' ').map { it.toFloat() }
    val above = room[0].dp; val below = room[1].dp; val left = room[2].dp; val right = room[3].dp; val least = room[4].dp
    val fill = Brush.verticalGradient(item.shades.take(2).ifEmpty { listOf(Color.Gray, Color.Gray) })
    val words = item.shades.getOrElse(2) { Color.White }
    val edge = item.shades.getOrNull(3)
    val places: List<Place> = frameArt(item).groupBy { it.group }.let { art ->
        parts.drop(1).mapIndexed { g, p ->
            val (at, size, x, y) = p.removePrefix("<").split(' ')
            Place(at[0] == 't', at[1] == 'l', p[0] == '<', size.toFloat(), x.toFloat(), y.toFloat(), art[g].orEmpty())
        }
    }
    /** How far the drawings stick out at the sides. */
    val outLeft = places.filter { it.left }.maxOfOrNull { -it.x }?.coerceAtLeast(0f)?.dp ?: 0.dp
    val outRight = places.filter { !it.left }.maxOfOrNull { it.x }?.coerceAtLeast(0f)?.dp ?: 0.dp

    companion object {
        private val known = HashMap<String, BubbleArt?>()
        /** Read once for each bubble, not for each message; null when this version can't draw it. */
        fun of(item: ShopItem?): BubbleArt? {
            if (item == null || item.kind != "bubble") return null
            return synchronized(known) { known.getOrPut(item.id + item.style.hashCode() + (item.artKey ?: item.art?.size)) { runCatching { BubbleArt(item) }.getOrNull() } }
        }
    }
}

/** The bubble this person writes in, null for the usual one. */
@Composable
fun bubbleOf(profileId: String?): BubbleArt? = BubbleArt.of(wornBy(profileId)["bubble"])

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

/** Some words in the bubble, for the shop. [small]: how much smaller than in a chat. */
@Composable
fun BubbleWords(item: ShopItem, words: String, modifier: Modifier = Modifier, small: Float = 1f) {
    val art = BubbleArt.of(item) ?: return
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density * small, d.fontScale)) {
        Box(modifier.wornBubble(art, inChat = false).padding(start = 13.dp + art.left, end = 13.dp + art.right, top = 8.dp, bottom = 8.dp), contentAlignment = Alignment.CenterStart) {
            Text(words, color = art.words, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A chat in which you write in this bubble. */
@Composable
fun BubbleTalk(item: ShopItem, modifier: Modifier = Modifier) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    listOf(false to "Cha at 5?", true to "Yes!", true to "Same place as last time? I'll bring the samosas", false to "Best news today").forEach { (mine, words) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
            if (mine) BubbleWords(item, words, Modifier.widthIn(max = 280.dp)) else Plain(words)
        }
    }
}

@Composable
private fun Plain(words: String) = androidx.compose.material3.Surface(shape = WornBubbleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    Text(words, Modifier.padding(horizontal = 14.dp, vertical = 9.dp), style = MaterialTheme.typography.bodyLarge)
}
