package com.porch.app

import com.porch.app.ui.apps.browser.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserToolsTest {
    @Test fun kinds() {
        assertEquals(AskedKind.Picture, kindOf("https://a.com/x/Boat.JPG?w=200", null)); assertEquals(AskedKind.Video, kindOf("https://a.com/film.mp4#t=1", "*/*"))
        assertEquals(AskedKind.Video, kindOf("https://a.com/play/12", "*/*", inParts = true)); assertEquals(AskedKind.Other, kindOf("https://a.com/seg1.ts", "*/*", inParts = true))
        assertEquals(AskedKind.Picture, kindOf("https://a.com/i", "image/avif,image/webp,*/*")); assertEquals(AskedKind.Page, kindOf("https://a.com/", "text/html,application/xhtml+xml"))
    }
    @Test fun files() {
        val all = listOf(Asked("https://a.com/1.jpg", AskedKind.Picture, false), Asked("https://a.com/1.jpg", AskedKind.Picture, false), Asked("https://ad.com/2.jpg", AskedKind.Picture, true), Asked("https://a.com/f.mp4", AskedKind.Video, false), Asked("https://a.com/a.js", AskedKind.Script, false), Asked("blob:https://a.com/1", AskedKind.Video, false))
        assertEquals(listOf("https://a.com/f.mp4", "https://a.com/1.jpg"), filesIn(all).map { it.url })
    }
    @Test fun translateThereAndBack() {
        assertEquals("https://translate.google.com/translate?sl=auto&tl=bn&hl=bn&u=https%3A%2F%2Fa.com%2Fx%3Fy%3D1", translated("https://a.com/x?y=1", "bn"))
        val there = "https://my--site-example-com.translate.goog/a/b?id=3&_x_tr_sl=auto&_x_tr_tl=bn&_x_tr_hl=bn#top"
        assertEquals("https://my-site.example.com/a/b?id=3#top", untranslated(there)); assertNull(untranslated("https://a.com/"))
        assertTrue(translated(there, "en").endsWith("u=https%3A%2F%2Fmy-site.example.com%2Fa%2Fb%3Fid%3D3%23top"))
    }
    @Test fun onlyPlainSelectors() {
        assertEquals("div.ad:nth-of-type(2) > a", safeSelector("div.ad:nth-of-type(2) > a"))
        listOf("", "a{}", "a}b{color:red", "</style>", "@import x", "a;b", "a/*", "a\nb", "a".repeat(401)).forEach { assertNull(it, safeSelector(it)) }
        assertFalse(hiddenScript(listOf("a}b{")).contains("a}b{")); assertTrue(hiddenScript(listOf("#ad")).contains("#ad{display:none!important}"))
    }
    @Test fun whatAPageAnswers() {
        assertEquals(Picked("#ad", 300, 250, true), readPicked("\"{\\\"sel\\\":\\\"#ad\\\",\\\"w\\\":300,\\\"h\\\":250,\\\"top\\\":true}\""))
        listOf(null, "null", "\"{}\"", "7", "\"{\\\"sel\\\":\\\"a{\\\"}\"").forEach { assertNull(readPicked(it)) }
    }
    @Test fun saying() {
        val a = Article("Title", "", listOf(Article.Part("p", "One. ".repeat(500).trim()), Article.Part("p", " "), Article.Part("p", "End")))
        val say = toSay(a)
        assertEquals(-1, say.first().part); assertEquals(Say(2, "End"), say.last()); assertTrue(say.all { it.text.length <= 1000 }); assertEquals(a.parts[0].text, say.filter { it.part == 0 }.joinToString(" ") { it.text })
        assertEquals("bn", voiceFor("আজ সকালে বৃষ্টি")); assertNull(voiceFor("Rain this morning")); assertNull(voiceFor("12 34"))
    }
    /** A last tab with nothing in it looked like one that can't be closed (31 Dec 2026). */
    @Test fun lastEmptyTabIsNotShown() {
        val blank = Tab(false); val page = Tab(false, "https://a.com/", "A"); val home = Tab(false).apply { ahead = GoOn("A", "https://a.com/", null) }
        assertEquals(emptyList<Tab>(), tabsToShow(listOf(blank), false)); assertEquals(listOf(page), tabsToShow(listOf(page), false)); assertEquals(listOf(home), tabsToShow(listOf(home), false))
        assertEquals(listOf(blank, page), tabsToShow(listOf(blank, page), false)); assertEquals(emptyList<Tab>(), tabsToShow(listOf(blank, page), true))
    }
    @Test fun bubbleOnlyForAPageYouDidntGoBackFrom() {
        val page = Tab(false, "https://a.com/", "A")
        assertTrue(BrowserMini.waits(page, byBack = false)); assertFalse(BrowserMini.waits(page, byBack = true)); assertFalse(BrowserMini.waits(Tab(false), byBack = false))
    }
    @Test fun names() {
        val usual = "Mozilla/5.0 (Linux; Android 16; Pixel 9; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36"
        assertEquals(usual, ShowAs.Phone.name(usual)); assertFalse(ShowAs.Tablet.name(usual).contains("Mobile")); assertTrue(ShowAs.IPhone.name(usual).contains("iPhone"))
        assertEquals(Tool.USUAL.size, Tool.of(Tool.USUAL + "GoneTool").size); assertEquals("porch://apps/browser?open=https%3A%2F%2Fa.com%2F%3Fa%3D1", shortcutLink("https://a.com/?a=1"))
    }

    @Test fun `the panel starts with the person's own tools, and never what a page or a private tab can't do`() {
        val look = PanelLook(page = true, first = Tool.of(Tool.USUAL))
        assertEquals(7, firstTools(look).size)   // with "More" two full rows
        assertEquals(Tool.Computer, firstTools(look.copy(on = setOf(Tool.Computer, Tool.Text))).last()); assertEquals(8, firstTools(look.copy(on = setOf(Tool.Computer, Tool.Text))).size)
        assertEquals(listOf(Tool.Find), firstTools(look.copy(first = listOf(Tool.Find, Tool.Shield))))
        assertEquals(emptyList<Tool>(), firstTools(look.copy(private = true)).filter { it.kept })
        assertEquals(emptyList<Tool>(), firstTools(look.copy(page = false)).filter { it.page })
        assertEquals(Tool.USUAL, Tool.chosen(listOf("Share", "Note", "Read", "Find", "Computer")).map { it.name }); assertEquals(listOf(Tool.Print), Tool.chosen(listOf("Print")))
        assertEquals(Tool.USUAL, Tool.chosen(listOf("Read", "Listen", "Find", "Translate", "Share", "Note", "Save", "Text", "Computer", "Full", "Pictures")).map { it.name })
        // every tool but the ad blocker (it has its card) is behind "More"
        assertEquals(listOf(Tool.Shield), Tool.entries.filter { !it.inPanel })
    }

    @Test fun `the bar gets small going down and comes back going up or at the end`() {
        val m = BarMove(); var t = 0L; var y = 0f
        fun go(by: Float, left: Float = 5000f) { t += 400; m.moved(y, y + by, left, t); y += by }
        go(50f); assertEquals(false, m.small)          // still at the top
        go(30f); assertEquals(true, m.small)
        go(200f); go(-10f); assertEquals(true, m.small); go(-20f); assertEquals(false, m.small)
        go(60f); assertEquals(true, m.small); go(300f, left = 2f); assertEquals(false, m.small)
        go(60f, left = 100f); assertEquals(false, m.small)   // nothing much left to read: it stays
        go(60f); assertEquals(true, m.small); m.moved(y, 0f, 5000f, t + 100); assertEquals(true, m.small)   // just turned: the page settles
        m.full(); assertEquals(false, m.small)
    }

    @Test fun `hello by the hour`() = assertEquals(listOf("Good evening", "Good morning", "Good afternoon", "Good evening"), listOf(3, 5, 12, 17).map(::greeting))
}
