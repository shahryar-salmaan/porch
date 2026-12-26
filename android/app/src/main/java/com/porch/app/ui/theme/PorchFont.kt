package com.porch.app.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.porch.app.R

/**
 * TikTok Sans: TikTok's own font, free for everyone to use (Open Font License, in assets/fonts). Made smaller
 * (Latin, Greek and Cyrillic letters only). Bangla, every other script and emoji come from the phone's own fonts.
 * The website has the same one in public/fonts.
 */
val PorchFont = FontFamily(
    Font(R.font.tiktok_regular, FontWeight.Normal),
    Font(R.font.tiktok_medium, FontWeight.Medium),
    Font(R.font.tiktok_semibold, FontWeight.SemiBold),
    Font(R.font.tiktok_bold, FontWeight.Bold),
    Font(R.font.tiktok_extrabold, FontWeight.ExtraBold),
    Font(R.font.tiktok_black, FontWeight.Black),
)
