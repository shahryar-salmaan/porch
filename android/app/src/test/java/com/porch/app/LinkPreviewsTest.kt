package com.porch.app

import com.porch.app.data.LinkPreviews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkPreviewsTest {
    @Test fun tidiesLikeTheServer() {
        // the server keeps links as `new URL(link)` minus the #part: lower-case host, "/" for no path
        assertEquals("https://example.com/", LinkPreviews.tidy("https://Example.com#top"))
        assertEquals("https://example.com/a/b?x=1", LinkPreviews.tidy("https://example.com:443/a/b?x=1#c"))
        assertEquals("http://example.com:8080/", LinkPreviews.tidy("http://example.com:8080"))
    }

    @Test fun findsTheFirstOutsideLink() {
        assertEquals("https://news.example.org/story", LinkPreviews.firstLink("look at https://news.example.org/story. so good"))
        assertNull(LinkPreviews.firstLink("no links here"))
    }

    @Test fun linksInChats() {
        assertEquals("facebook.com/some.page", LinkPreviews.shortLink("https://www.facebook.com/some.page/?fbclid=abc&mibextid=z"))
        val site = BuildConfig.SITE_URL.trimEnd('/')
        assertEquals("a Porch link says who it is", "@nadia", LinkPreviews.shortLink("$site/#/u/nadia"))
        assertEquals("nadia", com.porch.app.ui.components.sharedProfileName(" $site/#/u/nadia "))
        assertEquals("with words it stays a message", null, com.porch.app.ui.components.sharedProfileName("look $site/#/u/nadia"))
        assertEquals("another site is not Porch", null, com.porch.app.ui.components.sharedProfileName("https://example.com/#/u/nadia"))
        assertEquals("youtube.com/watch?v=1", LinkPreviews.shortLink("https://www.youtube.com/watch?v=1&si=xyz"))
        assertEquals(42, LinkPreviews.shortLink("https://example.com/" + "a".repeat(200)).length)
        assertEquals("example.com", LinkPreviews.siteOf("https://m.example.com/x"))
        assertEquals(true, LinkPreviews.isOnlyLink(" https://example.com/x "))
        assertEquals(false, LinkPreviews.isOnlyLink("see https://example.com/x"))
        fun title(t: String) = LinkPreviews.usefulTitle(com.porch.app.data.LinkPreview(title = t))
        assertNull(title("Log in to Facebook"))
        assertNull(title("Just a moment..."))
        assertEquals("How to sign up voters", title("How to sign up voters"))
        assertNull(title("Login • Instagram"))
    }
}
