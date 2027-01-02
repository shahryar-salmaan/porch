package com.porch.app.data

import kotlinx.coroutines.async
import android.util.Log
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Turns any error into a short, plain message people can act on. The full
 * technical details only go to the developer log (adb logcat, tag "Porch"),
 * never to the screen.
 */
object Errors {
    /** True when it failed only because there's no internet (worth trying again later). */
    fun isOffline(t: Throwable): Boolean {
        val raw = (t.message ?: "").lowercase()
        return isBusy(t) || t is HttpRequestException || t is IOException || t.cause is IOException ||
            raw.contains("unable to resolve host") || raw.contains("timeout") || raw.contains("failed to connect")
    }

    /** The server is too busy to answer: it gave up on a slow request, or had no room for it. Not the internet's fault. */
    fun isBusy(t: Throwable): Boolean =
        (t as? PostgrestRestException)?.code in BUSY_CODES || (t as? RestException)?.statusCode in 502..504 ||
            (t.message ?: "").contains("statement timeout", ignoreCase = true)

    // 57014 took too long, 53300 too many connections, PGRST00x no connection to the database
    private val BUSY_CODES = setOf("57014", "53300", "PGRST000", "PGRST001", "PGRST002", "PGRST003")

    fun message(t: Throwable): String = message(t, Connectivity.online.value)

    internal fun message(t: Throwable, online: Boolean): String {
        if (t is CancellationException) return ""
        Log.w("Porch", "error shown to user", t)
        val raw = buildString {
            append(t.message ?: "")
            if (t is RestException) { append(' '); append(t.error); append(' '); append(t.description ?: "") }
        }.lowercase()
        if (raw.contains("too many new porch accounts from this network") ||
            raw.contains("one new porch account is allowed per network address every 24 hours")) {
            return "Several Porch accounts were just created from this internet connection. " +
                "Please try again in an hour, or sign in if you already have an account."
        }
        val code = (t as? PostgrestRestException)?.code

        // The owner's read-only view (ViewAs.kt)
        if ("read_only_view" in raw || "read-only transaction" in raw) return "This is a read-only view. Nothing was changed."
        if ("view_as_ended" in raw) return "The read-only view has ended. Open it again with a new code."
        if ("view_as_private" in raw) return "This isn't shown in the read-only view."

        if ("disappearing_text_only" in raw) return "Only text can be sent while disappearing messages are on."
        // Owner investigation tool
        if ("recent_verification_required" in raw) return "For your safety, enter a new code from your authenticator app first."
        if ("reason_required" in raw) return "Write the reason (at least 10 characters)."
        if ("invalid totp code" in raw || "mfa_verification_failed" in raw || "invalid_code" in raw) return "That code didn't work. Check the time on your phone and try the newest code."
        // Files (FileHost.kt)
        if ("file_video_limit" in raw) return "You have shared all your videos for today. You can share more tomorrow."
        if ("file_video_room" in raw) return "Porch has no room for new videos right now. Older ones make room soon, so please try again later."
        if ("file_video_off" in raw) return "Sharing videos is switched off for now."
        if ("music_off" in raw) return "Songs are switched off for now."
        if ("song_bad" in raw) return "This song couldn't be added. Please choose another one."
        if ("video_bad" in raw) return "This video couldn't be added. Please choose it again."
        if ("file_helper_away" in raw) return "The video couldn't be sent. Check your internet and try again."
        if ("file_too_big" in raw) return "That file is too big. Try a smaller one."
        if ("call_way" in raw) return "The call couldn't be connected. Check your internet and try again."
        if ("too_long_for_you" in raw) return ((t as? io.github.jan.supabase.postgrest.exception.PostgrestRestException)?.hint?.toIntOrNull() ?: 1).let { "You can choose up to $it ${if (it == 1) "day" else "days"}. Ask the owner for longer." }
        if ("link_stopped" in raw) return "This link no longer works. Ask for a new one."
        if ("invite_gone" in raw) return "This invitation was taken back."
        if ("bots_by_admins" in raw) return "Only an admin can add bots, because bots can read the group."
        if ("call_cant" in raw) return "You can't call this person."
        if ("call_off" in raw && (t as? io.github.jan.supabase.postgrest.exception.PostgrestRestException)?.hint == "dnd") return "They have Do not disturb on right now. You can send a message instead."
        if ("call_off" in raw) return "This person doesn't take calls on Porch."
        if ("file_day_limit" in raw) return "You have sent a lot of photos today. Please try again tomorrow."
        if ("file_no_room" in raw) return "Porch has no room for new photos right now. Please try again later."
        if ("file_gone" in raw) return "This file is not here any more."
        if ("file_not_allowed" in raw || "file_bad_type" in raw) return "This file can't be sent here."
        // Games (database update 065)
        if ("out_of_range" in raw) return (t as? RestException)?.description?.takeIf { it.isNotBlank() }?.let { "That number is outside the allowed range. $it" } ?: "That number is outside the allowed range."
        if ("friends_only" in raw) return "You can play with your friends."
        if ("too_many_pinned_messages" in raw) return "This chat has 50 pinned messages already. Unpin one first."
        if ("too_many_games" in raw) return "Finish a game first: you can have 20 going at once."
        if ("not_your_turn" in raw) return "Wait for your turn."
        if ("game_over" in raw) return "This game is over."
        if ("column_full" in raw || "bad_move" in raw) return "You can't play there."

        // The phone couldn't read a photo you picked (moved, deleted, or permission expired):
        // that's not the internet's fault.
        if (t is java.io.FileNotFoundException || t is SecurityException || t.cause is java.io.FileNotFoundException)
            return "Couldn't open that photo. Please pick it again."
        if (isBusy(t)) return BUSY
        // Slow, not offline
        if (t is io.ktor.client.plugins.HttpRequestTimeoutException || t.cause is io.ktor.client.plugins.HttpRequestTimeoutException ||
            t is java.net.SocketTimeoutException || raw.contains("request timeout"))
            return "That took too long. Porch or your connection may be slow right now; please try again."
        // Connection problems
        if (t is HttpRequestException || t is IOException || t.cause is IOException ||
            raw.contains("unable to resolve host") || raw.contains("timeout") || raw.contains("failed to connect")
        ) return if (online) "Couldn't reach Porch. Please try again in a moment." else "No internet connection. Check your connection and try again."

        // Sign-in and sign-up
        if (t is AuthRestException) {
            return when {
                raw.contains("invalid login credentials") || raw.contains("invalid_credentials") ->
                    "Wrong email or password."
                raw.contains("email not confirmed") ->
                    "Please confirm your email first. Check your inbox for the link."
                raw.contains("already registered") || raw.contains("user_already_exists") ->
                    "An account with this email already exists. Try signing in."
                raw.contains("weak") || raw.contains("password should") ->
                    "Choose a stronger password: at least 8 characters, mixing letters and numbers."
                raw.contains("rate limit") || raw.contains("too many") || raw.contains("over_email_send_rate_limit") ->
                    "Too many tries. Please wait a few minutes and try again."
                usernameLength(raw) != null -> usernameLength(raw).orEmpty()
                raw.contains("username_reserved") -> "That username isn't available. Please pick another."
                raw.contains("username_taken") || raw.contains("database error saving new user") ->
                    "That username was just taken. Please pick another."
                raw.contains("bad_username") -> USERNAME_RULE
                raw.contains("invalid") && raw.contains("email") -> "That email address doesn't look right."
                raw.contains("same_password") || raw.contains("different from the old") ->
                    "Your new password must be different from the old one."
                raw.contains("session") && (raw.contains("expired") || raw.contains("missing")) ->
                    "Your sign-in has expired. Please sign in again."
                else -> "Sign-in problem. Please try again."
            }
        }

        // Codes and messages raised by Porch's own database functions
        return when {
            code == "23505" -> "That's already done."
            code == "PGRST202" -> "This needs the latest Porch update on the server. Please try again later."
            raw.contains("latest database update") -> "This needs the latest Porch update on the server. Please try again later."
            raw.contains("comment_reactions") -> "Reacting to comments needs the latest Porch update on the server."
            raw.contains("set_group_photo") ->
                "This needs the latest Porch update on the server. Please try again later."
            raw.contains("bad_photo") -> "That photo couldn't be used. Please pick another."
            raw.contains("protected_creator") -> "Nobody can remove the group's creator or take their admin role."
            raw.contains("needs_creator") -> "Only the group's creator can do that."
            raw.contains("hand_over_first") -> "You're the group's creator. Make someone else the creator first."
            raw.contains("last_group_admin") -> "Make someone else an admin first."
            raw.contains("not_group_admin") -> "Only group admins can do that."
            raw.contains("no one has that username") -> "No one has that username."
            raw.contains("only add friends") -> "You can only add friends as page admins."
            raw.contains("only the page owner") -> "Only the page's owner can do that."
            raw.contains("not an alternative profile") -> "Your main profile can't be deleted here. Use Delete account instead."
            raw.contains("cannot ban this account") || raw.contains("cannot suspend this account") -> "You can't ban or suspend this account."
            raw.contains("already banned") -> "This person is already banned for good."
            raw.contains("cannot_review_own") -> "Someone else on the team has to review your own request."
            raw.contains("post_not_for_story") -> "Only posts everyone can see can go in a story."
            raw.contains("undo_done") -> "This was already undone."
            raw.contains("undo_changed") -> "It was changed again since then, so it can't be undone from here."
            raw.contains("undo_old") -> "This was done before Porch kept what's needed to undo it."
            raw.contains("undo_over") -> "That suspension would be over by now."
            raw.contains("undo_gone") -> "There's nothing left to bring back. Removed things are kept for 30 days."
            raw.contains("undo_no") -> "This can't be undone."
            raw.contains("problem_enough") -> "You've sent a lot today. Please try again tomorrow."
            raw.contains("bad_problem") -> "Please write a few words about it."
            raw.contains("coin_match_no") -> "This game can't be a Coin match."
            raw.contains("coin_match_late") -> "The game has already started."
            raw.contains("coin_match_changed") -> "The question changed. Please look again."
            raw.contains("coin_match_enough") -> "That was enough Coin matches for today."
            raw.contains("quest_collected") -> "You've collected these already."
            raw.contains("quest_not_yet") -> "Not done yet. Pull down to see how far you are."
            raw.contains("quest_over") -> "This one isn't there any more."
            raw.contains("gift_off") -> "Turn on collecting coins in Rules first."
            raw.contains("broadcast_too_soon") -> "Please wait ten minutes before telling everyone something again."
            raw.contains("quest_many") -> "That's 20 quests. Switch one off first."
            raw.contains("not_enough_coins") -> "There aren't enough coins for that."
            raw.contains("account_same") -> "You are already using that account."
            raw.contains("account_expired") -> "That sign-in has ended. Add the account again with its password."
            raw.contains("call_goes_on") -> "You're still in your call."
            raw.contains("account_too_many") -> "You can keep up to ${Accounts.MOST} accounts here. Remove one in Settings first."
            raw.contains("account_not_kept") -> "Couldn't save your sign-in on this phone. Free up some space and try again."
            raw.contains("poll_ended") -> "This poll has ended."
            raw.contains("poll_gone") -> "This poll isn't there any more."
            raw.contains("poll_no_edit") -> "A poll can't be changed. Delete it and make a new one."
            raw.contains("poll_groups_only") -> "This chat can't have a poll."
            raw.contains("poll_bad") -> "Check your choices: at least 2, and no two the same."
            raw.contains("welcome_taken") -> "Your account already took its welcome gift."
            raw.contains("shop_gone") -> "This isn't in the shop any more."
            raw.contains("shop_price_changed") -> "The price just changed. Please look again."
            raw.contains("shop_friends_only") -> "You can give things from the shop only to friends."
            raw.contains("shop_has_it") -> "Already owned."
            raw.contains("shop_not_yours") -> "You need to buy this in the coin shop first."
            raw.contains("coins_cant_send") -> "You can't send coins to this person."
            raw.contains("coins_note_closed") -> "This person only takes notes from friends. Send the coins without a note."
            raw.contains("coins_friends_only") -> "You can send coins only to your friends."
            raw.contains("coins_own_post") -> "This post is yours, so you can't give it coins."
            raw.contains("bad_amount") -> "Type how many coins, from 1 up."
            limitStopped(raw) != null -> limitStopped(raw).orEmpty()
            raw.contains("appeal_words") -> "Please write a little more, at least 10 letters."
            raw.contains("appeal_sent") -> "You already sent an appeal about this."
            raw.contains("appeal_over") -> "It is already over."
            raw.contains("appeal_own") -> "You decided this one, so someone else has to look again."
            raw.contains("appeal_done") -> "Somebody answered this one already."
            raw.contains("reason_needed") -> "Please write a reason. They will see it."
            raw.contains("rate_limited") -> "You're doing that too fast. Please wait a little and try again."
            raw.contains("banned") -> "Your account is restricted, so you can't do this right now."
            raw.contains("not_allowed") || raw.contains("row-level security") || code == "42501" ->
                "You can't do that here."
            raw.contains("username_reserved") -> "That username isn't available. Please pick another."
            usernameLength(raw) != null -> usernameLength(raw).orEmpty()
            raw.contains("username_too_soon") -> "You changed your username a short while ago. Please wait before you change it again."
            raw.contains("name_too_soon") -> "You changed your name a few times already. Please wait before you change it again."
            raw.contains("bad_word") -> "Use 2 to 20 letters or numbers, and at least 4 to find it inside longer usernames."
            raw.contains("username_taken") || raw.contains("'taken'") || raw == "taken" -> "That username is taken."
            raw.contains("bad_username") || raw.contains("profiles_username_check") -> USERNAME_RULE
            raw.contains("reason_needed") -> "Write why you are changing this."
            raw.contains("empty_post") -> "Write something, or remove the post."
            raw.contains("use_id_badge") -> "Pick Creator or Business for the blue tick, or send an ID for the green one."
            raw.contains("link_required") -> "Add a link that shows it, like your channel, page or website."
            raw.contains("id_needed") -> "The ID photo didn't arrive. Please add it again."
            raw.contains("badge_id_waiting") -> "They already sent an ID here. Decide that request in Admin, under Verification."
            raw.contains("badge_people_only") -> "This tick is only for people, not pages or bots."
            raw.contains("badge_needs_role") -> "Give them a staff role first. Porch's logo is only for the staff."
            raw.contains("badge_on_another") -> "Another profile of theirs already has Porch's logo. Take it off there first."
            raw.contains("team_needs_tick") -> "Only a page with a verified tick can have a team."
            raw.contains("team_gone") -> "That invitation isn't there any more."
            raw.contains("owner_only") -> "Only the owner can decide this one."
            raw.contains("id_not_opened") || raw.contains("id_not_deleted") -> "Open the ID again, then decide."
            raw.contains("already_verified") -> "This profile is already verified."
            raw.contains("pending") -> "You already have a request waiting for review."
            raw.contains("too_soon") -> "Your last request was declined less than a day ago. Please try again tomorrow."
            raw.contains("note_required") -> "Please tell us a little more (at least 10 characters)."
            raw.contains("bad_link") -> "That link doesn't look right. It should start with https://"
            raw.contains("limit") -> "You've reached the limit for this."
            raw.contains("name_required") -> "Please enter a name."
            raw.contains("too_many") -> "That group is full."
            raw.contains("jwt expired") || raw.contains("pgrst301") -> "Your sign-in has expired. Please sign in again."
            raw.contains("payload too large") || raw.contains("exceeded the maximum") -> "That photo is too big. Try a smaller one."
            raw.contains("default_audience") -> "This needs the latest database update (migration 021)."
            raw.contains("send_notice") || raw.contains("edited_at") -> "This needs the latest database update (migration 022)."
            raw.contains("bad_notice") -> "Write a title and a message."
            raw.contains("mod_remove_story") -> "This needs the latest database update (migration 025)."
            raw.contains("list_visibility") || raw.contains("profile_friends") ->
                "This needs the latest database update (migration 020)."
            raw.contains("gif is too big") -> "That GIF is too big (over 5 MB). Try a smaller one."
            raw.contains("couldn't read that photo") -> "Couldn't open that photo. Please pick it again."
            raw.contains("mime type") -> "That kind of file can't be uploaded. Use a JPG, PNG, WEBP or GIF photo."
            else -> "Something went wrong. Please try again."
        }
    }

    private const val BUSY = "Porch is very busy right now. Please try again in a minute."

    /** "username_length 4 20" from the server (update 157; the owner can change the numbers) in plain words, or null. */
    fun usernameLength(raw: String?): String? = Regex("username_length (\\d+) (\\d+)").find(raw.orEmpty())?.destructured
        ?.let { (from, to) -> if (from == to) "Usernames have $from characters." else "Usernames have $from to $to characters." }

    const val USERNAME_RULE =
        "Usernames are 3 to 20 lowercase letters, numbers, dots, dashes or underscores, " +
            "start and end with a letter or number, and can't end in \"bot\"."
}

/** Two questions asked at once: each trip to the server takes about a quarter of a second. Fails when either does. */
suspend fun <A, B> together(a: suspend () -> A, b: suspend () -> B): Pair<A, B> = kotlinx.coroutines.coroutineScope {
    val first = this.async { a() }
    val second = b()
    first.await() to second
}

/** Runs [block] and returns either its value or a friendly message. */
suspend inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

val Result<*>.errorText: String? get() = exceptionOrNull()?.let { Errors.message(it) }
