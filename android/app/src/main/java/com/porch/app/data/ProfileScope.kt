package com.porch.app.data

/**
 * Each activation gets a distinct token, even on A → page → A.
 * Capturing the ID alone would let delayed work from the first A resume.
 */
class ProfileScope {
    class Token internal constructor(val profileId: String) {
        val activationId = java.util.UUID.randomUUID().toString()
    }
    @Volatile private var active: Token? = null

    @Synchronized fun activate(profileId: String?) {
        if (active?.profileId != profileId) active = profileId?.let { Token(it) }
    }

    fun capture(recipient: String?): Token? =
        active?.takeIf { !recipient.isNullOrBlank() && it.profileId == recipient }

    fun current(token: Token): Boolean = token === active

    /** Serialize notification publication with invalidation. Do network I/O before this. */
    @Synchronized fun publish(token: Token, action: () -> Unit) {
        if (current(token)) action()
    }
}
