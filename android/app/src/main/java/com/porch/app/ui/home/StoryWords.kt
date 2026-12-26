package com.porch.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.fontNamed
import com.porch.app.ui.theme.Space

internal val PIECE_COLORS = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFF3B30, 0xFFFF9500, 0xFFFFD60A, 0xFF34C759, 0xFF00C7BE, 0xFF0A84FF, 0xFF5E5CE6, 0xFFBF5AF2, 0xFFFF6FAE, 0xFFFFD3B6, 0xFF8B5E3C, 0xFF8E8E93).map { Color(it) }

private enum class WordTool { Font, Color, Effect }

/**
 * Writing on a story: type in the middle; the slider on the left makes the words bigger; above the keyboard are the
 * fonts, colours and effects, and buttons for left, middle, right and for what is behind the words.
 */
@Composable
internal fun WordsEditor(p: StoryPiece, onMention: () -> Unit, onPlace: () -> Unit, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    var tool by remember { mutableStateOf(WordTool.Font) }
    LaunchedEffect(p) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).statusBarsPadding().navigationBarsPadding().imePadding().clickable(interactionSource = null, indication = null, onClick = onDone)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text("Done", color = Color.White, style = MaterialTheme.typography.titleMedium) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val style = pieceStyle(p)
            BasicTextField(p.text, { p.text = it.take(200) }, textStyle = style, cursorBrush = SolidColor(if (p.plate == 1) style.color else Color.White),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 44.dp).then(pieceLabel(p)).widthIn(min = 30.dp).width(IntrinsicSize.Min).focusRequester(focus),
                decorationBox = { inner ->
                    Box { edgeStyle(p, style)?.let { Text(p.text, style = it, textAlign = style.textAlign, modifier = Modifier.matchParentSize()) }; inner() }
                })
            SizeSlider(p.size, { p.size = it }, Modifier.align(Alignment.CenterStart).padding(start = 4.dp))
        }
        Row(Modifier.fillMaxWidth().height(52.dp).horizontalScroll(rememberScrollState()).padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when (tool) {
                WordTool.Font -> STORY_FONTS.forEachIndexed { n, (name, id) ->
                    val f = fontNamed(id)
                    Chip(n == p.font, { p.font = n }) { Text(name, color = if (n == p.font) Color.Black else Color.White, maxLines = 1, style = MaterialTheme.typography.bodyLarge.let { s -> if (f == null) s else s.copy(fontFamily = f.family, fontSize = (15 * f.scale).sp) }) }
                }
                WordTool.Color -> PIECE_COLORS.forEach { c -> ColorDot(c, c == p.color) { p.color = c } }
                WordTool.Effect -> Effect.entries.forEach { e -> Chip(e == p.effect, { p.effect = e }) { Text(e.label, color = if (e == p.effect) Color.Black else Color.White, style = MaterialTheme.typography.bodyLarge) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            WordButton(PorchIcons.Text, "Font", tool == WordTool.Font) { tool = WordTool.Font }
            WordButton(PorchIcons.Palette, "Colour", tool == WordTool.Color) { tool = WordTool.Color }
            WordButton(PorchIcons.Sparkles, "Effect", tool == WordTool.Effect) { tool = WordTool.Effect }
            WordButton(when (p.side) { -1 -> PorchIcons.AlignLeft; 1 -> PorchIcons.AlignRight; else -> PorchIcons.AlignMiddle }, "Left, middle or right", false) { p.side = when (p.side) { 0 -> -1; -1 -> 1; else -> 0 } }
            WordButton(PorchIcons.Label, "Behind the words", p.plate > 0) { p.plate = (p.plate + 1) % 3 }
            WordButton(PorchIcons.At, "Mention someone", false, onMention)
            WordButton(PorchIcons.Place, "Add a place", false, onPlace)
        }
    }
}

@Composable
private fun Chip(on: Boolean, onClick: () -> Unit, words: @Composable () -> Unit) = Box(
    Modifier.height(36.dp).clip(RoundedCornerShape(11.dp)).background(if (on) Color.White else Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 13.dp),
    contentAlignment = Alignment.Center,
) { words() }

@Composable
private fun WordButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Color.White.copy(alpha = 0.28f) else Color.Transparent).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center,
) { Icon(icon, label, Modifier.size(23.dp), tint = Color.White) }

/** Up is bigger. From half to three times the usual size. */
@Composable
internal fun SizeSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, from: Float = 0.5f, to: Float = 3f) {
    val now by rememberUpdatedState(value); val change by rememberUpdatedState(onChange)
    BoxWithConstraints(modifier.width(44.dp).heightIn(max = 230.dp).fillMaxHeight()) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Size" }.pointerInput(Unit) {
            var at = 0f
            detectVerticalDragGestures(onDragStart = { at = now }) { c, dy -> c.consume(); at = (at - dy / size.height * (to - from)).coerceIn(from, to); change(at) }
        }) {
            val x = size.width / 2; val top = 12.dp.toPx(); val bottom = size.height - top; val wide = 7.dp.toPx()
            drawPath(Path().apply { moveTo(x - wide, top); lineTo(x + wide, top); lineTo(x + 1.dp.toPx(), bottom); lineTo(x - 1.dp.toPx(), bottom); close() }, Color.White.copy(alpha = 0.45f))
            drawCircle(Color.White, 11.dp.toPx(), Offset(x, bottom - (bottom - top) * ((value - from) / (to - from)).coerceIn(0f, 1f)))
        }
    }
}

@Composable
internal fun ColorDot(color: Color, on: Boolean, onClick: () -> Unit) = PaintDot(listOf(color), on, "Colour", onClick)

@Composable
internal fun PaintDot(colors: List<Color>, on: Boolean, label: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (on) 34.dp else 28.dp).clip(CircleShape).background(Brush.linearGradient(if (colors.size > 1) colors else colors + colors)).border(if (on) 3.dp else 1.5.dp, Color.White, CircleShape))
    }
}
