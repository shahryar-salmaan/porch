package com.porch.app.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A slow server is said to be slow, and never blamed on the internet (23 Dec 2026). */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class ServerPaceTest {
    @Test fun slowUntilAQuickAnswer() = runBlocking {
        var during = false
        ServerPace.watch(slowAfter = 30, quick = 20) { delay(150); during = ServerPace.slow.value }
        assertTrue("said while waiting", during)
        assertTrue("a late answer isn't a quick one", ServerPace.slow.value)
        assertEquals("the answer", ServerPace.watch(slowAfter = 5_000, quick = 5_000) { "the answer" })
        assertFalse(ServerPace.slow.value)
        runCatching { ServerPace.watch(slowAfter = 30) { error("refused") } }
        delay(80)
        assertFalse("a quick refusal says nothing about the pace", ServerPace.slow.value)
    }

    @Test fun requestsStillGetTheirAnswer() = runBlocking {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x -> x.sendResponseHeaders(204, -1); x.close() }
        server.start()
        val http = HttpClient(OkHttp) { install(serverPace) }
        try {
            for (path in listOf("/rest/v1/notes", "/storage/v1/object/x.jpg"))
                assertEquals(204, http.get("http://127.0.0.1:${server.address.port}$path").status.value)
        } finally { http.close(); server.stop(0) }
    }

    @Test fun honestWords() {
        val busy = RuntimeException("canceling statement due to statement timeout")
        assertTrue(Errors.message(busy, online = true).startsWith("Porch is very busy"))
        assertTrue("the outbox keeps the message and tries again", Errors.isOffline(busy))
        val lost = java.io.IOException("unexpected end of stream")
        assertTrue(Errors.message(lost, online = true).startsWith("Couldn't reach Porch"))
        assertTrue(Errors.message(lost, online = false).startsWith("No internet connection"))
    }
}
