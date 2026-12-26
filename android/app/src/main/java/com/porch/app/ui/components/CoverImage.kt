package com.porch.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.porch.app.data.CoverPlace

/** A cover, filling its room. A moving one shows the part its owner chose ([CoverPlace]). */
@Composable
fun CoverImage(cover: Any, words: String?, place: CoverPlace = CoverPlace.of(cover as? String)) = Box(Modifier.fillMaxSize().clipToBounds()) {
    AsyncImage(
        if (cover is String) CoverPlace.plain(cover) else cover, words, contentScale = ContentScale.Crop,
        alignment = BiasAlignment(place.x / 50 - 1, place.y / 50 - 1),
        modifier = Modifier.fillMaxSize().graphicsLayer {
            scaleX = place.zoom; scaleY = place.zoom; transformOrigin = TransformOrigin(place.x / 100, place.y / 100)
        },
    )
}
