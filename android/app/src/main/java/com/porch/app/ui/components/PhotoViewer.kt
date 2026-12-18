package com.porch.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.ui.theme.LikeRed
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A photo on a black screen. Pinch or double-tap to zoom, drag to look
 * around, and swipe down (or tap X) to close.
 */
@Composable
fun PhotoViewer(url: String, onDismiss: () -> Unit, footer: (@Composable () -> Unit)? = null) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val drop = remember { Animatable(0f) }   // how far it's been pulled down to close
        val scope = rememberCoroutineScope()
        val fade = (1f - abs(drop.value) / 900f).coerceIn(0.3f, 1f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade))) {
            AsyncImage(
                url, "Photo", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { tap ->
                            if (scale > 1f) { scale = 1f; offset = Offset.Zero }
                            else { scale = 2.5f; offset = (Offset(size.width / 2f, size.height / 2f) - tap) * 1.5f }
                        })
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                    .pointerInput(scale) {
                        if (scale > 1f) return@pointerInput
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (abs(drop.value) > 220f) onDismiss()
                                else scope.launch { drop.animateTo(0f, spring()) }
                            },
                        ) { _, dy -> scope.launch { drop.snapTo(drop.value + dy) } }
                    }
                    .graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y + drop.value
                    },
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp)) {
                Icon(Icons.Filled.Close, "Close", tint = Color.White)
            }
            // e.g. a post's love button, on a soft dark fade at the bottom
            if (footer != null && scale == 1f) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
            ) { footer() }
        }
    }
}

/** The big heart that pops over a photo when you double-tap it. [key] goes up by one each time. */
@Composable
fun BigHeart(key: Int, modifier: Modifier = Modifier) {
    val s = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == 0) return@LaunchedEffect
        s.snapTo(0f)
        s.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f))
        kotlinx.coroutines.delay(350)
        s.animateTo(0f, spring(stiffness = 600f))
    }
    if (s.value <= 0.01f) return
    val m = modifier.graphicsLayer { scaleX = s.value; scaleY = s.value; alpha = s.value.coerceIn(0f, 1f) }
    // your quick reaction pops up (a heart unless you chose another in Settings)
    if (com.porch.app.data.MyReactions.quickKind == "love") Icon(Icons.Filled.Favorite, null, tint = LikeRed, modifier = m.size(96.dp))
    else Text(com.porch.app.data.MyReactions.quickEmoji, fontSize = 80.sp, modifier = m)
}
