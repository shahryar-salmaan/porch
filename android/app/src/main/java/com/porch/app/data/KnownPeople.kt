package com.porch.app.data

/**
 * Names and pictures this phone has just been sent (posts, comments, notifications, friends), so a
 * profile can open with the right picture and name at once instead of an empty page. Memory only,
 * and separate for each of your profiles: what one of them was shown is never used for another.
 */
object KnownPeople {
    private const val MAX = 400
    private val people = object : LinkedHashMap<String, MiniProfile>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MiniProfile>?) = size > MAX
    }

    private fun key(viewer: String, username: String) = "$viewer/${username.lowercase()}"

    @Synchronized fun get(viewer: String, username: String): MiniProfile? = people[key(viewer, username)]

    @Synchronized fun add(viewer: String?, seen: List<MiniProfile>) {
        if (viewer == null) return
        seen.forEach { if (it.id.isNotEmpty() && it.username.isNotBlank() && it.displayName.isNotBlank()) people[key(viewer, it.username)] = it }
    }

    @Synchronized fun forget(viewer: String, username: String) { people.remove(key(viewer, username)) }
    @Synchronized fun clear() = people.clear()
}
