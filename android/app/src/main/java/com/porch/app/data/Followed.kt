package com.porch.app.data

import androidx.compose.runtime.mutableStateMapOf

/**
 * Whom you followed (or asked to follow) since Porch was opened, told by [Repo] whenever it works. Lists loaded
 * before that ("People you may know", posts in the feed) look here, or they go on offering "Follow back" to
 * someone you just followed on their profile.
 */
object Followed {
    private val state = mutableStateMapOf<String, String>()
    /** "following", "requested", or null: nothing changed here. */
    fun of(other: String): String? = AppState.me?.id?.let { state["$it/$other"] }
    fun note(me: String?, other: String, now: String?) {
        if (me == null) return
        if (now == null) state.remove("$me/$other") else state["$me/$other"] = now
    }
    /** What a friend request answered ("requested", or you are friends or follow them now). */
    fun asked(me: String?, other: String, answer: String) = note(me, other, if (answer == "requested") "requested" else "following")
    /** The people of a list you have not followed meanwhile. */
    fun <T> open(list: List<T>, id: (T) -> String): List<T> = list.filter { of(id(it)) == null }
}
