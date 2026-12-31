package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.porch.app.ui.apps.browser.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the Browser, with made-up pages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class BrowserShots {
    @Before fun app() { fakeApp() }
    private val kept = BrowserKept(visits = listOf(Visit("https://www.bbc.com/bengali/articles/1", "A long headline about the metro line opening in the north", 1_000_000), Visit("https://github.com/a", "Some project", 900_000)), stopped = 18_204, allowed = listOf("x.com"))
    private val nadia = Login("facebook.com", "nadia@example.com", "Rain-on-tin-roof", 1)
    @androidx.compose.runtime.Composable private fun frame(look: BarLook, typing: Boolean = false, offer: Boolean = false, body: @androidx.compose.runtime.Composable () -> Unit) = Column(Modifier.fillMaxSize()) {
        AddressBar(look, typing, "", {}, {}, {}, {}, {}, { suggestions(it, kept.marks, kept.visits) }, "Google")
        if (!typing) { Box(Modifier.weight(1f)) { body() }
            if (offer) FillBar(listOf(nadia, nadia.copy(name = "shop.nadia")), {}, {})
            BottomBar(true, false, 3, look.private, {}, {}, {}, {}, {}) }
    }
    @Test fun start() { listOf(false, true).forEach { d -> shot("browser-start", d) { frame(BarLook()) { StartPage(false, kept, {}, {}, {}, SyncStage.Elsewhere, {}, 1_100_000) } } } }
    @Test fun private() = shot("browser-private", true) { frame(BarLook(private = true)) { StartPage(true, kept, {}, {}, {}) } }
    @Test fun unsafe() = shot("browser-unsafe") { frame(BarLook("bank.example.com", false, stopped = 12)) { TroublePage(Trouble.Unsafe, "bank.example.com", {}, {}, {}, {}) } }
    @Test fun ad() = shot("browser-ad", true) { frame(BarLook("www.facebook.com", true, stopped = 7), offer = true) { TroublePage(Trouble.Ad, "ads.example.com", {}, {}, {}, {}) } }
    @Test fun typing() = shot("browser-typing", true) { frame(BarLook(), typing = true) {} }
    @Test fun phones() { shot("browser-phones") { PhonesBody(SyncStage.Off, false, null, {}, {}, {}, {}) }; shot("browser-phones-join", true) { PhonesBody(SyncStage.Elsewhere, false, "That isn't the Browser password.", {}, {}, {}, {}) }; shot("browser-phones-on", true) { PhonesBody(SyncStage.On, false, null, {}, {}, {}, {}) } }
    @Test fun passwords() = shot("browser-passwords", true) { PasswordsBody(VaultKept(listOf(nadia, Login("daraz.com.bd", "017…", "x", 1)), listOf("bank.example.com")), {}, {}, {}) }
    @Test fun settings() = shot("browser-settings", true) { BrowserSettingsBody(kept, true, {}, {}, {}, {}, {}, SyncStage.On, 4) }
    @Test fun library() = shot("browser-library") { LibraryBody(kept.copy(marks = kept.marks + Mark("https://a.com/", "Recipes", "Cooking")), true, {}, {}, {}, {}, {}) }
    @Test fun tabs() = shot("browser-tabs", true) { val t = listOf(Tab(false, "https://www.facebook.com/", "Facebook"), Tab(false), Tab(false, "https://en.wikipedia.org/", "Wikipedia"))
        TabsBody(t, t[0], false, SavedTab("https://a.com/", "A"), true, {}, {}, {}, {}, {}, {}, {}, listOf(OtherPhone("x", "Galaxy A15", listOf(SavedTab("https://www.prothomalo.com/", "Prothom Alo"))))) }
    @Test fun reading() = shot("browser-reading") { ReadingPage(Article("The quiet return of the river ferry", "By Someone", listOf(Article.Part("p", "On most mornings the first boat leaves before the light does. ".repeat(6)), Article.Part("h", "A slower road"), Article.Part("q", "People forgot how close the river is."), Article.Part("l", "Four boats a day"), Article.Part("p", "The timetable is painted by hand. ".repeat(9)))), "example.com", 100) {} }
}
