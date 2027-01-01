package com.porch.app

import com.porch.app.ui.apps.browser.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BrowserLogicTest {
    @Test fun addresses() {
        val g = SearchEngine.Google
        assertEquals("https://prothomalo.com/sports", toAddress(" prothomalo.com/sports ", g))
        assertEquals("https://x.com/", toAddress("http://X.com:80", g))
        assertEquals("https://www.google.com/search?q=weather+in+dhaka", toAddress("weather in dhaka", g))
        assertEquals("https://www.google.com/search?q=rpg&hl=en", toAddress("rpg", g, "en")); assertEquals("https://www.google.com/?hl=en", toAddress("google.com", g, "en"))
        assertEquals("https://duckduckgo.com/?q=rpg", toAddress("rpg", SearchEngine.DuckDuckGo, "en")); assertEquals("https://a.com/", toAddress("a.com", g, "en"))
        assertEquals("rpg", searchWords("https://www.google.com/search?q=rpg&hl=en"))
        assertEquals("en", tongueOf(java.util.Locale.forLanguageTag("en-BD"))); assertEquals("bn", tongueOf(java.util.Locale.forLanguageTag("bn-BD"))); assertEquals("zh-TW", tongueOf(java.util.Locale.forLanguageTag("zh-Hant-HK"))); assertNull(tongueOf(java.util.Locale.ROOT))
        assertTrue(toAddress("javascript:alert(1)", g)!!.startsWith("https://www.google.com/"))
        assertNull(toAddress("  ", g))
        listOf("file:///etc/hosts", "https://google.com@evil.com", "content://x.y/z", "https://x.com:99999/", "a b.com").forEach { assertNull(it, webAddress(it)) }
        assertEquals("evil.com", siteOf("https://google.com@evil.com/x")); assertEquals("evil.com", siteOf("https://evil.com\\@google.com/")); assertEquals("", siteOf("about:blank"))
    }
    @Test fun tracking() {
        assertEquals("https://x.com/a?id=5#top", withoutTracking("https://x.com/a?utm_source=f&id=5&fbclid=z#top"))
        assertEquals("https://x.com/a", withoutTracking("https://x.com/a?gclid=1")); assertEquals("https://x.com/#?utm_a=1", withoutTracking("https://x.com/#?utm_a=1"))
    }
    @Test fun links() {
        fun to(u: String) = going(u, "com.porch.app")
        assertEquals(Going.Here, to("https://x.com")); assertEquals(Going.Instead("https://x.com/a"), to("http://x.com:80/a"))
        listOf("file:///data", "content://com.porch.app/x", "javascript:1", "porch://chat/1", "data:text/html,x", "nothing").forEach { assertEquals(it, Going.Never, to(it)) }
        assertEquals(Going.App("tel:999"), to("tel:999"))
        // an intent may only name an address and an app; everything else in it is thrown away, and Porch itself is never opened
        assertEquals(Going.App("zoomus://join?x=1", "us.zoom.videomeetings", "https://zoom.us/j/1"), to("intent://join?x=1#Intent;scheme=zoomus;package=us.zoom.videomeetings;component=a.b/.C;S.browser_fallback_url=https%3A%2F%2Fzoom.us%2Fj%2F1;end"))
        assertEquals(Going.Never, to("intent://x#Intent;scheme=porch;end")); assertEquals(Going.Never, to("intent://x#Intent;scheme=zz;package=com.porch.app;end"))
    }
    @Test fun files() {
        assertEquals("a.pdf", safeFileName("../../a.pdf")); assertEquals("photogpj.apk", safeFileName("photo\u202Egpj.apk")); assertEquals("download", safeFileName("...")); assertEquals("2.4 MB", sizeWords(2_400_000)); assertEquals("", sizeWords(-1))
    }
    @Test fun history() {
        val v = listOf<Visit>().visited("https://a.com/", "A", 0).visited("https://a.com/", "A", 60_000).visited("https://b.com/", "", 120_000)
        assertEquals(listOf("b.com", "A"), v.map { it.title }); assertEquals(1, v.forgetSince(100_000).size); assertTrue(v.forgetSince(0).isEmpty())
        assertEquals("Today", v.byDay(LocalDate.of(1970, 1, 1), ZoneOffset.UTC).single().first)
    }
    @Test fun desktop() = assertEquals("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36",
        desktopName("Mozilla/5.0 (Linux; Android 16; Pixel 9; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36"))
    @Test fun article() {
        assertNull(readArticle(null)); assertNull(readArticle("\"{}\"")); assertNull(readArticle("<html>"))
    }

    @Test fun backGoesToTheStartPageBeforeLeaving() {
        assertEquals(BackStep.PageBefore, backStep(pageBefore = true, opener = true, empty = false, fromPorch = true))
        assertEquals(BackStep.OpenerTab, backStep(pageBefore = false, opener = true, empty = false, fromPorch = false))
        assertEquals(BackStep.Start, backStep(pageBefore = false, opener = false, empty = false, fromPorch = false))
        assertEquals(BackStep.Leave, backStep(pageBefore = false, opener = false, empty = true, fromPorch = false))
        assertEquals(BackStep.Leave, backStep(pageBefore = false, opener = false, empty = false, fromPorch = true))   // a link from a chat
    }

    @Test fun whatWasSearchedLately() {
        assertEquals("train to sylhet", searchWords("https://www.google.com/search?client=x&q=train+to+sylhet&ie=UTF-8"))
        assertEquals("রেল", searchWords("https://duckduckgo.com/?q=%E0%A6%B0%E0%A7%87%E0%A6%B2"))
        assertNull(searchWords("https://www.google.com/maps?q=dhaka")); assertNull(searchWords("https://a.com/search?q=x")); assertNull(searchWords("https://www.google.com/search?q="))
        assertEquals(listOf(Past("train"), Past("A page", "https://a.com/1")), lately(listOf(Visit("https://www.google.com/search?q=train", "train - Google Search", 3), Visit("https://a.com/1", "A page", 2), Visit("https://www.google.com/search?q=Train&start=10", "", 1))))
    }
}
