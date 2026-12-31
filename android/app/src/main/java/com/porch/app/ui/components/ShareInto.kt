package com.porch.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.MiniApps
import com.porch.app.data.MiniNote
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What another app gave Porch through the phone's Share button. [chat]: the chat picked right there in the phone's own list. */
internal data class Shared(val text: String, val media: List<Uri>, val video: Boolean, val chat: String? = null)

/** Porch in the Share list of other apps: words, links, photos and videos come in here. */
internal object ShareInto {
    var got by mutableStateOf<Shared?>(null)
    /** What the page for a new post starts with; taken once. */
    private var forPost: Shared? = null
    /** Something from inside Porch (a page in the Browser): the same places to put it. */
    fun words(text: String) { got = Shared(text.take(4000), emptyList(), video = false) }
    fun toPost(s: Shared) { forPost = s }
    fun takeForPost(): Shared? = forPost.also { forPost = null }

    /** True when this was something to share. */
    fun read(context: Context, i: Intent?): Boolean {
        if (i?.action != Intent.ACTION_SEND && i?.action != Intent.ACTION_SEND_MULTIPLE) return false
        val given = runCatching {
            if (i.action == Intent.ACTION_SEND_MULTIPLE) androidx.core.content.IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else listOfNotNull(androidx.core.content.IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
        }.getOrDefault(emptyList()).filterNotNull()
        val media = given.filter { fromOutside(it.scheme, it.authority, context.packageName) }.take(MAX_PHOTOS)
        val words = wordsOf(i.getStringExtra(Intent.EXTRA_TEXT), i.getStringExtra(Intent.EXTRA_SUBJECT))
        if (media.isEmpty() && words.isEmpty()) { AppState.toast("Porch can't open what that app sent."); return true }
        got = Shared(words, media, video = media.isNotEmpty() && i.type.orEmpty().startsWith("video"), chat = i.getStringExtra("android.intent.extra.shortcut.ID"))
        return true
    }
}

/** Only what another app lends us. An address of a file, or one of Porch's own, could make Porch give away its own private files. */
internal fun fromOutside(scheme: String?, authority: String?, own: String): Boolean =
    scheme == "content" && !authority.isNullOrBlank() && authority.substringAfterLast('@') != own && !authority.substringAfterLast('@').startsWith("$own.")

/** The words to share; a title only when there is nothing else, because most apps repeat it. */
internal fun wordsOf(text: String?, title: String?): String = (text?.trim().orEmpty().ifEmpty { title?.trim().orEmpty() }).take(4000)

/** Asks where to put it: a chat, a new post, your story or a note. */
@Composable
internal fun ShareIntoPorch(onPost: () -> Unit) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf<Shared?>(null) }
    var story by remember { mutableStateOf<Uri?>(null) }
    val got = ShareInto.got
    LaunchedEffect(got) {
        val s = got ?: return@LaunchedEffect
        ShareInto.got = null
        // photos are only lent for a moment: copied at once. A video can be huge, so it is read from where it is.
        attempt { if (s.video) s.copy(media = s.media.take(1)) else s.copy(media = withContext(Dispatchers.IO) { s.media.map { if (typeOf(context, it).startsWith("video")) it else keepKeyboardImage(context, it) } }) }
            .onSuccess { c -> ready = if (c.media.size == 1 && !c.video) c.copy(video = withContext(Dispatchers.IO) { typeOf(context, c.media[0]).startsWith("video") }) else c }
            .onFailure { AppState.toast(Errors.message(it)) }
    }
    ready?.let { s ->
        SendPostSheet(post = null, shared = s, onDismiss = { ready = null }, onPost = { ready = null; ShareInto.toPost(s); onPost() }, onStory = { ready = null; story = s.media.first() })
    }
    story?.let { uri ->
        HideChatHeads()
        Dialog(onDismissRequest = { story = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            MessagesHere()
            com.porch.app.ui.home.StoryMakerPage(onClose = { story = null }, startWith = uri)
        }
    }
}

/** Keeps shared words as a new note. */
internal fun noteFrom(me: String, words: String) {
    MiniApps.notes.put(MiniNote(java.util.UUID.randomUUID().toString(), me, body = words))
    AppState.toast("Saved in Notes")
}

/** One of the round places above the list of people. */
@Composable
internal fun QuickPlace(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Column(
    modifier.width(78.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(23.dp)) }
    Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
}

/** What is about to be shared, small. */
@Composable
internal fun SharedPreview(s: Shared) = Row(
    Modifier.padding(top = Space.sm).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (s.video) Box(Modifier.size(52.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) { Icon(PorchIcons.Play, null, Modifier.size(22.dp)) }
    else s.media.take(3).forEach { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(11.dp))) }
    val words = s.text.ifEmpty { if (s.video) "A video" else if (s.media.size == 1) "A photo" else "${s.media.size} photos" }
    Text(words, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
}
