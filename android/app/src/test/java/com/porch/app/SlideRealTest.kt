package com.porch.app
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.porch.app.ui.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sliding works over the real pages too, title bars included. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-420dpi")
class SlideRealTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    @Test fun slidesOverTheRealPages() {
        lateinit var tabs: MainTabs
        rule.mainClock.autoAdvance = false
        rule.setContent { com.porch.app.ui.theme.PorchTheme {
            val p = rememberPagerState { 3 }; val s = rememberCoroutineScope(); tabs = remember { MainTabs(p, s) }
            MainTabsPager(tabs) { when (it) { 0 -> com.porch.app.ui.people.FriendsScreen({}, {}); 1 -> com.porch.app.ui.chats.ChatsScreen({}, {}, {}); else -> com.porch.app.ui.apps.AppsScreen({}) } }
        } }
        rule.mainClock.advanceTimeBy(1000)
        for (page in 1..2) {
            rule.onAllNodes(isRoot())[0].performTouchInput { swipe(Offset(950f, 170f), Offset(130f, 170f), 200) }
            rule.mainClock.advanceTimeBy(2000)
            Assert.assertEquals(page, tabs.pager.currentPage); Assert.assertEquals(0f, tabs.pager.currentPageOffsetFraction, 0.001f)
        }
    }
}
