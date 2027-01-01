package com.porch.app

import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.porch.app.ui.components.MediaPick
import com.porch.app.ui.components.rememberMediaPick
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Send, Forward and Share sheets ask for a picker of one thing: Android refused that and Porch closed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MediaPickTest {
    @get:Rule val rule = createComposeRule()

    @Test fun oneThingIsFine() {
        var pick: MediaPick? = null
        rule.setContent { pick = rememberMediaPick(1, chat = true, havePhotos = false, onPhotos = {}) {} }
        rule.waitForIdle(); assertNotNull(pick)
    }
}
