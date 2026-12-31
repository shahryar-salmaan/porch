package com.porch.app

import com.porch.app.ui.apps.browser.AdList
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AdBlockerTest {
    private val list = AdList(File("src/main/assets/adblock.txt").readText().lineSequence())
    @Test fun `ad sites and what belongs to them`() { listOf("doubleclick.net", "ad.doubleclick.net", "AD.DoubleClick.net.").forEach { assertTrue(it, list.has(it)) } }
    @Test fun `never the sites people use`() = listOf("facebook.com", "www.facebook.com", "google.com", "youtube.com", "prothomalo.com", "bkash.com", "nagad.com.bd", "wikipedia.org", "porch.bd", "cloudflare.com", "cloudfront.net", "gstatic.com",
        "daraz.com.bd", "supabase.co", "github.com", "notdoubleclick.net", "com", "").forEach { assertFalse(it, list.has(it)) }
}
