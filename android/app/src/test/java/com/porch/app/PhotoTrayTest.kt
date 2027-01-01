package com.porch.app

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.porch.app.ui.chats.ChatPhotoTray
import com.porch.app.ui.chats.isGifOrSticker
import com.porch.app.ui.chats.trayFits
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-mdpi", application = android.app.Application::class)
class PhotoTrayTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theTrayGivesWayNeverTheMessageBox() {
        var box = 0; var all = 0
        rule.setContent {
            Column(Modifier.height(170.dp).onSizeChanged { all = it.height }) {
                ChatPhotoTray(listOf(Uri.parse("file:///a")), {}, {}, {}, {}, Modifier.weight(1f, fill = false))
                Box(Modifier.fillMaxWidth().height(64.dp).background(Color.Red).onSizeChanged { box = it.height })
            }
        }
        rule.waitForIdle()
        assertEquals(170, all); assertEquals(64, box)
        assertEquals(true to 112f, trayFits(400f)); assertEquals(true to 94f, trayFits(150f)); assertEquals(false to 98f, trayFits(106f))
    }

    @Test fun gifsAndStickersGoAtOnce() {
        fun b(s: String) = s.toByteArray(Charsets.ISO_8859_1)
        assertEquals(listOf(true, true, false, false), listOf("GIF89a......", "RIFF1234WEBP", "\u00FF\u00D8\u00FF.........", "\u0089PNG........").map { isGifOrSticker(b(it)) })
    }
}
