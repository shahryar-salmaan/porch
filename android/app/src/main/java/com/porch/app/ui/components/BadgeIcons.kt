package com.porch.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.porch.app.R

/**
 * A badge's colourful picture (Founder, Bug hunter...). They are collected on the profile and never stand beside a name
 * (the owner's wish). The drawings are Porch's own, made by android/tools/badges.py, the same on the website.
 */
@Composable
fun BadgeArt(icon: String, size: Dp, name: String? = null, modifier: Modifier = Modifier) = Image(painterResource(badgeArt(icon)), name, modifier.size(size))

/** The same names the website uses. */
fun badgeArt(name: String): Int = when (name) {
    "crown" -> R.drawable.badge_crown
    "sprout" -> R.drawable.badge_sprout
    "bot" -> R.drawable.badge_bot
    "award" -> R.drawable.badge_award
    "trophy" -> R.drawable.badge_trophy
    "zap" -> R.drawable.badge_zap
    "bug" -> R.drawable.badge_bug
    "heart" -> R.drawable.badge_heart
    "camera" -> R.drawable.badge_camera
    "pen" -> R.drawable.badge_pen
    "music" -> R.drawable.badge_music
    "code" -> R.drawable.badge_code
    "gamepad" -> R.drawable.badge_gamepad
    "sparkles" -> R.drawable.badge_sparkles
    "flame" -> R.drawable.badge_flame
    "rocket" -> R.drawable.badge_rocket
    "shield" -> R.drawable.badge_shield
    "verified" -> R.drawable.badge_verified
    "gem" -> R.drawable.badge_gem
    "laurel" -> R.drawable.badge_laurel
    "sword" -> R.drawable.badge_sword
    "hash" -> R.drawable.badge_hash
    "cake" -> R.drawable.badge_cake
    "sun" -> R.drawable.badge_sun
    "moon" -> R.drawable.badge_moon
    "globe" -> R.drawable.badge_globe
    "book" -> R.drawable.badge_book
    "cat" -> R.drawable.badge_cat
    "ghost" -> R.drawable.badge_ghost
    // the tests' results
    "test_intj" -> R.drawable.badge_test_intj
    "test_intp" -> R.drawable.badge_test_intp
    "test_entj" -> R.drawable.badge_test_entj
    "test_entp" -> R.drawable.badge_test_entp
    "test_infj" -> R.drawable.badge_test_infj
    "test_infp" -> R.drawable.badge_test_infp
    "test_enfj" -> R.drawable.badge_test_enfj
    "test_enfp" -> R.drawable.badge_test_enfp
    "test_istj" -> R.drawable.badge_test_istj
    "test_isfj" -> R.drawable.badge_test_isfj
    "test_estj" -> R.drawable.badge_test_estj
    "test_esfj" -> R.drawable.badge_test_esfj
    "test_istp" -> R.drawable.badge_test_istp
    "test_isfp" -> R.drawable.badge_test_isfp
    "test_estp" -> R.drawable.badge_test_estp
    "test_esfp" -> R.drawable.badge_test_esfp
    "test_brain_18" -> R.drawable.badge_test_brain_18
    "test_brain_15" -> R.drawable.badge_test_brain_15
    "test_brain_11" -> R.drawable.badge_test_brain_11
    "test_brain_7" -> R.drawable.badge_test_brain_7
    "test_brain_0" -> R.drawable.badge_test_brain_0
    "test_feelings_self" -> R.drawable.badge_test_feelings_self
    "test_feelings_calm" -> R.drawable.badge_test_feelings_calm
    "test_feelings_read" -> R.drawable.badge_test_feelings_read
    "test_feelings_care" -> R.drawable.badge_test_feelings_care
    "test_feelings_bond" -> R.drawable.badge_test_feelings_bond
    else -> R.drawable.badge_star
}
