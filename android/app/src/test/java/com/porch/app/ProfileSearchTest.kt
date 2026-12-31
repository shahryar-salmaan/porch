package com.porch.app

import com.porch.app.data.readSearches
import com.porch.app.data.searchKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProfileSearchTest {
    @Test fun separateKeysNeverReadTheSharedList() {
        assertNotEquals(searchKey("a"), searchKey("b"))
        val data = mapOf("search_history" to "old", searchKey("a") to "private")
        assertEquals(emptyList<String>(), readSearches(data[searchKey("b")]))
        assertEquals(listOf("private"), readSearches(data[searchKey("a")]))
    }

    @Test fun recentQueriesStayInOrderAndAreBounded() {
        val words = (1..13).map { "word$it" }
        val raw = listOf("word1", "", "word2") + words
        assertEquals(words.take(10), readSearches(raw.joinToString("\n")))
    }
}
