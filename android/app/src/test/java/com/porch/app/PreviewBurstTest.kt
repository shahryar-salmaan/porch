package com.porch.app

import android.view.View
import com.porch.app.notify.restoreChatPreview
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PreviewBurstTest {
    @Test fun interruptedPreviewsAlwaysReturnFullyVisibleAndCentered() {
        val view = View(RuntimeEnvironment.getApplication())
        repeat(25) {
            view.alpha = it / 25f
            view.translationX = 120f
            view.animate().alpha(0f).translationX(300f).start()
            view.restoreChatPreview()
            assertEquals(1f, view.alpha, 0f)
            assertEquals(0f, view.translationX, 0f)
        }
    }
}
