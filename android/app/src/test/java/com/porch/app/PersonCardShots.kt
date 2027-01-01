package com.porch.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatMember
import com.porch.app.data.MiniProfile
import com.porch.app.ui.chats.PersonAction
import com.porch.app.ui.chats.PersonCardBody
import com.porch.app.ui.components.PorchIcons
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h500dp-xxhdpi")
class PersonCardShots {
    @Before fun start() { fakeApp(); Fake.signIn() }
    @Test fun card() = listOf(false, true).forEach { dark -> shot("person-card", dark) {
        fun a(i: androidx.compose.ui.graphics.vector.ImageVector, l: String, d: Boolean = false) = PersonAction(i, l, d) {}
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { androidx.compose.foundation.layout.Box(Modifier.padding(top = 24.dp)) {
            PersonCardBody(ChatMember(profileId = "n", role = "admin", profile = MiniProfile(id = "n", username = "nadia", displayName = "Nadia Rahman")),
                listOf(a(PorchIcons.Message, "Message"), a(PorchIcons.Call, "Call"), a(PorchIcons.At, "Mention"), a(PorchIcons.Person, "Profile")),
                listOf(a(PorchIcons.RemovePerson, "Remove as admin"), a(PorchIcons.Star, "Make group creator"), a(PorchIcons.Leave, "Remove from group", true), a(PorchIcons.Block, "Block", true)))
        } }
    } }
}
