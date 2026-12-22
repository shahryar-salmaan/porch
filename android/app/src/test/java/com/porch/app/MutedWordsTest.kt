package com.porch.app

import com.porch.app.data.MutedWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MutedWordsTest {
    @Test fun wholeWordsOnlyAnyCase() {
        assertNull(MutedWords.match("What a PARTY", listOf("art")))
        assertEquals("art", MutedWords.match("Modern Art today", listOf("art")))
    }

    @Test fun hashtagsPhrasesAndBangla() {
        assertEquals("election", MutedWords.match("Big news #Election", listOf("election")))
        assertEquals("final score", MutedWords.match("the  final   score was", listOf("final score")))
        assertEquals("খেলা", MutedWords.match("আজ খেলা আছে", listOf("খেলা")))
        assertNull(MutedWords.match("খেলাধুলা", listOf("খেলা")))
        assertNull(MutedWords.match("a+b", listOf("a.b")))
    }

    @Test fun typedWordsAreTidied() = assertEquals("final score", MutedWords.clean("  #Final   Score "))
}
