package com.porch.app

import com.porch.app.data.*
import org.junit.Assert.*
import org.junit.Test

/** The same examples as the website's tests/crash-text.test.mjs. */
class CrashTextTest {
    private val id = "01a3bd1fe4f38d7096d302b447b4ba48"
    private val crash = "Porch closed unexpectedly\nPorch 1.0.249, Android 16\nThread: main\n\njava.lang.IllegalArgumentException: Max items\niy1.q(r8-map-id-$id:3)\nd7.<init>(r8-map-id-$id:12)"
    private val short = "Porch closed unexpectedly\nPorch 1.0.249, Android 16\nThread: main\n\njava.lang.IllegalArgumentException: Max items\niy1.q(:3)\nd7.<init>(:12)\nBuild 01a3bd1fe4f3"
    private fun p(body: String, device: String) = Problem(1, "problem", body, device, createdAt = "2027-01-01T00:00:00Z", name = "Nadia")

    @Test fun withoutTheLongNumbers() { assertEquals(short, tidyCrash(crash)); assertEquals(short, tidyCrash(short)); assertEquals("Add a darker theme", tidyCrash("Add a darker theme")) }
    @Test fun inOneLine() {
        assertEquals("java.lang.IllegalArgumentException: Max items", crashInShort(crash))
        assertEquals("a.B: no", crashInShort("Porch closed unexpectedly\nPorch 1\n\nCaused by: a.B: no\nx(:1)"))
        assertNull(crashInShort("Porch closed unexpectedly")); assertNull(crashInShort("Add a darker theme"))
    }
    @Test fun copied() { assertEquals(short, problemText(p(crash, "Porch 1.0.249"))); assertEquals("Add a darker theme\n\nPorch 1.0.244", problemText(p("Add a darker theme", "Porch 1.0.244"))) }
}
