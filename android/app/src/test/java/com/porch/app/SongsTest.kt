package com.porch.app

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.*
import com.porch.app.ui.chats.*
import com.porch.app.ui.components.*
import com.porch.app.ui.home.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Songs on notes, posts and stories (212). The same examples as supabase/tests/songs.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h800dp-xhdpi")
class SongsTest {
    private val song = Song("123", "Evening Ferry", "The Made Ups", "https://is1-ssl.mzstatic.com/a/300x300bb.jpg", "https://audio-ssl.itunes.apple.com/a.m4a", "https://music.apple.com/us/album/a/1?i=123")
    private fun row(id: Int, title: String, artist: String = "The Made Ups", clip: String = "https://audio-ssl.itunes.apple.com/a.m4a") =
        """{"trackId":$id,"trackName":"$title","artistName":"$artist","previewUrl":"$clip","artworkUrl100":"https://is1-ssl.mzstatic.com/a/100x100bb.jpg","trackViewUrl":"https://music.apple.com/us/album/a/1?i=$id"}"""

    @Test fun `Apple's answer becomes songs`() {
        val got = Songs.read("""{"resultCount":4,"results":[${row(123, "Evening Ferry")},${row(124, "evening ferry", "the made ups")},${row(125, "No Preview", clip = "")},${row(126, "Rain")}]}""")
        assertEquals(listOf("123", "126"), got.map { it.id })
        assertEquals(song, got[0])
        assertEquals(emptyList<Song>(), Songs.read("sorry"))
        assertTrue(Songs.address(" habib & co ").endsWith("&term=habib+%26+co"))
    }

    @Test fun `a song alone has words only for older apps`() {
        assertEquals("🎵 Evening Ferry · The Made Ups", Songs.words(song, 60))
        assertTrue(Songs.only("🎵 Evening Ferry · The Made Ups", song))
        assertFalse(Songs.only("Listen to this", song)); assertFalse(Songs.only("🎵 Evening Ferry · The Made Ups", null)); assertFalse(Songs.only("", song))
        val long = song.copy(title = "A".repeat(90))
        assertEquals(60, Songs.words(long, 60).let { it.codePointCount(0, it.length) })
        assertTrue(Songs.only(Songs.words(long, 60), long))
    }

    @Test fun `a story with a song stays fifteen seconds`() {
        assertEquals(15000, storyTime(Story(1, "a", song = song))); assertEquals(5000, storyTime(Story(1, "a")))
    }

    @Test fun pictures() { fakeApp(); Fake.signIn()
        val p = Fake.me
        for (dark in listOf(true, false)) {
            shot("song-note", dark) { FriendNoteBody(p, Note("9", "🎵 Evening Ferry · The Made Ups", createdAt = "2026-12-20T10:00:00Z", song = song), "", {}, false, {}, {}, {}) }
            shot("song-mynote", dark) { MyNoteBody(p, null, "on repeat today", {}, "friends", {}, false, {}, {}, song = song) }
            shot("song-pick", dark) { Column { SheetSearch("made ups", {}, "Song or artist"); SongList(listOf(song, song.copy(id = "2", title = "Rain on the Roof"), song.copy(id = "3", title = "Dhaka After Ten", artist = "Nila & The Lanterns")), null, false, "made ups") {} } }
            shot("song-post", dark) { Column { listOf(Fake.posts[0].copy(song = song), Fake.posts[0].copy(id = 77, body = "🎵 Evening Ferry · The Made Ups", imageUrl = null, additionalImageUrls = emptyList(), song = song)).forEach { PostCard(it, {}, {}, {}) } } }
        }
        val d = StoryDraft(); d.ground = Ground.Paint(listOf(androidx.compose.ui.graphics.Color(0xFF7B5CD6), androidx.compose.ui.graphics.Color(0xFFB06AB3))); d.song = song
        d.add { StoryPiece(it, "Friday at the lake") }
        shot("song-story", true) { StoryMakerPage({}, start = d) }
    }
}
