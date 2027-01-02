package com.porch.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Shapes of the rows Porch's database sends. Names match the database columns.

@Serializable
data class Profile(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    val bio: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("cover_url") val coverUrl: String? = null,
    val verified: String? = null,
    @SerialName("is_bot") val isBot: Boolean = false,
    @SerialName("is_page") val isPage: Boolean = false,
    @SerialName("page_category") val pageCategory: String = "",
    @SerialName("is_founder") val isFounder: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    val status: String = "auto",
    val activity: String = "",
    @SerialName("status_visibility") val statusVisibility: String = "friends",
    @SerialName("share_app_activity") val shareAppActivity: Boolean = false,
    @SerialName("message_privacy") val messagePrivacy: String = "everyone",
    @SerialName("follow_privacy") val followPrivacy: String = "everyone",
    /** Who can see your friends list / your followers and following: everyone, friends or only_me. */
    @SerialName("friends_list_visibility") val friendsListVisibility: String = "everyone",
    @SerialName("follows_list_visibility") val followsListVisibility: String = "everyone",
    /** Who new posts are shared with unless you pick otherwise: public, friends, fof or only_me. */
    @SerialName("default_audience") val defaultAudience: String = "public",
    /** How far this person's posts reach in For You (staff set it; 1 is normal). */
    val reach: Float = 1f,
    @SerialName("review_tags") val reviewTags: Boolean = false,
    @SerialName("share_tags") val shareTags: Boolean = true,
    /** Only friends and approved followers see posts, stories and details (update 012). */
    @SerialName("is_private") val isPrivate: Boolean = false,
    /** Whether porch.bd/@name is open to people without an account; null before database update 173. */
    @SerialName("web_page") val webPage: Boolean? = null,
)

/** Small profile shape used inside other rows. */
@Serializable
data class MiniProfile(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    @SerialName("is_bot") val isBot: Boolean = false,
)

@Serializable
data class OwnedProfileRow(
    @SerialName("is_main") val isMain: Boolean = false,
    val profile: Profile? = null,
)

@Serializable
data class PageAdminRow(val role: String = "admin", val page: Profile? = null)

@Serializable
data class StaffInfo(val role: String? = null, val permissions: List<String> = emptyList())

@Serializable
data class FeedPost(
    val id: Long,
    val body: String = "",
    val audience: String = "public",
    @SerialName("bookmark_id") val bookmarkId: Long? = null,
    val collection: String? = null,   // 090: only in Saved posts
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("additional_image_urls") val additionalImageUrls: List<String> = emptyList(),
    @SerialName("created_at") val createdAt: String,
    @SerialName("community_id") val communityId: String? = null,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_username") val authorUsername: String = "",
    @SerialName("author_name") val authorName: String = "",
    @SerialName("author_avatar") val authorAvatar: String? = null,
    @SerialName("author_verified") val authorVerified: String? = null,
    @SerialName("author_is_bot") val authorIsBot: Boolean = false,
    @SerialName("author_is_page") val authorIsPage: Boolean = false,
    @SerialName("like_count") val likeCount: Long = 0,
    @SerialName("comment_count") val commentCount: Long = 0,
    @SerialName("repost_count") val repostCount: Long = 0,
    @SerialName("liked_by_me") val likedByMe: Boolean = false,
    @SerialName("reposted_by_me") val repostedByMe: Boolean = false,
    // added by database update 006 (older databases leave these empty)
    @SerialName("my_reaction") val myReaction: String? = null,
    @SerialName("top_reactions") val topReactions: List<String> = emptyList(),
    @SerialName("hidden_from_profile") val hiddenFromProfile: Boolean = false,
    val feeling: String? = null,
    val location: String? = null,
    @SerialName("quote_of") val quoteOf: Long? = null,
    val boost: Float = 1f,
    val tagged: List<TagRef> = emptyList(),
    // database update 022: when the author last changed the text
    @SerialName("edited_at") val editedAt: String? = null,
    /** Database update 056: the post's poll, if it has one. */
    val poll: PollView? = null,
    /** Database update 139: a video; [imageUrl] is its cover. */
    val video: VideoRef? = null,
    /** Database update 212: a song with it. */
    val song: Song? = null,
    /** Database update 098: coins people gave this post. */
    @SerialName("gift_coins") val giftCoins: Long = 0,
    /** For You (110): seen on an earlier visit; seen, with new comments since; when this visit began. */
    val again: Boolean = false,
    val back: Boolean = false,
    @SerialName("ranked_at") val rankedAt: String? = null,
    /** It makes sense to ask "Interested?" about it (112). */
    val ask: Boolean = false,
    /** In the feeds (183): one comment to read under the post. */
    val peek: CommentPeek? = null,
    /** You follow few people (183): For You offers some a little way down. */
    @SerialName("few_followed") val fewFollowed: Boolean = false,
    /** On a profile: shown because this person reposted it (when, and who). */
    @kotlinx.serialization.Transient val repostedBy: TagRef? = null,
    @kotlinx.serialization.Transient val repostedAt: String? = null,
    @kotlinx.serialization.Transient val loadedAt: LoadedAt = LoadedAt(),
) {
    val photoUrls: List<String> get() = listOfNotNull(imageUrl) + additionalImageUrls
}

@Serializable
data class TagRef(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
)

/** One comment under a post in the feeds (183), cut to one line. */
@Serializable
data class CommentPeek(val id: Long, @SerialName("author_id") val authorId: String, val username: String = "", val name: String = "", val avatar: String? = null, val text: String = "")

/** One person's reaction to a post. */
@Serializable
data class PostReaction(
    @SerialName("profile_id") val profileId: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val kind: String = "love",
)

/** Someone you know who is connected to a profile ("Friends with ..."). */
@Serializable
data class MutualRow(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val relation: String = "follows",
)

@Serializable
data class MessageReaction(
    @SerialName("message_id") val messageId: Long,
    @SerialName("profile_id") val profileId: String,
    val emoji: String,
)

/** Reactions, in the same order as on the website. */
// Hearts are the default; old "like" reactions show as hearts too.
// Since database update 016 a reaction can also be any emoji, saved as the emoji itself.
/** For You reach levels staff can pick: 0 hides, 0.1 shows last (under everything), 1 is normal. */
val REACH_LEVELS = listOf(0f to "Hidden", 0.1f to "Show last", 0.5f to "Less", 1f to "Normal", 2f to "More", 3f to "Much more")

val REACTIONS = listOf("love" to "❤️", "haha" to "😆", "wow" to "😮", "sad" to "😢", "angry" to "😡")
fun reactionEmoji(kind: String?) = REACTIONS.firstOrNull { it.first == kind }?.second
    ?: if (kind.isNullOrEmpty() || kind == "like") "❤️" else kind
fun reactionName(kind: String?) = when (kind) {
    null, "", "like", "love" -> "Love"; "haha" -> "Haha"; "wow" -> "Wow"; "sad" -> "Sad"; "angry" -> "Angry"; else -> kind
}
/** What gets saved: the old names for the five built-in emojis (older app versions understand them), else the emoji. */
fun reactionKind(emoji: String) = REACTIONS.firstOrNull { it.second == emoji }?.first ?: emoji

@Serializable
data class Comment(
    val id: Long,
    @SerialName("post_id") val postId: Long,
    @SerialName("author_id") val authorId: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    val author: MiniProfile? = null,
    @SerialName("edited_at") val editedAt: String? = null,
    /** The comment this one answers (database update 015); replies sit under it. */
    @SerialName("reply_to") val replyTo: Long? = null,
    /** A photo with the comment (database update 128); while it's being posted, the picture on this phone. */
    @SerialName("image_url") val imageUrl: String? = null,
    /** Who reacted, from the same answer: asked for afterwards they put the comments in another order on the screen. */
    @SerialName("comment_reactions") val reactions: List<CommentReaction> = emptyList(),
    // only on this phone: shown at once while it's still being saved, or if saving failed
    @kotlinx.serialization.Transient val pending: Boolean = false,
    @kotlinx.serialization.Transient val failed: Boolean = false,
)

/** Someone's reaction to a comment (database update 015). */
@Serializable
data class CommentReaction(
    @SerialName("comment_id") val commentId: Long,
    @SerialName("profile_id") val profileId: String,
    val emoji: String,
)

@Serializable
data class Suggestion(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val reason: String? = null,
    @SerialName("reason_name") val reasonName: String? = null,
    @SerialName("mutual_count") val mutualCount: Int = 0,
)

@Serializable
data class FriendRow(
    val relation: String,
    val since: String? = null,
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    @SerialName("is_bot") val isBot: Boolean = false,
    val bio: String = "",
)

@Serializable
data class SearchResult(
    val kind: String,
    val id: String,
    val title: String = "",
    val subtitle: String? = null,
    val body: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val verified: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val extra: JsonObject? = null,
) {
    val isBot: Boolean get() = (extra?.get("is_bot") as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
}

@Serializable
data class NotificationRow(
    val id: Long,
    val kind: String,
    val read: Boolean = false,
    @SerialName("created_at") val createdAt: String,
    @SerialName("post_id") val postId: Long? = null,
    @SerialName("chat_id") val chatId: String? = null,
    val actor: MiniProfile? = null,
    val post: PostSnippet? = null,
    val broadcast: BroadcastSnippet? = null,
    /** A private message from the Porch team to this person (database update 022). */
    val notice: BroadcastSnippet? = null,
    val reaction: String? = null,
    /** The story a reaction is on (161). It may have ended since. */
    @SerialName("story_id") val storyId: Long? = null,
    /** The comment it is about, with its words (found by [Repo.withComments]). */
    @kotlinx.serialization.Transient val said: Said? = null,
)

/** The comment behind a notification; [mine]: your reaction to it. [yours]: you wrote it, and somebody reacted to it. */
data class Said(val id: Long, val body: String, val photo: Boolean = false, val mine: String? = null, val yours: Boolean = false)

/** A message from the Porch team: to everyone (broadcast) or to one person (notice). */
@Serializable
data class BroadcastSnippet(val title: String = "", val body: String = "", val link: String? = null, val kind: String = "message") {
    /** What a notice about coins (update 108) says, or null for any other message. */
    fun coins(): CoinNews? {
        if (kind != "coins") return null
        val amount = Regex("\\d+").find(title)?.value?.toLongOrNull() ?: return null
        val fromPorch = body.startsWith("A gift from the Porch team") || body.startsWith("The Porch team")
        return CoinNews(amount, taken = title.endsWith("taken back"), fromPorch = fromPorch, post = title.startsWith("Your post"),
            words = body.substringBefore("\n\n"), quote = body.substringAfter("\n\n", "").trim().removeSurrounding("\""))
    }
}

/** Coins someone got (or that were taken back). [quote]: their note, or the start of the post that got them. */
data class CoinNews(val amount: Long, val taken: Boolean, val fromPorch: Boolean, val post: Boolean, val words: String, val quote: String)

@Serializable
data class PostSnippet(val body: String = "", @SerialName("image_url") val imageUrl: String? = null)

@Serializable
data class ChatSummary(
    val id: String,
    val kind: String,
    val name: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("last_message_at") val lastMessageAt: String? = null,
    @SerialName("other_id") val otherId: String? = null,
    @SerialName("other_username") val otherUsername: String? = null,
    @SerialName("other_name") val otherName: String? = null,
    @SerialName("other_avatar") val otherAvatar: String? = null,
    @SerialName("other_is_bot") val otherIsBot: Boolean? = null,
    @SerialName("other_verified") val otherVerified: String? = null,
    @SerialName("last_body") val lastBody: String? = null,
    @SerialName("last_sender") val lastSender: String? = null,
    @SerialName("last_has_image") val lastHasImage: Boolean? = null,
    val unread: Long = 0,
    @SerialName("member_count") val memberCount: Long = 0,
    @SerialName("muted_until") val mutedUntil: String? = null,
    @SerialName("other_nickname") val otherNickname: String? = null,
    @SerialName("last_kind") val lastKind: String? = null,
    @SerialName("last_has_audio") val lastHasAudio: Boolean? = null,
    @SerialName("request_state") val requestState: String = "open",
    @SerialName("last_seen") val lastSeen: Boolean = false,
    @SerialName("last_gif") val lastGif: Boolean = false,
    /** Update 118: a sticker rather than a photo, and who wrote it (in groups, other people only). */
    @SerialName("last_sticker") val lastSticker: Boolean = false,
    @SerialName("last_sender_name") val lastSenderName: String? = null,
) {
    val title: String get() = if (kind == "group") name ?: "Group" else if (withMe) youName(otherName.orEmpty()) else otherNickname ?: otherName ?: otherUsername ?: "Chat"
    /** Your chat with yourself, for notes of your own (197). */
    val withMe: Boolean get() = kind != "group" && otherId != null && otherId == AppState.me?.id
    val picture: String? get() = if (kind == "group") avatarUrl else otherAvatar
}

@Serializable
data class Message(
    val id: Long,
    @SerialName("chat_id") val chatId: String,
    @SerialName("sender_id") val senderId: String? = null,
    val body: String = "",
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("additional_image_urls") val additionalImageUrls: List<String> = emptyList(),
    @SerialName("reply_to") val replyTo: Long? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("edited_at") val editedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
    val kind: String = "text",   // "system" = a grey event line like "Ann added Bob"
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("audio_ms") val audioMs: Int? = null,
    /** The shape of the voice, 0 to f (update 130); older ones have none. */
    @SerialName("audio_wave") val audioWave: String? = null,
    /** A reply or reaction to a story: a small copy of it, made by the database (update 025). */
    @SerialName("story_ref") val storyRef: StoryRef? = null,
    /** A poll in a group (update 107): the message's words are the question. */
    val poll: ChatPoll? = null,
    /** Porch coins sent with this message (update 120): only the server can write it. */
    val coins: ChatCoins? = null,
    /** The line a voice call leaves (update 140). */
    val call: ChatCall? = null,
    /** A video (update 139): [imageUrl] is its cover. */
    val video: VideoRef? = null,
    /** Sent on from another chat (update 132). It never says which. */
    val forwarded: Boolean = false,
    // only on this phone: a message you sent that is still on its way, or didn't go
    @kotlinx.serialization.Transient val sending: Boolean = false,
    @kotlinx.serialization.Transient val failed: Boolean = false,
    // no internet: it waits on the phone and goes when the connection is back
    @kotlinx.serialization.Transient val waiting: Boolean = false,
) {
    val expiresAtMillis: Long?
        get() = expiresAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrDefault(0L) }

    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = expiresAtMillis?.let { it <= now } == true

    val photoUrls: List<String> get() = listOfNotNull(imageUrl) + additionalImageUrls

    /** A voice message kept in this chat's private place (not the oldest ones, and not one still on its way). */
    val isVoice: Boolean get() = body.isBlank() && audioUrl?.startsWith("chat-media/") == true

    /** Words, shared posts, voice messages, photos and stickers can be forwarded (photos and voices are copied into the other chat).
     *  Disappearing messages must not travel on (the website has the same rule: `src/lib/forward.js`). */
    fun canBeForwarded(): Boolean = deletedAt == null && expiresAt == null && poll == null && coins == null && call == null && video == null && kind != "system" && !sending && !failed &&
        (isVoice || audioUrl == null && (body.isNotBlank() || imageUrl != null)) && photoUrls.all { it.startsWith("chat-media/") || com.porch.app.ui.chats.Stickers.isSticker(it) }
}

@Serializable
data class ChatCall(val result: String = "missed", val seconds: Long? = null)

@Serializable
data class CallPerson(val id: String, @SerialName("display_name") val displayName: String = "", @SerialName("avatar_url") val avatarUrl: String? = null)
@Serializable
data class RingingCall(val id: String, @SerialName("chat_id") val chatId: String, val ago: Int = 0, val person: CallPerson)

/** One call in the list of recent calls (update 143); [id] is the call's line in the chat. */
@Serializable
data class RecentCall(
    val id: Long, @SerialName("chat_id") val chatId: String, val at: String, val mine: Boolean, val answered: Boolean, val seconds: Int? = null,
    @SerialName("person_id") val personId: String, val username: String = "", @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null, val verified: String? = null,
)

/** A message request you declined (update 128). */
@Serializable
data class DeclinedRequest(
    val id: String,
    @SerialName("other_id") val otherId: String,
    @SerialName("other_username") val username: String = "",
    @SerialName("other_name") val displayName: String = "",
    @SerialName("other_avatar") val avatarUrl: String? = null,
    @SerialName("other_is_bot") val isBot: Boolean = false,
    @SerialName("other_verified") val verified: String? = null,
)

/** Coins in a chat: how many, for whom, and the note that went with them. */
@Serializable
data class ChatCoins(val amount: Long = 0, val to: String? = null, val note: String = "")

@Serializable
data class StoryRef(
    val id: Long? = null,
    val owner: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val text: String = "",
    val bg: String? = null,
)

@Serializable
data class ChatMember(
    @SerialName("request_state") val requestState: String = "open",
    @SerialName("profile_id") val profileId: String,
    val role: String = "member",
    /** The group's creator, always an admin too (database update 186). */
    val creator: Boolean = false,
    @SerialName("last_read_id") val lastReadId: Long = 0,
    // newest message that reached one of their devices (database update 017)
    @SerialName("last_delivered_id") val lastDeliveredId: Long = 0,
    val profile: MiniProfile? = null,
    val nickname: String? = null,
    @SerialName("muted_until") val mutedUntil: String? = null,
    @SerialName("cleared_id") val clearedId: Long = 0,
)

/** True while a chat is muted ("infinity" = until turned back on). */
fun isMuted(until: String?): Boolean = when {
    until.isNullOrBlank() -> false
    until == "infinity" -> true
    else -> runCatching { java.time.OffsetDateTime.parse(until).toInstant().isAfter(java.time.Instant.now()) }.getOrDefault(false)
}

@Serializable
data class ChatInfo(
    val id: String, val kind: String, val name: String? = null, @SerialName("avatar_url") val avatarUrl: String? = null,
    /** Colour theme (null: Classic) and quick reaction (null: ❤️), migration 019. */
    val theme: String? = null, @SerialName("quick_emoji") val quickEmoji: String? = null,
    @SerialName("disappearing_seconds") val disappearingSeconds: Int? = null,
    /** An admin says yes before somebody new comes in (database update 193). */
    @SerialName("add_approval") val addApproval: Boolean = false,
    /** "you:you" for the chat with yourself (197). */
    @SerialName("direct_key") val directKey: String? = null,
)

/** How you stand in a list of chats and people to write to. */
fun youName(name: String) = "$name (You)"

/** What the secret link of a group chat shows (update 195). [approval]: an admin decides who comes in. */
@Serializable
data class LinkedChat(val code: String = "", val name: String? = null, @SerialName("avatar_url") val avatarUrl: String? = null, val approval: Boolean = false, val members: Int = 0,
    /** Only for somebody who is in it already (update 199). */
    val chat: String? = null)
@Serializable
data class LinkedGroup(val name: String = "", @SerialName("cover_url") val coverUrl: String? = null, val members: Int = 0)
@Serializable
data class JoinedChat(val chat: String? = null, val state: String = "")

/** Someone asked to come into a group who isn't in it yet. [asked]: a member wants to add them, and an admin hasn't said yes. */
@Serializable
data class Invited(
    val id: String, val username: String = "", @SerialName("display_name") val displayName: String = "", @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null, @SerialName("is_bot") val isBot: Boolean = false, val asked: Boolean = false, @SerialName("by_name") val byName: String? = null,
)

/** A group you are invited to: who asks, and who is in it. Nothing that was written there. */
@Serializable
data class GroupInvite(
    val id: String, val name: String? = null, @SerialName("avatar_url") val avatarUrl: String? = null, val answer: String = "pending",
    val by: Person? = null, val count: Int = 0, val members: List<Person> = emptyList(),
) {
    @Serializable
    data class Person(
        val id: String, val username: String = "", @SerialName("display_name") val displayName: String = "", @SerialName("avatar_url") val avatarUrl: String? = null,
        val verified: String? = null, val friend: Boolean = false,
    )
}

@Serializable
data class Community(
    val id: String,
    val slug: String,
    val name: String,
    val description: String = "",
    @SerialName("cover_url") val coverUrl: String? = null,
    val privacy: String = "public",
    @SerialName("created_at") val createdAt: String? = null,
    val rules: String = "",                                         // 088
    @SerialName("join_question") val joinQuestion: String = "",     // 088: asked of people who ask to join
)

/** A profile's About details (city, work, relationship…). Who sees them is decided by the database. */
@Serializable
data class ProfileDetails(
    @SerialName("profile_id") val profileId: String,
    /** The About section's audience; only its owner gets it back (084). */
    val visibility: String? = "friends",
    @SerialName("current_city") val currentCity: String = "",
    val hometown: String = "",
    val places: List<String> = emptyList(),
    val work: String = "",
    val education: String = "",
    val hobbies: List<String> = emptyList(),
    val website: String = "",
    val birthday: String? = null,
    @SerialName("relationship_status") val relationshipStatus: String? = null,
    val partner: String? = null,
    val pronouns: String = "",
    /** "female", "male", "private" (only its owner gets that back) or empty (154). */
    val gender: String = "",
    /** The personality test's result, "INFP-62-75-81-56", or empty (177). Saved only by [Repo.savePersonality]. */
    val personality: String = "",
    /** Who sees it; only its owner gets that back. */
    @SerialName("personality_for") val personalityFor: String? = null,
    /** The brain test, "4-5-3-4", and the EQ test, "72-88-60-90-75", or empty (179). Saved only by [Repo.saveTest]. */
    val brain: String = "",
    @SerialName("brain_for") val brainFor: String? = null,
    val feelings: String = "",
    @SerialName("feelings_for") val feelingsFor: String? = null,
    val languages: List<String> = emptyList(),
    val links: List<String> = emptyList(),
    @SerialName("show_birth_year") val showBirthYear: Boolean = false,
    /** Own audience per item ("work" → "friends"); missing items use [visibility]. Owner only. */
    @SerialName("field_visibility") val fieldVisibility: Map<String, String> = emptyMap(),
    /** True when the birthday's year is not shown to this viewer (the date then says 1904). */
    @SerialName("birth_year_hidden") val birthYearHidden: Boolean = false,
)

/** "View as" (135): what others get of your own profile. */
@Serializable
data class ProfileView(
    @SerialName("can_see") val canSee: Boolean = false,
    val about: ProfileDetails? = null,
    @SerialName("friends_list") val friendsList: Boolean = false,
    @SerialName("follows_list") val followsList: Boolean = false,
    val status: Boolean = false,
    val message: Boolean = false,
    val highlights: List<Highlight> = emptyList(),
)

/** Its posts: the pinned one and the reposts come with the first page only. */
class PreviewPosts(val pinned: FeedPost?, val posts: List<FeedPost>, val reposts: List<FeedPost>)

@Serializable
data class RelationshipRequest(
    val id: Long,
    @SerialName("to_profile") val toProfile: String,
    val to: MiniName? = null,
)

/** One report in the staff queue: only the saved copy of what was reported (private chats stay private). */
@Serializable
data class ModReport(
    val id: Long,
    @SerialName("created_at") val createdAt: String = "",
    val category: String? = null,
    val reason: String? = null,
    val kind: String = "deleted",
    @SerialName("post_id") val postId: Long? = null,
    @SerialName("still_exists") val stillExists: Boolean = false,
    @SerialName("reported_body") val reportedBody: String? = null,
    @SerialName("reported_image") val reportedImage: String? = null,
    @SerialName("author_username") val authorUsername: String? = null,
    @SerialName("author_name") val authorName: String? = null,
    @SerialName("author_avatar") val authorAvatar: String? = null,
    @SerialName("reporter_username") val reporterUsername: String? = null,
    @SerialName("author_open_reports") val authorOpenReports: Long = 0,
    @SerialName("resolved_at") val resolvedAt: String? = null,
    val resolution: String? = null,
)

/** Another profile of the same person (only admins can ask for these). */
@Serializable
data class LinkedProfile(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("is_main") val isMain: Boolean = false,
)

/** Someone on the staff (staff_list), shown by their main profile. */
@Serializable
data class StaffMember(
    @SerialName("profile_id") val id: String? = null,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val role: String? = null,
    @SerialName("granted_by_username") val grantedBy: String? = null,
    /** 146: everything they may do, what their role usually may, and whether the owner changed it. */
    val permissions: List<String> = emptyList(), val usual: List<String> = emptyList(), val custom: Boolean = false,
    /** 194: for how many days at most they may suspend or limit someone; 30 is the usual. */
    @SerialName("most_days") val mostDays: Int = 30,
)

/** A pending verification request, for staff who review them. */
@Serializable
data class VerifyQueueItem(
    val id: Long,
    val kind: String = "person",
    val note: String = "",
    val link: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("profile_id") val profileId: String = "",
    @SerialName("is_page") val isPage: Boolean = false,
    @SerialName("profile_created_at") val profileCreatedAt: String = "",
    val followers: Long = 0,
    val posts: Long = 0,
    @SerialName("previous_declines") val previousDeclines: Long = 0,
    @SerialName("is_mine") val isMine: Boolean = false,
)

/** The owner's message to everyone, shown at the top of the feed (set in the website's staff dashboard). */
@Serializable
data class SiteAnnouncement(
    val body: String = "",
    val link: String? = null,
    val tone: String = "info",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class MiniName(@SerialName("display_name") val displayName: String = "")

@Serializable
data class GroupMember(
    val role: String = "member",
    val profile: MiniProfile? = null,
)

@Serializable
data class MyCommunity(
    val id: String,
    val slug: String,
    val name: String,
    val privacy: String = "public",
    @SerialName("cover_url") val coverUrl: String? = null,
    val role: String = "member",
    val status: String = "member",
    val members: Long = 0,
)

@Serializable
data class PageAdminInfo(
    val id: Long,
    val role: String = "admin",
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("is_me") val isMe: Boolean = false,
)

@Serializable
data class MyPage(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("page_category") val pageCategory: String = "",
    val role: String = "admin",
)

@Serializable
data class FollowCounts(
    val followers: Long = 0,
    val following: Long = 0,
    /** Your follow is waiting for them to approve it. */
    val requested: Boolean = false,
    /** People waiting for you to approve them (your own profiles only). */
    val requests: Long = 0,
)

/** Someone asking to follow your private profile. */
@Serializable
data class FollowRequest(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
)

@Serializable
data class VerifiedProfile(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String = "",
    val followers: Long = 0,
    val posts: Long = 0,
    val note: String? = null,
    val link: String? = null,
    @SerialName("checked_at") val checkedAt: String? = null,
    @SerialName("old_name") val oldName: String? = null,
    @SerialName("is_mine") val isMine: Boolean = false,
)

@Serializable
data class VerificationRequest(
    val id: Long,
    val kind: String,
    val status: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("reviewed_at") val reviewedAt: String? = null,
    @SerialName("decline_reason") val declineReason: String = "",
)

@Serializable
data class NotificationPrefs(
    @SerialName("profile_id") val profileId: String,
    @SerialName("push_enabled") val pushEnabled: Boolean = true,
    @SerialName("friend_requests") val friendRequests: Boolean = true,
    val messages: Boolean = true,
    /** May friends ring this phone (update 140). */
    val calls: Boolean = true,
    @SerialName("group_messages") val groupMessages: Boolean = true,
    val mentions: Boolean = true,
    val comments: Boolean = true,
    val reactions: Boolean = true,
    val follows: Boolean = true,
    val account: Boolean = true,
)

@Serializable
data class DeviceSession(
    val id: String,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_active") val lastActive: String? = null,
    @SerialName("user_agent") val userAgent: String? = null,
    val ip: String? = null,
    val current: Boolean = false,
)

@Serializable
data class BlockedRow(val blocked: String, val profile: MiniProfile? = null)

@Serializable
data class Sticker(val id: Long, val url: String)

@Serializable
data class FavouriteSticker(val sticker: String)

@Serializable
data class MentionSuggestion(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    @SerialName("is_friend") val isFriend: Boolean = false,
)

@Serializable
data class SharedActivity(
    @SerialName("profile_id") val profileId: String,
    val kind: String,
    @SerialName("app_name") val appName: String = "",
    val title: String = "",
    val artist: String = "",
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class BanInfo(val reason: String = "", val until: String? = null)

/** A photo or a line of text that disappears after 24 hours. */
@Serializable
data class Story(
    val id: Long,
    @SerialName("profile_id") val profileId: String,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("text_body") val textBody: String = "",
    val bg: String = "#d9692b",
    val audience: String = "friends",
    @SerialName("created_at") val createdAt: String = "",
    val author: MiniProfile? = null,
    /** A video story (database update 144); [imageUrl] is its first moment. */
    val video: VideoRef? = null,
    /** The post it shows (database update 150). */
    @SerialName("post_id") val postId: Long? = null,
    /** A song that plays with it (database update 212). */
    val song: Song? = null,
)

@Serializable
data class StoryView(
    @SerialName("viewed_at") val viewedAt: String = "",
    val viewer: MiniProfile? = null,
    /** What they reacted with, if they did (database update 094). */
    val reaction: String? = null,
)

/** One person's stories, oldest first, for the row at the top of the feed. */
data class StoryGroup(val profile: MiniProfile, val stories: List<Story>, val seen: Set<Long>) {
    val unseen: Boolean get() = stories.any { it.id !in seen }
    /** An unseen story shared with Close friends: the ring turns green (like Instagram). */
    val unseenClose: Boolean get() = stories.any { it.id !in seen && it.audience == "close_friends" }
}

/** Owner investigation (migrations 013 and 067): one of a person's chats, and one message in it. */
@Serializable
data class InvestigatedChat(
    @SerialName("chat_id") val chatId: String,
    val kind: String,
    val name: String? = null,
    val members: String? = null,
    @SerialName("message_count") val messageCount: Long = 0,
    @SerialName("last_message_at") val lastMessageAt: String? = null,
)

@Serializable
data class InvestigatedMessage(
    val id: Long,
    @SerialName("sender_username") val senderUsername: String? = null,
    @SerialName("sender_name") val senderName: String? = null,
    val body: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("edited_at") val editedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

/** Owner investigation (096): photos and voice messages of a chat, reactions in it, what Porch removed. */
@Serializable
data class InvestigatedMedia(
    val id: Long,
    @SerialName("sender_username") val senderUsername: String? = null,
    @SerialName("sender_name") val senderName: String? = null,
    val photos: List<String> = emptyList(),
    @SerialName("audio_url") val audioUrl: String? = null,
    @SerialName("audio_ms") val audioMs: Long? = null,
    @SerialName("created_at") val createdAt: String,
    val video: VideoRef? = null,
)

@Serializable
data class InvestigatedReaction(@SerialName("message_id") val messageId: Long, @SerialName("profile_id") val profileId: String, val username: String? = null, val emoji: String)

@Serializable
data class RemovedMessage(
    @SerialName("message_id") val messageId: Long,
    @SerialName("chat_id") val chatId: String,
    val body: String = "",
    @SerialName("had_media") val hadMedia: Boolean = false,
    val reason: String = "",
    @SerialName("removed_at") val removedAt: String,
)

/** Coins on one post (098): its total, what you gave, what you have; for its author, who gave. */
@Serializable
data class GiftInfo(val coins: Long = 0, val mine: Long = 0, val balance: Long = 0, val givers: List<Giver> = emptyList())

@Serializable
data class Giver(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val amount: Long = 0,
)

/** Porch coins (097): your balance and history. */
@Serializable
data class Coins(val balance: Long = 0, val history: List<CoinRow> = emptyList(), val today: Int? = null)   // today: coins waiting to be collected (190)

/** Something to collect coins for (190). The words come from the database; [done] of [target]. */
@Serializable
data class Quest(val id: Long, val goal: String = "", val every: String = "week", val title: String = "", val target: Int = 1, val coins: Int = 0, val done: Int = 0, val collected: Boolean = false,
    @SerialName("ends_at") val endsAt: String? = null) {
    val ready get() = !collected && done >= target
    val open get() = !collected && done < target
}

@Serializable
data class Quests(val on: Boolean = false, @SerialName("week_ends") val weekEnds: String? = null, val quests: List<Quest> = emptyList())

@Serializable
data class OwnerQuest(val id: Long? = null, val goal: String = "talk", val every: String = "week", val target: Int = 3, val coins: Int = 20, val title: String = "", val words: String = "",
    val live: Boolean = true, @SerialName("ends_at") val endsAt: String? = null, val ended: Boolean = false, val now: Long = 0, val total: Long = 0)

@Serializable
data class OwnerQuests(val on: Boolean = true, val people: Int = 0, @SerialName("coins_week") val coinsWeek: Long = 0, @SerialName("people_week") val peopleWeek: Long = 0, val quests: List<OwnerQuest> = emptyList())

/** All coins at a glance, for the owner (190). */
@Serializable
data class CoinSupply(val coins: Long = 0, val holders: Int = 0, val people: Int = 0, val middle: Long = 0, val groups: List<Group> = emptyList(),
    val weeks: List<Week> = emptyList(), val month: Month = Month()) {
    @Serializable data class Group(val from: Long, val to: Long? = null, val people: Int = 0)
    @Serializable data class Top(val id: String, val username: String, @SerialName("display_name") val name: String, @SerialName("avatar_url") val avatar: String? = null, val verified: String? = null, val coins: Long = 0)
    @Serializable data class Week(val week: String, val made: Long = 0, val gone: Long = 0)
    @Serializable data class Month(val made: Long = 0, val quests: Long = 0, val gifts: Long = 0, val welcome: Long = 0, val shop: Long = 0, val taken: Long = 0) { val byHand get() = (made - quests - gifts - welcome).coerceAtLeast(0) }
}

@Serializable
data class CoinRow(
    val id: Long,
    val amount: Long,
    val kind: String,   // sent, received, given (by Porch) or taken
    val note: String = "",
    @SerialName("created_at") val createdAt: String,
    @SerialName("other_username") val otherUsername: String? = null,
    @SerialName("other_name") val otherName: String? = null,
    @SerialName("other_avatar") val otherAvatar: String? = null,
    @SerialName("post_id") val postId: Long? = null,   // 098: it was for this post
)

/** Admin dashboard, owner only (096): who sends the most messages. Numbers, never to whom. */
/** Someone who has Porch open ([here]) or had it open in the last hour. [today]: seconds in Porch today. */
@Serializable
data class ActivePerson(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val here: Boolean = false,
    @SerialName("seen_at") val seenAt: String? = null,
    val today: Int = 0,
    /** Other people see them as offline. */
    val hidden: Boolean = false,
    /** Only in the most active list: seconds in the chosen time, and on how many days. */
    val seconds: Int = 0,
    val days: Int = 0,
)

@Serializable
data class AppTimeDay(val day: String = "", val minutes: Int = 0)

@Serializable
data class MostActive(val days: List<AppTimeDay> = emptyList(), val people: List<ActivePerson> = emptyList())

@Serializable
data class TopChatter(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val sent: Long = 0,
    val chats: Long = 0,
)

/** Who talks the most (143): only how much, never with whom. */
@Serializable
data class TopCaller(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val seconds: Long = 0,
    val calls: Long = 0,
    val started: Long = 0,
)

/** One person's numbers for the owner (131). Times are in seconds, by_day in minutes; the counts are of the last 30 days. */
@Serializable
data class PersonStats(
    /** very, active, sometimes, quiet or new; null for bots and pages. */
    val level: String? = null,
    val here: Boolean = false,
    @SerialName("seen_at") val seenAt: String? = null,
    val today: Int = 0,
    val week: Int = 0,
    val month: Int = 0,
    @SerialName("days_week") val daysWeek: Int = 0,
    @SerialName("days_month") val daysMonth: Int = 0,
    val rank: Int? = null,
    @SerialName("by_day") val byDay: List<AppTimeDay> = emptyList(),
    val messages: Long = 0,
    val chats: Long = 0,
    val posts: Long = 0,
    val comments: Long = 0,
    val likes: Long = 0,
    val reports: Long = 0,
    val coins: Long = 0,
)

@Serializable
data class TopPoster(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    val verified: String? = null,
    val posts: Long = 0,
    val comments: Long = 0,
)

/** One day on the Admin charts (admin_activity and admin_usage). */
@Serializable
data class AdminDay(
    val day: String,
    val signups: Long = 0, val posts: Long = 0, val comments: Long = 0, val messages: Long = 0,
    val active: Long = 0, @SerialName("avg_minutes") val avgMinutes: Double = 0.0, @SerialName("posts_seen") val postsSeen: Long = 0,
)

/** A person in Admin → People (admin_users). Email only for staff allowed to see it. */
@Serializable
data class AdminUser(
    val id: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_main") val isMain: Boolean? = null,
    @SerialName("is_bot") val isBot: Boolean = false,
    @SerialName("is_page") val isPage: Boolean = false,
    val verified: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_sign_in_at") val lastSignInAt: String? = null,
    val email: String? = null,
    val role: String? = null,
    @SerialName("ban_state") val banState: String = "none",
    @SerialName("post_count") val postCount: Long = 0,
    @SerialName("report_count") val reportCount: Long = 0,
)

/** A post or comment in Admin → Posts (admin_posts / admin_comments). */
@Serializable
data class AdminItem(
    val id: Long,
    @SerialName("post_id") val postId: Long? = null,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_username") val authorUsername: String = "",
    @SerialName("author_name") val authorName: String = "",
    @SerialName("author_avatar") val authorAvatar: String? = null,
    val body: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("community_name") val communityName: String? = null,
    val likes: Long = 0, val comments: Long = 0, val reports: Long = 0,
)

/** The banner at the top of the app. */
@Serializable
data class SiteBanner(val body: String = "", val link: String? = null, val tone: String = "info", @SerialName("updated_at") val updatedAt: String? = null)

/** One line of the audit log. */
@Serializable
data class AuditRow(
    val id: Long,
    @SerialName("created_at") val createdAt: String,
    @SerialName("actor_profile") val actorProfile: String? = null,
    @SerialName("actor_role") val actorRole: String? = null,
    val action: String,
    @SerialName("target_profile") val targetProfile: String? = null,
    val details: kotlinx.serialization.json.JsonObject? = null,
    val result: String = "ok",
    @SerialName("undone_at") val undoneAt: String? = null,
)

/** One of the app's rules, as staff see it in the Admin panel (database update 066). */
@Serializable
data class AppRule(
    val key: String,
    val grp: String,
    val label: String,
    val help: String = "",
    val value: Int,
    val def: Int,
    @SerialName("min_value") val min: Int,
    @SerialName("max_value") val max: Int,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** A game with a friend (database update 065). The board is a string; see GameLogic. */
@Serializable
data class GameMatch(
    val id: String,
    val kind: String,
    @SerialName("x_id") val xId: String,
    @SerialName("o_id") val oId: String,
    val board: String,
    val turn: String = "x",
    val status: String = "playing",
    val winner: String? = null,
    val moves: Int = 0,
    @SerialName("last_cell") val lastCell: Int? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val x: Profile? = null,
    val o: Profile? = null,
    /** Players who removed this finished game from their list (update 072). */
    @SerialName("hidden_by") val hiddenBy: List<String> = emptyList(),
    /** Chess moves so far, "e2e4 e7e5 ..." (update 074). */
    val history: String = "",
    /** Found with Quick match (update 141): you may not know each other. */
    val quick: Boolean = false,
    val said: GameSaid? = null,
    /** Coin match (update 142): what each player puts in, and "asked", "on", "won" or "back". */
    val coins: Int = 0,
    @SerialName("coins_state") val coinsState: String? = null,
    @SerialName("coins_by") val coinsBy: String? = null,
)

/** What a Coin match may be right now (update 142): the most each puts in (0 = off), matches left today, your coins. */
@Serializable
data class CoinMatchInfo(val most: Int = 0, val left: Int = 0, val balance: Long = 0)

/** The last ready-made line in a quick match: the apps have the words (update 141). */
@Serializable
data class GameSaid(val by: String = "", val say: String = "", val at: String? = null)

/** A Ludo game with 2 to 4 friends (update 075). The database rolls and checks every move. */
@Serializable
data class LudoGame(
    val id: String,
    val players: List<String>,
    val seats: List<Int>,
    val pieces: List<Int>,
    val turn: Int = 0,
    val dice: Int? = null,
    @SerialName("last_roll") val lastRoll: Int? = null,
    @SerialName("last_by") val lastBy: Int? = null,
    @SerialName("out_players") val outPlayers: List<String> = emptyList(),
    val status: String = "playing",
    val winner: String? = null,
    val moves: Int = 0,
    @SerialName("last_move") val lastMove: String? = null,
    @SerialName("hidden_by") val hiddenBy: List<String> = emptyList(),
    @SerialName("updated_at") val updatedAt: String? = null,
    val quick: Boolean = false,
    val said: GameSaid? = null,
    /** Coin match (update 142): what each player puts in, and "asked", "on", "won" or "back". */
    val coins: Int = 0,
    @SerialName("coins_state") val coinsState: String? = null,
    @SerialName("coins_by") val coinsBy: String? = null,
)

/** What happened last in a [TableGame]; the numbers are places in its list of players. */
@Serializable
data class TableLast(val by: Int = 0, val what: String = "", val n: Int = 0, val from: Int = 0, val step: Int = 0, val to: Int = 0,
    val card: String? = null, val color: String? = null, val forgot: Boolean = false, val said: Boolean = false, val hit: Int? = null, val take: Int = 0)

/** Snakes and ladders ("snakes") or Last card ("cards") with 2 to 4 friends (update 200). [hand], [drawn] and [left] are only what you may see. */
@Serializable
data class TableGame(
    val id: String, val kind: String, val players: List<String>, val turn: Int = 0, val places: List<Int>? = null, val sixes: Int = 0,
    val top: String? = null, val color: String? = null, val dir: Int = 1, val counts: List<Int>? = null, val drew: Boolean = false, val last: TableLast? = null,
    @SerialName("out_players") val outPlayers: List<String> = emptyList(), val status: String = "playing", val winner: String? = null, val moves: Int = 0,
    @SerialName("hidden_by") val hiddenBy: List<String> = emptyList(), @SerialName("updated_at") val updatedAt: String? = null,
    val hand: List<String> = emptyList(), val drawn: String? = null, val left: Int = 0,
    /** Quick match and Coin match (update 204), like in the other games. */
    val quick: Boolean = false, val said: GameSaid? = null, val coins: Int = 0, @SerialName("coins_state") val coinsState: String? = null,
    @SerialName("coins_by") val coinsBy: String? = null, val seen: Boolean = false,
)

/** A friendship streak in a one-to-one chat: days in a row you both wrote (update 064). */
@Serializable
data class Streak(
    @SerialName("chat_id") val chatId: String,
    val days: Int,
    val best: Int = 0,
    /** Have you both written today? If not, it's about to end at midnight. */
    @SerialName("today_done") val todayDone: Boolean = false,
)

/** A story highlight on a profile (database update 061): its name and newest story as the cover. */
@Serializable
data class Highlight(
    val id: Long,
    val title: String,
    @SerialName("cover_image") val coverImage: String? = null,
    @SerialName("cover_text") val coverText: String? = null,
    @SerialName("cover_bg") val coverBg: String? = null,
    @SerialName("story_count") val storyCount: Int = 0,
)

@Serializable
data class HereRow(@SerialName("user_id") val userId: String, val state: String = "online", val ago: Int = 0)

@Serializable
data class PresenceRow(
    @SerialName("user_id") val userId: String,
    val state: String = "online",
    @SerialName("updated_at") val updatedAt: String = "",
)

/** A badge as the badges table describes it. */
@Serializable
data class NamedPerson(val asked: String, val username: String, @SerialName("display_name") val displayName: String = "")

@Serializable
data class BadgeInfo(val key: String, val name: String, val description: String = "", val icon: String = "star", val automatic: Boolean = false)

@Serializable
data class ProfileBadgesRow(val id: String, val badges: List<String> = emptyList())

/** A note: a short line shown above someone's picture for 24 hours. */
@Serializable
data class Note(
    @SerialName("profile_id") val profileId: String,
    val body: String,
    val audience: String = "friends",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
    val profile: Profile? = null,
    val song: Song? = null,
)

@Serializable
data class TrendingTag(
    val tag: String,
    val posts: Long = 0,
    val people: Long = 0,
)

/** A poll in a group chat. Unlike polls on posts, everyone in the group sees who picked what. */
@Serializable
data class ChatPoll(val options: List<String> = emptyList(), val multi: Boolean = false, val ended: Boolean = false,
    /** profile id to the choices they picked */ val votes: Map<String, List<Int>> = emptyMap()) {
    fun votersOf(choice: Int): List<String> = votes.filterValues { choice in it }.keys.toList()
    fun of(profile: String): List<Int> = votes[profile].orEmpty()
    fun with(profile: String, choices: List<Int>) = copy(votes = if (choices.isEmpty()) votes - profile else votes + (profile to choices))
    /** What someone has picked after tapping [choice]. */
    fun tapped(profile: String, choice: Int): List<Int> {
        val now = of(profile)
        return if (choice in now) now - choice else if (multi) (now + choice).sorted() else listOf(choice)
    }
    companion object {
        const val MARK = "📊 "   // in front of the question, for the chat list and notifications
        const val MOST_CHOICES = 10
        fun question(body: String) = body.removePrefix(MARK)
    }
}

/** A poll as one person sees it: the choices, the counts, their own vote (votes are private). */
@Serializable
data class PollView(
    val options: List<String> = emptyList(),
    val counts: List<Int> = emptyList(),
    val total: Int = 0,
    val mine: Int? = null,
    @SerialName("ends_at") val endsAt: String = "",
    val ended: Boolean = false,
    @SerialName("mine_all") val mineAll: List<Int> = emptyList(),   // 089: every choice you ticked
    val multi: Boolean = false,                                      // 089: people may tick several
    @SerialName("is_author") val isAuthor: Boolean = false,          // 089: you can end it early
) {
    /** The choices you picked (older servers send only [mine]). */
    val chosen: Set<Int> get() = if (mineAll.isNotEmpty()) mineAll.toSet() else setOfNotNull(mine)

    /** The poll after tapping choice [i]: single polls move or take back the vote, pick-several polls tick or untick it. */
    fun tappedLocally(i: Int): PollView {
        if (!multi) return votedLocally(if (mine == i) null else i)
        val c = counts.toMutableList()
        val now = chosen.toMutableSet()
        var t = total
        if (i in now) { now -= i; if (i in c.indices) c[i] -= 1; if (now.isEmpty()) t -= 1 }
        else { if (now.isEmpty()) t += 1; now += i; if (i in c.indices) c[i] += 1 }
        val list = now.sorted()
        return copy(counts = c, total = t, mine = list.firstOrNull(), mineAll = list)
    }

    val endsAtMillis: Long get() = runCatching { java.time.OffsetDateTime.parse(endsAt).toInstant().toEpochMilli() }.getOrDefault(0L)
    fun isOver(now: Long = System.currentTimeMillis()) = ended || endsAtMillis <= now

    /** The poll after tapping a choice (null takes the vote back), shown before the server answers. */
    fun votedLocally(choice: Int?): PollView {
        val c = counts.toMutableList()
        var t = total
        mine?.let { if (it in c.indices) { c[it] -= 1; t -= 1 } }
        choice?.let { if (it in c.indices) { c[it] += 1; t += 1 } }
        return copy(counts = c, total = t, mine = choice, mineAll = listOfNotNull(choice))
    }

    /** Whole percentages that add up to 100 (largest remainder), or all 0 with no votes. */
    fun percents(): List<Int> {
        // pick-several: the share of voters who ticked each choice (they don't add up to 100)
        if (multi) return counts.map { if (total == 0) 0 else Math.round(it * 100.0 / total).toInt() }
        val sum = counts.sum()
        if (sum == 0) return counts.map { 0 }
        val raw = counts.map { it * 100.0 / sum }
        val out = raw.map { kotlin.math.floor(it).toInt() }.toMutableList()
        var left = 100 - out.sum()
        for (i in raw.indices.sortedByDescending { raw[it] - kotlin.math.floor(raw[it]) }) {
            if (left <= 0) break
            out[i] += 1; left -= 1
        }
        return out
    }
}

/** A friend's coming birthday (never the year, so ages stay private). */
@Serializable
data class FriendBirthday(
    @SerialName("profile_id") val profileId: String,
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("next_birthday") val nextBirthday: String,
    @SerialName("days_away") val daysAway: Int = 0,
)

/** An earlier version of a post's text (migration 083). */
@Serializable
data class PostEdit(
    val id: Long,
    val body: String? = null,
    @SerialName("replaced_at") val replacedAt: String,
    /** The Porch team replaced it, not the author (update 095). */
    @SerialName("by_porch") val byPorch: Boolean = false,
)

/** One layer of a drawing on a 100 x 100 square; what the letters mean is in supabase/tools/shop_frames.py. */
@Serializable
data class ArtLayer(
    val d: String, val f: kotlinx.serialization.json.JsonElement? = null, val s: kotlinx.serialization.json.JsonElement? = null,
    val w: Float = 0f, val o: Float = 1f, val c: Int = 1, val m: String? = null, val p: Float = 0f,
    /** The point a swaying part hangs from or stands on (and for wings, the way the body leans). */
    val q: List<Float>? = null,
    /** In a cover effect: which of its things (petal, flower...) this layer belongs to. */
    val g: Int = 0,
)

/** Something in the coin shop (109). [shades]: its colours; a name colour has its first half for light screens and the rest for dark ones. */
@Serializable
data class ShopItem(
    val id: String, val kind: String, val name: String = "", val price: Long = 0, val style: String = "", val colors: List<String> = emptyList(),
    @SerialName("on_sale") val onSale: Boolean = true, val owned: Boolean = false,
    /** Database update 111: a frame's drawing, layer by layer; null: drawn from [style]. */
    val art: List<ArtLayer>? = null,
    /** Changes with the drawing (update 123), see [ShopArt]. */
    @SerialName("art_key") val artKey: String? = null,
    /** The collection's name (update 115). */
    val pack: String = "",
) {
    val shades: List<androidx.compose.ui.graphics.Color> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        colors.mapNotNull { c -> c.removePrefix("#").toLongOrNull(16)?.let { androidx.compose.ui.graphics.Color(0xFF000000 or it) } }
    }
}

@Serializable
data class Shop(
    val balance: Long = 0, val welcome: Boolean = false, val wears: Map<String, String> = emptyMap(), val items: List<ShopItem> = emptyList(),
) { fun wears(i: ShopItem) = wears[i.kind] == i.id }

/** What a profile wears from the shop: kind (frame, font, name, profile, effect) to shop item. */
@Serializable
data class ProfileLook(@SerialName("profile_id") val profileId: String, val wears: Map<String, String> = emptyMap(), val company: Company? = null)

/** Where somebody works, for the logo beside their name (update 211). */
@Serializable
data class Company(val id: String, val username: String = "", val name: String = "", val logo: String? = null)

/** Somebody on a page's team, or asked ([joined] false). */
@Serializable
data class TeamMember(val id: String, val username: String = "", @SerialName("display_name") val displayName: String = "", @SerialName("avatar_url") val avatarUrl: String? = null, val verified: String? = null, val joined: Boolean = false)
