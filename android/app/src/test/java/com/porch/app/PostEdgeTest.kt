package com.porch.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.POST_GAP
import com.porch.app.ui.components.POST_PICTURE
import com.porch.app.ui.components.fromTheEdge
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A photo in a post starts under the picture, as wide as the post, and what stands there can be tapped up to the edge. */
@RunWith(RobolectricTestRunner::class)
class PostEdgeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `starts at the edge and can be tapped there`() {
        var photo = 0; var post = 0
        rule.setContent {
            Column(Modifier.width(300.dp).testTag("post").clickable { post++ }) {
                Row {
                    Spacer(Modifier.size(POST_PICTURE)); Spacer(Modifier.width(POST_GAP))
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fromTheEdge(false).fillMaxWidth().height(40.dp).testTag("words"))
                        Box(Modifier.fromTheEdge(true)) { Box(Modifier.fillMaxWidth().height(60.dp).testTag("photo").clickable { photo++ }) }
                    }
                }
            }
        }
        rule.onNodeWithTag("photo").assertLeftPositionInRootIsEqualTo(0.dp).assertWidthIsEqualTo(300.dp).assertTopPositionInRootIsEqualTo(40.dp)
        rule.onNodeWithTag("words", useUnmergedTree = true).assertLeftPositionInRootIsEqualTo(POST_PICTURE + POST_GAP)
        rule.onNodeWithTag("photo").performTouchInput { click(Offset(3f, 20f)) }
        assertEquals(1 to 0, photo to post)
    }
}
