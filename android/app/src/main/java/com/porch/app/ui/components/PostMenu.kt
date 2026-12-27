package com.porch.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.FeedPost
import com.porch.app.data.REACH_LEVELS
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.Pick
import com.porch.app.ui.settings.PickList
import com.porch.app.ui.settings.SettingsCard
import com.porch.app.ui.theme.Space

/** What the post menu can do. A null action isn't offered. */
internal class PostMenuActions(
    val onCoins: (() -> Unit)? = null,
    val onCollection: (() -> Unit)? = null,
    val onReactions: (() -> Unit)? = null,
    val onPin: (() -> Unit)? = null,
    val onAudience: ((String) -> Unit)? = null,
    val onHideFromProfile: (() -> Unit)? = null,
    val onWhoComments: (() -> Unit)? = null,
    val onEdit: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
    val onInterest: ((Boolean) -> Unit)? = null,   // For You: more or less from this person
    val onHide: (() -> Unit)? = null,
    val onSnooze: (() -> Unit)? = null,
    val onReport: (() -> Unit)? = null,
    val onGroupRemove: (() -> Unit)? = null,
    val onReach: ((Float) -> Unit)? = null,
    val onOwnerEdit: (() -> Unit)? = null,
    val onStaffRemove: (() -> Unit)? = null,
)

/**
 * The ⋯ menu of a post, from the bottom of the screen: what everyone can do first, then your own
 * post's settings, then staff tools in their own group. Long lists (who can see it, how far it
 * reaches) open on a second page instead of filling the menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostMenuSheet(post: FeedPost, pinned: Boolean, actions: PostMenuActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        PostMenu(post, pinned, actions, onDismiss)
    }
}

@Composable
internal fun PostMenu(post: FeedPost, pinned: Boolean, a: PostMenuActions, close: () -> Unit) {
    var page by remember { mutableStateOf("") }
    fun go(what: () -> Unit) { close(); what() }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = Space.lg)) {
        when (page) {
            "audience" -> {
                SubPage("Who can see this post?") { page = "" }
                PickList(AUDIENCES.filter { it.first != "custom" || post.audience == "custom" }.map { (k, label) -> Pick(k, label, icon = audienceIcon(k)) },
                    post.audience) { k -> go { if (k != post.audience) a.onAudience?.invoke(k) } }
            }
            "reach" -> {
                SubPage("For You reach") { page = "" }
                PickList(REACH_LEVELS.map { (v, label) -> Pick(v.toString(), label, reachHelp(v)) }, (post.boost).toString()) { k ->
                    go { k.toFloat().let { if (it != post.boost) a.onReach?.invoke(it) } }
                }
            }
            else -> {
                if (a.onCoins != null || a.onCollection != null || a.onReactions != null) SettingsCard {
                    a.onCoins?.let { ItemRow(if (post.authorId == com.porch.app.data.AppState.me?.id) "Coins on your post" else "Give coins", icon = PorchIcons.Coins, arrow = false) { go(it) } }
                    a.onCollection?.let { ItemRow(if (post.collection == null) "Add to a collection" else "Move to another collection", icon = PorchIcons.Plus, arrow = false) { go(it) } }
                    a.onReactions?.let { ItemRow("See reactions", icon = PorchIcons.Heart, arrow = false) { go(it) } }
                }
                if (a.onAudience != null || a.onWhoComments != null || a.onPin != null) SettingsCard {
                    a.onAudience?.let { ItemRow("Who can see it", icon = audienceIcon(post.audience), value = audienceLabel(post.audience)) { page = "audience" } }
                    a.onWhoComments?.let { ItemRow("Who can comment", icon = PorchIcons.Message) { go(it) } }
                    a.onPin?.let { ItemRow(if (pinned) "Unpin from profile" else "Pin to profile", icon = PorchIcons.Pin, arrow = false) { go(it) } }
                    a.onHideFromProfile?.let {
                        ItemRow(if (post.hiddenFromProfile) "Show on my profile" else "Hide from my profile",
                            icon = if (post.hiddenFromProfile) PorchIcons.Eye else PorchIcons.Hide, arrow = false) { go(it) }
                    }
                }
                if (a.onEdit != null || a.onDelete != null) SettingsCard {
                    a.onEdit?.let { ItemRow("Edit post", icon = PorchIcons.Edit, arrow = false) { go(it) } }
                    a.onDelete?.let { ItemRow("Delete post", icon = PorchIcons.Trash, danger = true) { go(it) } }
                }
                a.onInterest?.let { say ->
                    SettingsCard {
                        ItemRow("Interested", "More posts from ${post.authorName}", PorchIcons.ThumbUp, arrow = false) { go { say(true) } }
                        ItemRow("Not interested", "Fewer posts from ${post.authorName}", PorchIcons.ThumbDown, arrow = false) { go { say(false) } }
                    }
                }
                if (a.onHide != null || a.onSnooze != null || a.onReport != null || a.onGroupRemove != null) SettingsCard {
                    a.onHide?.let { ItemRow("Hide post", "You won't see it in your feed again", PorchIcons.Hide, arrow = false) { go(it) } }
                    a.onSnooze?.let { ItemRow("Snooze for 30 days", "A break from ${post.authorName}'s posts", PorchIcons.Clock, arrow = false) { go(it) } }
                    a.onReport?.let { ItemRow("Report post", "${post.authorName} won't know it was you", PorchIcons.Flag, arrow = false) { go(it) } }
                    a.onGroupRemove?.let { ItemRow("Remove from group", icon = PorchIcons.Trash, danger = true) { go(it) } }
                }
                if (a.onReach != null || a.onOwnerEdit != null || a.onStaffRemove != null) SettingsCard("Staff tools") {
                    a.onReach?.let { ItemRow("For You reach", icon = PorchIcons.Star, value = REACH_LEVELS.firstOrNull { it.first == post.boost }?.second ?: "Normal") { page = "reach" } }
                    a.onOwnerEdit?.let { ItemRow("Edit as Porch", "Only the owner. The author is told why.", PorchIcons.Edit, arrow = false) { go(it) } }
                    a.onStaffRemove?.let { ItemRow("Remove post", icon = PorchIcons.Trash, danger = true) { go(it) } }
                }
            }
        }
    }
}

private fun reachHelp(v: Float) = when (v) {
    0f -> "Not in For You at all"
    0.1f -> "After every other post"
    1f -> "Like any other post"
    else -> null
}

@Composable
private fun SubPage(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back", Modifier.size(24.dp)) }
        Spacer(Modifier.width(Space.xs))
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
    }
}
