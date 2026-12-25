package com.porch.app

import com.porch.app.data.AccountBook
import com.porch.app.data.AccountSteps
import com.porch.app.data.Me
import com.porch.app.data.Profile
import com.porch.app.data.SavedAccount
import com.porch.app.data.SignIns
import com.porch.app.ui.apps.hoursMinutes
import com.porch.app.ui.chats.chatPhotoSize
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several accounts on one phone. The website has the same tests (tests/accounts.test.mjs). */
class AccountsTest {
    private fun me(id: String) = Profile(id = "p$id", username = id, displayName = id).let { Me("acc$id", listOf(it), it, null, null) }
    private fun session(id: String, key: String) = UserSession(accessToken = "t$key", refreshToken = key, expiresIn = 3600, tokenType = "bearer",
        user = UserInfo(id = "acc$id", aud = "authenticated"))

    private var file: String? = null
    private var full = false
    private val book = AccountBook({ file }, { if (full) false else { file = it; true } })
    private var inUse: UserSession? = session("a", "a1")
    private var shown: Me? = me("a")
    private var offline = false
    private val out = mutableListOf<String>()
    private val works = mutableMapOf("a1" to "a", "b1" to "b")   // keys the server still takes
    private val server = object : SignIns {
        var n = 1
        override suspend fun current() = inUse
        override suspend fun renew(key: String): UserSession? {
            if (offline) throw java.io.IOException("no internet")
            val who = works.remove(key) ?: return null
            return session(who, "$who${++n}").also { works[it.refreshToken] = who }
        }
        override suspend fun signIn(email: String, password: String) = session(email, "${email}1")
        override suspend fun signOut(session: UserSession) { out += session.refreshToken }
        override suspend fun take(session: UserSession, me: Me?) { inUse = session; shown = me }
    }
    private val steps = AccountSteps(book, server)
    private fun problem(work: suspend () -> Unit) = runBlocking { runCatching { work() }.exceptionOrNull()?.message }

    @Test fun addingKeepsYoursAndSwitchingBackNeedsNoPassword() = runBlocking {
        steps.add("b", "pass", me("a"))
        assertEquals("accb", inUse?.user?.id)
        assertEquals(listOf("acca"), steps.others("accb").map { it.id })
        steps.use("acca", me("b"))
        assertEquals("acca", inUse?.user?.id); assertEquals("pa", shown?.id)
        assertEquals(listOf("accb"), steps.others("acca").map { it.id })
        // the key was traded for a new one, and the new one is the one written down
        assertEquals(inUse?.refreshToken, book.all().first { it.id == "acca" }.session.refreshToken)
        steps.use("accb", me("a")); steps.use("acca", me("b"))   // and again
        assertEquals("acca", inUse?.user?.id)
    }
    @Test fun yourOwnAccountAgainIsRefusedAndLeavesNothingOpen() {
        assertEquals("account_same", problem { steps.add("a", "pass", me("a")) })
        assertEquals("a1", inUse?.refreshToken); assertEquals(listOf("a1"), out)
    }
    @Test fun aFullPhoneChangesNothing() {
        full = true
        assertEquals("account_not_kept", problem { steps.add("b", "pass", me("a")) })
        assertEquals("a1", inUse?.refreshToken)
    }
    @Test fun yourSignInCantBeReadSoNothingChanges() {
        book.keep(SavedAccount("accb", me("b"), session("b", "b1"))); inUse = null
        assertEquals("account_not_kept", problem { steps.use("accb", me("a")) })
        assertEquals("pa", shown?.id); assertEquals(1, steps.others("acca").size)
    }
    @Test fun offlineKeepsTheAccountForLater() {
        book.keep(SavedAccount("accb", me("b"), session("b", "b1"))); offline = true
        assertEquals("no internet", problem { steps.use("accb", me("a")) })
        assertEquals(1, steps.others("acca").size); assertEquals("a1", inUse?.refreshToken)
    }
    @Test fun anEndedSignInIsTakenOffTheList() {
        book.keep(SavedAccount("accb", me("b"), session("b", "old")))
        assertEquals("account_expired", problem { steps.use("accb", me("a")) })
        assertTrue(steps.others("acca").isEmpty()); assertEquals("a1", inUse?.refreshToken)
    }
    @Test fun fiveAtMost() {
        listOf("b", "c", "d", "e").forEach { book.keep(SavedAccount("acc$it", me(it), session(it, it))) }
        assertEquals("account_too_many", problem { steps.add("f", "pass", me("a")) })
    }
    @Test fun removingSignsItOutHereOnly() = runBlocking {
        book.keep(SavedAccount("accb", me("b"), session("b", "b1")))
        steps.forget("accb")
        assertTrue(book.all().isEmpty()); assertEquals(listOf("b2"), out); assertEquals("a1", inUse?.refreshToken)
    }

    @Test fun tallPhotosAreNarrowNotBarred() {
        assertEquals(228f to 114f, chatPhotoSize(2f, 300f))
        val (w, h) = chatPhotoSize(0.45f, 300f)   // a phone's screenshot
        assertEquals(135f, w, 0.1f); assertEquals(300f, h, 0f)
        assertEquals(228f to 260f, chatPhotoSize(0.45f, 260f, fill = true))
    }
    @Test fun timeLeftReads() {
        assertEquals("2 h 5 min", hoursMinutes(Duration.ofMinutes(125))); assertEquals("59 min", hoursMinutes(Duration.ofSeconds(3599)))
    }
}
