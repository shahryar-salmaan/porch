package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import com.porch.app.data.ChatMember
import com.porch.app.ui.components.ConfirmDialog

/** What you can do with someone in a group chat (database update 186 decides; the same in groupPowers.js). */
enum class GroupPower { MakeAdmin, TakeAdmin, StepDown, MakeCreator, Remove }

/**
 * Admins add people, make admins and remove members. Only the creator takes another admin's role away or removes them,
 * and nobody does that to the creator. An admin can stop being one; the creator first makes somebody else the creator.
 */
fun groupPowers(meId: String, m: ChatMember, members: List<ChatMember>): List<GroupPower> {
    val mine = members.firstOrNull { it.profileId == meId }
    if (mine?.role != "admin") return emptyList()
    val bot = m.profile?.isBot == true
    if (m.profileId == meId) return if (!m.creator && members.any { it.profileId != meId && it.role == "admin" && it.profile?.isBot != true }) listOf(GroupPower.StepDown) else emptyList()
    if (m.creator) return emptyList()
    if (m.role == "admin" && !bot && !mine.creator && members.any { it.creator }) return emptyList()
    return listOfNotNull(if (m.role == "admin") GroupPower.TakeAdmin else GroupPower.MakeAdmin, GroupPower.MakeCreator.takeIf { mine.creator && !bot }, GroupPower.Remove)
}

/** "Creator", "Admin" or nothing. */
fun groupRole(m: ChatMember): String? = if (m.creator) "Creator" else if (m.role == "admin") "Admin" else null

/** What leaving means: someone else has the last word then. */
fun leaveWords(meId: String, members: List<ChatMember>): String {
    val people = members.filter { it.profileId != meId && it.profile?.isBot != true }
    if (members.none { it.profileId == meId && it.creator } || people.isEmpty()) return "You won't get its messages any more."
    val next = if (people.any { it.role == "admin" }) "admin" else "person"
    return "You won't get its messages any more. The $next who has been here the longest becomes the creator. To choose yourself, make someone the creator first."
}

internal val GroupPower.label get() = when (this) {
    GroupPower.MakeAdmin -> "Make admin"
    GroupPower.TakeAdmin -> "Remove as admin"
    GroupPower.StepDown -> "Stop being an admin"
    GroupPower.MakeCreator -> "Make group creator"
    GroupPower.Remove -> "Remove from group"
}

/** Asked first, for everything but making an admin. */
@Composable
internal fun SureOfPower(power: GroupPower, name: String, onYes: () -> Unit, onDismiss: () -> Unit) = when (power) {
    GroupPower.MakeAdmin -> Unit
    GroupPower.TakeAdmin -> ConfirmDialog("Remove $name as admin?", "They stay in the group, but can't add or remove people or change the group any more.", "Remove as admin", onConfirm = onYes, onDismiss = onDismiss)
    GroupPower.StepDown -> ConfirmDialog("Stop being an admin?", "You stay in the group, but can't add or remove people or change it any more. Only an admin can make you one again.", "Stop being admin", onConfirm = onYes, onDismiss = onDismiss)
    GroupPower.MakeCreator -> ConfirmDialog("Make $name the group creator?", "Nobody can remove them then, and only they can remove other admins. You stay an admin. Only they can give it back.", "Make creator", onConfirm = onYes, onDismiss = onDismiss)
    GroupPower.Remove -> ConfirmDialog("Remove $name from the group?", "They won't see new messages here. An admin can add them again.", "Remove", danger = true, onConfirm = onYes, onDismiss = onDismiss)
}
