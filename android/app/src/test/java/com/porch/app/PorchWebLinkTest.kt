package com.porch.app

import com.porch.app.ui.porchWebLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PorchWebLinkTest {
    private val site = "https://porch-alpha.vercel.app"

    @Test fun sharedRoutesOpenInsidePorch() {
        assertEquals("porch://u/lumi_bot", porchWebLink("$site/#/u/lumi_bot", site)?.appUri())
        assertEquals("porch://u/nadia", porchWebLink("https://porch.bd/@Nadia", site)?.appUri())
        assertEquals("porch://u/lumi_bot", porchWebLink("https://www.porch.bd/@lumi_bot/", site)?.appUri())
        assertEquals("porch://g/old-dhaka-walks", porchWebLink("https://porch.bd/g/Old-Dhaka-walks/", site)?.appUri())
        assertEquals("porch://j/ab12ab12ab12ab12ab12", porchWebLink("https://porch.bd/j/ab12ab12ab12ab12ab12", site)?.appUri())
        listOf("https://porch.bd/g/", "https://porch.bd/j/abc", "https://porch.bd/g/ab", "https://porch.bd/g/walks/x", "https://porch.bd/@", "https://porch.bd/@nadia/x", "https://porch.bd/@a..b", "https://porch.bd/get/", "https://example.com/@nadia", "http://porch.bd/@nadia").forEach { assertNull(it, porchWebLink(it, site)) }
        assertEquals("porch://p/123", porchWebLink("$site/#/p/123", site)?.appUri())
        assertEquals("porch://g/porch-news", porchWebLink("$site/#/g/porch-news", site)?.appUri())
        assertEquals("porch://u/lumi_bot", porchWebLink("$site/?utm_source=chat#/u/Lumi_Bot", site)?.appUri())
    }

    /** The old address and the new one lead to the same places, whichever this build has. */
    @Test fun everyAddressOfPorch() {
        for (mine in listOf("https://porch.bd", site)) for (a in listOf("https://porch.bd", "https://www.porch.bd", site))
            assertEquals("porch://p/123", porchWebLink("$a/#/p/123", mine)?.appUri())
        assertNull(porchWebLink("https://porch.bd.example.org/#/p/123", site)); assertNull(porchWebLink("https://notporch.bd/#/p/123", site))
    }

    @Test fun otherOriginsAndUnsupportedRoutesStayExternal() {
        listOf(
            "https://example.org/#/u/lumi_bot",
            "https://porch-alpha.vercel.app.example.org/#/u/lumi_bot",
            "http://porch-alpha.vercel.app/#/u/lumi_bot",
            "https://porch-alpha.vercel.app:444/#/u/lumi_bot",
            "https://example.org@porch-alpha.vercel.app/#/u/lumi_bot",
            "$site/#/c/private-chat",
            "$site/#/u/other/path",
            "$site/#/u/lumi%2Fbot",
            "$site/#/p/0",
            "$site/#/p/9223372036854775808",
            "$site/download#/u/lumi_bot",
        ).forEach { assertNull(it, porchWebLink(it, site)) }
    }
}
