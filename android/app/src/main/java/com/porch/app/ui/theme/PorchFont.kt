package com.porch.app.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.porch.app.R

/**
 * Inter for English letters, Noto Sans Bengali for Bangla, in the same thickness, so a sentence with both
 * looks like one font. Emoji and other scripts come from the phone. Phones before Android 10 can't
 * combine fonts, so there Bangla stays in the phone's own font.
 */
val Inter = FontFamily(
    pair(R.font.inter_regular, R.font.noto_bengali_regular, 400),
    pair(R.font.inter_medium, R.font.noto_bengali_medium, 500),
    pair(R.font.inter_semibold, R.font.noto_bengali_semibold, 600),
    pair(R.font.inter_bold, R.font.noto_bengali_bold, 700),
    pair(R.font.inter_extrabold, R.font.noto_bengali_extrabold, 800),
    pair(R.font.inter_black, R.font.noto_bengali_black, 900),
)

private fun pair(latin: Int, bangla: Int, weight: Int): Font =
    if (Build.VERSION.SDK_INT >= 29) TwoScriptFont(latin, bangla, FontWeight(weight)) else Font(latin, FontWeight(weight))

@RequiresApi(29)
private class TwoScriptFont(val latin: Int, val bangla: Int, override val weight: FontWeight) :
    AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val style = FontStyle.Normal

    private object Loader : TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface {
            val f = font as TwoScriptFont
            fun family(res: Int) = android.graphics.fonts.FontFamily.Builder(
                android.graphics.fonts.Font.Builder(context.resources, res).setWeight(f.weight.weight).build()).build()
            return Typeface.CustomFallbackBuilder(family(f.latin)).addCustomFallback(family(f.bangla))
                .setStyle(android.graphics.fonts.FontStyle(f.weight.weight, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT))
                .setSystemFallback("sans-serif").build()
        }
        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface = loadBlocking(context, font)
    }
}
