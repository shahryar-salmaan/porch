package com.porch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    private val frames = (1..80).joinToString("\n") { "\tat a.b.c$it.run(SourceFile:$it)" }
    private val text = "Porch 1.0.248 (10000248), Android 12 (API 31), Xiaomi Something\nThread: main\n\n" +
        "java.lang.RuntimeException: outer\n$frames\nCaused by: kotlinx.SerializationException: Unexpected JSON token at offset 4\nJSON input: {\"body\":\"a secret\"}\n" +
        "\tat x.y.Real.cause(SourceFile:7)\n\t... 12 more\n"

    @Test fun `a crash fits a problem report, with the real cause first`() {
        val s = shortCrash(text)
        assertTrue(s.length <= 1900)
        assertTrue(s.startsWith("Porch closed unexpectedly\nPorch 1.0.248"))
        assertTrue(s.contains("x.y.Real.cause(SourceFile:7)"))
        assertTrue(s.indexOf("Caused by:") < s.indexOf("RuntimeException: outer"))
        assertFalse(s.contains("a secret")); assertFalse(s.contains("more"))
        assertTrue(shortCrash(text.replace("a.b.c", "a.very.long.name.of.a.package.that.goes.on.and.on.and.on.and.on.and.on.")).length <= 1900)
    }
    @Test fun `what an error quotes on the same line is left out too`() {
        val one = "Porch 1\n\nkotlinx.SerializationException: bad JSON input: {\"body\":\"hello\"}\n\tat a.b(C:1)"
        assertEquals("Porch closed unexpectedly\nPorch 1\n\nkotlinx.SerializationException: bad\na.b(C:1)", shortCrash(one))
    }
}
