package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.WhyHere
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class WhyHereShots {
    @Before fun ready() { fakeApp(); Fake.signIn() }
    @Test fun lines() = shot("why-here", dark = true) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            for ((sign, words) in listOf(PorchIcons.Pin to "Pinned post", PorchIcons.Repost to "You reposted")) {
                WhyHere(sign, words)
                androidx.compose.foundation.layout.Row(Modifier.padding(bottom = 24.dp)) { Avatar(null, "Nadia Rahman", 42.dp); Text("Nadia Rahman", Modifier.padding(start = 12.dp)) }
            }
        }
    }
}
