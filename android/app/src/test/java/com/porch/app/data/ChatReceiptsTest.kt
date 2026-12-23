package com.porch.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatReceiptsTest {
    private fun row(who: String, read: Long, delivered: Long = read, nick: String? = null) =
        MemberRow("c", who, lastReadId = read, lastDeliveredId = delivered, nickname = nick)

    @Test fun deliveredMarksNeverReloadTheList() {
        val b = ReceiptBook()
        b.changesList(row("them", 5), "me") { true }
        assertFalse(b.changesList(row("them", 5, delivered = 9), "me") { true })
    }

    @Test fun readingReloadsOnlyWhileTheListWaitsToSaySeen() {
        val b = ReceiptBook()
        assertFalse(b.changesList(row("them", 5), "me") { false })
        assertTrue(b.changesList(row("them", 6), "me") { true })
        assertFalse(b.changesList(row("them", 7), "me") { false })
    }

    @Test fun ownReadFromThisPhoneIsNoNewsButAnotherDeviceIs() {
        val b = ReceiptBook()
        b.changesList(row("me", 1), "me") { false }
        b.markedHere("c", 8)
        assertFalse(b.changesList(row("me", 8), "me") { false })
        assertFalse("the same row, heard twice", b.changesList(row("me", 8), "me") { false })
        assertTrue(b.changesList(row("me", 12), "me") { false })
    }

    @Test fun aNicknameChangeReloads() {
        val b = ReceiptBook()
        b.changesList(row("them", 5), "me") { false }
        assertTrue(b.changesList(row("them", 5, nick = "Bhai"), "me") { false })
    }

    @Test fun rowsUpdateMembersInPlaceAndNeverGoBack() {
        val members = listOf(ChatMember(profileId = "them", lastReadId = 5, lastDeliveredId = 7))
        assertEquals(9L, members.withRow(row("them", 9))!!.single().lastReadId)
        assertEquals(5L, members.withRow(row("them", 3))!!.single().lastReadId)
        assertSame(members, members.withRow(row("them", 3)))
        assertNull(members.withRow(row("new", 3)))
    }

    @Test fun theSameMomentIsFetchedOnceAndALaterChangeAgain() = runBlocking {
        var fetches = 0; var rev = 0; var clock = 0L
        val s = SharedLoad<Int>(keepMillis = 100, now = { clock })
        val load: suspend () -> Int = { fetches++; delay(20); fetches }
        listOf(async { s.get("me", { rev }, load) }, async { s.get("me", { rev }, load) }).awaitAll()
        assertEquals(1, fetches)
        rev++; s.get("me", { rev }, load); assertEquals(2, fetches)
        s.get("other", { rev }, load); assertEquals(3, fetches)
        clock = 200; s.get("other", { rev }, load); assertEquals(4, fetches)
    }

    @Test fun aChangeWhileFetchingIsNotMissed() = runBlocking {
        var fetches = 0; var rev = 0
        val s = SharedLoad<Int>()
        s.get("me", { rev }) { fetches++; rev++; 1 }
        s.get("me", { rev }) { fetches++; 2 }
        assertEquals(2, fetches)
    }
}
