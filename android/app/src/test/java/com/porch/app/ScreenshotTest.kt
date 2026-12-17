package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import com.porch.app.ui.components.PostCard
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @Before fun setUp() = Fake.signIn()

    @Test fun main() = shot("main") { com.porch.app.ui.MainScreen() }

    @Test fun posts() = shot("posts") {
        Column(Modifier.fillMaxWidth()) { Fake.posts.forEach { PostCard(it, {}, {}, {}) } }
    }
}
