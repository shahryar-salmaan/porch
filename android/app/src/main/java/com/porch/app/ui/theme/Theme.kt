package com.porch.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Porch's colours: clean black and white like modern social apps, with
// Porch orange kept for small accents. Grey tones pass contrast checks.
val PorchOrange = Color(0xFFE2683A)
val LikeRed = Color(0xFFFF3040)
val RepostGreen = Color(0xFF00BA7C)
val UnreadBlue = Color(0xFF0A84FF)

private val Light = lightColorScheme(
    primary = Color(0xFF0F0F10),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDEDEF),
    onPrimaryContainer = Color(0xFF0F0F10),
    secondary = Color(0xFF3A3A3C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0F0F2),
    onSecondaryContainer = Color(0xFF0F0F10),
    tertiary = Color(0xFFB84A1E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE4D8),
    onTertiaryContainer = Color(0xFF3A1300),
    error = Color(0xFFD92D20),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E1),
    onErrorContainer = Color(0xFF410002),
    background = Color.White,
    onBackground = Color(0xFF0F0F10),
    surface = Color.White,
    onSurface = Color(0xFF0F0F10),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF6B6B70),
    outline = Color(0xFFC7C7CC),
    outlineVariant = Color(0xFFE5E5EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainer = Color(0xFFF5F5F6),
    surfaceContainerHigh = Color(0xFFF0F0F1),
    surfaceContainerHighest = Color(0xFFEAEAEC),
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color(0xFFF3F5F7),
    inversePrimary = Color(0xFFF3F5F7),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF3F5F7),
    onPrimary = Color(0xFF0A0A0A),
    primaryContainer = Color(0xFF2A2A2C),
    onPrimaryContainer = Color(0xFFF3F5F7),
    secondary = Color(0xFFC7C7CC),
    onSecondary = Color(0xFF0A0A0A),
    secondaryContainer = Color(0xFF242426),
    onSecondaryContainer = Color(0xFFF3F5F7),
    tertiary = Color(0xFFFFB692),
    onTertiary = Color(0xFF5A1C00),
    tertiaryContainer = Color(0xFF4A2412),
    onTertiaryContainer = Color(0xFFFFDBCB),
    error = Color(0xFFFF6B5E),
    onError = Color(0xFF410002),
    errorContainer = Color(0xFF5C1410),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0A0A0A),
    onBackground = Color(0xFFF3F5F7),
    surface = Color(0xFF0A0A0A),
    onSurface = Color(0xFFF3F5F7),
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF9A9A9F),
    outline = Color(0xFF48484A),
    outlineVariant = Color(0xFF262628),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF101010),
    surfaceContainer = Color(0xFF151516),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF262628),
    inverseSurface = Color(0xFFF3F5F7),
    inverseOnSurface = Color(0xFF1C1C1E),
    inversePrimary = Color(0xFF0F0F10),
)

private val PorchShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp), // menus, text fields, snackbars
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

// The system font, with a clear size scale. Headlines are a little bolder,
// which suits Material 3 Expressive.
private val base = Typography()
private val PorchType = base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
fun PorchTheme(theme: String = "system", dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        typography = PorchType,
        shapes = PorchShapes,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

/** Spacing steps used everywhere, so screens line up. */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}
