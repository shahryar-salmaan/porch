package com.porch.app.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
    ground = if (p.imageUrl == null) GROUNDS[5] else if (android.os.Build.VERSION.SDK_INT >= 31) Ground.Blur else Ground.FromPhoto
    add { StoryPiece(it, post = p) }.apply { y = 0.47f; if (p.imageUrl == null) scale = 1.1f }
}

/** How a post can look on a story. A tap on it, or its button, shows the next one. */
internal enum class PostLook(val label: String) { Light("Light"), Dark("Dark"), Glass("Glass"), Photo("Big photo"), Words("Just words") }

internal fun looksOf(p: FeedPost): List<PostLook> = PostLook.entries.filter { it != PostLook.Photo || p.imageUrl != null }.filter { it != PostLook.Words || p.body.isNotBlank() }
internal fun lookOf(s: StoryPiece): PostLook = looksOf(s.post!!).let { it[s.plate % it.size] }
internal fun nextLook(s: StoryPiece) { s.plate = (s.plate + 1) % looksOf(s.post!!).size }

/** The post as it stands on a story. The same in light and dark mode: it is part of the picture everyone sees. */
@Composable
internal fun StoryPostCard(p: FeedPost, look: PostLook = PostLook.Light, photo: Int = 0) {
    val url = p.photoUrls.let { if (it.isEmpty()) null else it[photo % it.size] }
    val ink = if (look == PostLook.Light) Color(0xFF111111) else Color.White
    val soft = if (look == PostLook.Light) Color(0xFF6B6B6B) else Color.White.copy(alpha = 0.75f)
    when (look) {
        PostLook.Photo -> Box(Modifier.width(290.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xFF222222))) {
            PostPhoto(url!!, p, Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 400.dp))
            Box(Modifier.padding(10.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.72f)).padding(start = 5.dp, end = 13.dp, top = 5.dp, bottom = 5.dp)) { Author(p, Color.White, null, 26) }
            if (p.body.isNotBlank()) Text(p.body, Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(start = 15.dp, end = 15.dp, top = 40.dp, bottom = 15.dp),
                color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
        PostLook.Words -> Column(Modifier.width(290.dp).padding(6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(p.body, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 11, overflow = TextOverflow.Ellipsis,
                fontSize = wordsSize(p.body).sp, lineHeight = (wordsSize(p.body) * 1.25f).sp, style = androidx.compose.ui.text.TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.4f), Offset(0f, 2f), 10f)))
            Author(p, Color.White, Color.White.copy(alpha = 0.8f), 32)
        }
        else -> Column(
            Modifier.width(280.dp).clip(RoundedCornerShape(24.dp)).background(when (look) { PostLook.Light -> Color.White; PostLook.Dark -> Color(0xFF17171A); else -> Color.Black.copy(alpha = 0.32f) })
                .then(if (look == PostLook.Glass) Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(24.dp)) else Modifier).padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Author(p, ink, soft, 34)
            if (url != null) PostPhoto(url, p, Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 330.dp).clip(RoundedCornerShape(15.dp)))
            if (p.body.isNotBlank()) Text(p.body, color = ink, fontSize = if (url == null) 17.sp else 15.sp, lineHeight = if (url == null) 24.sp else 21.sp, maxLines = if (url == null) 11 else 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Few words big, many words smaller. */
internal fun wordsSize(words: String): Int = when { words.length <= 40 -> 34; words.length <= 90 -> 28; words.length <= 180 -> 23; else -> 19 }

/** The whole photo as long as it isn't extremely tall. */
@Composable
private fun PostPhoto(url: String, p: FeedPost, modifier: Modifier) = Box(contentAlignment = Alignment.Center) {
    AsyncImage(url, "Photo in the post", contentScale = ContentScale.Crop, modifier = modifier.background(Color(0x22888888)))
    if (p.video != null) Icon(PorchIcons.Play, null, Modifier.size(46.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(11.dp), tint = Color.White)
}

@Composable
private fun Author(p: FeedPost, ink: Color, soft: Color?, size: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
    Avatar(p.authorAvatar, p.authorName, size.dp)
    Spacer(Modifier.width(9.dp))
    Column(Modifier.weight(1f, fill = false)) {
        Text(p.authorName, color = ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (soft != null) Text("@${p.authorUsername}", color = soft, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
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
