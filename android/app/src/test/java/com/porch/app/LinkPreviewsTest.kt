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
}
