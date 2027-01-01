package com.porch.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.VideoRoom
import com.porch.app.data.attempt
import kotlinx.coroutines.launch

/** Floating chat heads stand above every window: they step aside while something fills the whole screen. */
@Composable
fun HideChatHeads() = DisposableEffect(Unit) {
    com.porch.app.notify.ChatHeadService.current?.setCovered(true)
    onDispose { com.porch.app.notify.ChatHeadService.current?.setCovered(false) }
}

/** What to do with what was picked: photos go together, a video goes alone. */
internal class Picked<T>(val photos: List<T>, val video: T?, val say: String?)

internal fun <T> sortPicked(all: List<T>, isVideo: (T) -> Boolean, havePhotos: Boolean, haveVideo: Boolean): Picked<T> {
    val (films, photos) = all.partition(isVideo)
    return when {
        films.isEmpty() && photos.isNotEmpty() && haveVideo -> Picked(emptyList(), null, "Remove the video first. Photos and a video can't go together.")
        films.isEmpty() -> Picked(photos, null, null)
        photos.isNotEmpty() -> Picked(if (haveVideo) emptyList() else photos, null, "A video goes on its own, so only the photos were added.")
        havePhotos -> Picked(emptyList(), null, "Remove the photos first. Photos and a video can't go together.")
        else -> Picked(emptyList(), films.first(), if (films.size > 1) "One video at a time: this is the first one you chose." else null)
    }
}

/** Why no video can be shared now, or null when one can. */
internal fun noVideo(r: VideoRoom, left: Int?): String? = when {
    !r.allowed -> "Porch has no room for new videos right now. Please try again later."
    left == null -> "Videos can't be added here yet. Please try again later."
    left <= 0 -> "You have shared all your videos for today. You can share more tomorrow."
    else -> null
}

/** [phone] opens the phone's own gallery; [take] is for what was picked some other way (the gallery in a chat). */
class MediaPick(val phone: () -> Unit, val take: (List<Uri>) -> Unit)

/**
 * One button for photos and videos (chat, posts): the phone's gallery shows both. Photos go to [onPhotos]; a video
 * opens the editor first, after asking what may still be shared today.
 */
@Composable
fun rememberMediaPick(
    most: Int, chat: Boolean, havePhotos: Boolean, haveVideo: Boolean = false,
    onPhotos: (List<Uri>) -> Unit, onVideo: (FilmCut) -> Unit,
): MediaPick {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var film by rememberSaveable { mutableStateOf<String?>(null) }
    var room by remember { mutableStateOf<VideoRoom?>(null) }
    fun take(all: List<Uri>) {
        val p = sortPicked(all, { typeOf(context, it).startsWith("video") }, havePhotos, haveVideo)
        p.say?.let(AppState::toast)
        if (p.photos.isNotEmpty()) onPhotos(p.photos)
        p.video?.let { v ->
            scope.launch {
                attempt { Repo.videoRoom() }.onSuccess { r ->
                    val no = noVideo(r, if (chat) r.chatsLeft else r.postsLeft)
                    if (no != null) AppState.toast(no) else { room = r; film = v.toString() }
                }.onFailure { AppState.toast(Errors.message(it)) }
            }
        }
    }
    // Android refuses a "several" picker for one thing and closes the app (every Send, Forward and Share sheet, until 1 Jan 2027)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(most.coerceAtLeast(2))) { take(it.take(most)) }
    film?.let { VideoEditor(Uri.parse(it), room ?: VideoRoom(postsLeft = 1, chatsLeft = 1), chat, onDismiss = { film = null }, onUse = onVideo) }
    return MediaPick({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, ::take)
}

/**
 * The photo sign beside "What's new?" on Home and your profile. It was only a picture there: tapping it opened the keyboard,
 * and the photos were one more tap away (the owner's video, 1 Jan 2027).
 */
@Composable
fun PhotoButton() = androidx.compose.material3.IconButton(onClick = { AppState.compose(photos = true) }, modifier = Modifier.size(56.dp)) {
    androidx.compose.material3.Icon(PorchIcons.Photo, "Add a photo", Modifier.size(24.dp), tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The phone's photos open with the page, once. */
@Composable
fun PhotosFirst(yes: Boolean, pick: MediaPick) {
    var asked by rememberSaveable { mutableStateOf(!yes) }
    LaunchedEffect(Unit) { if (!asked) { asked = true; pick.phone() } }
}
