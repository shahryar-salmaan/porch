package com.porch.app.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignedInRequestsTest {
    @Test fun requestsWithOnlyThePublicKeyWait() {
        assertTrue(asksAsNobody("/rest/v1/rpc/my_chats", "Bearer anon", "anon"))
        assertTrue(asksAsNobody("/storage/v1/object/sign/chat-media/x.jpg", null, "anon"))
    }

    @Test fun signedInAndSignInRequestsGoStraightOut() {
        assertFalse(asksAsNobody("/rest/v1/notes", "Bearer a-persons-token", "anon"))
        assertFalse("renewing the sign-in must never wait for itself", asksAsNobody("/auth/v1/token", "Bearer anon", "anon"))
        assertFalse(asksAsNobody("/realtime/v1/websocket", null, "anon"))
    }

    /** Real requests to a small server here: what it gets to see, by path. */
    private fun seen(signedIn: Boolean, token: String?, path: String, sent: String?): String = kotlinx.coroutines.runBlocking {
        var got = "nothing"
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x ->
            got = x.requestHeaders["Authorization"]?.joinToString(",") ?: "none"
            x.sendResponseHeaders(200, -1); x.close()
        }
        server.start()
        val http = HttpClient(OkHttp) { install(signedInRequests("anon", { signedIn }) { token }) }
        try {
            http.get("http://127.0.0.1:${server.address.port}$path") { if (sent != null) header("Authorization", sent) }
            got
        } finally { http.close(); server.stop(0) }
    }

    @Test fun theSignInReplacesThePublicKey() {
        assertEquals("Bearer mine", seen(true, "mine", "/rest/v1/notes?select=*", "Bearer anon"))
        assertEquals("Bearer old", seen(true, "mine", "/rest/v1/notes", "Bearer old"))
        assertEquals("Bearer anon", seen(true, "mine", "/auth/v1/token", "Bearer anon"))
        assertEquals("signed out: unchanged", "Bearer anon", seen(false, "mine", "/rest/v1/notes", "Bearer anon"))
    }

    @Test fun withNoSignInItCountsAsOfflineAndNeverGoesOut() {
        val e = runCatching { seen(true, null, "/rest/v1/notes", "Bearer anon") }.exceptionOrNull()
        assertTrue("$e", e is java.io.IOException && Errors.isOffline(e))
    }
}
