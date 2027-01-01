package com.porch.app

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import com.porch.app.data.AppState
import com.porch.app.ui.components.PhotoButton
import com.porch.app.ui.components.PhotosFirst
import com.porch.app.ui.components.rememberMediaPick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The photo sign beside "What's new?" opens the photos, not only the keyboard (1 Jan 2027). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoButtonTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theSignAsksForPhotos() {
        fakeApp(); val asked = ArrayList<Boolean>()
        rule.setContent { com.porch.app.ui.theme.PorchTheme { LaunchedEffect(Unit) { AppState.composeRequests.collect { asked += it } }; PhotoButton() } }
        rule.onNodeWithContentDescription("Add a photo").performClick(); rule.waitForIdle()
        assertEquals(listOf(true), asked)
    }

    private fun opened(yes: Boolean): Int {
        fakeApp(); var times = 0
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { times++ }
            }
        }
        rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { PhotosFirst(yes, rememberMediaPick(4, chat = false, havePhotos = false, onPhotos = {}) {}) } }
        rule.waitForIdle()
        return times
    }

    @Test fun thePhotosOpenOnce() = assertEquals(1, opened(true))
    @Test fun writingOpensNothing() = assertEquals(0, opened(false))
}
