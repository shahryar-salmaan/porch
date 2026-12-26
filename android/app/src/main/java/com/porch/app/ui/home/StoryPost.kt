package com.porch.app.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.MainActivity
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.Repo
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text

/** "Add to your story" in a post's repost menu. */
@Composable
internal fun AddToStoryItem(post: FeedPost, close: () -> Unit) {
    if (ViewAs.on) return
    DropdownMenuItem(text = { Text("Add to your story") }, leadingIcon = { Icon(PorchIcons.Plus, null) }, onClick = { close(); AppState.storyRequests.tryEmit(post) })
}

/** Opens the story maker with the post on it. The database says first whether everyone may see the post. */
@Composable
internal fun PostToStory() {
    var post by remember { mutableStateOf<FeedPost?>(null) }
    LaunchedEffect(Unit) {
        AppState.storyRequests.collect { p ->
            attempt { Repo.canPutInStory(p.id) }
                .onSuccess { if (it) post = p else AppState.toast("Only posts everyone can see can go in a story.") }
                .onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    val p = post ?: return
    com.porch.app.ui.components.HideChatHeads()
    Dialog(onDismissRequest = { post = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.porch.app.ui.components.MessagesHere()
        StoryMakerPage(onClose = { post = null }, start = remember(p) { draftWith(p) })
    }
}

internal fun draftWith(p: FeedPost) = StoryDraft().apply {
    ground = GROUNDS[5]
    add { StoryPiece(it, post = p) }.y = 0.5f
}

/** The post as it stands on a story: always light, so it looks the same for everyone. */
@Composable
internal fun StoryPostCard(p: FeedPost) = Column(
    Modifier.width(270.dp).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(p.authorAvatar, p.authorName, 32.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(p.authorName, color = Color(0xFF111111), fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${p.authorUsername}", color = Color(0xFF6B6B6B), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    p.imageUrl?.let { url ->
        Box(contentAlignment = Alignment.Center) {
            AsyncImage(url, "Photo in the post", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFFEDEDED)))
            if (p.video != null) Icon(PorchIcons.Play, null, Modifier.size(46.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(11.dp), tint = Color.White)
        }
    }
    if (p.body.isNotBlank()) Text(p.body, color = Color(0xFF1B1B1B), fontSize = 15.sp, lineHeight = 21.sp, maxLines = if (p.imageUrl == null) 10 else 4, overflow = TextOverflow.Ellipsis)
}

/** On a story that shows a post: opens it. */
@Composable
internal fun ViewPostButton(id: Long, modifier: Modifier, onClose: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier.clip(CircleShape).background(Color.White).clickable { openPost(context, id); onClose() }.padding(start = 16.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("View post", color = Color(0xFF111111), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Icon(PorchIcons.Right, null, Modifier.padding(start = 3.dp).size(16.dp), tint = Color(0xFF111111))
    }
}

/** Also from the chat heads' window, which has no pages of its own. */
private fun openPost(context: Context, id: Long) = context.startActivity(
    Intent(Intent.ACTION_VIEW, Uri.parse("porch://p/$id"), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
