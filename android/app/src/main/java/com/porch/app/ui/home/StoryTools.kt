package com.porch.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.porch.app.data.Videos
import com.porch.app.ui.components.Cut
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay

internal class StoryTool(val icon: ImageVector, val label: String, val more: Boolean = false, val onClick: () -> Unit)

/** The tools on the right. Their names show for a moment at first, and whenever the column is open. */
@Composable
internal fun ToolColumn(tools: List<StoryTool>, modifier: Modifier = Modifier, open: Boolean = false) {
    var all by remember { mutableStateOf(open) }
    var names by remember { mutableStateOf(true) }
    LaunchedEffect(all) { names = true; if (!all) { delay(2600); names = false } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
        tools.filter { all || !it.more }.forEach { t -> ToolRow(t.icon, t.label, names, t.onClick) }
        if (tools.any { it.more }) ToolRow(if (all) PorchIcons.Less else PorchIcons.Down, if (all) "Less" else "More", names) { all = !all }
    }
}

@Composable
private fun ToolRow(icon: ImageVector, label: String, name: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(name, enter = fadeIn(), exit = fadeOut()) {
            // on a dark patch: over a white card the words couldn't be read
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 6.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 5.dp))
        }
        RoundTool(icon, label, onClick = onClick)
    }
}

@Composable
internal fun RoundTool(icon: ImageVector, label: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
    Box(modifier.size(44.dp).clip(CircleShape).background(if (on) Color.White else Color.Black.copy(alpha = 0.45f)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(23.dp), tint = if (on) Color.Black else Color.White)
    }
}

@Composable
internal fun DarkPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** A page of one tool under the picture: its name, what it offers, and Done. */
@Composable
private fun Panel(title: String, onDone: () -> Unit, left: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = Space.sm)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = Space.sm)) {
            Box(Modifier.align(Alignment.CenterStart)) { left() }
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.Center))
            TextButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterEnd)) { Text("Done", color = Color.White) }
        }
        content()
    }
}

/** What fills the space around the photo: its own colours, a colour from it, a blurred copy, or one from the row. */
@Composable
internal fun GroundPanel(d: StoryDraft, onTake: (() -> Unit)?, onDone: () -> Unit) = Panel("Background", onDone) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (d.media != null || d.postPhoto != null) {
            val full = d.fill > 1f && d.zoom >= d.fill
            if (d.media != null) RoundTool(PorchIcons.Fill, if (full) "Show the whole photo" else "Fill the screen", on = full) { d.place(if (full) 1f else d.fill) }
            if (onTake != null) RoundTool(PorchIcons.Dropper, "Take a colour from the photo", onClick = onTake)
            PaintDot(d.own, d.ground == Ground.FromPhoto, "The photo's colours") { d.ground = Ground.FromPhoto }
            if (!d.isFilm && android.os.Build.VERSION.SDK_INT >= 31) RoundTool(PorchIcons.Photo, "A soft copy of the photo", on = d.ground == Ground.Blur) { d.ground = Ground.Blur }
        }
        (d.ground as? Ground.Paint)?.takeIf { it !in GROUNDS }?.let { own -> PaintDot(own.colors, true, "Your colour") {} }
        GROUNDS.forEach { g -> PaintDot(g.colors, d.ground == g, "Colour") { d.ground = g } }
    }
}

/** The pens under the picture while you draw. */
@Composable
internal fun DrawPanel(pen: Pen, color: Color, canUndo: Boolean, onPen: (Pen) -> Unit, onColor: (Color) -> Unit, onUndo: () -> Unit, onDone: () -> Unit) =
    Panel("Draw", onDone, left = { TextButton(onClick = onUndo, enabled = canUndo) { Icon(PorchIcons.Undo, null, Modifier.size(18.dp), tint = Color.White.copy(alpha = if (canUndo) 1f else 0.4f)); Text(" Undo", color = Color.White.copy(alpha = if (canUndo) 1f else 0.4f)) } }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Pen.entries.forEach { p ->
                Box(Modifier.height(36.dp).clip(RoundedCornerShape(11.dp)).background(if (p == pen) Color.White else Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button) { onPen(p) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(p.label, color = if (p == pen) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.sm).horizontalScroll(rememberScrollState()).padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(8.dp)) { PIECE_COLORS.forEach { c -> ColorDot(c, c == color) { onColor(c) } } }
    }

/** Lies over the picture while you draw. */
@Composable
internal fun DrawPad(d: StoryDraft, pen: Pen, color: Color, width: Float) {
    val nowPen by rememberUpdatedState(pen); val nowColor by rememberUpdatedState(color); val nowWidth by rememberUpdatedState(width)
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(); down.consume()
            fun share(o: Offset) = Offset(o.x / size.width, o.y / size.height)
            val line = Ink(nowPen, nowColor, 0.022f * nowWidth).also { it.points += share(down.position); d.inks += it }
            while (true) {
                val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == down.id } ?: break
                // the places in between too, or fast lines get corners
                c.historical.forEach { line.points += share(it.position) }
                if (c.position != c.previousPosition) line.points += share(c.position)
                c.consume()
                if (!c.pressed) break
            }
        }
    })
}

/** Which part of the video goes in the story, a minute at most. */
@Composable
internal fun TrimPanel(cut: Cut, whole: Long, onCut: (Cut) -> Unit, uri: android.net.Uri? = null, at: Long = cut.from, onPeek: (Long?) -> Unit = {}, onDone: () -> Unit) = Panel("Trim", onDone) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val strip = remember(uri) { androidx.compose.runtime.mutableStateListOf<android.graphics.Bitmap?>().apply { repeat(10) { add(null) } } }
    androidx.compose.runtime.LaunchedEffect(uri) {
        if (uri != null) com.porch.app.data.attempt { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.porch.app.ui.components.VideoFrames(context, uri).use { f ->
            val v = f.about()
            for (n in strip.indices) { val b = f.at(v.ms * n / strip.size, v.w, v.h, 180, exact = false); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { strip[n] = b } }
        } } }
    }
    com.porch.app.ui.components.TrimBar(whole, cut, strip, at, cover = false, onCut, onPeek, Modifier.padding(horizontal = Space.lg))
    Text("${Videos.clock(((cut.ms + 999) / 1000).toInt())} chosen" + (if (whole > Cut.MOST) " · one minute at most" else ""), color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = Space.md))
}
