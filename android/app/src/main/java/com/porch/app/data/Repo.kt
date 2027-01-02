package com.porch.app.data

import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.minimalConfig
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import kotlin.time.Duration.Companion.minutes
import io.ktor.http.ContentType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.add
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.booleanOrNull

/**
 * Every call the app makes to the database. Screens never talk to Supabase
 * directly, so the rules for each action live in one place.
 */
@kotlinx.serialization.Serializable
data class IdOnly(val id: Long)

object Repo {
    private val sb get() = Backend.client
    private val db get() = sb.postgrest

    private const val MINI = "id, username, display_name, avatar_url, verified, is_bot"

    private suspend inline fun <reified T : Any> rpcList(name: String, params: JsonObject = JsonObject(emptyMap())): List<T> =
        db.rpc(name, params).decodeList<T>()

    private fun kotlinx.serialization.json.JsonObjectBuilder.putAdditionalPhotos(urls: List<String>) {
        if (urls.size > 1) putJsonArray("additional_image_urls") { urls.drop(1).forEach { add(it) } }
    }

    private suspend fun rpcText(name: String, params: JsonObject): String =
        db.rpc(name, params).data.trim().trim('"')

    // ---- the Browser on all your phones (176): only locked things go through here
    suspend fun browserGet(after: Long): JsonObject = db.rpc("browser_sync_get", buildJsonObject { put("p_after", after) }).decodeAs()
    suspend fun browserStart(lock: String): JsonObject = db.rpc("browser_sync_start", buildJsonObject { put("p_lock", lock) }).decodeAs()
    suspend fun browserPut(key: String, items: List<Triple<String, String, Long>>): JsonObject = db.rpc("browser_sync_put", buildJsonObject {
        put("p_key", key)
        putJsonArray("p_items") { items.forEach { (id, data, rev) -> add(buildJsonObject { put("id", id); put("data", data); put("rev", rev) }) } }
    }).decodeAs()
    suspend fun browserCodeStart(lock: String, proof: String): JsonObject = db.rpc("browser_code_start", buildJsonObject { put("p_lock", lock); put("p_proof", proof) }).decodeAs()
    suspend fun browserCodeOpen(proof: String): JsonObject = db.rpc("browser_code_open", buildJsonObject { put("p_proof", proof) }).decodeAs()
    suspend fun browserCodeChange(key: String, lock: String, proof: String): Boolean = db.rpc("browser_code_change", buildJsonObject { put("p_key", key); put("p_lock", lock); put("p_proof", proof) }).decodeAs()
    suspend fun browserStop() { db.rpc("browser_sync_stop") }

    // ------------------------------------------------------------ auth

    suspend fun signIn(email: String, password: String) {
        sb.auth.signInWith(Email) { this.email = email.trim(); this.password = password }
    }

    /** Same as the website's TERMS_VERSION (src/components/Legal.jsx). */
    const val TERMS_VERSION = "2026-12-31"

    /** A connection of its own, kept nowhere: what it signs in to never replaces the sign-in in use. */
    private suspend fun <T> beside(work: suspend (Auth) -> T): T {
        val temporary = createSupabaseClient(
            com.porch.app.BuildConfig.SUPABASE_URL,
            com.porch.app.BuildConfig.SUPABASE_ANON_KEY,
        ) { install(Auth) { minimalConfig() } }
        try { return work(temporary.auth) } finally { temporary.close() }
    }

    suspend fun signInBeside(email: String, password: String) = beside { auth ->
        auth.signInWith(Email) { this.email = email.trim(); this.password = password }
        auth.currentSessionOrNull() ?: error("account_expired")
    }

    suspend fun signOutBeside(session: io.github.jan.supabase.auth.user.UserSession) = beside { auth ->
        auth.importSession(session, autoRefresh = false)
        auth.signOut(SignOutScope.LOCAL)
    }

    /** Null: the new account's email must be confirmed first. */
    suspend fun signUpBeside(email: String, password: String, username: String, displayName: String, gender: String) = beside { auth ->
        signUpAt(auth, email, password, username, displayName, gender)
        auth.currentSessionOrNull()
    }

    /** Returns true when the account still needs its email confirmed. */
    suspend fun signUp(email: String, password: String, username: String, displayName: String, gender: String): Boolean {
        signUpAt(sb.auth, email, password, username, displayName, gender)
        return sb.auth.currentSessionOrNull() == null
    }

    private suspend fun signUpAt(auth: Auth, email: String, password: String, username: String, displayName: String, gender: String) {
        auth.signUpWith(Email, redirectUrl = Backend.AUTH_REDIRECT) {
            this.email = email.trim()
            this.password = password
            data = buildJsonObject {
                put("username", username.trim().lowercase())
                put("display_name", displayName.trim().ifBlank { username.trim().lowercase() })
                if (gender.isNotEmpty()) put("gender", gender)
                put("terms_accepted_at", java.time.Instant.now().toString())
                put("terms_version", TERMS_VERSION)
            }
        }
    }

    // An OTP is a login credential. Never persist its session or attach it to the main app.
    suspend fun recoverWithCode(email: String, code: String, password: String) {
        beside { auth ->
            try {
                auth.verifyEmailOtp(type = OtpType.Email.RECOVERY, email = email.trim(), token = code.trim())
                check(auth.currentSessionOrNull() != null)
                auth.updateUser { this.password = password }
            } finally { runCatching { auth.signOut(SignOutScope.LOCAL) } }
        }
    }

    suspend fun sendPasswordReset(email: String) =
        sb.auth.resetPasswordForEmail(email.trim(), redirectUrl = Backend.AUTH_REDIRECT)

    suspend fun setNewPassword(password: String) {
        sb.auth.updateUser { this.password = password }
    }

    suspend fun changeEmail(email: String) {
        sb.auth.updateUser(redirectUrl = Backend.AUTH_REDIRECT) { this.email = email.trim() }
    }

    /** Signs out this phone only; other phones and the website stay signed in. */
    suspend fun signOut() = sb.auth.signOut(SignOutScope.LOCAL)
    suspend fun signOutOthers() = sb.auth.signOut(SignOutScope.OTHERS)

    /** Your own address (in the read-only view there is none to show: theirs stays private). */
    fun currentEmail(): String = if (ViewAs.on) "Not shown in this view" else sb.auth.currentUserOrNull()?.email ?: ""
    fun accountId(): String? = sb.auth.currentUserOrNull()?.id

    /** 'ok', 'taken' or 'bad_username'. */
    suspend fun usernameStatus(username: String): String =
        rpcText("username_status", buildJsonObject { put("p_username", username) })

    // ------------------------------------------------------------ me

    @kotlinx.serialization.Serializable
    private data class ProfileBundle(
        val owned: List<OwnedProfileRow>,
        val pages: List<PageAdminRow>,
        val active: String? = null,
    )

    suspend fun myProfiles(accountId: String): Pair<List<Profile>, String?> {
        if (!ViewAs.on) {
            try {
                val bundle = db.rpc("my_profile_bundle", buildJsonObject {
                    put("p_account", accountId)
                }).decodeAs<ProfileBundle>()
                return profileList(bundle.owned, bundle.pages, bundle.active)
            } catch (e: PostgrestRestException) {
                // Only servers missing migration 170 need the three older requests.
                if (e.code != "PGRST202") throw e
            }
        }
        val owned = db.from("profile_owners")
            .select(Columns.raw("is_main, profile:profiles(*)")) { filter { eq("owner_id", accountId) } }
            .decodeList<OwnedProfileRow>()
        val pages = db.from("page_admins")
            .select(Columns.raw("role, page:profiles!page_admins_page_id_fkey(*)")) { filter { eq("owner_id", accountId) } }
            .decodeList<PageAdminRow>()
        val active = db.from("account_settings")
            .select(Columns.raw("active_profile")) { filter { eq("owner_id", accountId) } }
            .decodeList<JsonObject>().firstOrNull()?.get("active_profile")?.let { (it as? JsonPrimitive)?.contentOrNullSafe() }
        return profileList(owned, pages, active)
    }

    private fun profileList(owned: List<OwnedProfileRow>, pages: List<PageAdminRow>, active: String?): Pair<List<Profile>, String?> {
        val mains = owned.filter { it.profile != null }.sortedByDescending { it.isMain }.map { it.profile!! }
        return (mains + pages.mapNotNull { it.page }) to active
    }

    suspend fun setActiveProfile(id: String) {
        db.rpc("set_active_profile", buildJsonObject { put("p", id) })
    }

    suspend fun myStaff(): StaffInfo = db.rpc("my_staff").decodeAs<StaffInfo>()

    /** Names for usernames (lower case) found in texts. */
    suspend fun namesOf(usernames: List<String>): Map<String, String> =
        peopleByUsername(usernames).associate { it.asked to it.displayName }

    /** Old usernames lead to the person too, until somebody else takes them (159). */
    private suspend fun peopleByUsername(usernames: List<String>): List<NamedPerson> =
        db.rpc("people_by_username", buildJsonObject { put("p_names", kotlinx.serialization.json.JsonArray(usernames.map { kotlinx.serialization.json.JsonPrimitive(it) })) }).decodeList()

    suspend fun myBan(): BanInfo? = rpcList<BanInfo>("my_ban").firstOrNull()

    suspend fun updateProfile(id: String, fields: JsonObject) {
        db.from("profiles").update(fields) { filter { eq("id", id) } }
    }

    suspend fun createProfile(username: String, name: String): String =
        rpcText("create_profile", buildJsonObject { put("p_username", username); put("p_display_name", name) })

    suspend fun createPage(username: String, name: String, category: String): String =
        rpcText("create_page", buildJsonObject { put("p_username", username); put("p_name", name); put("p_category", category) })

    suspend fun deleteMyAccount(profileIds: List<String>) {
        for (p in profileIds) {
            // the photos go with the account, in one step in the database (196): deleted before it, they were lost when it failed
            runCatching { deleteMyIds(p) }
            runCatching { Problems.deleteMine(p) }
        }
        db.rpc("delete_my_account")
        runCatching { sb.auth.signOut() }
    }

    // ------------------------------------------------------------ photos

    /** Uploads a JPEG/GIF into the profile's own folder; returns its public address. */
    suspend fun uploadPhoto(profileId: String, bytes: ByteArray, gif: Boolean = false, ext: String = if (gif) "gif" else "jpg", chatId: String? = null): String {
        val kind = ext.takeIf { it in setOf("gif", "webp", "png") } ?: "jpg"
        val bucket = if (chatId == null) "photos" else "chat-media"
        val folder = if (chatId == null) profileId else "$profileId/$chatId"
        val name = "$folder/${System.currentTimeMillis()}-${(100000..999999).random()}.$kind"
        FileHost.upload(bucket, name, bytes, if (kind == "jpg") "image/jpeg" else "image/$kind")
        return if (chatId == null) sb.storage.from(bucket).publicUrl(name) else "chat-media/$name"
    }

    /** A sticker picture into photos/<profile>/stickers/ (update 069); returns its public address. */
    suspend fun uploadSticker(profileId: String, webp: ByteArray): String {
        val name = "$profileId/stickers/${System.currentTimeMillis()}-${(100000..999999).random()}.webp"
        FileHost.upload("photos", name, webp, "image/webp")
        return sb.storage.from("photos").publicUrl(name)
    }

    /** A Porch sticker copied into your photos folder once, under a fixed name (so it's sent, not re-uploaded). */
    suspend fun uploadPorchSticker(profileId: String, name: String, webp: ByteArray): String {
        val path = "$profileId/stickers/porch2-$name.webp" // "2": redrawn in Dec 2026; ones sent before keep the old drawing
        FileHost.upload("photos", path, webp, "image/webp", mayExist = true)   // already there from an earlier send: use it
        return porchStickerUrl(profileId, name)
    }
    fun porchStickerUrl(profileId: String, name: String): String = sb.storage.from("photos").publicUrl("$profileId/stickers/porch2-$name.webp")

    suspend fun myStickers(profileId: String): List<Sticker> =
        db.from("my_stickers").select(Columns.raw("id, url")) {
            filter { eq("profile_id", profileId) }
            order("created_at", Order.DESCENDING)
        }.decodeList()

    suspend fun addSticker(profileId: String, url: String): Sticker =
        db.from("my_stickers").insert(buildJsonObject { put("profile_id", profileId); put("url", url) }) { select(Columns.raw("id, url")) }.decodeSingle()

    suspend fun favouriteStickers(profileId: String): List<String> =
        db.from("favourite_stickers").select(Columns.raw("sticker")) {
            filter { eq("profile_id", profileId) }
            order("created_at", Order.DESCENDING)
        }.decodeList<FavouriteSticker>().map { it.sticker }

    suspend fun setFavouriteSticker(profileId: String, sticker: String, on: Boolean) {
        if (!on) { db.from("favourite_stickers").delete { filter { eq("profile_id", profileId); eq("sticker", sticker) } }; return }
        try {
            db.from("favourite_stickers").insert(buildJsonObject { put("profile_id", profileId); put("sticker", sticker) })
        } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
            if (e.code != "23505") throw e // already a favourite (from another device): fine
        }
    }

    suspend fun removeSticker(id: Long) { db.from("my_stickers").delete { filter { eq("id", id) } } }

    /** "I'm here": keeps your status dot fresh while Porch is open (the database sets the time). */
    suspend fun savePresence(profile: Profile) {
        if (ViewAs.on) return
        val state = if (profile.status in listOf("dnd", "playing", "invisible", "away")) profile.status else "online"
        db.from("presence").upsert(buildJsonObject {
            put("user_id", profile.id); put("state", state); put("activity", profile.activity.take(60)); put("source", "manual")
        })
    }

    /**
     * "I'm here" for [profile] (null: only look), and who else is around: one request since database update 125.
     * The server compares the times, so a phone whose clock is wrong sees the same people.
     */
    suspend fun imHere(profile: Profile?): Map<String, String> = try {
        rpcList<HereRow>("im_here", buildJsonObject {
            if (profile != null && !ViewAs.on) {
                put("p_profile", profile.id)
                put("p_state", if (profile.status in listOf("dnd", "playing", "invisible", "away")) profile.status else "online")
                put("p_activity", profile.activity.take(60))
            }
        }).filter { it.ago < 75 && it.state != "invisible" }.associate { it.userId to it.state }
    } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
        if (e.code != "PGRST202") throw e
        if (profile != null) savePresence(profile)   // a database without update 125
        activeNow()
    }

    /** Who is around right now, among the people the database lets you see (like the website: fresh within 70 s). */
    suspend fun activeNow(): Map<String, String> {
        val now = java.time.Instant.now()
        // Only people seen in the last few minutes: everyone else is offline anyway.
        val since = now.minusSeconds(300).toString()
        return db.from("presence").select(Columns.raw("user_id, state, updated_at")) { filter { gte("updated_at", since) } }
            .decodeList<PresenceRow>()
            .filter { r ->
                val t = runCatching { java.time.OffsetDateTime.parse(r.updatedAt).toInstant() }.getOrNull()
                t != null && java.time.Duration.between(t, now).seconds < 70 && r.state != "invisible"
            }
            .associate { it.userId to it.state }
    }

    /** When someone was last active, if their privacy setting lets you see it (null if not, or if they're invisible). */
    suspend fun lastSeen(profileId: String): String? =
        db.from("presence").select(Columns.raw("user_id, state, updated_at")) { filter { eq("user_id", profileId) } }
            .decodeList<PresenceRow>().firstOrNull()?.takeIf { it.state != "invisible" }?.updatedAt

    /** The chats this profile is in, newest first, for the live connection to follow. */
    suspend fun myChatIds(profileId: String, max: Int): List<String> =
        db.from("chat_members").select(Columns.raw("chat_id")) {
            filter { eq("profile_id", profileId) }
            order("id", Order.DESCENDING)
            limit(max.toLong())
        }.decodeList<JsonObject>().mapNotNull { it["chat_id"]?.jsonPrimitive?.contentOrNull }

    /** The newest post this person may see (one small request, to notice new posts). */
    suspend fun latestPostId(): Long? =
        db.from("posts").select(Columns.raw("id")) {
            order("id", Order.DESCENDING)
            limit(1)
        }.decodeList<JsonObject>().firstOrNull()?.get("id")?.jsonPrimitive?.longOrNull

    // ------------------------------------------------------------ posts

    /** Remembers who was just shown, so their profile opens with its name and picture at once. */
    private fun know(people: List<MiniProfile>) = KnownPeople.add(AppState.me?.id, people)

    private suspend fun feedRpc(params: JsonObject): List<FeedPost> = loadFeed(params).also { posts ->
        know(posts.map { MiniProfile(it.authorId, it.authorUsername, it.authorName, it.authorAvatar, it.authorVerified, it.authorIsBot) })
    }

    private suspend fun loadFeed(params: JsonObject): List<FeedPost> {
        try {
            return rpcList("feed_posts_with_photos", params)
        } catch (e: PostgrestRestException) {
            if (e.code != "PGRST202") throw e
        }
        // Older databases can still show the first photo.
        return try {
            rpcList("feed_posts", params)
        } catch (e: PostgrestRestException) {
            if (params.containsKey("p_offset") && e.code == "PGRST202") {
                rpcList("feed_posts", JsonObject(params - "p_offset"))
            } else throw e
        }
    }

    suspend fun feed(tab: String, before: String? = null, offset: Int = 0, limit: Int = 20): List<FeedPost> =
        feedRpc(buildJsonObject {
            put("p_tab", tab); put("p_limit", limit)
            if (tab == "for_you" && offset > 0) put("p_offset", offset)
            if (before != null) put("p_before", before)   // For You: when this visit began (110), see FeedVisit
        })

    suspend fun setPin(kind: String, id: Long, pin: Boolean) {
        db.rpc("set_pin", buildJsonObject { put("p_kind", kind); put("p_id", id); put("p_pin", pin) })
    }

    suspend fun pinnedPostId(profile: String): Long? =
        db.from("profile_pins").select(Columns.raw("post_id")) { filter { eq("profile_id", profile) } }
            .decodeList<JsonObject>().firstOrNull()?.get("post_id")?.jsonPrimitive?.longOrNull

    /** Hide a post from your feeds, or show it again (database update 087). */
    suspend fun hidePost(postId: Long, hide: Boolean) {
        val me = AppState.me?.id ?: return
        if (hide) db.from("feed_hides").upsert(buildJsonObject { put("viewer", me); put("post_id", postId) }) { ignoreDuplicates = true }
        else db.from("feed_hides").delete { filter { eq("viewer", me); eq("post_id", postId) } }
    }

    /** For You: 1 interested, -1 not interested, 0 closed the question, null takes it back (database update 112). */
    suspend fun setInterest(postId: Long, value: Int?) {
        db.rpc("set_feed_interest", buildJsonObject { put("p_post", postId); put("p_value", value) })
    }

    /** Snooze someone for 30 days in your feeds, or end it. */
    suspend fun snooze(author: String, on: Boolean) {
        val me = AppState.me?.id ?: return
        if (on) db.from("feed_snoozes").upsert(buildJsonObject {
            put("viewer", me); put("author", author); put("until", java.time.Instant.now().plus(java.time.Duration.ofDays(30)).toString())
        })
        else db.from("feed_snoozes").delete { filter { eq("viewer", me); eq("author", author) } }
    }

    /** People you snoozed, still snoozed now. */
    suspend fun snoozed(): List<JsonObject> {
        val me = AppState.me?.id ?: return emptyList()
        return db.from("feed_snoozes").select(Columns.raw("author, until, profile:profiles!feed_snoozes_author_fkey(id, username, display_name, avatar_url)")) {
            filter { eq("viewer", me); gt("until", java.time.Instant.now().toString()) }
        }.decodeList()
    }

    /** Who can comment on a post: "everyone", "friends" or "off" (database update 086). */
    suspend fun whoCanComment(post: Long): String =
        db.from("posts").select(Columns.raw("who_can_comment")) { filter { eq("id", post) } }
            .decodeList<JsonObject>().firstOrNull()?.get("who_can_comment")?.jsonPrimitive?.contentOrNull ?: "everyone"

    suspend fun setWhoCanComment(post: Long, who: String) {
        db.rpc("set_post_comments", buildJsonObject { put("p_post", post); put("p_who", who) })
    }

    /** Whether this profile may write a comment on the post now. */
    suspend fun canComment(post: Long, profile: String): Boolean =
        db.rpc("comment_allowed", buildJsonObject { put("p_post", post); put("p_author", profile) })
            .decodeAs<Boolean?>() ?: true

    suspend fun pinnedCommentId(post: Long): Long? =
        db.from("comment_pins").select(Columns.raw("comment_id")) { filter { eq("post_id", post) } }
            .decodeList<JsonObject>().firstOrNull()?.get("comment_id")?.jsonPrimitive?.longOrNull

    /** The pinned messages of a chat, newest message first (update 128 allows several). */
    suspend fun pinnedMessages(chat: String): List<Message> =
        db.from("message_pins").select(Columns.raw("message:messages(*)")) { filter { eq("chat_id", chat) }; limit(50) }
            .decodeList<JsonObject>().mapNotNull { row ->
                row["message"]?.takeIf { it != JsonNull }?.let { Backend.json.decodeFromJsonElement(Message.serializer(), it) }
            }.sortedByDescending { it.id }

    suspend fun profilePosts(authorId: String, before: String? = null): List<FeedPost> =
        feedRpc(buildJsonObject {
            put("p_author", authorId); put("p_limit", 20)
            if (before != null) put("p_before", before)
        })

    /** What a profile reposted, newest first, all in one request (database update 099). They have their own tab. */
    suspend fun profileReposts(profileId: String): List<FeedPost> =
        db.rpc("profile_reposts", buildJsonObject { put("p_profile", profileId); put("p_limit", 50) }).decodeAs<List<JsonObject>>().map { r ->
            Backend.json.decodeFromJsonElement(FeedPost.serializer(), r).copy(
                repostedBy = r["reposter"]?.let { Backend.json.decodeFromJsonElement(TagRef.serializer(), it) },
                repostedAt = r["reposted_at"]?.jsonPrimitive?.contentOrNull)
        }

    suspend fun groupPosts(communityId: String, before: String? = null): List<FeedPost> =
        feedRpc(buildJsonObject {
            put("p_community", communityId); put("p_limit", 20)
            if (before != null) put("p_before", before)
        })

    suspend fun post(id: Long): FeedPost? =
        feedRpc(buildJsonObject { put("p_post", id); put("p_limit", 1) }).firstOrNull()

    /** Your Close friends list (database update 059): only you can read it. */
    suspend fun closeFriendIds(ownerId: String): Set<String> =
        db.from("close_friends").select(Columns.raw("friend_id")) { filter { eq("owner_id", ownerId) } }
            .decodeList<kotlinx.serialization.json.JsonObject>()
            .mapNotNull { it["friend_id"]?.jsonPrimitive?.contentOrNull }.toSet()

    suspend fun setCloseFriend(ownerId: String, friendId: String, on: Boolean) {
        val t = db.from("close_friends")
        if (on) t.insert(buildJsonObject { put("owner_id", ownerId); put("friend_id", friendId) })
        else t.delete { filter { eq("owner_id", ownerId); eq("friend_id", friendId) } }
    }

    // ------------------------------------------------------------ owner investigation (013, 067)
    // Owner only, a reason every time, a recent two-step code; the database logs each look.

    suspend fun ownerActivity(profile: String, reason: String): JsonObject =
        db.rpc("owner_account_activity", buildJsonObject { put("p_profile", profile); put("p_reason", reason) }).decodeAs<JsonObject>()

    // The read-only "See as them" view (ViewAs.kt, database update 102): these run as the owner.
    /** The view's id, and the account to load. */
    suspend fun viewAsStart(profile: String, reason: String): Pair<String, String> =
        db.rpc("owner_view_as_start", buildJsonObject { put("p_profile", profile); put("p_reason", reason) }).decodeAs<JsonObject>()
            .let { it["session_id"]!!.jsonPrimitive.content to it["account_id"]!!.jsonPrimitive.content }

    suspend fun viewAsOpenChat(session: String, chat: String): Boolean =
        db.rpc("owner_view_as_open_chat", buildJsonObject { put("p_session", session); put("p_chat", chat) }).decodeAs<Boolean>()

    /** From when its rows are shown; null: the view has ended (update 103). */
    suspend fun viewAsOpenApp(session: String, app: String): String? =
        db.rpc("owner_view_as_open_app", buildJsonObject { put("p_session", session); put("p_app", app) }).decodeAs<String?>()

    suspend fun viewAsRemove(session: String, kind: String, id: Long?, profile: String?): Boolean =
        db.rpc("owner_view_as_remove", buildJsonObject { put("p_session", session); put("p_kind", kind); put("p_id", id); put("p_profile", profile) }).decodeAs<Boolean>()

    suspend fun viewAsTouch(session: String): Boolean = db.rpc("owner_view_as_touch", buildJsonObject { put("p_session", session) }).decodeAs<Boolean>()

    suspend fun viewAsEnd(session: String, why: String) { db.rpc("owner_view_as_end", buildJsonObject { put("p_session", session); put("p_reason", why) }) }

    suspend fun investigateChats(profile: String, reason: String): List<InvestigatedChat> =
        rpcList("owner_investigate_chats", buildJsonObject { put("p_profile", profile); put("p_reason", reason) })

    suspend fun investigateMessages(chat: String, reason: String, before: Long? = null): List<InvestigatedMessage> =
        rpcList("owner_investigate_messages", buildJsonObject {
            put("p_chat", chat); put("p_reason", reason); put("p_limit", 100)
            if (before != null) put("p_before", before)
        })

    // Update 096: the same rules (owner, reason, code, logged) for media, reactions and removing.
    suspend fun investigateMedia(chat: String, reason: String, before: Long? = null): List<InvestigatedMedia> =
        rpcList("owner_investigate_files", buildJsonObject {
            put("p_chat", chat); put("p_reason", reason)
            if (before != null) put("p_before", before)
        })

    suspend fun investigateReactions(chat: String, reason: String): List<InvestigatedReaction> =
        rpcList("owner_investigate_reactions", buildJsonObject { put("p_chat", chat); put("p_reason", reason) })

    suspend fun removedMessages(profile: String, reason: String): List<RemovedMessage> =
        rpcList("owner_removed_messages", buildJsonObject { put("p_profile", profile); put("p_reason", reason) })

    suspend fun ownerRemoveMessage(id: Long, reason: String) {
        db.rpc("owner_remove_message", buildJsonObject { put("p_message", id); put("p_reason", reason) })
    }

    suspend fun ownerRemoveReaction(message: Long, profile: String, reason: String) {
        db.rpc("owner_remove_reaction", buildJsonObject { put("p_message", message); put("p_profile", profile); put("p_reason", reason) })
    }

    /** Owner, in a chat they are in, or in the read-only view: a message, or [reactionOf]'s reaction to it (131). */
    suspend fun ownerRemoveInChat(message: Long, reactionOf: String? = null) {
        if (ViewAs.on) return ViewAs.remove(if (reactionOf == null) "message" else "reaction", message, reactionOf)
        db.rpc("owner_remove_in_chat", buildJsonObject { put("p_message", message); put("p_profile", reactionOf) })
    }
    suspend fun ownerRemoveNote(profile: String) {
        if (ViewAs.on) return ViewAs.remove("note", null, profile)
        db.rpc("owner_remove_note", buildJsonObject { put("p_profile", profile) })
    }

    // Voice calls (140)
    suspend fun startCall(chat: String): String = db.rpc("start_call", buildJsonObject { put("p_chat", chat) }).decodeAs<String>()
    /** Who started this call; null when it can't be read. */
    suspend fun callerOf(call: String): String? = db.from("calls").select(Columns.raw("caller")) { filter { eq("id", call) } }.decodeList<JsonObject>().firstOrNull()?.get("caller")?.jsonPrimitive?.contentOrNull
    /** False when another of your devices was first, or it is over. */
    suspend fun answerCall(call: String, device: String): Boolean = db.rpc("answer_call", buildJsonObject { put("p_call", call); put("p_device", device) }).decodeAs<Boolean>()
    suspend fun endCall(call: String, why: String = "cancelled") { db.rpc("end_call", buildJsonObject { put("p_call", call); put("p_why", why) }) }
    /** The call that rings for you now, with who it is; null when there is none, or that chat is muted. */
    suspend fun ringingCall(): RingingCall? = db.rpc("my_ringing_call").data.takeIf { it != "null" && it.isNotBlank() }?.let { Backend.json.decodeFromString<RingingCall>(it) }

    /** Your calls, newest first, 40 at a time; [before] is the last one you have. */
    suspend fun recentCalls(before: Long? = null): List<RecentCall> = rpcList("recent_calls", buildJsonObject { if (before != null) put("p_before", before) })

    // Porch coins (097). [request] is made once per send, so trying again can't send twice.
    suspend fun myCoins(): Coins = db.rpc("my_coins").decodeAs<Coins>()

    suspend fun sendCoins(to: String, amount: Long, note: String, request: String, chat: String? = null) {
        db.rpc("send_coins", buildJsonObject { put("p_to", to); put("p_amount", amount); put("p_note", note); put("p_request", request); if (chat != null) put("p_chat", chat) })
    }

    // Collecting coins (190)
    suspend fun myQuests(): Quests = db.rpc("my_quests").decodeAs()
    /** Gives back how many coins you have now. */
    suspend fun claimQuest(id: Long): Long = db.rpc("claim_quest", buildJsonObject { put("p_quest", id) }).decodeAs()
    suspend fun ownerQuests(): OwnerQuests = db.rpc("owner_quests").decodeAs()
    suspend fun saveQuest(q: OwnerQuest) {
        db.rpc("owner_save_quest", buildJsonObject { put("p_id", q.id); put("p_goal", q.goal); put("p_every", q.every); put("p_target", q.target); put("p_coins", q.coins)
            put("p_title", q.title); put("p_live", q.live); put("p_ends", q.endsAt) })
    }

    /** Everybody by their coins, fifty at a time (owner only). */
    suspend fun coinPeople(from: Int, least: Boolean): List<CoinSupply.Top> = db.rpc("owner_coin_people", buildJsonObject { put("p_from", from); put("p_least", least) }).decodeAs()
    suspend fun coinSupply(): CoinSupply = db.rpc("owner_coin_supply").decodeAs()
    /** A gift to everybody; gives back how many people were told. */
    suspend fun giftToAll(title: String, body: String, coins: Int, hours: Int): Int =
        db.rpc("owner_gift", buildJsonObject { put("p_title", title); put("p_body", body); put("p_coins", coins); put("p_hours", hours) }).decodeAs()
    suspend fun endGift(id: Long) { db.rpc("owner_end_gift", buildJsonObject { put("p_id", id) }) }

    // The coin shop (109)
    suspend fun myShop(): Shop = ShopArt.fill(OfflineStore.app) { have ->
        db.rpc("my_shop_light", buildJsonObject { putJsonArray("p_have") { have.forEach { add(it) } } }).decodeAs<Shop>()
    }
    suspend fun shopItems(ids: List<String>): List<ShopItem> = db.from("shop_items").select(Columns.raw("*")) { filter { isIn("id", ids) } }.decodeList()
    suspend fun looks(ids: List<String>): List<ProfileLook> = db.from("profile_looks").select { filter { isIn("profile_id", ids) } }.decodeList()
    suspend fun claimWelcomeCoins() { db.rpc("claim_welcome_coins") }
    suspend fun buyShopItem(item: String, price: Long, to: String?, request: String) {
        db.rpc("buy_from_shop", buildJsonObject { put("p_item", item); put("p_price", price); put("p_to", to); put("p_request", request) })
    }
    suspend fun wearShopItem(kind: String, item: String?) { db.rpc("wear_shop_item", buildJsonObject { put("p_kind", kind); put("p_item", item) }) }
    suspend fun ownerShopItem(item: String, price: Long, onSale: Boolean) {
        db.rpc("owner_shop_item", buildJsonObject { put("p_item", item); put("p_price", price); put("p_on_sale", onSale) })
    }

    // Coins on a post (098)
    suspend fun giftInfo(post: Long): GiftInfo = db.rpc("post_gift_info", buildJsonObject { put("p_post", post) }).decodeAs<GiftInfo>()

    suspend fun giftPost(post: Long, amount: Long, request: String): GiftInfo =
        db.rpc("gift_post", buildJsonObject { put("p_post", post); put("p_amount", amount); put("p_request", request) }).decodeAs<GiftInfo>()

    suspend fun giveCoins(to: String, amount: Long, note: String, request: String) {
        db.rpc("owner_give_coins", buildJsonObject { put("p_to", to); put("p_amount", amount); put("p_note", note); put("p_request", request) })
    }

    /** Owner: how many coins this profile has (101). */
    suspend fun coinsOf(profile: String): Long = db.rpc("owner_coins_of", buildJsonObject { put("p_profile", profile) }).decodeAs<Long>()

    /** Owner: how many coins exist, and how many profiles have some. */
    suspend fun coinTotals(): Pair<Long, Long> = db.rpc("owner_coin_totals").decodeAs<JsonObject>().let {
        (it["coins"]?.jsonPrimitive?.longOrNull ?: 0) to (it["holders"]?.jsonPrimitive?.longOrNull ?: 0)
    }

    /** Owner only: who is here now or was in the last hour. Also people who hide their status from others (marked). */
    suspend fun activePeople(): List<ActivePerson> = rpcList("owner_active_people", buildJsonObject { })
    suspend fun mostActive(days: Int): MostActive = db.rpc("owner_most_active", buildJsonObject { put("p_days", days) }).decodeAs<MostActive>()

    /** Owner only: how much one person uses Porch. Numbers, never whom they write to (131). */
    suspend fun personStats(profile: String): PersonStats = db.rpc("owner_person_stats", buildJsonObject { put("p_profile", profile) }).decodeAs<PersonStats>()
    suspend fun topPosters(days: Int): List<TopPoster> = rpcList("owner_top_posters", buildJsonObject { put("p_days", days) })

    suspend fun topChatters(days: Int): List<TopChatter> = rpcList("owner_top_chatters", buildJsonObject { put("p_days", days) })

    suspend fun topCallers(days: Int): List<TopCaller> = rpcList("owner_top_callers", buildJsonObject { put("p_days", days) })

    /** Two-step check for the owner tools: the id of a verified authenticator, or null if none is set up. */
    suspend fun verifiedTotpFactor(): String? =
        sb.auth.mfa.retrieveFactorsForCurrentUser().firstOrNull { it.factorType == "totp" && it.isVerified }?.id

    /** Start setting up an authenticator app: the factor id, the secret to type in, and an otpauth:// link. */
    suspend fun enrollTotp(): Triple<String, String, String> {
        // a half-finished earlier setup would block a new one
        runCatching { sb.auth.mfa.retrieveFactorsForCurrentUser().filter { it.factorType == "totp" && !it.isVerified }.forEach { sb.auth.mfa.unenroll(it.id) } }
        val f = sb.auth.mfa.enroll(io.github.jan.supabase.auth.mfa.FactorType.TOTP, friendlyName = "Porch owner")
        return Triple(f.id, f.data.secret, f.data.uri)
    }

    suspend fun verifyTotp(factorId: String, code: String) { sb.auth.mfa.createChallengeAndVerify(factorId, code) }

    // ------------------------------------------------------------ admin: dashboard and rules

    /** The numbers on the Admin dashboard (staff with stats.view). */
    /** How many people are here now, in the last hour and in the last 24 hours: totals, never who (update 105). */
    suspend fun adminActive(): JsonObject = db.rpc("admin_active").decodeAs<JsonObject>()

    suspend fun adminOverview(): JsonObject = db.rpc("admin_overview").decodeAs<JsonObject>()

    suspend fun adminActivity(days: Int = 14): List<AdminDay> = rpcList("admin_activity", buildJsonObject { put("p_days", days) })
    suspend fun adminUsage(days: Int = 14): List<AdminDay> = rpcList("admin_usage", buildJsonObject { put("p_days", days) })

    /** Admin → People. filter: all, people, new, reported, suspended, banned, staff, pages, bots. */
    suspend fun adminUsers(query: String, filter: String, offset: Int = 0, limit: Int = 50): List<AdminUser> =
        rpcList("admin_users", buildJsonObject { put("p_query", query); put("p_filter", filter); put("p_limit", limit); put("p_offset", offset) })

    /** Admin → Posts: newest posts or comments, or those matching the search. */
    suspend fun adminContent(comments: Boolean, query: String, offset: Int = 0): List<AdminItem> {
        val rows = rpcList<AdminItem>(if (comments) "admin_comments" else "admin_posts",
            buildJsonObject { put("p_query", query); put("p_author", kotlinx.serialization.json.JsonNull); put("p_limit", 40); put("p_offset", offset) })
        return if (comments) withCommentPhotos(rows) else rows
    }

    /** The photos of these comments (admin_comments gives only the words). */
    private suspend fun withCommentPhotos(rows: List<AdminItem>): List<AdminItem> {
        if (rows.isEmpty()) return rows
        val photos = db.from("comments").select(Columns.raw("id, image_url")) { filter { isIn("id", rows.map { it.id }) } }.decodeList<JsonObject>()
            .associate { it["id"]?.jsonPrimitive?.longOrNull to it["image_url"]?.jsonPrimitive?.contentOrNull }
        return rows.map { it.copy(imageUrl = photos[it.id]) }
    }

    suspend fun siteBanner(): SiteBanner? =
        db.from("site_announcement").select(Columns.raw("body, link, tone, updated_at")).decodeSingleOrNull()

    /** The banner at the top of the app (owner). An empty text takes it down. */
    suspend fun setBanner(body: String, link: String, tone: String) {
        db.rpc("set_announcement", buildJsonObject { put("p_body", body); put("p_link", link); put("p_tone", tone) })
    }

    /** A message to everyone's notifications and phones (owner and admins). Returns how many it went to. */
    suspend fun sendBroadcast(title: String, body: String, link: String): String =
        rpcText("send_broadcast", buildJsonObject { put("p_title", title); put("p_body", body); put("p_link", link) })

    const val AUDIT_PAGE = 200

    /** The audit log (owner and admins), newest first, with usernames. [before]: the page older than that line. */
    suspend fun auditLog(before: Long? = null, actor: String? = null): Pair<List<AuditRow>, Map<String, String>> {
        val rows = db.from("audit_log").select(Columns.raw("id, created_at, actor_profile, actor_role, action, target_profile, details, result, undone_at")) {
            if (before != null || actor != null) filter { if (before != null) lt("id", before); if (actor != null) eq("actor_id", actor) }
            order("id", Order.DESCENDING); limit(AUDIT_PAGE.toLong())
        }.decodeList<AuditRow>()
        val ids = rows.flatMap { listOfNotNull(it.actorProfile, it.targetProfile) }.distinct()
        val names = if (ids.isEmpty()) emptyMap() else db.from("profiles").select(Columns.raw("id, username")) { filter { isIn("id", ids) } }
            .decodeList<Profile>().associate { it.id to it.username }
        return rows to names
    }

    /** All rules with their values (any staff, update 066). */
    suspend fun adminRules(): List<AppRule> = rpcList("admin_rules")

    /** Change a rule: owner only; the database checks the range and logs it. */
    suspend fun setRule(key: String, value: Int) { db.rpc("admin_set_rule", buildJsonObject { put("p_key", key); put("p_value", value) }) }

    // ------------------------------------------------------------ games (update 065)

    private const val GAME = "*, x:profiles!game_matches_x_id_fkey($MINI), o:profiles!game_matches_o_id_fkey($MINI)"

    suspend fun myGames(): List<GameMatch> = db.from("game_matches").select(Columns.raw(GAME)) {
        order("updated_at", Order.DESCENDING); limit(60)
    }.decodeList()

    suspend fun game(id: String): GameMatch? = db.from("game_matches").select(Columns.raw(GAME)) { filter { eq("id", id) } }.decodeSingleOrNull()

    suspend fun startGame(friend: String, kind: String): String =
        rpcText("game_start", buildJsonObject { put("p_other", friend); put("p_kind", kind) })

    suspend fun gameMove(id: String, cell: Int) { db.rpc("game_move", buildJsonObject { put("p_match", id); put("p_cell", cell) }) }

    /** A chess move, the position after it, and how it ended the game if it did (update 074). */
    suspend fun chessMove(id: String, uci: String, fen: String, result: String?) {
        db.rpc("game_chess_move", buildJsonObject { put("p_match", id); put("p_uci", uci); put("p_fen", fen); put("p_result", result) })
    }

    // ------------------------------------------------------------ Ludo (update 075)

    suspend fun myLudo(): List<LudoGame> = db.from("ludo_games").select { order("updated_at", Order.DESCENDING); limit(40) }.decodeList()
    suspend fun ludo(id: String): LudoGame? = db.from("ludo_games").select { filter { eq("id", id) } }.decodeSingleOrNull()
    /** The players' names and pictures, in any order. */
    suspend fun profilesById(ids: Collection<String>): Map<String, Profile> =
        if (ids.isEmpty()) emptyMap()
        else db.from("profiles").select(Columns.raw(MINI)) { filter { isIn("id", ids.toList()) } }.decodeList<Profile>().associateBy { it.id }
    suspend fun ludoStart(friends: List<String>): String =
        rpcText("ludo_start", buildJsonObject { putJsonArray("p_friends") { friends.forEach { add(it) } } })
    // Snakes and ladders and Last card (200)
    suspend fun myTables(): List<TableGame> = db.from("table_games").select { order("updated_at", Order.DESCENDING); limit(40) }.decodeList()
    private suspend fun table(name: String, id: String, more: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}): TableGame = db.rpc(name, buildJsonObject { put("p_game", id); more() }).decodeAs<TableGame>()
    suspend fun tableLook(id: String) = table("table_look", id)
    suspend fun tableSkip(id: String) = table("table_skip", id)
    suspend fun snakesRoll(id: String) = table("snakes_roll", id)
    suspend fun cardsDraw(id: String) = table("cards_draw", id)
    suspend fun cardsPass(id: String) = table("cards_pass", id)
    suspend fun cardsPlay(id: String, card: String, color: String?, said: Boolean) = table("cards_play", id) { put("p_card", card); put("p_color", color); put("p_said", said) }
    suspend fun tableStart(kind: String, friends: List<String>): String = rpcText("table_start", buildJsonObject { put("p_kind", kind); putJsonArray("p_friends") { friends.forEach { add(it) } } })
    suspend fun tableLeave(id: String) { db.rpc("table_leave", buildJsonObject { put("p_game", id) }) }
    suspend fun tableHide(id: String) { db.rpc("table_hide", buildJsonObject { put("p_game", id) }) }
    suspend fun ludoRoll(id: String): LudoGame = db.rpc("ludo_roll", buildJsonObject { put("p_game", id) }).decodeAs<LudoGame>()
    suspend fun ludoMove(id: String, piece: Int): LudoGame = db.rpc("ludo_move", buildJsonObject { put("p_game", id); put("p_piece", piece) }).decodeAs<LudoGame>()
    /** Gives up a Coin match, also right after the first roll: the other player gets the coins (update 164). */
    suspend fun ludoGiveUp(id: String) { db.rpc("ludo_give_up", buildJsonObject { put("p_game", id) }) }
    suspend fun ludoLeave(id: String) { db.rpc("ludo_leave", buildJsonObject { put("p_game", id) }) }
    suspend fun ludoSkip(id: String): LudoGame = db.rpc("ludo_skip", buildJsonObject { put("p_game", id) }).decodeAs<LudoGame>()
    suspend fun ludoHide(id: String, hide: Boolean = true) { db.rpc("ludo_hide", buildJsonObject { put("p_game", id); put("p_hide", hide) }) }

    /** Coin match (update 142): ask (an amount), take it back (0), or answer (yes, with the amount you saw). */
    suspend fun coinMatch(id: String, amount: Int?, yes: Boolean?) { db.rpc("coin_match", buildJsonObject { put("p_game", id); put("p_amount", amount); put("p_yes", yes) }) }
    suspend fun coinMatchInfo(): CoinMatchInfo = db.rpc("coin_match_info").decodeAs()

    /** Quick match (update 141): the game that was found, or null while nobody else is waiting. */
    suspend fun findGame(kind: String, new: Boolean): String? =
        db.rpc("game_find", buildJsonObject { put("p_kind", kind); put("p_new", new) }).data.trim().trim('"').takeIf { it.isNotBlank() && it != "null" }
    /** The same for a Coin match (update 145): only with others who want one; [most] is what you put in at most. */
    suspend fun findCoinMatch(kind: String, most: Int, new: Boolean): String? =
        db.rpc("coin_find", buildJsonObject { put("p_kind", kind); put("p_most", most); put("p_new", new) }).data.trim().trim('"').takeIf { it.isNotBlank() && it != "null" }
    suspend fun stopFinding(): String? = db.rpc("game_find_stop").data.trim().trim('"').takeIf { it.isNotBlank() && it != "null" }
    suspend fun sayInGame(id: String, code: String) { db.rpc("game_say", buildJsonObject { put("p_game", id); put("p_say", code) }) }
    suspend fun claimGame(id: String) { db.rpc("game_claim", buildJsonObject { put("p_game", id) }) }

    suspend fun resignGame(id: String) { db.rpc("game_resign", buildJsonObject { put("p_match", id) }) }

    /** Remove a finished game from your list, or put it back (update 072). */
    suspend fun hideGame(id: String, hide: Boolean = true) { db.rpc("game_hide", buildJsonObject { put("p_match", id); put("p_hide", hide) }) }

    /** Your pinned chats (update 068): chat id to when it was pinned. */
    suspend fun pinnedChats(profileId: String): Map<String, String> =
        db.from("pinned_chats").select(Columns.raw("chat_id, pinned_at")) { filter { eq("profile_id", profileId) } }
            .decodeList<JsonObject>().associate { it["chat_id"]!!.jsonPrimitive.content to it["pinned_at"]!!.jsonPrimitive.content }

    suspend fun pinChat(profileId: String, chatId: String, pin: Boolean) {
        if (pin) db.from("pinned_chats").insert(buildJsonObject { put("profile_id", profileId); put("chat_id", chatId) })
        else db.from("pinned_chats").delete { filter { eq("profile_id", profileId); eq("chat_id", chatId) } }
    }

    /** Your live friendship streaks, by chat (database update 064): days in a row you both wrote. */
    suspend fun myStreaks(): Map<String, Streak> =
        rpcList<Streak>("my_streaks").associateBy { it.chatId }

    /** Someone's story highlights you may see (database update 061). */
    suspend fun profileHighlights(profileId: String): List<Highlight> =
        rpcList("profile_highlights", buildJsonObject { put("p_profile", profileId) })

    /** The stories in a highlight that you may see, oldest first. */
    suspend fun highlightStories(id: Long): List<Story> =
        rpcList("highlight_stories", buildJsonObject { put("p_highlight", id) })

    /** All your own stories, newest first (old ones too), to pick from for a highlight. */
    suspend fun myStories(profileId: String): List<Story> =
        db.from("stories").select(Columns.raw("id, profile_id, image_url, text_body, bg, audience, created_at")) {
            filter { eq("profile_id", profileId) }
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(200)
        }.decodeList()

    suspend fun highlightStoryIds(id: Long): Set<Long> =
        db.from("story_highlight_items").select(Columns.raw("story_id")) { filter { eq("highlight_id", id) } }
            .decodeList<JsonObject>().mapNotNull { it["story_id"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() }.toSet()

    /** Makes or changes a highlight: its name, then the stories added and taken out. */
    suspend fun saveHighlight(profileId: String, id: Long?, title: String, add: Collection<Long>, remove: Collection<Long>): Long {
        val hid = id ?: db.from("story_highlights").insert(buildJsonObject { put("profile_id", profileId); put("title", title) }) {
            select(Columns.raw("id"))
        }.decodeSingle<JsonObject>()["id"]!!.jsonPrimitive.content.toLong()
        if (id != null) db.from("story_highlights").update(buildJsonObject { put("title", title) }) { filter { eq("id", id) } }
        if (add.isNotEmpty()) db.from("story_highlight_items").insert(kotlinx.serialization.json.JsonArray(add.map { s ->
            buildJsonObject { put("highlight_id", hid); put("story_id", s) }
        }))
        if (remove.isNotEmpty()) db.from("story_highlight_items").delete {
            filter { eq("highlight_id", hid); isIn("story_id", remove.toList()) }
        }
        return hid
    }

    suspend fun deleteHighlight(id: Long) { db.from("story_highlights").delete { filter { eq("id", id) } } }

    /** Friends with a birthday today or this week (database update 057). */
    suspend fun friendBirthdays(days: Int = 7): List<FriendBirthday> =
        rpcList("friend_birthdays", buildJsonObject { put("p_days", days) })

    /** Add a poll to a post you just wrote (database update 056). */
    suspend fun addPoll(postId: Long, options: List<String>, days: Int, multi: Boolean = false) {
        db.rpc("add_poll", buildJsonObject {
            put("p_post", postId); put("p_days", days)
            if (multi) put("p_multi", true)   // only sent when needed, so older servers still take single polls
            put("p_options", kotlinx.serialization.json.JsonArray(options.map { kotlinx.serialization.json.JsonPrimitive(it) }))
        })
    }

    /** Vote (null takes your vote back); returns the poll as you now see it. */
    suspend fun votePoll(postId: Long, choice: Int?): PollView? =
        db.rpc("vote_poll", buildJsonObject { put("p_post", postId); put("p_choice", choice) })
            .data.takeIf { it.isNotBlank() && it != "null" }?.let { Backend.json.decodeFromString(PollView.serializer(), it) }

    /** The author ends their poll now (089). */
    suspend fun endPoll(postId: Long): PollView? =
        db.rpc("end_poll", buildJsonObject { put("p_post", postId) })
            .data.takeIf { it.isNotBlank() && it != "null" }?.let { Backend.json.decodeFromString(PollView.serializer(), it) }

    /** Posts with a #hashtag, newest first (database update 055). */
    suspend fun tagPosts(tag: String, before: Long?): List<FeedPost> =
        rpcList("tag_posts", buildJsonObject { put("p_tag", tag); before?.let { put("p_before", it) } })

    /** The tags most people used this week. */
    suspend fun trendingTags(): List<TrendingTag> =
        rpcList("trending_tags", buildJsonObject { put("p_days", 7); put("p_limit", 12) })

    suspend fun savedPosts(before: Long?, collection: String? = null): List<FeedPost> =
        rpcList("saved_posts", buildJsonObject { before?.let { put("p_before", it) }; collection?.let { put("p_collection", it) } })

    /** Your saved-post collections and how many posts each holds (090). */
    suspend fun savedCollections(): List<Pair<String, Int>> =
        rpcList<JsonObject>("saved_collections", buildJsonObject { })
            .map { it["name"]!!.jsonPrimitive.content to (it["posts"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0) }

    /** Put a saved post in a collection, or take it out (null). */
    suspend fun setSavedCollection(postId: Long, collection: String?) {
        val me = AppState.me?.id ?: return
        db.from("post_bookmarks").update(buildJsonObject { put("collection", collection?.trim()?.take(40)?.ifBlank { null }?.let { JsonPrimitive(it) } ?: JsonNull) }) {
            filter { eq("profile_id", me); eq("post_id", postId) }
        }
    }

    suspend fun setPostSaved(postId: Long, profileId: String, saved: Boolean): Long? {
        val bookmarks = db.from("post_bookmarks")
        if (!saved) {
            bookmarks.delete { filter { eq("profile_id", profileId); eq("post_id", postId) } }
            return null
        }
        try {
            return bookmarks.insert(buildJsonObject {
                put("profile_id", profileId)
                put("post_id", postId)
            }) { select(Columns.raw("id")) }.decodeSingle<IdOnly>().id
        } catch (e: PostgrestRestException) {
            if (e.code != "23505") throw e
            return bookmarks.select(Columns.raw("id")) {
                filter { eq("profile_id", profileId); eq("post_id", postId) }
            }.decodeSingle<IdOnly>().id
        }
    }

    /** Writes a post and returns its id. Custom audience and tags are set right after. */
    suspend fun createPost(
        authorId: String, body: String, audience: String, photoUrls: List<String>, communityId: String?,
        feeling: String? = null, location: String? = null, quoteOf: Long? = null,
        people: List<String> = emptyList(), tags: List<String> = emptyList(), video: VideoRef? = null, song: Song? = null,
    ): Long {
        val id = db.from("posts").insert(buildJsonObject {
            put("author_id", authorId)
            put("body", body.trim())
            put("audience", audience)
            put("image_url", photoUrls.firstOrNull()?.let { JsonPrimitive(it) } ?: JsonNull)
            putAdditionalPhotos(photoUrls)
            put("community_id", communityId?.let { JsonPrimitive(it) } ?: JsonNull)
            feeling?.trim()?.takeIf { it.isNotEmpty() }?.let { put("feeling", it.take(60)) }
            location?.trim()?.takeIf { it.isNotEmpty() }?.let { put("location", it.take(80)) }
            quoteOf?.let { put("quote_of", it) }
            video?.let { put("video", it.toJson()) }
            song?.let { put("song", it.toJson()) }
        }) { select(Columns.raw("id")) }.decodeSingle<IdOnly>().id
        if (audience == "custom") setPostOptions(id, people = people)
        if (tags.isNotEmpty()) tagPeople(id, tags)
        return id
    }

    /** Videos (update 139): what I may still share today. */
    suspend fun videoRoom(): VideoRoom = db.rpc("my_video_room").decodeAs()

    /** The owner's Videos page. */
    suspend fun ownerVideos(): OwnerVideos = db.rpc("owner_videos").decodeAs()
    /** Deletes videos, or with [really] false only counts what would go. */
    suspend fun ownerCleanVideos(place: String, days: Int = 0, name: String? = null, person: String? = null, really: Boolean): VideosCleaned =
        db.rpc("owner_videos_clean", buildJsonObject { put("p_place", place); put("p_days", days); name?.let { put("p_name", it) }; person?.let { put("p_person", it) }; put("p_do", really) })
            .decodeAs<VideosCleaned>().also { if (really) FileHost.videosEnded(it.names) }

    suspend fun setPostOptions(postId: Long, audience: String? = null, hidden: Boolean? = null, people: List<String>? = null) {
        db.rpc("set_post_options", buildJsonObject {
            put("p_post", postId)
            audience?.let { put("p_audience", it) }
            hidden?.let { put("p_hidden", it) }
            people?.let { list -> putJsonArray("p_people") { list.forEach { add(it) } } }
        })
    }

    suspend fun tagPeople(postId: Long, people: List<String>) {
        db.rpc("tag_people", buildJsonObject {
            put("p_post", postId)
            putJsonArray("p_people") { people.forEach { add(it) } }
        })
    }

    /** Private profiles: can [viewer] see [owner]'s posts, stories and details? True before update 012. */
    suspend fun canSeePrivate(viewer: String, owner: String): Boolean = try {
        db.rpc("can_see_private", buildJsonObject { put("p_viewer", viewer); put("p_owner", owner) }).decodeAs<Boolean>()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        true
    }

    suspend fun followRequests(profile: String): List<FollowRequest> =
        db.rpc("follow_requests", buildJsonObject { put("p_profile", profile) }).decodeList()

    suspend fun respondFollowRequest(profile: String, follower: String, accept: Boolean) {
        db.rpc("respond_follow_request", buildJsonObject { put("p_profile", profile); put("p_follower", follower); put("p_accept", accept) })
    }

    suspend fun respondTag(postId: Long, accept: Boolean) {
        db.rpc("respond_tag", buildJsonObject { put("p_post", postId); put("p_accept", accept) })
    }

    /** React to a post (like, love, haha...). null takes the reaction away. */
    suspend fun setReaction(postId: Long, me: String, kind: String?, hadOne: Boolean) {
        when {
            kind == null -> db.from("likes").delete { filter { eq("post_id", postId); eq("user_id", me) } }
            hadOne -> db.from("likes").update(buildJsonObject { put("kind", kind) }) { filter { eq("post_id", postId); eq("user_id", me) } }
            else -> try {
                // before update 006 there is no "kind": a plain like
                val row = buildJsonObject { put("post_id", postId); put("user_id", me); put("kind", kind) }
                db.from("likes").insert(row)
            } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
                if (e.code != "23505") throw e
            }
        }
    }

    suspend fun postReactions(postId: Long): List<PostReaction> =
        rpcList("post_reactions", buildJsonObject { put("p_post", postId) })

    suspend fun mutualConnections(profileId: String): List<MutualRow> =
        runCatching { rpcList<MutualRow>("mutual_connections", buildJsonObject { put("p_profile", profileId) }) }.getOrDefault(emptyList())

    /** Reactions on these messages; throws if they couldn't be loaded (then keep what you have). */
    suspend fun messageReactions(ids: List<Long>): List<MessageReaction> =
        if (ids.isEmpty()) emptyList() else
            db.from("message_reactions").select(Columns.raw("message_id, profile_id, emoji")) {
                filter { isIn("message_id", ids) }
            }.decodeList<MessageReaction>()

    suspend fun setMessageReaction(messageId: Long, me: String, emoji: String?) {
        if (emoji == null) {
            db.from("message_reactions").delete { filter { eq("message_id", messageId); eq("profile_id", me) } }
        } else {
            // Not an upsert: that asks to rewrite every column, and people may only change the emoji,
            // so the database refused every reaction. Change yours if there is one, otherwise add it.
            val changed = db.from("message_reactions").update(buildJsonObject { put("emoji", emoji) }) {
                select(Columns.list("message_id"))
                filter { eq("message_id", messageId); eq("profile_id", me) }
            }.decodeList<JsonObject>()
            if (changed.isEmpty()) {
                db.from("message_reactions").insert(buildJsonObject {
                    put("message_id", messageId); put("profile_id", me); put("emoji", emoji)
                })
            }
        }
    }

    suspend fun deletePost(id: Long) {
        db.from("posts").delete { filter { eq("id", id) } }
    }

    suspend fun setLiked(postId: Long, me: String, liked: Boolean) {
        if (liked) {
            try {
                db.from("likes").insert(buildJsonObject { put("post_id", postId); put("user_id", me) })
            } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
                if (e.code != "23505") throw e   // already liked: fine
            }
        } else {
            db.from("likes").delete { filter { eq("post_id", postId); eq("user_id", me) } }
        }
    }

    suspend fun setReposted(postId: Long, me: String, reposted: Boolean) {
        if (reposted) {
            try {
                db.from("reposts").insert(buildJsonObject { put("post_id", postId); put("profile_id", me) })
            } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
                if (e.code != "23505") throw e
            }
        } else {
            db.from("reposts").delete { filter { eq("post_id", postId); eq("profile_id", me) } }
        }
    }

    private fun commentColumns(edited: Boolean, replies: Boolean = true) =
        Columns.raw("id, post_id, author_id, body, image_url, created_at, ${if (edited) "edited_at, " else ""}${if (replies) "reply_to, comment_reactions(comment_id, profile_id, emoji), " else ""}author:profiles!comments_author_id_fkey($MINI)")

    suspend fun comments(postId: Long): List<Comment> = loadComments(postId).also { rows -> know(rows.mapNotNull { it.author }) }

    private suspend fun loadComments(postId: Long): List<Comment> {
        suspend fun get(edited: Boolean, replies: Boolean) = db.from("comments").select(commentColumns(edited, replies)) {
            filter { eq("post_id", postId) }
            order("created_at", Order.ASCENDING)
            limit(300)
        }.decodeList<Comment>()
        // Older databases: no "reply_to" before update 015, no "edited_at" before 008.
        return try { get(edited = true, replies = true) } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
            val m = e.message.orEmpty()
            when {
                m.contains("reply_to") -> try { get(edited = true, replies = false) } catch (e2: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
                    if (e2.message.orEmpty().contains("edited_at")) get(edited = false, replies = false) else throw e2
                }
                m.contains("edited_at") -> get(edited = false, replies = false)
                else -> throw e
            }
        }
    }

    /** Reactions on these comments (empty before database update 015). */
    /** Your saved reaction set (null = the usual five). Throws before database update 016. */
    suspend fun reactionSet(profileId: String): List<String>? =
        db.from("reaction_sets").select(Columns.list("emojis")) { filter { eq("profile_id", profileId) } }
            .decodeList<JsonObject>().firstOrNull()?.get("emojis")?.jsonArray?.map { it.jsonPrimitive.content }?.takeIf { it.isNotEmpty() }

    /** Saves your reaction set; null goes back to the usual five. Not an upsert: only the emojis may change. */
    suspend fun saveReactionSet(profileId: String, emojis: List<String>?) {
        if (emojis == null) {
            db.from("reaction_sets").delete { filter { eq("profile_id", profileId) } }
            return
        }
        val row = buildJsonObject {
            put("emojis", JsonArray(emojis.map { JsonPrimitive(it) }))
            put("updated_at", java.time.Instant.now().toString())
        }
        val changed = db.from("reaction_sets").update(row) {
            select(Columns.list("profile_id"))
            filter { eq("profile_id", profileId) }
        }.decodeList<JsonObject>()
        if (changed.isEmpty()) {
            db.from("reaction_sets").insert(buildJsonObject {
                put("profile_id", profileId)
                row.forEach { (k, v) -> put(k, v) }
            })
        }
    }

    suspend fun commentReactions(ids: List<Long>): List<CommentReaction> {
        if (ids.isEmpty()) return emptyList()
        // throws if they couldn't be loaded (then keep what you have)
        return db.from("comment_reactions").select(Columns.list("comment_id", "profile_id", "emoji")) { filter { isIn("comment_id", ids) } }
            .decodeList<CommentReaction>()
    }

    /** The people behind a comment's reactions, for "who reacted" (someone whose profile you can't see is left out). */
    suspend fun commentReactors(comment: Long): List<PostReaction> {
        val given = commentReactions(listOf(comment))
        val people = given.map { it.profileId }.chunked(80).fold(emptyMap<String, Profile>()) { have, ids -> have + profilesById(ids) }
        return given.mapNotNull { r -> people[r.profileId]?.let { PostReaction(it.id, it.username, it.displayName, it.avatarUrl, it.verified, r.emoji) } }
    }

    /** React to a comment, change your reaction, or take it away (emoji null). Not an upsert: only the emoji may change. */
    suspend fun setCommentReaction(commentId: Long, me: String, emoji: String?) {
        if (emoji == null) {
            db.from("comment_reactions").delete { filter { eq("comment_id", commentId); eq("profile_id", me) } }
            return
        }
        val changed = db.from("comment_reactions").update(buildJsonObject { put("emoji", emoji) }) {
            select(Columns.list("comment_id"))
            filter { eq("comment_id", commentId); eq("profile_id", me) }
        }.decodeList<JsonObject>()
        if (changed.isEmpty()) db.from("comment_reactions").insert(buildJsonObject {
            put("comment_id", commentId); put("profile_id", me); put("emoji", emoji)
        })
    }

    suspend fun addComment(postId: Long, me: String, body: String, replyTo: Long? = null, imageUrl: String? = null): Long? {
        suspend fun add(withReply: Boolean) = db.from("comments").insert(buildJsonObject {
            put("post_id", postId); put("author_id", me); put("body", body.trim())
            if (imageUrl != null) put("image_url", imageUrl)
            if (withReply && replyTo != null) put("reply_to", replyTo)
        }) { select(Columns.raw("id")) }.decodeList<JsonObject>().firstOrNull()?.get("id")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        // before database update 015 there are no replies: post it as a plain comment
        return try { add(true) } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
            if (replyTo != null && e.message.orEmpty().contains("reply_to")) add(false) else throw e
        }
    }

    /** Fix the text of your own comment (database update 008). */
    suspend fun editComment(id: Long, body: String) {
        val saved = db.from("comments").update(buildJsonObject { put("body", body.trim()) }) {
            select(Columns.raw("id")); filter { eq("id", id) }
        }.decodeList<JsonObject>()
        // nothing changed: the database doesn't allow edits yet (update 008 not run)
        if (saved.isEmpty()) throw IllegalStateException("Editing comments needs the latest database update.")
    }

    /** Change the text of your own post (database update 022). */
    suspend fun editPost(id: Long, body: String) {
        val saved = db.from("posts").update(buildJsonObject { put("body", body.trim()) }) {
            select(Columns.raw("id")); filter { eq("id", id) }
        }.decodeList<JsonObject>()
        if (saved.isEmpty()) throw IllegalStateException("Editing posts needs the latest database update (022).")
    }

    /** Staff: how far a post reaches in For You (0 hides, 0.1 shows last, 1 normal). */
    suspend fun setPostBoost(id: Long, boost: Float) {
        db.rpc("set_post_boost", buildJsonObject { put("p_post", id); put("p_boost", boost) })
    }

    /** Staff: how far a person's posts reach in For You. */
    suspend fun setProfileReach(profileId: String, reach: Float) {
        db.rpc("set_profile_reach", buildJsonObject { put("p_profile", profileId); put("p_reach", reach) })
    }

    /** Staff: a private message from Porch to one person (database update 022). */
    suspend fun sendNotice(profileId: String, title: String, body: String) {
        db.rpc("send_notice", buildJsonObject { put("p_profile", profileId); put("p_title", title.trim()); put("p_body", body.trim()) })
    }

    /** Staff removal of someone else's post or comment: the database checks the permission and logs it. */
    suspend fun modRemovePost(id: Long, reason: String = "") {
        if (ViewAs.on) return ViewAs.remove("post", id)
        db.rpc("mod_remove_post", buildJsonObject { put("p_post", id); put("p_reason", reason) })
    }

    suspend fun modRemoveComment(id: Long, reason: String = "") {
        if (ViewAs.on) return ViewAs.remove("comment", id)
        db.rpc("mod_remove_comment", buildJsonObject { put("p_comment", id); put("p_reason", reason) })
    }

    // ------------------------------------------------------------ the owner corrects something (update 095)

    suspend fun ownerEditPost(id: Long, body: String, reason: String) {
        db.rpc("owner_edit_post", buildJsonObject { put("p_post", id); put("p_body", body); put("p_reason", reason) })
    }
    suspend fun ownerEditComment(id: Long, body: String, reason: String) {
        db.rpc("owner_edit_comment", buildJsonObject { put("p_comment", id); put("p_body", body); put("p_reason", reason) })
    }
    /** Null leaves a thing as it is. */
    suspend fun ownerEditProfile(id: String, reason: String, name: String?, username: String?, bio: String?, removePhoto: Boolean, removeCover: Boolean) {
        db.rpc("owner_edit_profile", buildJsonObject {
            put("p_profile", id); put("p_reason", reason); put("p_name", name); put("p_username", username); put("p_bio", bio)
            put("p_remove_photo", removePhoto); put("p_remove_cover", removeCover)
        })
    }
    suspend fun ownerEditGroup(id: String, reason: String, name: String?, about: String?, rules: String?, removeCover: Boolean) {
        db.rpc("owner_edit_group", buildJsonObject {
            put("p_group", id); put("p_reason", reason); put("p_name", name); put("p_description", about); put("p_rules", rules); put("p_remove_cover", removeCover)
        })
    }

    /** Everything your profiles posted, liked, commented and sent, as JSON (same file as the website's Download my data). */
    /** The lists in "Download your data": name, table, owner column, order column, columns. Same as the website. */
    private val exportLists = listOf(
        listOf("posts", "posts", "author_id", "id", "*"),
        listOf("comments", "comments", "author_id", "id", "*"),
        listOf("reactions_on_posts", "likes", "user_id", "post_id", "*"),
        listOf("reactions_on_comments", "comment_reactions", "profile_id", "comment_id", "*"),
        listOf("reactions_on_messages", "message_reactions", "profile_id", "message_id", "*"),
        listOf("reposts", "reposts", "profile_id", "post_id", "*"),
        listOf("saved_posts", "post_bookmarks", "profile_id", "id", "*"),
        listOf("messages_sent", "messages", "sender_id", "id", "id, chat_id, sender_id, body, image_url, audio_url, reply_to, created_at, edited_at, deleted_at"),
        listOf("following", "follows", "follower", "id", "*"),
        listOf("followers", "follows", "followee", "id", "*"),
        listOf("stories", "stories", "profile_id", "id", "*"),
        listOf("notes", "notes", "profile_id", "id", "*"),
        listOf("about", "profile_details", "profile_id", "profile_id", "*"),
        listOf("test_results", "test_results", "profile_id", "id", "*"),
        listOf("tagged_in", "post_tags", "profile_id", "post_id", "*"),
        listOf("poll_votes", "poll_votes", "profile_id", "post_id", "*"),
        listOf("close_friends", "close_friends", "owner_id", "friend_id", "*"),
        listOf("muted_words", "muted_words", "owner_id", "word", "*"),
        listOf("my_stickers", "my_stickers", "profile_id", "id", "*"),
        listOf("favourite_stickers", "favourite_stickers", "profile_id", "sticker", "*"),
        listOf("problem_reports", "problem_reports", "profile_id", "id", "id, profile_id, kind, body, device, status, answer, created_at"),
        listOf("reactions_on_stories", "story_reactions", "profile_id", "story_id", "*"),
        listOf("coins", "coin_ledger", "profile_id", "id", "*"),
        listOf("from_the_coin_shop", "shop_owned", "profile_id", "item_id", "*"),
    )

    /**
     * Every row, page by page: the database sends at most 1000 rows per request, so reading a
     * list in one go silently cut long ones (messages above all) short.
     */
    private suspend fun allRows(table: String, cols: String, order: String, owner: String?, ids: List<String>): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var from = 0L
        while (from < 200_000) {
            val page = db.from(table).select(Columns.raw(cols)) {
                if (owner != null) filter { isIn(owner, ids) }
                order(order, Order.ASCENDING)
                if (owner != null) order(owner, Order.ASCENDING)
                range(from, from + 999)
            }.decodeList<JsonObject>()
            out += page
            if (page.size < 1000) break
            from += 1000
        }
        return out
    }

    /** Everything your profiles made, as one JSON file. If a list fails, the whole export fails (no half files). */
    suspend fun exportMyData(accountId: String, email: String, profileIds: List<String>): String {
        val data = buildJsonObject {
            put("exported_at", java.time.Instant.now().toString())
            put("account", buildJsonObject { put("id", accountId); put("email", email) })
            put("profiles", JsonArray(allRows("profiles", "*", "id", "id", profileIds)))
            for ((name, table, owner, order, cols) in exportLists) {
                try {
                    put(name, JsonArray(allRows(table, cols, order, owner, profileIds)))
                } catch (e: Exception) {
                    // a list from a newer database update that isn't there yet
                    val m = e.message.orEmpty()
                    if ("42P01" in m || "PGRST205" in m || "does not exist" in m || "schema cache" in m) put(name, "not available yet") else throw e
                }
            }
            attempt { allRows("person_facts", "*", "owner_id", null, profileIds) }.onSuccess { put("about_your_account", JsonArray(it)) }
            put("friendships", JsonArray(allRows("friendships", "*", "id", null, profileIds)))
        }
        return kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), data)
    }

    suspend fun deleteComment(id: Long) {
        db.from("comments").delete { filter { eq("id", id) } }
    }

    /** Takes away the picture files of something of yours that is gone (a post, a comment), here and at the photo helper. */
    suspend fun deleteMyPhotos(profileId: String, urls: List<String>) {
        val paths = urls.mapNotNull { it.substringBefore('?').substringAfter("/object/public/photos/", "").takeIf { p -> p.startsWith("$profileId/") && "/stickers/" !in p } }
        if (paths.isEmpty()) return
        runCatching { FileHost.remove(paths) }
    }

    suspend fun report(me: String, postId: Long? = null, commentId: Long? = null, messageId: Long? = null, category: String, reason: String,
                       profileId: String? = null) {
        db.from("reports").insert(buildJsonObject {
            put("reporter", me)
            postId?.let { put("post_id", it) }
            profileId?.let { put("profile_id", it) }
            commentId?.let { put("comment_id", it) }
            messageId?.let { put("message_id", it) }
            put("category", category)
            put("reason", reason.take(300))
        })
    }

    // ------------------------------------------------------------ people

    // Badges on a profile (Founder, Early member, ones staff give). The database works
    // them out, so nobody can fake one; names and icons come from the badges table.
    private var badgeCatalog: Map<String, BadgeInfo>? = null

    suspend fun profileBadges(id: String): List<BadgeInfo> {
        val keys = db.from("profile_badges").select { filter { eq("id", id) } }
            .decodeList<ProfileBadgesRow>().firstOrNull()?.badges.orEmpty()
        if (keys.isEmpty()) return emptyList()
        val catalog = badgeCatalog?.takeIf { c -> keys.all { it in c } }
            ?: db.from("badges").select(Columns.raw("key, name, description, icon"))
                .decodeList<BadgeInfo>().associateBy { it.key }.also { badgeCatalog = it }
        return keys.distinct().mapNotNull { catalog[it] }
    }

    /** Staff: every badge, and the keys this profile has. */
    suspend fun allBadges(): List<BadgeInfo> =
        db.from("badges").select(Columns.raw("key, name, description, icon, automatic")).decodeList()

    suspend fun badgeKeys(id: String): Set<String> =
        db.rpc("earned_badges", buildJsonObject { put("p_profile", id) }).decodeList<String>().toSet()

    suspend fun displayBadge(id: String, key: String, show: Boolean) {
        if (show) db.from("hidden_badges").delete { filter { eq("profile_id", id); eq("badge_key", key) } }
        else db.from("hidden_badges").insert(buildJsonObject { put("profile_id", id); put("badge_key", key) })
    }

    /** Owner and admins (the database checks): give or take away a badge. */
    suspend fun giveBadge(profile: String, key: String, give: Boolean) {
        db.rpc("give_badge", buildJsonObject { put("p_profile", profile); put("p_key", key); put("p_give", give) })
        badgeCatalog = null
    }

    suspend fun profileByUsername(username: String): Profile? = profileNamed(username)
        ?: runCatching { peopleByUsername(listOf(username)).firstOrNull() }.getOrNull()?.let { profileNamed(it.username) }

    private suspend fun profileNamed(username: String): Profile? =
        db.from("profiles").select { filter { eq("username", username.lowercase()) } }.decodeList<Profile>().firstOrNull()

    suspend fun profileById(id: String): Profile? =
        db.from("profiles").select { filter { eq("id", id) } }.decodeList<Profile>().firstOrNull()

    suspend fun followCounts(id: String): FollowCounts =
        db.rpc("follow_counts", buildJsonObject { put("p", id) }).decodeAs()

    /** Names of the groups some posts were made in (id -> group). */
    suspend fun groupsByIds(ids: Collection<String>): Map<String, Community> {
        if (ids.isEmpty()) return emptyMap()
        return db.from("communities").select(Columns.raw("id, slug, name")) { filter { isIn("id", ids.toList()) } }
            .decodeList<Community>().associateBy { it.id }
    }

    /**
     * Of these people, the ones to offer "Follow" to on For You: not you, not bots,
     * not friends, not already followed, and only people who let anyone follow them.
     */
    suspend fun followSuggestions(me: String, ids: Collection<String>): Set<String> = coroutineScope {
        val want = ids.filter { it != me }.toSet()
        if (want.isEmpty()) return@coroutineScope emptySet()
        val followed = async { db.from("follows").select(Columns.raw("followee")) {
            filter { eq("follower", me); isIn("followee", want.toList()) }
        }.decodeList<JsonObject>().mapNotNull { it["followee"]?.jsonPrimitive?.contentOrNull } }
        val friends = async { db.from("friendships").select(Columns.raw("requester, addressee")) {
            filter { eq("status", "accepted"); or { eq("requester", me); eq("addressee", me) } }
        }.decodeList<JsonObject>().mapNotNull { f ->
            val a = f["requester"]?.jsonPrimitive?.contentOrNull
            val b = f["addressee"]?.jsonPrimitive?.contentOrNull
            if (a == me) b else a
        } }
        val open = db.from("profiles").select(Columns.raw("id")) {
            filter { isIn("id", want.toList()); eq("follow_privacy", "everyone"); eq("is_bot", false) }
        }.decodeList<JsonObject>().mapNotNull { it["id"]?.jsonPrimitive?.contentOrNull }
        open.toSet() - followed.await().toSet() - friends.await().toSet()
    }

    /** Whom of these you can follow, and who of them follows you already ("Follow back"): asked together, so the buttons are there sooner. */
    suspend fun followOffers(me: String, ids: Collection<String>): Pair<Set<String>, Set<String>> {
        val (open, back) = together({ followSuggestions(me, ids) }, { followersAmong(me, ids) })
        return open to (back intersect open)
    }

    @kotlinx.serialization.Serializable
    private data class FollowRow(val p: Profile? = null)

    /**
     * Who follows [profileId] ([followers] true) or whom they follow, newest first. The
     * database decides what you may see (a private profile's lists only for those allowed).
     */
    suspend fun followList(profileId: String, followers: Boolean): List<Profile> {
        val other = if (followers) "follower" else "followee"
        val mine = if (followers) "followee" else "follower"
        return db.from("follows").select(Columns.raw("p:profiles!follows_${other}_fkey(*)")) {
            filter { eq(mine, profileId); eq("status", "accepted") }
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
            limit(1000)
        }.decodeList<FollowRow>().mapNotNull { it.p }
    }

    /** Someone's friends, as far as their (and each friend's) privacy settings allow. */
    suspend fun profileFriends(profileId: String): List<Profile> =
        db.rpc("profile_friends", buildJsonObject { put("p_profile", profileId) }).decodeList<Profile>()

    /** Stop someone following you (your own profile only; the database checks). */
    suspend fun removeFollower(me: String, follower: String) {
        db.from("follows").delete { filter { eq("follower", follower); eq("followee", me) } }
    }

    suspend fun isFollowing(me: String, other: String): Boolean =
        db.from("follows").select(Columns.raw("id")) { filter { eq("follower", me); eq("followee", other) } }
            .decodeList<JsonObject>().isNotEmpty()

    /** Which of these people follow [me] (a request still waiting doesn't count): their button says "Follow back". */
    suspend fun followersAmong(me: String, ids: Collection<String>): Set<String> {
        if (ids.isEmpty()) return emptySet()
        return db.from("follows").select(Columns.raw("follower")) {
            filter { eq("followee", me); eq("status", "accepted"); isIn("follower", ids.toList()) }
        }.decodeList<JsonObject>().mapNotNull { it["follower"]?.jsonPrimitive?.contentOrNull }.toSet()
    }

    /** Everyone [me] follows or has asked to follow (newest 1000). */
    suspend fun followedIds(me: String): Set<String> =
        db.from("follows").select(Columns.raw("followee")) {
            filter { eq("follower", me) }
            order("created_at", Order.DESCENDING)
            limit(1000)
        }.decodeList<JsonObject>().mapNotNull { it["followee"]?.jsonPrimitive?.contentOrNull }.toSet()

    suspend fun setFollowing(me: String, other: String, follow: Boolean) {
        if (follow) {
            try {
                db.from("follows").insert(buildJsonObject { put("follower", me); put("followee", other) })
            } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
                if (e.code != "23505") throw e
            }
        } else {
            db.from("follows").delete { filter { eq("follower", me); eq("followee", other) } }
        }
        Followed.note(me, other, if (follow) "following" else null)
    }

    suspend fun isBlocked(me: String, other: String): Boolean =
        db.from("blocks").select(Columns.raw("blocked")) { filter { eq("blocker", me); eq("blocked", other) } }
            .decodeList<JsonObject>().isNotEmpty()

    suspend fun setBlocked(me: String, other: String, block: Boolean) {
        if (block) {
            try {
                db.from("blocks").insert(buildJsonObject { put("blocker", me); put("blocked", other) })
            } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
                if (e.code != "23505") throw e
            }
        } else {
            db.from("blocks").delete { filter { eq("blocker", me); eq("blocked", other) } }
        }
    }

    suspend fun blockedList(me: String): List<BlockedRow> =
        db.from("blocks").select(Columns.raw("blocked, profile:profiles!blocks_blocked_fkey($MINI)")) {
            filter { eq("blocker", me) }
        }.decodeList()

    // Friends: every change goes through one database function, so tapping
    // twice or two people asking at once never shows an error.
    suspend fun friendState(other: String): String = rpcText("friend_state", buildJsonObject { put("p_other", other) })
    suspend fun sendFriendRequest(other: String): String =
        rpcText("send_friend_request", buildJsonObject { put("p_other", other) }).also { Followed.asked(AppState.me?.id, other, it) }
    suspend fun respondFriendRequest(other: String, accept: Boolean): String =
        rpcText("respond_friend_request", buildJsonObject { put("p_other", other); put("p_accept", accept) })
    suspend fun removeFriend(other: String): String =
        rpcText("remove_friend", buildJsonObject { put("p_other", other) }).also { Followed.note(AppState.me?.id, other, null) }
    /** How many friend requests wait for you (without the whole friends list). */
    suspend fun incomingRequests(): Int = db.rpc("incoming_requests").data.trim().toInt()

    suspend fun friendLists(): List<FriendRow> = rpcList<FriendRow>("friend_lists").also { rows ->
        know(rows.map { MiniProfile(it.id, it.username, it.displayName, it.avatarUrl, it.verified, it.isBot) })
    }

    /** A post's earlier versions, newest first (only for posts you can see). */
    suspend fun postEdits(postId: Long): List<PostEdit> =
        db.from("post_edits").select {
            filter { eq("post_id", postId) }
            order("id", io.github.jan.supabase.postgrest.query.Order.DESCENDING)
        }.decodeList()

    /** Posts seen in the feed and time spent there (see PostViews). */
    suspend fun recordPostViews(params: JsonObject) { db.rpc("record_post_views", params) }

    /** People you may know (database update 026). */
    suspend fun peopleSuggestions(): List<Suggestion> =
        rpcList("people_suggestions", buildJsonObject { put("p_limit", 30) })

    /** For somebody new (184): who they know, then people who really post. Before that update: the usual suggestions. */
    suspend fun peopleToStart(): List<Suggestion> = try {
        rpcList("people_to_start", buildJsonObject { put("p_limit", 15) })
    } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) { if (e.code == "PGRST202") peopleSuggestions() else throw e }

    suspend fun hideSuggestion(me: String, other: String) {
        try {
            db.from("suggestion_hides").insert(buildJsonObject { put("profile_id", me); put("hidden", other) })
        } catch (e: io.github.jan.supabase.postgrest.exception.PostgrestRestException) {
            if (e.code != "23505") throw e   // already hidden: fine
        }
    }

    suspend fun search(query: String, kind: String, offset: Int = 0): List<SearchResult> =
        rpcList("search_all", buildJsonObject {
            put("p_query", query); put("p_kind", kind); put("p_limit", 20); put("p_offset", offset)
        })

    suspend fun mentionSuggestions(query: String, chatId: String? = null): List<MentionSuggestion> =
        rpcList("mention_suggestions", buildJsonObject {
            put("p_query", query)
            if (chatId != null) put("p_chat", chatId)
        })

    suspend fun sharedActivity(profileId: String): SharedActivity? =
        db.from("shared_activity").select { filter { eq("profile_id", profileId) } }.decodeList<SharedActivity>().firstOrNull()

    // ------------------------------------------------------------ notifications

    suspend fun notifications(me: String): List<NotificationRow> {
        val base = "id, kind, read, created_at, post_id, chat_id, actor:profiles!notifications_actor_id_fkey($MINI), post:posts!notifications_post_id_fkey(body, image_url)"
        suspend fun load(cols: String) = db.from("notifications").select(Columns.raw(cols)) {
            filter { eq("user_id", me); exact("chat_id", null) }
            order("created_at", Order.DESCENDING)
            limit(100)
        }.decodeList<NotificationRow>()
        // notices to one person need update 022, broadcasts update 011; older databases load the rest
        val full = "$base, broadcast:broadcasts(title, body, link), notice:notices(kind, title, body, link)"
        val rows = try {
            attempt { load("$full, reaction, story_id") }.getOrElse { if ((it as? PostgrestRestException)?.code == "42703") load("$full, reaction") else throw it }
        } catch (e: PostgrestRestException) {
            if (e.code != "42703" && e.code != "PGRST200") throw e
            attempt { load(full) }
                .recoverCatching { load("$base, broadcast:broadcasts(title, body, link)") }
                .getOrElse { load(base) }
        }
        know(rows.mapNotNull { it.actor })
        // Which reaction each person left, and the comments' words: asked together, not one after another.
        return kotlinx.coroutines.coroutineScope {
            val reactions = async { postReactions(rows) }
            val words = async { withComments(me, rows) }
            val found = reactions.await()
            words.await().map { n -> if (n.kind == "like") n.copy(reaction = found["${n.postId}/${n.actor?.id}"]) else n }
        }
    }

    /** "reacted 😂 to your post": which reaction each person left (your own posts' reactions). */
    private suspend fun postReactions(rows: List<NotificationRow>): Map<String, String?> {
        val likes = rows.filter { it.kind == "like" && it.postId != null && it.actor != null }
        if (likes.isEmpty()) return emptyMap()
        return attempt {
            db.from("likes").select(Columns.raw("post_id, user_id, kind")) {
                filter { isIn("post_id", likes.mapNotNull { it.postId }.distinct()); isIn("user_id", likes.mapNotNull { it.actor?.id }.distinct()) }
            }.decodeList<JsonObject>().associate { o ->
                (o["post_id"]?.jsonPrimitive?.contentOrNull + "/" + o["user_id"]?.jsonPrimitive?.contentOrNull) to o["kind"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrDefault(emptyMap())
    }

    private val aboutComments = setOf("comment", "comment_reply", "mention")

    /** Puts each comment's words on its notification. Both are saved in one step, so they carry the very same time: never a guess. */
    private suspend fun withComments(me: String, rows: List<NotificationRow>): List<NotificationRow> = kotlinx.coroutines.coroutineScope {
        val about = rows.filter { it.kind in aboutComments && it.postId != null }.take(40)   // the newest; older ones show as before
        val hearts = rows.filter { it.kind == "comment_reaction" && it.postId != null && it.actor != null }.take(40)
        val comments = async {
            if (about.isEmpty()) emptyList() else attempt {
                db.from("comments").select(Columns.raw("id, post_id, author_id, body, image_url, created_at, comment_reactions(emoji)")) {
                    filter { isIn("created_at", about.map { it.createdAt }.distinct()); eq("comment_reactions.profile_id", me) }
                }.decodeList<JsonObject>()
            }.getOrDefault(emptyList())
        }
        // a reaction to your comment: the comment itself, not the post it stands under
        val yours = async {
            if (hearts.isEmpty()) emptyList() else attempt {
                db.from("comment_reactions").select(Columns.raw("profile_id, created_at, comments!inner(id, post_id, body, image_url)")) {
                    filter { isIn("profile_id", hearts.map { it.actor!!.id }.distinct()); isIn("created_at", hearts.map { it.createdAt }.distinct()); eq("comments.author_id", me) }
                }.decodeList<JsonObject>()
            }.getOrDefault(emptyList())
        }
        joinComments(rows, comments.await(), yours.await())
    }

    internal fun joinComments(rows: List<NotificationRow>, comments: List<JsonObject>, hearts: List<JsonObject> = emptyList()): List<NotificationRow> {
        fun JsonObject.text(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        val found = comments.associateBy { "${it.text("post_id")}/${it.text("author_id")}/${it.text("created_at")}" }
        val yours = hearts.mapNotNull { h -> (h["comments"] as? JsonObject)?.let { "${it.text("post_id")}/${h.text("profile_id")}/${h.text("created_at")}" to it } }.toMap()
        return rows.map { n ->
            if (n.postId == null) return@map n
            val key = "${n.postId}/${n.actor?.id}/${n.createdAt}"
            val own = n.kind == "comment_reaction"
            val c = (if (own) yours[key] else if (n.kind in aboutComments) found[key] else null) ?: return@map n
            val id = c.text("id")?.toLongOrNull() ?: return@map n
            val mine = (c["comment_reactions"] as? kotlinx.serialization.json.JsonArray)?.firstOrNull() as? JsonObject
            n.copy(said = Said(id, c.text("body").orEmpty(), c.text("image_url") != null, mine?.text("emoji"), own))
        }
    }

    suspend fun unreadNotificationCount(me: String): Int =
        db.from("notifications").select(Columns.raw("id")) {
            filter { eq("user_id", me); eq("read", false); exact("chat_id", null) }
            limit(100)
        }.decodeList<JsonObject>().size

    suspend fun markNotificationsRead(me: String) {
        db.from("notifications").update(buildJsonObject { put("read", true) }) { filter { eq("user_id", me); eq("read", false); exact("chat_id", null) } }
    }

    suspend fun deleteNotification(id: Long) {
        db.from("notifications").delete { filter { eq("id", id) } }
    }

    suspend fun clearNotifications(me: String) {
        db.from("notifications").delete { filter { eq("user_id", me); exact("chat_id", null) } }
    }

    suspend fun notificationPrefs(me: String): NotificationPrefs =
        db.from("notification_prefs").select { filter { eq("profile_id", me) } }.decodeList<NotificationPrefs>().firstOrNull()
            ?: NotificationPrefs(profileId = me)

    suspend fun saveNotificationPrefs(p: NotificationPrefs) {
        db.from("notification_prefs").upsert(p) { onConflict = "profile_id" }
    }

    suspend fun registerPushDevice(token: String, versionCode: Int, deviceName: String) {
        db.rpc("register_push_device", buildJsonObject {
            put("p_token", token); put("p_app_version", versionCode); put("p_device_name", deviceName.take(80))
        })
    }

    suspend fun unregisterPushDevice(token: String) {
        db.rpc("unregister_push_device", buildJsonObject { put("p_token", token) })
    }

    // ------------------------------------------------------------ chats

    suspend fun answerRequest(chatId: String, accept: Boolean) {
        db.rpc("answer_chat_request", buildJsonObject { put("p_chat", chatId); put("p_accept", accept) })
    }

    /** Right after declining: the request waits for your answer again (update 128). */
    suspend fun undoDecline(chatId: String) { db.rpc("undo_decline_request", buildJsonObject { put("p_chat", chatId) }) }

    suspend fun declinedRequests(): List<DeclinedRequest> = rpcList("declined_requests")

    @Volatile private var knownChats: KnownChats? = null
    fun forgetChats() { knownChats = null }

    /** Your chats. Only the ones that changed since last time are downloaded. */
    suspend fun myChats(): List<ChatSummary> {
        val owner = AppState.me?.id.orEmpty()
        val had = knownChats?.takeIf { it.owner == owner } ?: KnownChats(owner)
        val new = db.rpc("my_chats_since", buildJsonObject {
            putJsonObject("p_have") { had.marks.forEach { (id, mark) -> put(id, mark) } }
        }).decodeAs<ChatChanges>()
        learn(new.rows)
        return had.with(new).also { if (AppState.me?.id.orEmpty() == owner) knownChats = it }.chats
    }

    private fun learn(rows: List<ChatSummary>) {
        know(rows.filter { it.kind != "group" }.map { MiniProfile(it.otherId.orEmpty(), it.otherUsername.orEmpty(), it.otherName.orEmpty(), it.otherAvatar, it.otherVerified, it.otherIsBot == true) })
    }

    suspend fun ignoredChats(): List<ChatSummary> =
        rpcList("chat_inbox", buildJsonObject { put("p_ignored", true) })

    suspend fun isChatIgnored(chatId: String): Boolean =
        db.from("ignored_chats").select(Columns.raw("chat_id")) { filter { eq("chat_id", chatId) } }
            .decodeList<JsonObject>().isNotEmpty()

    suspend fun setChatIgnored(chatId: String, ignored: Boolean) {
        db.rpc("set_chat_ignored", buildJsonObject { put("p_chat", chatId); put("p_ignored", ignored) })
    }

    suspend fun chatInfo(chatId: String): ChatInfo? {
        suspend fun load(columns: String) = db.from("chats").select(Columns.raw(columns)) {
            filter { eq("id", chatId) }
        }.decodeList<ChatInfo>().firstOrNull()

        val base = "id, kind, name, avatar_url, direct_key"
        val style = "$base, theme, quick_emoji"
        return try {
            try { load("$style, disappearing_seconds, add_approval") } catch (e: PostgrestRestException) { if (e.code != "42703") throw e; load("$style, disappearing_seconds") }
        } catch (e: PostgrestRestException) {
            if (e.code != "42703") throw e
            try {
                load(style)
            } catch (legacy: PostgrestRestException) {
                if (legacy.code != "42703") throw legacy
                load(base)
            }
        }
    }

    suspend fun setChatDisappearing(chatId: String, seconds: Int) {
        db.rpc("set_chat_disappearing", buildJsonObject { put("p_chat", chatId); put("p_seconds", seconds) })
    }

    suspend fun chatSendExpired(chatId: String, clientId: String): Boolean =
        db.rpc("chat_send_expired", buildJsonObject {
            put("p_chat", chatId)
            put("p_client", clientId)
        }).data.trim() == "true"

    suspend fun setChatTheme(chatId: String, theme: String?) {
        db.rpc("set_chat_theme", buildJsonObject { put("p_chat", chatId); put("p_theme", theme ?: "default") })
    }

    suspend fun setChatEmoji(chatId: String, emoji: String) {
        db.rpc("set_chat_emoji", buildJsonObject { put("p_chat", chatId); put("p_emoji", emoji) })
    }

    /** Members with nicknames and mute (falls back to the old columns until migration 005 is run). */
    suspend fun chatMembers(chatId: String): List<ChatMember> = runCatching {
        db.from("chat_members").select(Columns.raw("request_state, profile_id, role, creator, last_read_id, last_delivered_id, nickname, muted_until, cleared_id, profile:profiles!chat_members_profile_id_fkey($MINI)")) {
            filter { eq("chat_id", chatId) }
        }.decodeList<ChatMember>()
    }.recoverCatching {
        if (Errors.isOffline(it)) throw it
        // before database update 017 there is no "last_delivered_id"
        db.from("chat_members").select(Columns.raw("profile_id, role, last_read_id, nickname, muted_until, cleared_id, profile:profiles!chat_members_profile_id_fkey($MINI)")) {
            filter { eq("chat_id", chatId) }
        }.decodeList<ChatMember>()
    }.getOrElse {
        if (Errors.isOffline(it)) throw it
        db.from("chat_members").select(Columns.raw("profile_id, role, last_read_id, profile:profiles!chat_members_profile_id_fkey($MINI)")) {
            filter { eq("chat_id", chatId) }
        }.decodeList()
    }

    /** hours = null mutes until turned back on; unmute with [unmuteChat]. */
    suspend fun muteChat(chatId: String, me: String, hours: Int?) {
        val until = if (hours == null) "infinity" else java.time.Instant.now().plusSeconds(hours * 3600L).toString()
        db.from("chat_members").update(buildJsonObject { put("muted_until", until) }) { filter { eq("chat_id", chatId); eq("profile_id", me) } }
    }

    suspend fun unmuteChat(chatId: String, me: String) {
        db.from("chat_members").update(buildJsonObject { put("muted_until", kotlinx.serialization.json.JsonNull) }) {
            filter { eq("chat_id", chatId); eq("profile_id", me) }
        }
    }

    /** Marks everything read, or makes the newest message from someone else unread again. */
    suspend fun setChatUnread(chatId: String, me: String, unread: Boolean) {
        val newest = db.from("messages").select(Columns.raw("id")) {
            filter { eq("chat_id", chatId); if (unread) neq("sender_id", me) }
            order("id", Order.DESCENDING); limit(1)
        }.decodeList<IdOnly>().firstOrNull()?.id ?: return
        db.from("chat_members").update(buildJsonObject { put("last_read_id", if (unread) newest - 1 else newest) }) {
            filter { eq("chat_id", chatId); eq("profile_id", me) }
        }
    }

    /** Deletes a conversation for you only. */
    suspend fun clearChat(chatId: String) { db.rpc("clear_chat", buildJsonObject { put("p_chat", chatId) }) }

    suspend fun setNickname(chatId: String, profile: String, nickname: String?) {
        db.rpc("set_chat_nickname", buildJsonObject { put("p_chat", chatId); put("p_profile", profile); put("p_nickname", nickname) })
    }

    suspend fun chatLink(ref: String): String = FileHost.link(ref.removePrefix("chat-media/"))

    /** A photo from one chat, put in another chat's private place. The server copies it, so it isn't downloaded and sent again. */
    suspend fun copyChatPhoto(ref: String, me: String, chatId: String): String {
        if (!ref.startsWith("chat-media/")) return ref   // a sticker: the same picture everywhere
        val ext = ref.substringAfterLast('.', "jpg")
        val name = "$me/$chatId/${System.currentTimeMillis()}-${(100000..999999).random()}.$ext"
        return if (FileHost.copy(ref.removePrefix("chat-media/"), name)) "chat-media/$name"
        else uploadPhoto(me, chatFile(ref), gif = ext == "gif", ext = ext, chatId = chatId)
    }

    suspend fun chatFile(ref: String): ByteArray = FileHost.download(ref.removePrefix("chat-media/"))

    suspend fun sentMessage(chatId: String, sender: String, clientId: String): Message? =
        db.from("messages").select {
            filter { eq("chat_id", chatId); eq("sender_id", sender); eq("client_id", clientId) }
        }.decodeList<Message>().firstOrNull()

    suspend fun sendVoice(chatId: String, me: String, bytes: ByteArray, ms: Long, replyTo: Long? = null, clientId: String? = null, wave: String? = null, ext: String = "m4a", forwarded: Boolean = false): Message {
        val name = "$me/$chatId/${System.currentTimeMillis()}-${(100000..999999).random()}.$ext"
        FileHost.upload("chat-media", name, bytes, if (ext == "m4a") "audio/mp4" else "audio/$ext")
        val url = "chat-media/$name"
        com.porch.app.ui.chats.VoiceFiles.keep(url, bytes)   // your own is never downloaded again
        return db.from("messages").insert(buildJsonObject {
            put("chat_id", chatId); put("sender_id", me); put("body", ""); if (clientId != null) put("client_id", clientId)
            put("audio_url", url); put("audio_ms", ms.coerceAtMost(600000)); if (wave != null) put("audio_wave", wave)
            if (replyTo != null) put("reply_to", replyTo)
            if (forwarded) put("forwarded", true)
        }) { select() }.decodeSingle()
    }

    suspend fun messages(chatId: String, beforeId: Long? = null, limit: Int = 40): List<Message> {
        ViewAs.openChat(chatId)
        return db.from("messages").select {
            filter {
                eq("chat_id", chatId)
                if (beforeId != null) lt("id", beforeId)
            }
            order("id", Order.DESCENDING)
            limit(limit.toLong())
        }.decodeList<Message>().reversed()
    }

    /** Search one chat (the database lets only its members read it). Newest first. */
    suspend fun searchChat(chatId: String, words: String, clearedId: Long): List<Message> {
        val q = words.trim().replace(Regex("\\s+"), " ")
        if (q.length < 2) return emptyList()
        val pattern = "%" + q.replace(Regex("[%_*\\\\]"), "_") + "%"   // %, _, * and \ match only one character
        val now = java.time.Instant.now().toString()
        return db.from("messages").select {
            filter {
                eq("chat_id", chatId)
                gt("id", clearedId)
                neq("kind", "system")
                exact("deleted_at", null)
                ilike("body", pattern)
                or { exact("expires_at", null); gt("expires_at", now) }
            }
            order("id", Order.DESCENDING)
            limit(30)
        }.decodeList<Message>()
    }

    /** Every message from fromId up to (not including) beforeId, oldest first: to open a search result in place. */
    /** Photos sent in a chat, newest first (for the chat's info screen). Stickers aren't photos; messages without a picture don't match either. */
    suspend fun chatPhotos(chatId: String, afterCleared: Long, max: Int): List<Message> =
        db.from("messages").select {
            filter { eq("chat_id", chatId); gt("id", afterCleared); filterNot("image_url", io.github.jan.supabase.postgrest.query.filter.FilterOperator.LIKE, "%/stickers/%"); exact("deleted_at", null) }
            order("id", Order.DESCENDING)
            limit(max.toLong())
        }.decodeList<Message>()

    /** A few messages by id (the ones older replies quote), only from this chat. */
    suspend fun messagesByIds(chatId: String, ids: List<Long>): List<Message> =
        if (ids.isEmpty()) emptyList() else db.from("messages").select {
            filter { eq("chat_id", chatId); isIn("id", ids) }
        }.decodeList<Message>()

    suspend fun messagesBetween(chatId: String, fromId: Long, beforeId: Long, max: Int): List<Message> =
        db.from("messages").select {
            filter { eq("chat_id", chatId); gte("id", fromId); lt("id", beforeId) }
            order("id", Order.ASCENDING)
            limit(max.toLong())
        }.decodeList<Message>()

    /** What came in after [afterId], oldest first. When it is more than [NEWS_MOST], the newest of it: check with `leavesHole`. */
    suspend fun messagesAfter(chatId: String, afterId: Long): List<Message> =
        db.from("messages").select {
            filter { eq("chat_id", chatId); gt("id", afterId) }
            order("id", Order.DESCENDING)
            limit(NEWS_MOST.toLong())
        }.decodeList<Message>().reversed()

    suspend fun sendMessage(chatId: String, me: String, body: String, replyTo: Long? = null, photoUrls: List<String> = emptyList(), clientId: String? = null, forwarded: Boolean = false, video: VideoRef? = null): Message =
        db.from("messages").insert(buildJsonObject {
            put("chat_id", chatId); put("sender_id", me); put("body", body.trim())
            if (replyTo != null) put("reply_to", replyTo)
            if (clientId != null) put("client_id", clientId)
            photoUrls.firstOrNull()?.let { put("image_url", it) }
            putAdditionalPhotos(photoUrls)
            if (forwarded) put("forwarded", true)
            video?.let { put("video", it.toJson()) }
        }) { select() }.decodeSingle()

    /** A poll in a group (update 107). A retry with the same [clientId] can't make a second one. */
    suspend fun sendChatPoll(chatId: String, me: String, question: String, options: List<String>, multi: Boolean, clientId: String): Message = try {
        db.from("messages").insert(buildJsonObject {
            put("chat_id", chatId); put("sender_id", me); put("body", ChatPoll.MARK + question.trim()); put("client_id", clientId)
            put("poll", buildJsonObject { put("options", kotlinx.serialization.json.JsonArray(options.map { kotlinx.serialization.json.JsonPrimitive(it.trim()) })); put("multi", multi) })
        }) { select() }.decodeSingle()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        attempt { sentMessage(chatId, me, clientId) }.getOrNull() ?: throw e
    }

    suspend fun voteChatPoll(messageId: Long, choices: List<Int>): ChatPoll =
        db.rpc("vote_chat_poll", buildJsonObject { put("p_message", messageId); put("p_choices", kotlinx.serialization.json.JsonArray(choices.map { kotlinx.serialization.json.JsonPrimitive(it) })) }).decodeAs()

    suspend fun endChatPoll(messageId: Long): ChatPoll = db.rpc("end_chat_poll", buildJsonObject { put("p_message", messageId) }).decodeAs()

    /** A reply or reaction to a story: the database adds a small copy of the story (update 025). */
    suspend fun sendStoryReply(chatId: String, me: String, body: String, storyId: Long, oldText: String) {
        try {
            db.from("messages").insert(buildJsonObject {
                put("chat_id", chatId); put("sender_id", me); put("body", body.trim()); put("story_id", storyId)
            })
        } catch (e: Exception) {
            if ((e.message ?: "").contains("story_id")) sendMessage(chatId, me, oldText) else throw e
        }
    }

    /** Staff: remove someone's story; they get a notice with the reason (update 025). */
    suspend fun modRemoveStory(id: Long, reason: String) {
        if (ViewAs.on) return ViewAs.remove("story", id)
        db.rpc("mod_remove_story", buildJsonObject { put("p_story", id); put("p_reason", reason) })
    }

    suspend fun editMessage(id: Long, body: String) {
        db.from("messages").update(buildJsonObject { put("body", body.trim()) }) { filter { eq("id", id) } }
    }

    suspend fun deleteMessage(id: Long) {
        db.from("messages").update(buildJsonObject { put("deleted_at", java.time.Instant.now().toString()) }) { filter { eq("id", id) } }
    }

    /** Several of your own at once: one request. */
    suspend fun deleteMessages(ids: List<Long>) {
        db.from("messages").update(buildJsonObject { put("deleted_at", java.time.Instant.now().toString()) }) { filter { isIn("id", ids) } }
    }

    /** "Your messages reached my device": quietly does nothing before database update 017 or offline. */
    suspend fun markDelivered() {
        if (ViewAs.on) return
        runCatching { db.rpc("mark_delivered") }
    }

    suspend fun markChatRead(chatId: String, me: String, lastId: Long) {
        db.from("chat_members").update(buildJsonObject { put("last_read_id", lastId) }) {
            filter { eq("chat_id", chatId); eq("profile_id", me); lt("last_read_id", lastId) }
        }
    }

    // ------------------------------------------------------------------ stories

    /** Stories you may see (the database decides), grouped by person: yours first, then unseen ones. */
    suspend fun storyGroups(me: String): List<StoryGroup> {
        // "*" also brings `video`, and nothing breaks while the database doesn't have it yet (update 144)
        val cols = Columns.raw("*, author:profiles!stories_profile_id_fkey($MINI)")
        // the row shows you and people you follow (update 025); older databases: every story you may see
        val (stories, seen) = together({ attempt { db.rpc("story_tray") { select(cols) }.decodeList<Story>() }.getOrElse {
            db.from("stories").select(cols) {
                filter { gt("expires_at", java.time.Instant.now().toString()) }
                order("created_at", Order.ASCENDING)
                limit(300)
            }.decodeList<Story>()
        } }, { db.from("story_views").select(Columns.raw("story_id")) { filter { eq("viewer", me) } }
            .decodeList<JsonObject>().mapNotNull { it["story_id"]?.jsonPrimitive?.longOrNull }.toSet() })
        val groups = stories.filter { it.author != null }.groupBy { it.profileId }
            .map { (pid, list) -> StoryGroup(list.first().author!!, list, if (pid == me) list.map { it.id }.toSet() else seen) }
        val mine = groups.firstOrNull { it.profile.id == me }
        val others = groups.filter { it.profile.id != me }
            .sortedWith(compareByDescending<StoryGroup> { it.unseen }.thenByDescending { it.stories.last().createdAt })
        return listOfNotNull(mine) + others
    }

    /** One person's live stories (empty when none, or when you aren't allowed to see them). */
    suspend fun storyGroupFor(me: String, profileId: String): StoryGroup? {
        val stories = db.from("stories").select(
            Columns.raw("*, author:profiles!stories_profile_id_fkey($MINI)"),
        ) {
            filter { eq("profile_id", profileId); gt("expires_at", java.time.Instant.now().toString()) }
            order("created_at", Order.ASCENDING)
        }.decodeList<Story>().filter { it.author != null }
        if (stories.isEmpty()) return null
        val seen = if (profileId == me) stories.map { it.id }.toSet() else
            db.from("story_views").select(Columns.raw("story_id")) {
                filter { eq("viewer", me); isIn("story_id", stories.map { it.id }) }
            }.decodeList<JsonObject>().mapNotNull { it["story_id"]?.jsonPrimitive?.longOrNull }.toSet()
        return StoryGroup(stories.first().author!!, stories, seen)
    }

    /**
     * The story a chat message replied to, ready for the viewer: the owner's live stories with this one
     * first in line, or just this story (your own after it ended). Null when it has ended or you may
     * no longer see it: the database decides.
     */
    suspend fun storyFromReply(me: String, storyId: Long): Pair<StoryGroup, Long>? {
        val story = db.from("stories").select(
            Columns.raw("*, author:profiles!stories_profile_id_fkey($MINI)"),
        ) { filter { eq("id", storyId) } }.decodeList<Story>().firstOrNull()?.takeIf { it.author != null } ?: return null
        val live = storyGroupFor(me, story.profileId)
        if (live != null && live.stories.any { it.id == storyId }) return live to storyId
        return StoryGroup(story.author!!, listOf(story), setOf(storyId)) to storyId
    }

    suspend fun markStorySeen(storyId: Long, me: String) {
        runCatching { db.from("story_views").insert(buildJsonObject { put("story_id", storyId); put("viewer", me) }) }
    }

    /** Everyone who saw your story, with what they reacted with. */
    suspend fun storyViewers(storyId: Long): List<StoryView> = kotlinx.coroutines.coroutineScope {
        // before database update 094 there are only views
        val reactions = async {
            runCatching {
                db.from("story_reactions").select(Columns.raw("profile_id, emoji")) { filter { eq("story_id", storyId) } }.decodeList<JsonObject>()
                    .associate { it["profile_id"]?.jsonPrimitive?.contentOrNull to it["emoji"]?.jsonPrimitive?.contentOrNull }
            }.getOrDefault(emptyMap())
        }
        val views = db.from("story_views").select(Columns.raw("viewed_at, viewer:profiles!story_views_viewer_fkey($MINI)")) {
            filter { eq("story_id", storyId) }
            order("viewed_at", Order.DESCENDING)
        }.decodeList<StoryView>()
        val given = reactions.await()
        views.map { it.copy(reaction = given[it.viewer?.id]) }
    }

    /** What you reacted with on these stories. */
    suspend fun myStoryReactions(me: String, stories: List<Long>): Map<Long, String> {
        if (stories.isEmpty()) return emptyMap()
        return db.from("story_reactions").select(Columns.raw("story_id, emoji")) { filter { eq("profile_id", me); isIn("story_id", stories) } }
            .decodeList<JsonObject>().mapNotNull { row ->
                val id = row["story_id"]?.jsonPrimitive?.longOrNull
                val e = row["emoji"]?.jsonPrimitive?.contentOrNull
                if (id != null && e != null) id to e else null
            }.toMap()
    }

    /** React to a story, change your reaction, or take it back ([emoji] null). */
    suspend fun setStoryReaction(storyId: Long, me: String, emoji: String?) {
        if (emoji == null) db.from("story_reactions").delete { filter { eq("story_id", storyId); eq("profile_id", me) } }
        else db.from("story_reactions").upsert(buildJsonObject { put("story_id", storyId); put("profile_id", me); put("emoji", emoji) }) { onConflict = "story_id,profile_id" }
    }

    suspend fun postStory(me: String, imageUrl: String?, text: String, bg: String, audience: String, video: VideoRef? = null, postId: Long? = null, song: Song? = null) {
        db.from("stories").insert(buildJsonObject {
            put("profile_id", me); put("image_url", imageUrl); put("text_body", text.trim().take(200))
            put("bg", bg); put("audience", audience)
            if (video != null) put("video", video.toJson())
            if (postId != null) put("post_id", postId)
            if (song != null) put("song", song.toJson())
        })
    }

    /** May this post go in a story? Only what everyone can see (database update 150). */
    suspend fun canPutInStory(postId: Long): Boolean = db.rpc("can_put_in_story", buildJsonObject { put("p_post", postId) }).decodeAs()

    suspend fun deleteStory(id: Long) { db.from("stories").delete { filter { eq("id", id) } } }

    // ------------------------------------------------------------ notes

    /** Notes you may see (the database decides), newest first; expired ones left out. */
    suspend fun notes(): List<Note> {
        val now = java.time.Instant.now()
        return db.from("notes")
            .select(Columns.raw("profile_id, body, audience, created_at, expires_at, song, profile:profiles(id, username, display_name, avatar_url, verified)")) {
                order("created_at", Order.DESCENDING)
            }
            .decodeList<Note>()
            .filter { n -> runCatching { java.time.OffsetDateTime.parse(n.expiresAt).toInstant().isAfter(now) }.getOrDefault(false) }
    }

    /** Notes of bots you follow or made, which are nobody's friends (database update 210). */
    suspend fun botNotes(): List<Note> = rpcList("bot_notes")

    suspend fun saveNote(me: String, body: String, audience: String, song: Song? = null) {
        db.from("notes").upsert(buildJsonObject {
            put("profile_id", me); put("body", body.trim().take(60)); put("audience", audience)
            put("song", song?.toJson() ?: JsonNull)
        }) { onConflict = "profile_id" }
    }

    suspend fun deleteNote(me: String) {
        db.from("notes").delete { filter { eq("profile_id", me) } }
    }

    suspend fun canReach(viewer: String, other: String): Boolean =
        db.rpc("can_reach", buildJsonObject { put("a", viewer); put("b", other) }).decodeAs<Boolean>()

    suspend fun startDirectChat(other: String): String = rpcText("start_direct_chat", buildJsonObject { put("p_other", other) })

    suspend fun createGroupChat(name: String, members: List<String>): String =
        rpcText("create_group", buildJsonObject {
            put("p_name", name)
            putJsonArray("p_members") { members.forEach { add(it) } }
        })

    suspend fun leaveChat(chatId: String) { db.rpc("leave_chat", buildJsonObject { put("p_chat", chatId) }) }
    suspend fun renameGroupChat(chatId: String, name: String) {
        db.rpc("rename_group", buildJsonObject { put("p_chat", chatId); put("p_name", name) })
    }
    /** Admins only (the database checks): a photo they uploaded, or null to remove it. Needs database update 009. */
    suspend fun setGroupPhoto(chatId: String, url: String?) {
        db.rpc("set_group_photo", buildJsonObject { put("p_chat", chatId); put("p_url", url) })
    }
    /** Who was invited, or waits for an admin's yes (database update 193; empty before it). */
    suspend fun groupInvited(chatId: String): List<Invited> = db.rpc("group_invited", buildJsonObject { put("p_chat", chatId) }).decodeList()
    /** A group chat's secret link (195): "" when nobody made one, null when an admin stopped it. */
    suspend fun groupLink(chatId: String): String? = db.rpc("group_link", buildJsonObject { put("p_chat", chatId) }).data.trim().takeIf { it != "null" }?.trim('"')
    suspend fun makeGroupLink(chatId: String): String = rpcText("make_group_link", buildJsonObject { put("p_chat", chatId) })
    suspend fun stopGroupLink(chatId: String) { db.rpc("stop_group_link", buildJsonObject { put("p_chat", chatId) }) }
    suspend fun linkedChat(code: String): LinkedChat? = db.rpc("public_chat_link", buildJsonObject { put("p_code", code) }).data.takeIf { it.trim() != "null" }?.let { Backend.json.decodeFromString(it) }
    /** What a group's public page shows (195). */
    suspend fun linkedGroup(slug: String): LinkedGroup? = db.rpc("public_group", buildJsonObject { put("p_slug", slug) }).data.takeIf { it.trim() != "null" }?.let { Backend.json.decodeFromString(it) }
    /** The chat when you are in it now, null when an admin decides first. */
    suspend fun joinGroupLink(code: String): String? = db.rpc("join_group_link", buildJsonObject { put("p_code", code) }).decodeAs<JoinedChat>().chat
    suspend fun groupInvite(chatId: String): GroupInvite? = db.rpc("group_invite", buildJsonObject { put("p_chat", chatId) }).decodeAs()
    suspend fun takeBackInvite(chatId: String, profile: String) { db.rpc("take_back_invite", buildJsonObject { put("p_chat", chatId); put("p_profile", profile) }) }
    suspend fun answerGroupAdd(chatId: String, profile: String, yes: Boolean) { db.rpc("answer_group_add", buildJsonObject { put("p_chat", chatId); put("p_profile", profile); put("p_yes", yes) }) }
    suspend fun setGroupApproval(chatId: String, on: Boolean) { db.rpc("set_group_approval", buildJsonObject { put("p_chat", chatId); put("p_on", on) }) }
    suspend fun addGroupMember(chatId: String, profile: String) {
        db.rpc("add_group_member", buildJsonObject { put("p_chat", chatId); put("p_profile", profile) })
    }
    suspend fun setGroupAdmin(chatId: String, profile: String, admin: Boolean) {
        db.rpc("set_group_admin", buildJsonObject {
            put("p_chat", chatId); put("p_profile", profile); put("p_admin", admin)
        })
    }

    /** Hand the group over: they become its creator, you stay an admin (database update 186). */
    suspend fun makeGroupCreator(chatId: String, profile: String) {
        db.rpc("make_group_creator", buildJsonObject { put("p_chat", chatId); put("p_profile", profile) })
    }

    suspend fun removeGroupMember(chatId: String, profile: String) {
        db.rpc("remove_group_member", buildJsonObject { put("p_chat", chatId); put("p_profile", profile) })
    }

    // ------------------------------------------------------------ groups & pages

    suspend fun myCommunities(): List<MyCommunity> = rpcList("my_communities")

    suspend fun discoverCommunities(): List<Community> =
        db.from("communities").select { order("created_at", Order.DESCENDING); limit(30) }.decodeList()

    suspend fun communityBySlug(slug: String): Community? =
        db.from("communities").select { filter { eq("slug", slug) } }.decodeList<Community>().firstOrNull()

    suspend fun communityMemberCount(id: String): Long =
        db.rpc("community_member_count", buildJsonObject { put("p_id", id) }).data.trim().toLongOrNull() ?: 0

    /** Members, or (status "requested") people asking to join. Admins first. */
    suspend fun groupMembers(id: String, status: String = "member"): List<GroupMember> =
        db.from("community_members").select(Columns.raw("role, profile:profiles(id, username, display_name, avatar_url, verified, is_bot)")) {
            filter { eq("community_id", id); eq("status", status) }
            order("joined_at", Order.ASCENDING)
        }.decodeList<GroupMember>().filter { it.profile != null }
            .sortedBy { when (it.role) { "admin" -> 0; "moderator" -> 1; else -> 2 } }

    suspend fun approveMember(group: String, profile: String, approve: Boolean) {
        db.rpc("approve_member", buildJsonObject { put("p_id", group); put("p_profile", profile); put("p_approve", approve) })
    }

    suspend fun removeMember(group: String, profile: String) {
        db.rpc("remove_member", buildJsonObject { put("p_id", group); put("p_profile", profile) })
    }

    suspend fun setMemberRole(group: String, profile: String, role: String) {
        db.rpc("set_member_role", buildJsonObject { put("p_id", group); put("p_profile", profile); put("p_role", role) })
    }

    suspend fun updateCommunity(id: String, name: String, description: String, privacy: String, coverUrl: String?) {
        db.rpc("update_community", buildJsonObject {
            put("p_id", id); put("p_name", name); put("p_description", description); put("p_privacy", privacy)
            put("p_cover_url", coverUrl?.let { JsonPrimitive(it) } ?: JsonNull)
        })
    }

    suspend fun joinCommunity(id: String): String = rpcText("join_community", buildJsonObject { put("p_id", id) })

    /** Ask to join with an answer to the group's question (088). */
    suspend fun joinCommunity(id: String, answer: String): String =
        rpcText("join_community_with_answer", buildJsonObject { put("p_id", id); put("p_answer", answer) })

    /** Group rules and the joining question; admins only (088). */
    suspend fun setGroupRules(id: String, rules: String, question: String) {
        db.rpc("set_group_rules", buildJsonObject { put("p_id", id); put("p_rules", rules); put("p_question", question) })
    }

    /** Answers from people waiting to join, by profile id. Only the group's admins and moderators get them. */
    suspend fun joinAnswers(id: String): Map<String, String> =
        db.from("community_join_answers").select(Columns.raw("profile_id, answer")) { filter { eq("community_id", id) } }
            .decodeList<JsonObject>().associate { it["profile_id"]!!.jsonPrimitive.content to it["answer"]!!.jsonPrimitive.content }
    suspend fun leaveCommunity(id: String) { db.rpc("leave_community", buildJsonObject { put("p_id", id) }) }

    suspend fun createCommunity(slug: String, name: String, description: String, privacy: String): String =
        rpcText("create_community", buildJsonObject {
            put("p_slug", slug); put("p_name", name); put("p_description", description); put("p_privacy", privacy)
        })

    suspend fun myPages(): List<MyPage> = rpcList("my_pages")

    // ---------------------------------------------------------------- About details

    suspend fun modReports(open: Boolean): List<ModReport> =
        rpcList("mod_reports", buildJsonObject { put("p_open", open); put("p_limit", 100) })

    /** action: "dismiss" or "remove". The database checks the staff permission and logs it. */
    /** The owner only: a resolved report, for good. */
    suspend fun deleteReport(id: Long) { db.rpc("delete_report", buildJsonObject { put("p_report", id) }) }

    suspend fun resolveReport(id: Long, action: String, note: String) {
        db.rpc("resolve_report", buildJsonObject { put("p_report", id); put("p_action", action); put("p_note", note.take(200)) })
    }

    suspend fun profileIsBanned(id: String): Boolean = rpcText("profile_is_banned", buildJsonObject { put("p_profile", id) }) == "true"

    suspend fun linkedProfiles(id: String): List<LinkedProfile> = rpcList("linked_profiles", buildJsonObject { put("p", id) })

    suspend fun staffList(): List<StaffMember> = rpcList("staff_team", buildJsonObject { })
    /** Gives, changes or (null) takes away a staff role. The database checks that you may, and logs it. */
    suspend fun setStaffRole(id: String, role: String?) { db.rpc("set_staff_role", buildJsonObject { put("p_profile", id); put("p_role", role) }) }

    /** The owner chooses what one person on the team may do; null: the usual things of their role. */
    suspend fun setStaffPowers(id: String, powers: List<String>?, mostDays: Int) {
        db.rpc("set_staff_powers", buildJsonObject { put("p_profile", id); put("p_most_days", mostDays); put("p_powers", powers?.let { l -> kotlinx.serialization.json.JsonArray(l.map { kotlinx.serialization.json.JsonPrimitive(it) }) } ?: kotlinx.serialization.json.JsonNull) })
    }

    suspend fun setVerified(id: String, kind: String?) {
        db.rpc("set_verified", buildJsonObject { put("p_profile", id); put("p_kind", kind) })
    }

    suspend fun banProfileOwner(id: String, reason: String) {
        db.rpc("ban_profile_owner", buildJsonObject { put("p_profile", id); put("p_reason", reason) })
    }

    suspend fun suspendProfileOwner(id: String, reason: String, days: Int) {
        db.rpc("suspend_profile_owner", buildJsonObject { put("p_profile", id); put("p_reason", reason); put("p_days", days) })
    }

    suspend fun unbanProfileOwner(id: String) {
        db.rpc("unban_profile_owner", buildJsonObject { put("p_profile", id) })
    }

    suspend fun verificationQueue(): List<VerifyQueueItem> = rpcList("verification_queue")

    suspend fun reviewVerification(id: Long, approve: Boolean, reason: String) {
        db.rpc("review_verification", buildJsonObject { put("p_request", id); put("p_approve", approve); put("p_reason", reason.take(300)) })
    }

    suspend fun announcement(): SiteAnnouncement? =
        db.from("site_announcement").select(Columns.list("body", "link", "tone", "updated_at")).decodeList<SiteAnnouncement>().firstOrNull()

    /** Someone's About, with only the items you may see (each item has its own audience, 084). */
    suspend fun profileDetails(id: String): ProfileDetails? =
        db.rpc("profile_about", buildJsonObject { put("p_profile", id) }).decodeList<ProfileDetails>().firstOrNull()

    const val PREVIEW_PAGE = 20

    /** Your own profile as others see it (135). [who]: "public", "friend", or "person" with one of your friends. */
    suspend fun profilePreview(who: String, person: String?): ProfileView =
        db.rpc("profile_preview", buildJsonObject { put("p_as", who); put("p_person", person) }).decodeAs()

    suspend fun profilePreviewPosts(who: String, person: String?, before: String? = null): PreviewPosts =
        previewPosts(db.rpc("profile_preview_posts", buildJsonObject { put("p_as", who); put("p_person", person); put("p_before", before) }).decodeAs())

    internal fun previewPosts(o: JsonObject): PreviewPosts {
        fun post(r: JsonObject) = Backend.json.decodeFromJsonElement(FeedPost.serializer(), r).let { p ->
            // a quoted post that isn't for them: number -1 is nobody's, so the card says it isn't available
            if (r["quote_hidden"]?.jsonPrimitive?.booleanOrNull == true) p.copy(quoteOf = -1) else p
        }
        fun list(key: String) = (o[key] as? kotlinx.serialization.json.JsonArray).orEmpty().map { it.jsonObject }
        return PreviewPosts((o["pinned"] as? JsonObject)?.let(::post), list("posts").map(::post), list("reposts").map { r ->
            post(r).copy(repostedBy = r["reposter"]?.let { Backend.json.decodeFromJsonElement(TagRef.serializer(), it) },
                repostedAt = r["reposted_at"]?.jsonPrimitive?.contentOrNull)
        })
    }

    suspend fun saveProfileDetails(d: ProfileDetails, exists: Boolean) {
        val row = buildJsonObject {
            put("visibility", d.visibility ?: "friends")
            put("current_city", d.currentCity); put("hometown", d.hometown)
            putJsonArray("places") { d.places.forEach { add(it) } }
            put("work", d.work); put("education", d.education)
            putJsonArray("hobbies") { d.hobbies.forEach { add(it) } }
            put("website", d.website)
            put("birthday", d.birthday?.let { JsonPrimitive(it) } ?: JsonNull)
            put("relationship_status", d.relationshipStatus?.let { JsonPrimitive(it) } ?: JsonNull)
            put("pronouns", d.pronouns); put("gender", d.gender)
            putJsonArray("languages") { d.languages.forEach { add(it) } }
            putJsonArray("links") { d.links.forEach { add(it) } }
            put("show_birth_year", d.showBirthYear)
            put("field_visibility", buildJsonObject { d.fieldVisibility.forEach { (k, v) -> put(k, v) } })
        }
        if (exists) db.from("profile_details").update(row) { filter { eq("profile_id", d.profileId) } }
        else db.from("profile_details").insert(JsonObject(row + ("profile_id" to JsonPrimitive(d.profileId))))
    }

    /** The result of the "brain" or "feelings" test; empty takes it away (179). */
    suspend fun saveTest(test: String, result: String, audience: String, new: Boolean = false) {
        if (test == "personality") savePersonality(result, audience, new)
        else db.rpc("save_test", buildJsonObject { put("p_test", test); put("p_result", result); put("p_for", audience); put("p_new", new) })
    }

    /** Your own results with their days (180), newest first: only you can read them. */
    suspend fun testResults(): List<TestResult> =
        db.from("test_results").select(Columns.raw("id, test, result, taken_at")) { order("taken_at", Order.DESCENDING); order("id", Order.DESCENDING); limit(600) }.decodeList()

    suspend fun forgetTestResult(id: Long) { db.from("test_results").delete { filter { eq("id", id) } } }

    /** The personality test's result; empty takes it away (177). */
    suspend fun savePersonality(result: String, audience: String, new: Boolean = false) {
        db.rpc("save_personality", buildJsonObject { put("p_result", result); put("p_for", audience); put("p_new", new) })
    }

    suspend fun myRelationshipRequest(me: String): RelationshipRequest? =
        db.from("relationship_requests").select(Columns.raw("id, to_profile, to:profiles!relationship_requests_to_profile_fkey(display_name)")) {
            filter { eq("from_profile", me) }
        }.decodeList<RelationshipRequest>().firstOrNull()

    /** Asks a friend to confirm they're your partner (replaces any earlier ask). */
    suspend fun askPartner(me: String, partner: String) {
        db.from("relationship_requests").delete { filter { eq("from_profile", me) } }
        db.from("relationship_requests").insert(buildJsonObject { put("from_profile", me); put("to_profile", partner) })
    }

    suspend fun cancelPartnerAsk(me: String) { db.from("relationship_requests").delete { filter { eq("from_profile", me) } } }

    suspend fun endRelationship() { db.rpc("end_relationship") }

    /** Someone named you as their partner: the request waiting for your answer, if any. */
    suspend fun partnerAskFrom(from: String, me: String): Long? =
        db.from("relationship_requests").select(Columns.raw("id")) { filter { eq("from_profile", from); eq("to_profile", me) } }
            .decodeList<IdOnly>().firstOrNull()?.id

    suspend fun answerPartnerAsk(id: Long, yes: Boolean) {
        if (yes) db.rpc("confirm_relationship", buildJsonObject { put("p_request", id) })
        else db.from("relationship_requests").delete { filter { eq("id", id) } }
    }

    suspend fun pageAdmins(page: String): List<PageAdminInfo> = rpcList("page_admin_list", buildJsonObject { put("p_page", page) })

    /** Adds a friend as an admin of a page, by their username. */
    suspend fun addPageAdmin(page: String, username: String) {
        val id = profileByUsername(username.trim().lowercase())?.id ?: throw IllegalStateException("No one has that username.")
        db.rpc("add_page_admin", buildJsonObject { put("p_page", page); put("p_profile", id) })
    }

    suspend fun removePageAdmin(page: String, row: Long) {
        db.rpc("remove_page_admin", buildJsonObject { put("p_page", page); put("p_admin_row", row) })
    }

    /** A company's team (update 211), as the page in use. */
    suspend fun pageTeam(): List<TeamMember> = rpcList("page_team", buildJsonObject { })
    suspend fun teamInvite(people: List<String>): Int = people.chunked(100).sumOf { part ->
        db.rpc("team_invite", buildJsonObject { put("p_people", JsonArray(part.map { JsonPrimitive(it) })) }).decodeAs<Int>()
    }
    suspend fun teamRemove(person: String) { db.rpc("team_remove", buildJsonObject { put("p_person", person) }) }
    /** "invited", "member" or null, for you and this page. */
    suspend fun teamWith(page: String): String? = db.rpc("team_with", buildJsonObject { put("p_page", page) }).decodeAs<String?>()
    suspend fun teamAnswer(page: String, yes: Boolean) { db.rpc("team_answer", buildJsonObject { put("p_page", page); put("p_yes", yes) }) }

    suspend fun deletePage(page: String) { db.rpc("delete_page", buildJsonObject { put("p_page", page) }) }

    /** Deletes one of your extra profiles (never your main one). */
    suspend fun deleteProfile(id: String) { db.rpc("delete_profile", buildJsonObject { put("p", id) }) }

    // ------------------------------------------------------------ settings

    suspend fun mySessions(): List<DeviceSession> = rpcList("my_sessions")
    suspend fun endSession(id: String) { db.rpc("end_session", buildJsonObject { put("p_session", id) }) }

    suspend fun latestVerification(me: String): VerificationRequest? =
        db.from("verification_requests").select(Columns.raw("id, kind, status, created_at, reviewed_at, decline_reason")) {
            filter { eq("profile_id", me) }
            order("created_at", Order.DESCENDING)
            limit(1)
        }.decodeList<VerificationRequest>().firstOrNull()

    suspend fun requestVerification(kind: String, note: String, link: String) {
        db.rpc("request_verification", buildJsonObject { put("p_kind", kind); put("p_note", note); put("p_link", link) })
    }

    // ID pictures (update 127): a private place. Only the person who sent them and, with a code, the owner
    // of Porch can open them, and they are deleted before a request is decided.
    private val ids get() = sb.storage.from("verification-ids")

    suspend fun deleteIds(paths: List<String>) { if (paths.isNotEmpty()) ids.delete(paths) }

    suspend fun deleteMyIds(profileId: String) = deleteIds(ids.list(profileId).map { "$profileId/${it.name}" })

    /** Sends the pictures, then the request. If anything fails, the pictures are taken back. */
    suspend fun requestIdBadge(profileId: String, pictures: List<ByteArray>) {
        deleteMyIds(profileId) // left from a try that didn't finish
        val sent = mutableListOf<String>()
        try {
            for (bytes in pictures) {
                val path = "$profileId/${java.util.UUID.randomUUID()}.jpg"
                ids.upload(path, bytes) { upsert = false; contentType = ContentType("image", "jpeg") }
                sent += path
            }
            db.rpc("request_verification", buildJsonObject {
                put("p_kind", "identity"); put("p_note", ""); put("p_link", ""); put("p_files", kotlinx.serialization.json.JsonArray(sent.map { JsonPrimitive(it) }))
            })
        } catch (e: Exception) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { runCatching { deleteIds(sent) } }
            throw e
        }
    }

    /** Your own waiting request. Its pictures go first. */
    suspend fun cancelVerification(profileId: String) { deleteMyIds(profileId); db.rpc("cancel_verification") }

    /** The owner opens the pictures of one request (needs a fresh code; it is logged). They stay in memory only. */
    suspend fun openIds(request: Long): List<Pair<String, ByteArray>> =
        db.rpc("open_verification_id", buildJsonObject { put("p_request", request) }).decodeAs<List<String>>().map { it to ids.downloadAuthenticated(it) }

    /** Pictures that belong to no waiting request. The owner's app deletes them. */
    suspend fun deleteLeftoverIds() = deleteIds(db.rpc("verification_id_leftovers").decodeAs<List<String>>())

    suspend fun verifiedList(): List<VerifiedProfile> = rpcList("verified_list")

    suspend fun recheckVerified(id: String, keep: Boolean, reason: String = "") {
        db.rpc("recheck_verified", buildJsonObject { put("p_profile", id); put("p_keep", keep); put("p_reason", reason) })
    }

    suspend fun setSharedActivity(profileId: String, kind: String, app: String, title: String, artist: String) {
        db.from("shared_activity").upsert(buildJsonObject {
            put("profile_id", profileId); put("kind", kind)
            put("app_name", app.take(40)); put("title", title.take(100)); put("artist", artist.take(100))
        }) { onConflict = "profile_id" }
    }

    suspend fun clearSharedActivity(profileId: String) {
        db.from("shared_activity").delete { filter { eq("profile_id", profileId) } }
    }
}

private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is JsonNull) null else content

@Suppress("unused")
private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
