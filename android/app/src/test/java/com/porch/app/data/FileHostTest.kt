package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class FileHostTest {
    @Test fun aRefusalIsFinal() {
        assertEquals(HelperSaid.No("file_day_limit"), helperSaid(429, """{"error":"limit"}"""))
        assertEquals(HelperSaid.No("file_no_room"), helperSaid(507, """{"error":"full"}"""))
        assertEquals(HelperSaid.No("file_gone"), helperSaid(404, """{"error":"gone"}"""))
    }

    @Test fun anythingElseGoesToSupabase() {
        assertEquals(HelperSaid.Nothing(rest = true), helperSaid(404, ""))   // the helper before its update
        assertEquals(HelperSaid.Nothing(rest = true), helperSaid(502, """{"error":"busy"}"""))
        assertEquals(HelperSaid.Nothing(rest = true), helperSaid(503, "<html>"))
        assertEquals(HelperSaid.Nothing(rest = false), helperSaid(401, """{"error":"sign_in"}"""))
        assertTrue(helperSaid(200, """{"url":"https://h/x"}""") is HelperSaid.Yes)
    }

    @Test fun refusalsHavePlainWords() {
        for (why in listOf("file_too_big", "file_day_limit", "file_no_room", "file_gone", "file_not_allowed", "file_bad_type"))
            assertTrue(why, "_" !in Errors.message(FileRefused(why), online = true) && "Couldn't reach" !in Errors.message(FileRefused(why), online = true))
    }
}
