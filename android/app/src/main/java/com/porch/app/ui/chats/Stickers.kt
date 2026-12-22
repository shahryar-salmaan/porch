package com.porch.app.ui.chats

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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

    /** Is this chat photo a sticker? (also one still being sent, shown from the app itself) */
    fun isSticker(url: String?): Boolean = url != null &&
        ((url.contains("/object/public/photos/") && url.contains("/stickers/")) || url.startsWith(ASSETS))

    /**
     * A picture made into a sticker, 512 × 512 WebP. A picture that is already cut out (see-through
     * corners) is kept whole; any other gets its middle square with a rounded white edge.
     */
    fun make(bytes: ByteArray): ByteArray {
        // read big photos smaller, so a huge one can't run the phone out of memory
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var shrink = 1
        while (minOf(size.outWidth, size.outHeight) / (shrink * 2) >= 512) shrink *= 2
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = shrink }) ?: error("not_a_picture")
        val out = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (isCutOut(src)) {
            val fit = 512f / maxOf(src.width, src.height)
            val w = src.width * fit; val h = src.height * fit
            canvas.drawBitmap(src, null, RectF((512 - w) / 2, (512 - h) / 2, (512 + w) / 2, (512 + h) / 2), paint)
        } else {
            val side = minOf(src.width, src.height)
            val left = (src.width - side) / 2; val top = (src.height - side) / 2
            paint.color = android.graphics.Color.WHITE
            canvas.drawRoundRect(RectF(8f, 8f, 504f, 504f), 92f, 92f, paint)
            canvas.clipPath(Path().apply { addRoundRect(RectF(26f, 26f, 486f, 486f), 76f, 76f, Path.Direction.CW) })
            canvas.drawBitmap(src, Rect(left, top, left + side, top + side), RectF(26f, 26f, 486f, 486f), paint)
        }
        val webp = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        out.compress(format, 88, webp)
        return webp.toByteArray()
    }

    private fun isCutOut(b: Bitmap): Boolean {
        if (!b.hasAlpha() || b.width < 4 || b.height < 4) return false
        val corners = listOf(1 to 1, b.width - 2 to 1, 1 to b.height - 2, b.width - 2 to b.height - 2)
        return corners.count { (x, y) -> android.graphics.Color.alpha(b.getPixel(x, y)) < 128 } >= 2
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

    /** Signed out: nothing stays for the next person on this phone. */
    fun clear() {
        mine.value = null; favourites.value = null; recent.value = emptyList(); sent.clear()
        prefs(com.porch.app.PorchApp.instance).edit().clear().apply()
    }

    // ---- recent: the stickers you sent lately, kept on this phone, newest first
    val recent = MutableStateFlow<List<String>>(emptyList())
    const val RECENT_MAX = 24
    private fun prefs(context: Context) = context.getSharedPreferences("stickers", Context.MODE_PRIVATE)
    fun loadRecent(context: Context, profileId: String) {
        recent.value = prefs(context).getString("recent:$profileId", "").orEmpty().split("\n").filter { it.isNotBlank() }
    }
    fun remember(context: Context, profileId: String, sticker: String) {
        loadRecent(context, profileId)
        recent.value = withRecent(recent.value, sticker)
        prefs(context).edit().putString("recent:$profileId", recent.value.joinToString("\n")).apply()
    }
    fun withRecent(list: List<String>, sticker: String) = (listOf(sticker) + list.filterNot { it == sticker }).take(RECENT_MAX)

    // ---- favourites: kept in the database (update 092), the same on the website
    val favourites = MutableStateFlow<List<String>?>(null)
    suspend fun loadFavourites(profileId: String) { favourites.value = Repo.favouriteStickers(profileId) }
    /** Shown at once; put back if saving fails. */
    suspend fun setFavourite(profileId: String, sticker: String, on: Boolean) {
        val before = favourites.value
        favourites.value = (if (on) listOf(sticker) else emptyList()) + before.orEmpty().filterNot { it == sticker }
        attempt { Repo.setFavouriteSticker(profileId, sticker, on) }.onFailure { favourites.value = before; throw it }
    }

    /**
     * Porch's own packs, drawn for Porch (assets/stickers in the repo) and shipped inside the app,
     * with the words you can find each one by. The website has the same list in
     * src/lib/stickerPacks.js (a test compares them).
     */
    val packs: List<Pair<String, List<PorchSticker>>> = listOf(
        "Mishti" to listOf(
            PorchSticker("mishti-hi", "hello hey wave salam"),
            PorchSticker("mishti-love", "heart love you crush"),
            PorchSticker("mishti-hug", "hug heart care love"),
            PorchSticker("mishti-laugh", "haha lol funny laughing"),
            PorchSticker("mishti-ok", "okay yes good thumbs up like"),
            PorchSticker("mishti-please", "please beg request cute sorry"),
            PorchSticker("mishti-tea", "cha chai tea coffee relax"),
            PorchSticker("mishti-hungry", "food biryani eat lunch dinner hungry"),
            PorchSticker("mishti-shy", "shy blush cute"),
            PorchSticker("mishti-wow", "wow shocked surprised omg"),
            PorchSticker("mishti-party", "party celebrate birthday yay dance"),
            PorchSticker("mishti-work", "work study laptop busy office exam"),
            PorchSticker("mishti-sleepy", "sleep sleepy tired good night bed"),
            PorchSticker("mishti-cry", "cry sad tears miss"),
            PorchSticker("mishti-angry", "angry mad upset no"),
        ),
        "Doel" to listOf(
            PorchSticker("doel-hi", "hi hello hey wave salam"),
            PorchSticker("doel-morning", "good morning sun wake up"),
            PorchSticker("doel-goodnight", "good night sleep moon bed"),
            PorchSticker("doel-thanks", "thank you thanks heart"),
            PorchSticker("doel-loveyou", "love you heart kiss"),
            PorchSticker("doel-lol", "lol haha funny laugh"),
            PorchSticker("doel-ok", "okay ok yes done good"),
            PorchSticker("doel-yay", "yay happy celebrate wow"),
            PorchSticker("doel-omw", "on my way coming scooter late"),
            PorchSticker("doel-sorry", "sorry flower forgive sad"),
            PorchSticker("doel-missyou", "miss you sad rain"),
            PorchSticker("doel-congrats", "congrats congratulations win trophy"),
            PorchSticker("doel-luck", "good luck exam best wishes"),
            PorchSticker("doel-birthday", "happy birthday cake party"),
            PorchSticker("doel-eid", "eid mubarak ramadan moon"),
            PorchSticker("doel-getwell", "get well soon sick fever ill"),
        ),
    )

    private val names by lazy { packs.flatMap { it.second }.map { it.name }.toSet() }
    fun isPorch(sticker: String) = sticker in names
    private const val ASSETS = "file:///android_asset/stickers/"
    fun assetUrl(name: String) = "$ASSETS$name.webp"
    /** The picture for a sticker: one of ours by name, or any other by its address. */
    fun picture(sticker: String) = if (isPorch(sticker)) assetUrl(sticker) else sticker

    private val porchFile = Regex("/stickers/(?:porch2?-)?([a-z]+-[a-z0-9]+)\\.webp$")
    /** One name per sticker, whoever sent it: ours by name ("mishti-hi"), any other by its address. */
    fun nameOf(url: String): String = porchFile.find(url)?.groupValues?.get(1)?.takeIf(::isPorch) ?: url

    /** Porch stickers matching every word typed. */
    fun find(query: String): List<String> {
        val wanted = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyList()
        return packs.flatMap { it.second }.filter { s ->
            val words = (s.name.replace('-', ' ') + " " + s.words).split(' ')
            wanted.all { w -> words.any { it.startsWith(w) } }
        }.map { it.name }
    }

    /** The address to send: one of ours is copied into your own photos folder once. */
    private val sent = java.util.concurrent.ConcurrentHashMap<String, String>()
    suspend fun sendUrl(context: Context, profileId: String, sticker: String): String {
        if (!isPorch(sticker)) return sticker
        val key = "$profileId/$sticker"
        sent[key]?.let { return it }
        val bytes = withContext(Dispatchers.IO) { context.assets.open("stickers/$sticker.webp").use { it.readBytes() } }
        val url = Repo.uploadPorchSticker(profileId, sticker, bytes)
        sent[key] = url
        return url
    }
}

/** One of Porch's own stickers, and the words you can find it by. */
data class PorchSticker(val name: String, val words: String)

private val emojiStickers = listOf(
    "😂", "🥹", "😍", "🥰", "😘", "😎", "🤩", "🥳", "😭", "😡", "🤯", "😱", "🙄", "😴", "🤔", "🫡",
    "🤗", "🙏", "👏", "👍", "👎", "💪", "🔥", "❤️", "💔", "💯", "🎉", "🌙", "☕", "🍕", "⚽", "🏏",
)

/**
 * The sticker sheet: recent, favourites, your own, Porch's packs and big emoji, with search.
 * Tap sends; hold shows it bigger, with favourites and your own stickers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerSheet(profileId: String, onDismiss: () -> Unit, onSend: (String) -> Unit, onEmoji: (String) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(profileId) {
        if (Stickers.mine.value == null) launch { attempt { Stickers.load(profileId) }.onFailure { Stickers.mine.value = emptyList() } }
        launch { attempt { Stickers.loadFavourites(profileId) }.onFailure { if (Stickers.favourites.value == null) Stickers.favourites.value = emptyList() } }
    }
    remember(profileId) { Stickers.loadRecent(context, profileId) }
    val recent by Stickers.recent.collectAsState()
    val favourites by Stickers.favourites.collectAsState()
    val mine by Stickers.mine.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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
    var held by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        StickerBoard(recent, favourites, mine?.map { it.url }, busy, onSend, onEmoji, onHold = { held = it },
            onMake = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    }
    held?.let { StickerPreview(profileId, it, onDismiss = { held = null }, onSend = { s -> held = null; onSend(s) }) }
}

/** What's in the sticker sheet (null lists are still loading). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StickerBoard(
    recent: List<String>, favourites: List<String>?, mine: List<String>?, making: Boolean,
    onSend: (String) -> Unit, onEmoji: (String) -> Unit, onHold: (String) -> Unit, onMake: () -> Unit,
) {
    val firstPack = 3
    val emojiTab = firstPack + Stickers.packs.size
    var tab by remember { mutableIntStateOf(if (recent.isEmpty()) firstPack else 0) }
    var query by remember { mutableStateOf("") }
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().height(500.dp).padding(horizontal = Space.lg)) {
        OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(50),
            placeholder = { Text("Search: love, sorry, eid…") }, leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } }))
        val searching = query.isNotBlank()
        Row(Modifier.fillMaxWidth().padding(vertical = Space.sm), horizontalArrangement = Arrangement.SpaceBetween) {
            @Composable fun tabButton(i: Int, label: String, content: @Composable (androidx.compose.ui.graphics.Color) -> Unit) {
                val on = !searching && i == tab
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(role = Role.Tab) { tab = i; query = "" }
                    .semantics { selected = on; contentDescription = label }, contentAlignment = Alignment.Center) {
                    content(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            tabButton(0, "Recent") { Icon(Icons.Outlined.Schedule, null, tint = it) }
            tabButton(1, "Favourites") { Icon(Icons.Outlined.StarOutline, null, tint = it) }
            tabButton(2, "My stickers") { Icon(Icons.Outlined.AddPhotoAlternate, null, tint = it) }
            Stickers.packs.forEachIndexed { i, (name, list) ->
                tabButton(firstPack + i, name) { coil3.compose.AsyncImage(Stickers.assetUrl(list.first().name), null, Modifier.size(40.dp)) }
            }
            tabButton(emojiTab, "Big emoji") { com.porch.app.ui.components.Emoji("😂", 28.dp) }
        }
        if (!searching && tab == emojiTab) {
            LazyVerticalGrid(GridCells.Fixed(6), Modifier.weight(1f), contentPadding = PaddingValues(bottom = Space.xl)) {
                items(emojiStickers) { e ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).clickable { onEmoji(e) }, contentAlignment = Alignment.Center) {
                        com.porch.app.ui.components.Emoji(e, 40.dp)
                    }
                }
            }
            return@Column
        }
        val list = if (searching) Stickers.find(query) else when (tab) {
            0 -> recent; 1 -> favourites; 2 -> mine
            else -> Stickers.packs[tab - firstPack].second.map { it.name }
        }
        val canMake = !searching && tab == 2
        if (list == null) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else if (list.isEmpty() && !canMake) StickerHint(if (searching) "No sticker for that. Try another word." else if (tab == 0) "Stickers you send show up here."
            else "No favourites yet. Hold any sticker and tap “Add to favourites”.", Modifier.weight(1f))
        else {
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = Space.md)) {
                if (canMake) item(key = "add") {
                    Column(Modifier.aspectRatio(1f).padding(4.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(enabled = !making, onClick = onMake), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (making) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("From a photo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(list, key = { it }) { s ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).combinedClickable(
                        onClick = { onSend(s) }, onLongClickLabel = "See it bigger",
                        onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onHold(s) })) {
                        coil3.compose.AsyncImage(Stickers.picture(s), if (Stickers.isPorch(s)) s.replace('-', ' ') else "Sticker",
                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
                        if (tab != 1 && favourites?.contains(s) == true) Icon(Icons.Filled.Star, "Favourite", tint = StarGold,
                            modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(14.dp))
                    }
                }
            }
            Text(if (canMake && list.isEmpty()) "Make a sticker from any photo, or tap a sticker someone sent you to save it."
                else "Tap to send. Hold one to add it to your favourites.",
                Modifier.fillMaxWidth().padding(vertical = Space.sm), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val StarGold = androidx.compose.ui.graphics.Color(0xFFF5A524)

@Composable
private fun StickerHint(text: String, modifier: Modifier) = Box(modifier.fillMaxWidth().padding(Space.xl), contentAlignment = Alignment.Center) {
    Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A sticker up close: send it, make it a favourite, or keep it in your own stickers. */
@Composable
fun StickerPreview(profileId: String, sticker: String, onDismiss: () -> Unit, onSend: ((String) -> Unit)?) {
    val scope = rememberCoroutineScope()
    val favourites by Stickers.favourites.collectAsState()
    val mine by Stickers.mine.collectAsState()
    LaunchedEffect(profileId) {
        if (Stickers.favourites.value == null) launch { attempt { Stickers.loadFavourites(profileId) }.onFailure { AppState.toast(stickerError(it)) } }
        if (Stickers.mine.value == null) launch { attempt { Stickers.load(profileId) }.onFailure { AppState.toast(stickerError(it)) } }
    }
    fun run(block: suspend () -> Unit) { scope.launch { attempt { block() }.onFailure { AppState.toast(stickerError(it)) } } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        val saved = mine?.firstOrNull { it.url == sticker }
        StickerPreviewCard(sticker, favourites?.contains(sticker), if (Stickers.isPorch(sticker) || mine == null) null else saved != null,
            onSend = onSend?.let { send -> { send(sticker) } },
            onFavourite = { on -> run { Stickers.setFavourite(profileId, sticker, on) } },
            onMine = { keep ->
                run {
                    if (keep) Stickers.save(profileId, sticker)
                    else if (saved != null) { Repo.removeSticker(saved.id); Stickers.mine.value = Stickers.mine.value?.filterNot { it.id == saved.id } }
                }
            })
    }
}

/** favourite: null while loading. kept: is it in your own stickers (null = one of Porch's, or loading). */
@Composable
internal fun StickerPreviewCard(sticker: String, favourite: Boolean?, kept: Boolean?, onSend: (() -> Unit)?, onFavourite: (Boolean) -> Unit, onMine: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.width(300.dp).padding(Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            coil3.compose.AsyncImage(Stickers.picture(sticker), "Sticker", contentScale = ContentScale.Fit, modifier = Modifier.size(210.dp))
            Spacer(Modifier.height(Space.md))
            if (onSend != null) Button(onClick = onSend, modifier = Modifier.fillMaxWidth()) { Text("Send") }
            TextButton(onClick = { onFavourite(favourite != true) }, enabled = favourite != null, modifier = Modifier.fillMaxWidth()) {
                Icon(if (favourite == true) Icons.Filled.Star else Icons.Outlined.StarOutline, null, Modifier.size(20.dp), tint = StarGold)
                Spacer(Modifier.width(8.dp))
                Text(if (favourite == true) "Remove from favourites" else "Add to favourites")
            }
            if (kept != null) TextButton(onClick = { onMine(!kept) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (kept) "Remove from my stickers" else "Save to my stickers")
            }
        }
    }
}

fun stickerError(e: Throwable): String = when {
    "too_many_favourite" in (e.message ?: "") -> "You can keep up to 100 favourites. Remove some first."
    "too_many_stickers" in (e.message ?: "") -> "You can keep up to 300 stickers. Remove some first."
    "not_a_picture" in (e.message ?: "") -> "That picture couldn't be opened."
    "duplicate key" in (e.message ?: "") -> "That sticker is already in your collection."
    else -> Errors.message(e)
}
