package com.porch.app.data

import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * A video on a post or in a chat (database update 139). The post's or message's photo is its cover, so older versions
 * show that. [until]: the day Porch deletes it, written by the database.
 */
@Serializable
data class VideoRef(val name: String, val seconds: Int = 0, val w: Int = 0, val h: Int = 0, val until: String? = null) {
    fun ended(now: Long = System.currentTimeMillis()): Boolean = until?.let(::parseInstant)?.let { it.toEpochMilli() <= now } == true
    fun toJson(): JsonObject = buildJsonObject { put("name", name); put("seconds", seconds); put("w", w); put("h", h) }
}

/** What you may still share today, and how long it stays. */
@Serializable
data class VideoRoom(
    val allowed: Boolean = true,
    @SerialName("post_days") val postDays: Int = 90,
    @SerialName("chat_days") val chatDays: Int = 30,
    @SerialName("posts_left") val postsLeft: Int = 0,
    @SerialName("chats_left") val chatsLeft: Int = 0,
    /** Null while the database doesn't know videos in stories yet (update 144). */
    @SerialName("stories_left") val storiesLeft: Int? = null,
)

/** The owner's Videos page. From chats only totals. */
@Serializable
data class OwnerVideos(
    val room: Long = 1,
    @SerialName("all_bytes") val allBytes: Long = 0,
    @SerialName("all_room") val allRoom: Long = 1,
    val places: Map<String, Place> = emptyMap(),
    val people: List<Person> = emptyList(),
    val biggest: List<Big> = emptyList(),
) {
    @Serializable data class Place(val count: Int = 0, val bytes: Long = 0, val ending: Int = 0)
    @Serializable data class Person(val id: String, val username: String = "", @SerialName("display_name") val name: String = "", @SerialName("avatar_url") val avatar: String? = null, val count: Int = 0, val bytes: Long = 0)
    @Serializable data class Big(val name: String, val bytes: Long = 0, @SerialName("post_id") val postId: Long, @SerialName("expires_at") val until: String, val username: String = "", @SerialName("display_name") val who: String = "", val seconds: Int? = null)
}

@Serializable
data class VideosCleaned(val count: Int = 0, val bytes: Long = 0, val names: List<String> = emptyList())

/** A video made ready on the phone: small, cut, with its cover. */
class ReadyVideo(val file: File, val cover: ByteArray, val seconds: Int, val w: Int, val h: Int) {
    fun forget() { file.delete() }
}

object Videos {
    const val MOST_SECONDS = 60
    /** The words of a chat's video without words of its own: older versions, the chats list and notifications show them. */
    const val WORDS = "🎥 Video"

    /** A message's own words, without [WORDS]. */
    fun words(m: Message): String = if (m.video != null && m.body.trim() == WORDS) "" else m.body

    suspend fun room(): VideoRoom = Repo.videoRoom()

    private fun newName(folder: String, kind: String = "") = "$folder/$kind${System.currentTimeMillis()}-${(100000..999999).random()}.mp4"

    /** Uploads the video, then its cover. Returns what goes with the post or message, and the cover's address. [chatId] null: for a post. */
    suspend fun upload(me: String, chatId: String?, v: ReadyVideo, progress: (Float) -> Unit, story: Boolean = false): Pair<VideoRef, String> {
        val name = newName(if (chatId == null) me else "$me/$chatId", if (story) "story-" else "")   // the database knows a story's video by its name
        FileHost.uploadVideo(if (chatId == null) "videos" else "chat-media", name, v.file) { progress(it * 0.97f) }
        val cover = Repo.uploadPhoto(me, v.cover, chatId = chatId)
        progress(1f)
        return VideoRef(name, v.seconds, v.w, v.h) to cover
    }

    /** Where to play it from: a chat's needs a link that works for ten minutes. */
    suspend fun address(v: VideoRef): String = if (v.name.count { it == '/' } == 1) FileHost.publicVideo(v.name) else FileHost.link(v.name)

    /**
     * The shrunk size and speed of a video of [w] × [h] that lasts [seconds]: at most 1280 × 720 (or upright), and about
     * 8 MB for a whole minute. Even numbers, because the phone's video part wants them.
     */
    fun shrunk(w: Int, h: Int, seconds: Int): Triple<Int, Int, Int> {
        val scale = minOf(1.0, 1280.0 / maxOf(w, h), 720.0 / minOf(w, h))
        fun even(x: Int) = maxOf(16, (x * scale / 2).toInt() * 2)
        val rate = (7.6 * 1024 * 1024 * 8 / maxOf(1, seconds) - 96_000).toInt().coerceIn(500_000, 1_900_000)
        return Triple(even(w), even(h), rate)
    }

    /** One try at making a video small: the picture's size and speed against [shrunk], and how many pictures a second. */
    class Step(val scale: Double, val rate: Double, val frames: Float) {
        private fun even(x: Int) = maxOf(16, (x * scale / 2).toInt() * 2)
        fun size(w: Int, h: Int): Pair<Int, Int> = even(w) to even(h)
    }
    val STEPS = listOf(Step(1.0, 1.0, 30f), Step(0.67, 0.65, 30f), Step(0.5, 0.45, 24f), Step(0.34, 0.3, 20f))

    /** After a fifth of the work it is clear whether the file will fit. */
    fun tooBigSoon(percent: Int, bytes: Long, most: Long): Boolean = percent in 20..90 && bytes * 100 / percent > most * 5 / 4

    /** "4.2 MB", "1.3 GB" */
    fun size(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1073741824.0)
        bytes >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
        else -> "${(bytes + 1023) / 1024} KB"
    }

    fun clock(seconds: Int) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
