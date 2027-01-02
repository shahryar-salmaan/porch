package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PostCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Following from a post: a quiet sign beside the dots, only where there is somebody to follow, and both can be touched apart. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FollowSignTest {
    @get:Rule val rule = createComposeRule()
    private val follow = hasContentDescription("Follow ", substring = true)

    @Test fun besideTheDots() {
        fakeApp(); Fake.signIn()
        rule.setContent { Column { PostCard(Fake.posts.first(), {}, {}, {}, canFollow = true, followsMe = false) } }
        val sign = rule.onNode(follow).assertHasClickAction().getUnclippedBoundsInRoot()
        val dots = rule.onAllNodesWithContentDescription("More options").onFirst().getUnclippedBoundsInRoot()
        val signMiddle = (sign.left + sign.right) / 2; val dotsMiddle = (dots.left + dots.right) / 2
        assertTrue("sign $signMiddle, dots $dotsMiddle", dotsMiddle - signMiddle in 30.dp..50.dp)
        assertEquals(((sign.top + sign.bottom) / 2).value, ((dots.top + dots.bottom) / 2).value, 1f)
    }

    @Test fun notForSomebodyYouFollow() {
        fakeApp(); Fake.signIn()
        rule.setContent { Column { PostCard(Fake.posts.first(), {}, {}, {}, canFollow = false, followsMe = false) } }
        assertEquals(0, rule.onAllNodes(follow).fetchSemanticsNodes().size)
    }
}
