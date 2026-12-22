package com.porch.app.ui.chats

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.URL

/** Stickers: small square pictures sent without a bubble. Kept in photos/<profile>/stickers/ (update 069). */
object Stickers {
    /** Your collection, newest first (loaded when the sticker sheet first opens). */
    val mine = MutableStateFlow<List<com.porch.app.data.Sticker>?>(null)

    fun isSticker(url: String?): Boolean = url != null && url.contains("/object/public/photos/") && url.contains("/stickers/")

    /** A picture made into a sticker: the middle square, 512 × 512, WebP (keeps see-through parts). */
    fun make(bytes: ByteArray): ByteArray {
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("not_a_picture")
        val side = minOf(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, 512, 512, true)
        val out = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        scaled.compress(format, 85, out)
        return out.toByteArray()
    }

    suspend fun load(profileId: String) { mine.value = Repo.myStickers(profileId) }

    /** Make a sticker from a picture and add it to your collection. */
    suspend fun create(profileId: String, bytes: ByteArray) {
        val webp = withContext(Dispatchers.Default) { make(bytes) }
        val url = Repo.uploadSticker(profileId, webp)
        save(profileId, url)
    }

    suspend fun save(profileId: String, url: String) {
        val added = Repo.addSticker(profileId, url)
        mine.value = listOf(added) + (mine.value ?: emptyList()).filterNot { it.url == url }
    }

    /** Add a photo from a chat to your stickers: a sticker is saved as it is; any other photo is made into one. */
    suspend fun saveFromChat(profileId: String, ref: String) {
        if (isSticker(ref)) { save(profileId, ref); return }
        val url = chatPhotoDownloadUrl(ref, Repo::chatLink)
        val bytes = withContext(Dispatchers.IO) { URL(url).readBytes() }
        create(profileId, bytes)
    }

    fun clear() { mine.value = null }

    /** Porch's own packs, drawn for Porch (assets/stickers in the repo). Shipped inside the app. */
    val packs = listOf(
        "Mishti" to listOf("hi", "love", "laugh", "hug", "ok", "tea", "shy", "wow", "party", "sleepy", "cry", "angry").map { "mishti-$it" },
        "Doel" to listOf("hi", "thanks", "loveyou", "lol", "ok", "yay", "sorry", "missyou", "goodnight", "congrats", "getwell", "eid").map { "doel-$it" },
    )
    fun assetUrl(name: String) = "file:///android_asset/stickers/$name.webp"

    /** Where a Porch sticker lives once you've sent it: a copy in your own photos folder (sent once). */
    private val sent = java.util.concurrent.ConcurrentHashMap<String, String>()
    suspend fun porchStickerUrl(context: Context, profileId: String, name: String): String {
        val key = "$profileId/$name"
        sent[key]?.let { return it }
        val bytes = withContext(Dispatchers.IO) { context.assets.open("stickers/$name.webp").use { it.readBytes() } }
        val url = Repo.uploadPorchSticker(profileId, name, bytes)
        sent[key] = url
        return url
    }
}

private val emojiStickers = listOf(
    "😂", "🥹", "😍", "🥰", "😘", "😎", "🤩", "🥳", "😭", "😡", "🤯", "😱", "🙄", "😴", "🤔", "🫡",
    "🤗", "🙏", "👏", "👍", "👎", "💪", "🔥", "❤️", "💔", "💯", "🎉", "🌙", "☕", "🍕", "⚽", "🏏",
)

/** The sticker sheet: your stickers (tap to send, hold to remove, + to make one from a photo) and big emoji. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun StickerSheet(profileId: String, onDismiss: () -> Unit, onSend: (String) -> Unit, onEmoji: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mine by Stickers.mine.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<com.porch.app.data.Sticker?>(null) }
    LaunchedEffect(profileId) { if (Stickers.mine.value == null) attempt { Stickers.load(profileId) }.onFailure { Stickers.mine.value = emptyList() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true
            attempt {
                val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
                Stickers.create(profileId, bytes)
            }.onFailure { AppState.toast(stickerError(it)) }
            busy = false
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 520.dp).padding(horizontal = Space.lg)) {
            PillTabs(listOf("Mine") + Stickers.packs.map { it.first } + "Emoji", tab, onSelect = { tab = it })
            Spacer(Modifier.height(Space.sm))
            if (tab == 0) {
                val list = mine
                if (list == null) Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else LazyVerticalGrid(GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = Space.xl)) {
                    item(key = "add") {
                        Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .combinedClickable(enabled = !busy, onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }),
                            contentAlignment = Alignment.Center) {
                            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Filled.Add, "Make a sticker from a photo", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(list, key = { it.id }) { s ->
                        coil3.compose.AsyncImage(s.url, "Sticker", contentScale = ContentScale.Fit,
                            modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                .combinedClickable(onClick = { onSend(s.url) }, onLongClick = { removing = s }))
                    }
                }
                if (list != null && list.isEmpty()) Text("Tap + to make a sticker from any photo, or hold a sticker someone sends you to save it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = Space.md))
            } else if (tab in 1..Stickers.packs.size) {
                val (_, names) = Stickers.packs[tab - 1]
                LazyVerticalGrid(GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = Space.xl)) {
                    items(names, key = { it }) { n ->
                        coil3.compose.AsyncImage(Stickers.assetUrl(n), "Sticker", contentScale = ContentScale.Fit,
                            modifier = Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                .combinedClickable(enabled = !busy, onClick = {
                                    busy = true
                                    scope.launch {
                                        attempt { Stickers.porchStickerUrl(context, profileId, n) }
                                            .onSuccess { onSend(it) }
                                            .onFailure { AppState.toast(stickerError(it)) }
                                        busy = false
                                    }
                                }))
                    }
                }
            } else LazyVerticalGrid(GridCells.Fixed(6), contentPadding = PaddingValues(bottom = Space.xl)) {
                items(emojiStickers) { e ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = { onEmoji(e) }), contentAlignment = Alignment.Center) {
                        com.porch.app.ui.components.Emoji(e, 40.dp)
                    }
                }
            }
        }
    }
    removing?.let { s ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove this sticker?") },
            text = { Text("It leaves your collection. Chats it was sent in still show it.") },
            confirmButton = { TextButton(onClick = {
                removing = null
                val before = Stickers.mine.value
                Stickers.mine.value = before?.filterNot { it.id == s.id }
                scope.launch { attempt { Repo.removeSticker(s.id) }.onFailure { Stickers.mine.value = before; AppState.toast(Errors.message(it)) } }
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
}

fun stickerError(e: Throwable): String = when {
    "too_many_stickers" in (e.message ?: "") -> "You can keep up to 300 stickers. Remove some first."
    "not_a_picture" in (e.message ?: "") -> "That picture couldn't be opened."
    "duplicate key" in (e.message ?: "") -> "That sticker is already in your collection."
    else -> Errors.message(e)
}
