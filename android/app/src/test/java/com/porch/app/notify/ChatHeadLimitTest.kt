package com.porch.app.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Four chats have a head at most; a fifth takes the place of the one used longest ago. */
class ChatHeadLimitTest {
    @Test fun roomForFour() = assertNull(headToReplace(mapOf("a" to 1L, "b" to 2L, "c" to 3L), null))

    @Test fun theOldestMakesRoom() = assertEquals("b", headToReplace(mapOf("a" to 5L, "b" to 2L, "c" to 3L, "d" to 4L), null))

    @Test fun neverTheOneYouAreReading() = assertEquals("c", headToReplace(mapOf("a" to 5L, "b" to 2L, "c" to 3L, "d" to 4L), "b"))
}
