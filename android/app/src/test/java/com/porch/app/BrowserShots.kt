package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    @androidx.compose.runtime.Composable private fun frame(look: BarLook, start: Boolean = false, offer: Boolean = false, small: Boolean = false, body: @androidx.compose.runtime.Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(bottom = if (small) 0.dp else BAR_ROOM)) { Box(Modifier.weight(1f)) { body() }; if (offer) FillBar(listOf(nadia, nadia.copy(name = "shop.nadia")), {}, {}) }
        BottomBar(look, 3, start, BarPlace(!small), {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }
    private val acts = PanelActs({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    private val look = PanelLook(page = true, title = "A long headline about the metro line opening in the north", url = "https://www.bbc.com/bengali/articles/1", marked = true, back = true, stopped = 12, first = Tool.of(Tool.USUAL), on = setOf(Tool.Computer))
    @androidx.compose.runtime.Composable private fun words() = androidx.compose.foundation.layout.Column { repeat(30) { com.porch.app.ui.components.Text("The boat leaves before the light does, line $it.", Modifier.padding(8.dp)) } }
    private fun page() = android.graphics.Bitmap.createBitmap(260, 420, android.graphics.Bitmap.Config.ARGB_8888).apply { android.graphics.Canvas(this).run { drawColor(0xFFF4EFE6.toInt()); drawRect(0f, 0f, 260f, 60f, android.graphics.Paint().apply { color = 0xFF1E6F5C.toInt() }) } }
    @Test fun start() { listOf(false, true).forEach { d -> shot("browser-start", d) { frame(BarLook(), start = true) { StartPage(false, kept, {}, {}, {}, {}, GoOn("A long headline about the metro line opening in the north", "https://www.bbc.com/bengali/articles/1", page()), now = 1_100_000, hour = 9) } } } }
    @Test fun elsewhere() = shot("browser-start-elsewhere", true) { frame(BarLook(), start = true) { StartPage(false, kept, {}, {}, {}, {}, GoOn("Some project", "https://github.com/a"), sync = SyncStage.Elsewhere, now = 1_100_000, hour = 9) } }
    @Test fun keep() { shot("browser-start-keep", true) { frame(BarLook(), start = true) { StartPage(false, kept, {}, {}, {}, {}, GoOn("Some project", "https://github.com/a"), sync = SyncStage.Off, now = 1_100_000, hour = 9) } }
        shot("browser-keep-sheet", true) { KeepSheet({}, {}) } }
    @Test fun panel() { listOf(false, true).forEach { d -> shot("browser-panel", d) { Column(Modifier.padding(top = 20.dp)) { PanelBody(look, acts) {} } } }
        shot("browser-panel-more", true) { PanelBody(look, acts, more = true) {} }; shot("browser-panel-choose", true) { PanelBody(look, acts, more = true, choose = true) {} }
        shot("browser-panel-start", true) { PanelBody(PanelLook(page = false, apart = false), acts) {} }; shot("browser-panel-let", true) { PanelBody(look.copy(blocking = false, private = true, marked = false), acts) {} } }
    @Test fun stoppedPill() = listOf(false, true).forEach { d -> shot("browser-popup", d) { frame(BarLook("films.example.com", true)) { Box(Modifier.fillMaxSize()) { words(); StoppedPill(d, "win-a-phone.example.xyz", 0.dp, {}, {}) } } } }
    @Test fun small() = shot("browser-small") { frame(BarLook("en.wikipedia.org", true), small = true) { words() } }
    @Test fun private() = shot("browser-private", true) { frame(BarLook(private = true), start = true) { StartPage(true, kept, {}, {}, {}) } }
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    @Test fun bar() { shot("browser-bar-small") { frame(BarLook("en.wikipedia.org", true)) { words() } }; shot("browser-bar-long", true) { frame(BarLook("a-very-long-name.of-a-site.example.com", true, loading = true, progress = 40, private = true)) { words() } }; shot("browser-panel-small", true) { PanelBody(look, acts) {} } }
    @Test fun unsafe() = shot("browser-unsafe") { frame(BarLook("bank.example.com", false)) { TroublePage(Trouble.Unsafe, "bank.example.com", {}, {}, {}, {}) } }
    @Test fun ad() = shot("browser-ad", true) { frame(BarLook("www.facebook.com", true), offer = true) { TroublePage(Trouble.Ad, "ads.example.com", {}, {}, {}, {}) } }
    @Test fun typing() = shot("browser-typing", true) { Typing("", {}, {}, { suggestions(it, kept.marks, kept.visits) }, "Google", lately(listOf(Visit("https://www.google.com/search?q=train+to+sylhet", "", 3)) + kept.visits), { "copied" }) }
    @Test fun phones() { shot("browser-phones") { PhonesBody(SyncStage.Off, false, null, {}, {}, {}, {}) }; shot("browser-phones-join", true) { PhonesBody(SyncStage.Elsewhere, false, "That isn't the code. 4 tries left.", {}, {}, {}, {}) }; shot("browser-code", true) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) { CodeBoxes("4927", "Code", false, true) {} } }; shot("browser-phones-on", true) { PhonesBody(SyncStage.On, false, null, {}, {}, {}, {}) } }
    @Test fun passwords() = shot("browser-passwords", true) { PasswordsBody(VaultKept(listOf(nadia, Login("daraz.com.bd", "017…", "x", 1)), listOf("bank.example.com")), {}, {}, {}) }
    @Test fun settings() = shot("browser-settings", true) { BrowserSettingsBody(kept, true, {}, {}, {}, {}, {}, SyncStage.On, 4) }
    @Test fun library() = shot("browser-library") { LibraryBody(kept.copy(marks = kept.marks + Mark("https://a.com/", "Recipes", "Cooking")), true, {}, {}, {}, {}, {}) }
    @Test fun tabs() = shot("browser-tabs", true) { val t = listOf(Tab(false, "https://www.facebook.com/", "Facebook"), Tab(false), Tab(false, "https://en.wikipedia.org/", "Wikipedia").apply { picture = page() }, Tab(false, "https://a.com/", "A"), Tab(false, "https://b.com/", "B"))
        TabsBody(t, t[0], false, SavedTab("https://a.com/", "A"), true, {}, {}, {}, {}, {}, {}, {}, listOf(OtherPhone("x", "Galaxy A15", listOf(SavedTab("https://www.prothomalo.com/", "Prothom Alo"))))) }
    @Test fun reading() = shot("browser-reading") { ReadingPage(Article("The quiet return of the river ferry", "By Someone", listOf(Article.Part("p", "On most mornings the first boat leaves before the light does. ".repeat(6)), Article.Part("h", "A slower road"), Article.Part("q", "People forgot how close the river is."), Article.Part("l", "Four boats a day"), Article.Part("p", "The timetable is painted by hand. ".repeat(9)))), "example.com", 100) {} }
    private val asked = listOf(Asked("https://news.example.com/a", AskedKind.Page, false), Asked("https://news.example.com/films/river%20ferry.mp4", AskedKind.Video, false), Asked("https://news.example.com/img/boat.jpg?w=3", AskedKind.Picture, false), Asked("https://ads.example.net/x.js", AskedKind.Script, true))
    @Test fun log() = shot("browser-log", true) { LogBody(asked) {} }
    @Test fun files() = shot("browser-files", true) { FilesBody(filesIn(asked), {}, {}) }
    @Test fun source() = shot("browser-source", true) { SourcePage("<!doctype html>\n<html lang=\"en\">\n<head>\n  <title>A page</title>\n</head>\n<body>\n  <h1>Hello</h1>\n</body>\n</html>") {} }
    @Test fun saved() = shot("browser-saved", true) { SavedBody(listOf(SavedPage("1", "https://en.wikipedia.org/wiki/Ferry", "Ferry", 1, 1_400_000), SavedPage("2", "https://a.com/", "Rice pudding", 1, 90_000)), {}, {}, {}) }
    @Test fun hiding() = shot("browser-hide", true) { Column { PickBar(null, 2, {}, {}, {}, {}); PickBar(Picked("a", 3, 3), 0, {}, {}, {}, {}); ListenBar(true, 1.25f, {}, {}, {}); TextSizeRow(115) {} } }
    @Test fun noTabs() = shot("browser-no-tabs", true) { TabsBody(emptyList(), Tab(false), false, SavedTab("https://a.com/", "A"), true, {}, {}, {}, {}, {}, {}, {}) }
    @Test fun mini() = listOf(false, true).forEach { d -> shot("browser-mini", d) { Column { listOf(true, false).forEach { w -> MiniPill(Tab(false, "https://en.wikipedia.org/wiki/Ferry", "Ferry"), w, {}, {}); MiniPill(Tab(true, "https://a.com/", "A"), w, {}, {}) } } } }
}
