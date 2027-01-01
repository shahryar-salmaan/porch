package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.Text

private val drawn = HashMap<String, ImageVector>()   // each is built the first time it is seen, only from the screen

/** Porch's icon for what is saved as an emoji; null for an emoji somebody chose that has no icon. */
internal fun walletIcon(emoji: String): ImageVector? {
    val key = emoji.replace("\uFE0F", "")
    drawn[key]?.let { return it }
    val paths = walletIconArt[key] ?: return null
    return ImageVector.Builder("Wallet.$key", 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build().also { drawn[key] = it }
}

/** A category's sign: its icon in white on its colour; an emoji of somebody's own on a pale one. */
@Composable
internal fun WalletSign(emoji: String, color: Color, size: Dp, modifier: Modifier = Modifier) {
    val icon = walletIcon(emoji)
    Box(modifier.size(size).background(if (icon != null) color else color.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
        if (icon != null) Icon(icon, null, Modifier.size(size * 0.54f), tint = Color.White) else Text(emoji, fontSize = (size.value * 0.47f).sp)
    }
}

/** The same, small and without a circle, beside words. */
@Composable
internal fun SmallSign(emoji: String, color: Color? = null, size: Dp = 18.dp) {
    val icon = walletIcon(emoji)
    if (icon == null) Text(emoji, fontSize = (size.value * 0.85f).sp) else if (color != null) Icon(icon, null, Modifier.size(size), tint = color) else Icon(icon, null, Modifier.size(size))
}
