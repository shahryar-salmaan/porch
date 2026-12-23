package com.porch.app.data

/** What you just tapped on a message; null means you took your reaction away. Compared by identity. */
class ReactionTap(val emoji: String?)

/** Reactions by message, with yours on this message set to [emoji] (null: none). */
internal fun Map<Long, List<MessageReaction>>.withMine(messageId: Long, me: String, emoji: String?): Map<Long, List<MessageReaction>> {
    val now = this[messageId].orEmpty()
    if (now.firstOrNull { it.profileId == me }?.emoji == emoji) return this
    val others = now.filter { it.profileId != me }
    return this + (messageId to (if (emoji == null) others else others + MessageReaction(messageId, me, emoji)))
}

/** What is saved, plus your taps still being saved: a reload already on its way can't make them flicker. */
internal fun Map<Long, List<MessageReaction>>.withPending(pending: Map<Long, ReactionTap>, me: String) =
    pending.entries.fold(this) { map, (id, tap) -> map.withMine(id, me, tap.emoji) }

/** Forget a finished tap, unless you have already tapped something else since. */
internal fun Map<Long, ReactionTap>.settle(messageId: Long, tap: ReactionTap) =
    if (this[messageId] === tap) this - messageId else this
