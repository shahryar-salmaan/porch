package com.porch.app

import com.porch.app.ui.porchWebLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PorchWebLinkTest {
    private val site = "https://porch-alpha.vercel.app"

    @Test fun sharedRoutesOpenInsidePorch() {
        assertEquals("porch://u/lumi_bot", porchWebLink("$site/#/u/lumi_bot", site)?.appUri())
        assertEquals("porch://p/123", porchWebLink("$site/#/p/123", site)?.appUri())
        assertEquals("porch://g/porch-news", porchWebLink("$site/#/g/porch-news", site)?.appUri())
        assertEquals("porch://u/lumi_bot", porchWebLink("$site/?utm_source=chat#/u/Lumi_Bot", site)?.appUri())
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
