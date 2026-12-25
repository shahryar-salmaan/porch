package com.porch.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// The verified badges with a sign of their own (update 129): the usual seal with the sign cut out of it.
// The website has the same drawings (src/lib/verifiedSigns.js).

private const val SEAL = "M23 12l-2.44-2.79 .34-3.69-3.61-.82L15.4 1.5 12 2.96 8.6 1.5 6.71 4.69 3.1 5.5l.34 3.7L1 12l2.44 2.79-.34 3.7 3.61.82L8.6 22.5l3.4-1.47 3.4 1.46 1.89-3.19 3.61-.82-.34-3.69z"
private val SIGNS = mapOf(
    "figure" to "M12.00 6.80L13.47 10.38L17.33 10.67L14.38 13.17L15.29 16.93L12.00 14.90L8.71 16.93L9.62 13.17L6.67 10.67L10.53 10.38z",
    "media" to "M6.8 7.8h10.4v8.4H6.8z M8.1 9.1h3.4v2.8H8.1z M12.6 9.1h3.3v1.1h-3.3z M12.6 10.8h3.3v1.1h-3.3z M8.1 13.2h7.8v1.1H8.1z",
    "organization" to "M12 17.2l-.8-.72C8.3 13.86 6.5 12.22 6.5 10.2 6.5 8.56 7.8 7.3 9.4 7.3c1 0 1.95.46 2.6 1.18.65-.72 1.6-1.18 2.6-1.18 1.6 0 2.9 1.26 2.9 2.9 0 2.02-1.8 3.66-4.7 6.28z",
    "government" to "M12 6L17.4 8.9v1.3H6.6V8.9z M7.8 11h1.7v3.5H7.8z M11.15 11h1.7v3.5h-1.7z M14.5 11h1.7v3.5h-1.7z M6.6 15.3h10.8v1.6H6.6z",
)
// The Porch Staff badge (update 136) is Porch's logo: a white house with three dots on an orange seal, so it brings its own colours.
private const val HOUSE = "M12 6.7L17.33 10.88V15.34Q17.33 16.71 15.96 16.71H10.78L8.26 18.36L8.04 16.71Q6.67 16.71 6.67 15.34V10.88z"
private const val DOTS = "M8.8 13.1a.85 .85 0 1 0 1.7 0a.85 .85 0 1 0 -1.7 0z M11.15 13.1a.85 .85 0 1 0 1.7 0a.85 .85 0 1 0 -1.7 0z M13.5 13.1a.85 .85 0 1 0 1.7 0a.85 .85 0 1 0 -1.7 0z"
private val PorchOrange = Color(0xFFE0702F)
private val staffBadge by lazy {
    fun ImageVector.Builder.shape(path: String, color: Color) = addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(color))
    ImageVector.Builder("Porch-staff", 24.dp, 24.dp, 24f, 24f).shape(SEAL, PorchOrange).shape(HOUSE, Color.White).shape(DOTS, PorchOrange).build()
}
private val drawn = HashMap<String, ImageVector>()

internal fun verifiedIcon(kind: String): ImageVector = when (kind) {
    "identity" -> Icons.Filled.VerifiedUser
    "staff" -> staffBadge
    in SIGNS -> drawn.getOrPut(kind) {
        ImageVector.Builder("Verified-$kind", 24.dp, 24.dp, 24f, 24f)
            .addPath(PathParser().parsePathString("$SEAL ${SIGNS[kind]}").toNodes(), PathFillType.EvenOdd, fill = SolidColor(Color.Black)).build()
    }
    else -> Icons.Filled.Verified
}

internal fun verifiedColor(kind: String) = when (kind) {
    "staff" -> Color.Unspecified   // its own colours
    "official" -> Color(0xFFD4AF37)
    "identity" -> Color(0xFF12A06A)
    "media" -> Color(0xFFE5484D)
    "organization" -> Color(0xFF8B5CF6)
    "government" -> Color(0xFF5F7396)
    else -> Color(0xFF1D9BF0)
}
