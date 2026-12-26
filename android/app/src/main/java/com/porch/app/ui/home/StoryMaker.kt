package com.porch.app.ui.home

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.Videos
import com.porch.app.data.attempt
import com.porch.app.ui.chats.ClipPhotos
import com.porch.app.ui.chats.StickerPicker
import com.porch.app.ui.components.Cut
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.VideoFrames
import com.porch.app.ui.components.noVideo
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.typeOf
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class Step { Start, Picture, Words }
private enum class Under { Share, Ground, Draw, Trim }

/** Make a story: a photo or a video with words, stickers and drawings on it, or words on a colour. */
@Composable
internal fun StoryMaker(onClose: () -> Unit, onPosted: () -> Unit) {
    com.porch.app.ui.components.HideChatHeads()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.porch.app.ui.components.MessagesHere()
        StoryMakerPage(onClose, onPosted)
    }
}

@Composable
internal fun StoryMakerPage(onClose: () -> Unit, onPosted: () -> Unit, startPhoto: Uri? = null, startText: Boolean = false, startPieces: List<StoryPiece> = emptyList(), start: StoryDraft? = null, startWriting: StoryPiece? = null) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val d = remember { start ?: StoryDraft(startPhoto, startPieces) }
    var step by remember { mutableStateOf(if (startText) Step.Words else if (d.started) Step.Picture else Step.Start) }
    var words by remember { mutableStateOf("") }
    var bg by remember { mutableStateOf(STORY_COLORS[0]) }
    var audience by remember { mutableStateOf(if (me.active.isPage) "everyone" else "friends") }
    var leaving by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(startWriting) }
    val making = remember { Making() }
    val sharing = remember { mutableStateOf<Job?>(null) }
    androidx.compose.runtime.DisposableEffect(making) { onDispose { making.forget() } }

    fun use(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val type = withContext(Dispatchers.IO) { typeOf(context, uri) }
            if (type.startsWith("video")) {
                attempt { Repo.videoRoom() }.onSuccess { r ->
                    val no = noVideo(r, r.storiesLeft)
                    if (no != null) AppState.toast(no) else { d.open(uri, gif = false, video = true); step = Step.Picture }
                }.onFailure { AppState.toast(Errors.message(it)) }
            } else { d.open(uri, gif = type == "image/gif", video = false); step = Step.Picture }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { use(it) }
    fun gallery() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) use(shot?.let(Uri::parse)); shot = null }
    fun takePhoto() {
        runCatching {
            val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.updates", java.io.File(dir, "photo-${System.currentTimeMillis()}.jpg"))
            shot = uri.toString()
            camera.launch(uri)
        }.onFailure { AppState.toast("Couldn't open the camera.") }
    }
    LookAtMedia(d)
    val busy = making.work != null
    fun leave() {
        if (busy) { sharing.value?.cancel(); sharing.value = null; making.work = null; return }
        if (step == Step.Picture && d.started || step == Step.Words && words.isNotBlank()) leaving = true else if (step != Step.Start) step = Step.Start else onClose()
    }
    fun wroteAll() { writing?.let { p -> p.text = p.text.trim(); if (p.text.isEmpty()) d.pieces.remove(p) }; writing = null }
    BackHandler { if (writing != null) wroteAll() else leave() }

    fun share() {
        making.work = "" to null
        sharing.value = scope.launch {
            attempt {
                if (step == Step.Words) Repo.postStory(me.id, null, words, bg, audience)
                else making.post(context, d, me.id, audience)
            }.onSuccess { AppState.toast("Added to your story"); onPosted(); onClose() }
                .onFailure { AppState.toast(storyTrouble(it)) }
            making.work = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when (step) {
                Step.Start -> StoryStart(onClose, ::gallery, ::takePhoto, onWords = { step = Step.Words },
                    onPaste = if (remember { ClipPhotos.available(context) }) ({ ClipPhotos.take(context).firstOrNull()?.let(::use) ?: AppState.toast("There's no photo to paste.") }) else null)
                Step.Picture -> PicturePage(d, me.id, me.active.isPage, making, writing, { writing = it }, audience, { audience = it }, ::gallery, ::leave, ::share)
                Step.Words -> WordsPage(words, { words = it }, bg, { bg = it }, ::leave, onDecorate = {
                    // the same words, now on a picture of their own: any font, stickers, drawing
                    d.clear(); d.ground = Ground.Paint(listOf(hexColor(bg), hexColor(bg)))
                    if (words.isNotBlank()) d.add { StoryPiece(it, words.trim()) }.y = 0.45f
                    words = ""; step = Step.Picture
                    if (d.pieces.isEmpty()) writing = d.add { StoryPiece(it) }
                }) { ShareBar(me.active.isPage, audience, { audience = it }, ready = words.isNotBlank(), busy, ::share) }
            }
        }
        writing?.let { p ->
            var asking by remember(p) { mutableStateOf<Pill?>(null) }
            WordsEditor(p, onMention = { asking = Pill.Mention }, onPlace = { asking = Pill.Place }, onDone = ::wroteAll)
            asking?.let { kind -> AskSign(kind, me.id, { asking = null }) { text -> asking = null; wroteAll(); d.add { StoryPiece(it, text, pill = kind) } } }
        }
    }
    if (leaving) com.porch.app.ui.components.ConfirmDialog("Leave this story?", "What you made here isn't kept.", "Leave", danger = true,
        onConfirm = { leaving = false; d.clear(); words = ""; step = Step.Start }, onDismiss = { leaving = false })
}

/** Asks who, or where, for a sign on the picture. */
@Composable
private fun AskSign(kind: Pill, meId: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    if (kind == Pill.Mention) com.porch.app.ui.chats.PeoplePicker("Mention someone", multi = false, noBots = true, onDismiss = onDismiss) { list -> list.firstOrNull()?.let { onPick("@${it.username}") } }
    else PlacePickerSheet(meId, onPick = onPick, onDismiss = onDismiss)
}

/** Learns the photo's colours, and how long and big a video is. */
@Composable
private fun LookAtMedia(d: StoryDraft) {
    val context = LocalContext.current
    LaunchedEffect(d.media) {
        val uri = d.media ?: return@LaunchedEffect
        attempt {
            val (v, small) = withContext(Dispatchers.IO) {
                if (d.isFilm) VideoFrames(context, uri).use { f -> val v = f.about(); v to f.at(0, v.w, v.h, 40, exact = false) }
                else {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                    o.inJustDecodeBounds = false; o.inSampleSize = (maxOf(o.outWidth, o.outHeight) / 60).coerceAtLeast(1)
                    null to context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                }
            }
            if (v != null) { d.film = v; d.cut = Cut.first(v.ms) }
            if (small != null) d.own = withContext(Dispatchers.Default) { photoColors(small.copy(Bitmap.Config.ARGB_8888, false)) }
        }.onFailure { if (d.isFilm) { AppState.toast("This video can't be opened. Try another one."); d.clear() } }
    }
}

/** What to say when a story couldn't be shared. */
internal fun storyTrouble(e: Throwable): String = when {
    e is androidx.media3.transformer.ExportException -> "Your phone couldn't make this video. Try a shorter part, or another video."
    "file_too_big" in e.message.orEmpty() -> "This video is still too big. Cut it a little shorter and share it again."
    else -> Errors.message(e)
}

/** Turning what is on the screen into what is posted. */
internal class Making {
    var whole: GraphicsLayer? = null
    var over: GraphicsLayer? = null
    /** What it is doing, and how far (null: no telling). Null while nothing is going on. */
    var work by mutableStateOf<Pair<String, Float?>?>(null)

    /** The finished video, kept until it is shared: when only the sending failed, sharing again doesn't make it all over. */
    private class Made(val same: List<Any>, val things: Bitmap?, val film: com.porch.app.data.ReadyVideo)
    private var made: Made? = null
    fun forget() { made?.film?.forget(); made = null }
    private fun alike(a: Bitmap?, b: Bitmap?) = if (a == null || b == null) a === b else a.sameAs(b)

    suspend fun picture(layer: GraphicsLayer? = whole): Bitmap { withFrameNanos { }; withFrameNanos { }; return layer!!.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false) }

    suspend fun post(context: android.content.Context, d: StoryDraft, me: String, audience: String) {
        val caption = withMentions(d.caption, d.pieces)
        val uri = d.media; val v = d.film; val cut = d.cut
        if (d.isFilm && uri != null && v != null && cut != null) {
            val things = if (d.pieces.isEmpty() && d.inks.isEmpty()) null else picture(over)
            val same = listOf(uri, cut.from, cut.to, cut.sound, d.zoom, d.turn, d.at, d.paint)
            val ready = made?.takeIf { it.same == same && alike(it.things, things) }?.film ?: run {
                forget()
                var far = 0f; var again = false
                work = "Making it small…" to 0f
                storyFilm(context, uri, v, cut, d.zoom, d.turn, d.at, d.paint, things) {
                    if (it < far - 0.02f) again = true   // it came out too big and is made once more, smaller
                    far = it; work = (if (again) "Making it even smaller…" else "Making it small…") to it
                }.also { made = Made(same, things, it) }
            }
            work = "Sending…" to 0f
            val (ref, cover) = Videos.upload(me, null, ready, { p -> if (work != null) work = "Sending…" to p }, story = true)
            Repo.postStory(me, cover, caption, d.paint.first().hex(), audience, ref)
            forget()
            return
        }
        // a GIF goes up as it is, so it keeps moving; everything else is what you see
        val (bytes, gif) = if (d.moving && uri != null) withContext(Dispatchers.IO) { readPhoto(context, uri, 1600) } else { val shown = picture(); withContext(Dispatchers.Default) { storyJpeg(shown) } to false }
        Repo.postStory(me, Repo.uploadPhoto(me, bytes, gif), caption, d.paint.first().hex(), audience)
    }
}

/** The picture with its tools. What is under it changes with the tool: sharing, backgrounds, pens or trimming. */
@Composable
private fun PicturePage(
    d: StoryDraft, meId: String, page: Boolean, making: Making, writing: StoryPiece?, onWrite: (StoryPiece) -> Unit, audience: String, onAudience: (String) -> Unit,
    onGallery: () -> Unit, onLeave: () -> Unit, onShare: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var chosen by remember { mutableStateOf<StoryPiece?>(null) }
    var under by remember { mutableStateOf(Under.Share) }
    var stickers by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Pill?>(null) }
    var taking by remember { mutableStateOf<Bitmap?>(null) }
    var pen by remember { mutableStateOf(Pen.Pen) }
    var penColor by remember { mutableStateOf(Color(0xFFFF3B30)) }
    var penWidth by remember { mutableFloatStateOf(1f) }
    val drag = remember { Dragging() }
    val busy = making.work != null
    making.whole = rememberGraphicsLayer(); making.over = rememberGraphicsLayer()
    fun new(p: StoryPiece) { chosen = p }
    val save = rememberKeep { scope.launch {
        chosen = null
        val shown = making.picture()
        val ok = withContext(Dispatchers.IO) { runCatching { com.porch.app.ui.components.keepInGallery(context, storyJpeg(shown)) } }
        AppState.toast(if (ok.isSuccess) "Saved to your photos" else "Couldn't save it. Please try again.")
    } }
    BackHandler(under != Under.Share || taking != null) { if (taking != null) taking = null else under = Under.Share }
    LaunchedEffect(d.media) { chosen = null; under = Under.Share }
    val tools = if (d.moving) listOf(StoryTool(PorchIcons.Photo, "Another photo") { onGallery() }) else listOfNotNull(
        StoryTool(PorchIcons.Text, "Text") { chosen = null; onWrite(d.add { StoryPiece(it) }) },
        StoryTool(PorchIcons.Smile, "Stickers") { chosen = null; stickers = true },
        StoryTool(PorchIcons.Palette, "Background") { chosen = null; under = Under.Ground },
        StoryTool(PorchIcons.Draw, "Draw") { chosen = null; under = Under.Draw },
        if (d.isFilm && d.film != null) StoryTool(PorchIcons.Cut, "Trim") { chosen = null; under = Under.Trim } else null,
        if (d.film?.hasSound == true) StoryTool(if (d.cut?.sound != false) PorchIcons.Sound else PorchIcons.Mute, if (d.cut?.sound != false) "Sound on" else "Sound off") { d.cut = d.cut?.let { it.copy(sound = !it.sound) } } else null,
        StoryTool(PorchIcons.At, "Mention", more = true) { asking = Pill.Mention },
        StoryTool(PorchIcons.Place, "Location", more = true) { asking = Pill.Place },
        StoryTool(PorchIcons.Clock, "Time", more = true) { new(d.add { StoryPiece(it, android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date()), pill = Pill.Time) }) },
        if (!d.isFilm) StoryTool(PorchIcons.Download, "Save", more = true) { save() } else null,
        StoryTool(PorchIcons.Photo, if (d.media == null) "Add a photo" else "Another photo", more = true) { onGallery() },
    )
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(18.dp))) {
                    StoryCanvas(d, chosen, { chosen = it }, { chosen = null; onWrite(it) }, locked = d.moving || busy || under == Under.Draw || taking != null, making.whole!!, making.over!!, drag, hidden = writing,
                        film = d.media?.takeIf { d.isFilm }?.let { uri -> { FilmPreview(uri, d.film, d.cut, playing = !busy, peek = d.peek) { d.playedAt = it } } })
                    if (under == Under.Draw) DrawPad(d, pen, penColor, penWidth)
                    taking?.let { p -> TakeColor(p) { c -> taking = null; if (c != null) d.ground = Ground.Paint(listOf(c, c)) } }
                }
                if (!drag.on && taking == null && writing == null) {
                    if (under == Under.Share) {
                        RoundTool(PorchIcons.Back, "Back", Modifier.align(Alignment.TopStart).padding(Space.md), onClick = onLeave)
                        if (!busy) ToolColumn(tools, Modifier.align(Alignment.TopEnd).padding(Space.md))
                        chosen?.let { c -> Box(Modifier.align(Alignment.BottomCenter).padding(bottom = Space.lg)) { DarkPill(PorchIcons.Trash, "Delete") { d.pieces.remove(c); chosen = null } } }
                    }
                    if (under == Under.Draw) SizeSlider(penWidth, { penWidth = it }, Modifier.align(Alignment.CenterStart).padding(start = 4.dp), from = 0.4f, to = 4f)
                }
                making.work?.let { (what, far) -> if (what.isNotEmpty()) Working(what, far) }
            }
            when (under) {
                Under.Share -> Spacer(Modifier.height(BARS))
                Under.Ground -> GroundPanel(d, if (d.isFilm) null else ({ scope.launch { taking = making.picture() } })) { under = Under.Share }
                Under.Draw -> DrawPanel(pen, penColor, d.inks.isNotEmpty(), { pen = it }, { penColor = it; if (pen == Pen.Eraser) pen = Pen.Pen }, { d.inks.removeLastOrNull() }) { under = Under.Share }
                Under.Trim -> d.cut?.let { c -> TrimPanel(c, d.film?.ms ?: 1L, { d.cut = it }, d.media, d.playedAt, { d.peek = it }) { under = Under.Share } }
            }
        }
        // over the picture and not under it, so the picture stays as big while the keyboard is open
        if (under == Under.Share && writing == null) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
            CaptionBox(d.caption) { d.caption = it }
            ShareBar(page, audience, onAudience, ready = d.started && (!d.isFilm || d.cut != null), busy, onShare)
        }
    }
    asking?.let { kind -> AskSign(kind, meId, { asking = null }) { text -> asking = null; new(d.add { StoryPiece(it, text, pill = kind) }) } }
    if (stickers) StoryStickers(meId, onDismiss = { stickers = false }) { s -> stickers = false; new(d.add { StoryPiece(it, sticker = s) }) }
}

/** The room the caption and the share bar take under the picture. */
private val BARS = 126.dp

@Composable
private fun Working(what: String, far: Float?) = Column(Modifier.background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(18.dp)).padding(horizontal = 28.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(what + (far?.let { " ${(it * 100).toInt()}%" } ?: ""), color = Color.White, style = MaterialTheme.typography.titleMedium)
    if (far != null) { Spacer(Modifier.height(12.dp)); androidx.compose.material3.LinearProgressIndicator(progress = { far }, modifier = Modifier.width(180.dp), color = Color.White, trackColor = Color.White.copy(alpha = 0.25f)) }
}

/** Saving into the phone's gallery: older phones ask for permission first. */
@Composable
private fun rememberKeep(onKeep: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) onKeep() else AppState.toast("Allow storage to save photos.") }
    return {
        val free = Build.VERSION.SDK_INT >= 29 || androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (free) onKeep() else ask.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
}

/** Just words on a colour. They stay words (a small, quick story); [onDecorate] turns them into a picture. */
@Composable
private fun WordsPage(words: String, onWords: (String) -> Unit, bg: String, onBg: (String) -> Unit, onLeave: () -> Unit, onDecorate: () -> Unit, bar: @Composable () -> Unit) = Column(Modifier.fillMaxSize().imePadding()) {
    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.sm).padding(top = Space.sm).clip(RoundedCornerShape(18.dp)).background(hexColor(bg)), contentAlignment = Alignment.Center) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        val short = words.length < 60
        val style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            fontSize = if (short) 30.sp else 22.sp, lineHeight = if (short) 38.sp else 30.sp, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)
        BasicTextField(words, { onWords(it.take(200)) }, textStyle = style, cursorBrush = SolidColor(Color.White),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = 64.dp).focusRequester(focus),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (words.isEmpty()) Text("Type something…", style = style.copy(color = Color.White.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth())
                    inner()
                }
            })
        RoundTool(PorchIcons.Back, "Back", Modifier.align(Alignment.TopStart).padding(Space.md), onClick = onLeave)
        Box(Modifier.align(Alignment.TopEnd).padding(Space.md)) { DarkPill(PorchIcons.Sparkles, "Fonts & stickers", onDecorate) }
        if (words.length > 150) Text("${200 - words.length}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.TopEnd).padding(top = 72.dp, end = Space.lg))
        Row(Modifier.align(Alignment.BottomCenter).horizontalScroll(rememberScrollState()).padding(Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            STORY_COLORS.forEach { c -> ColorDot(hexColor(c), c == bg) { onBg(c) } }
        }
    }
    bar()
}

/** The finished picture, at most 1080 wide, as a JPEG. */
internal fun storyJpeg(soft: Bitmap): ByteArray {
    val fit = if (soft.width > 1080) Bitmap.createScaledBitmap(soft, 1080, (soft.height * 1080f / soft.width).roundToInt(), true) else soft
    return java.io.ByteArrayOutputStream().also { fit.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

/** The first screen: three big ways to begin. */
@Composable
internal fun StoryStart(onClose: () -> Unit, onGallery: () -> Unit, onCamera: () -> Unit, onWords: () -> Unit, onPaste: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().padding(horizontal = Space.lg)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("New story", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            IconButton(onClick = onClose, modifier = Modifier.offset(x = 12.dp)) { Icon(PorchIcons.Close, "Close", tint = Color.White) }
        }
        Spacer(Modifier.height(Space.sm))
        StartCard(PorchIcons.Photos, "Photo or video", "Choose one from your phone, then add words, stickers and more", listOf(Color(0xFFFF9A44), Color(0xFFE1306C)), Modifier.weight(1.25f), onGallery)
        Spacer(Modifier.height(Space.md))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            StartCard(PorchIcons.Camera, "Camera", "Take one now", listOf(Color(0xFF2F80ED), Color(0xFF56CCF2)), Modifier.weight(1f).fillMaxHeight(), onCamera)
            StartCard(PorchIcons.Text, "Words", "Write on a colour", listOf(Color(0xFF7B5CD6), Color(0xFFB06AB3)), Modifier.weight(1f).fillMaxHeight(), onWords)
        }
        if (onPaste != null) Row(
            Modifier.padding(top = Space.md).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onPaste).padding(Space.lg),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PorchIcons.Paste, null, Modifier.size(20.dp), tint = Color.White)
            Spacer(Modifier.width(Space.sm))
            Text("Paste the photo you copied", color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
        Text("Stories disappear after 24 hours. You can keep one on your profile as a highlight.", color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(vertical = Space.lg))
    }
}

@Composable
private fun StartCard(icon: ImageVector, title: String, text: String, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(colors)).clickable(role = Role.Button, onClick = onClick).padding(Space.lg)) {
        Box(Modifier.size(52.dp).background(Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(26.dp), tint = Color.White) }
        Spacer(Modifier.weight(1f))
        Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Text(text, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun StoryStickers(meId: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    com.porch.app.ui.components.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        StickerPicker(meId, Modifier.height(500.dp), {}, onPick) { emoji ->
            // an emoji goes on as a picture too, so it looks the same on every phone
            scope.launch {
                val url = com.porch.app.ui.components.EmojiImages.code(context, emoji)?.let { com.porch.app.ui.components.EmojiImages.url(it) }
                if (url != null) onPick(url) else AppState.toast("That emoji can't go on a story yet.")
            }
        }
    }
}

/** Soft, blurred copies of the photo in the empty space around it, instead of black bars. */
@Composable
internal fun StoryBackdrop(photo: Any?) {
    if (photo != null && Build.VERSION.SDK_INT >= 31) AsyncImage(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(40.dp).alpha(0.55f))
}

@Composable
private fun CaptionBox(value: String, onChange: (String) -> Unit) {
    BasicTextField(value, { onChange(it.take(200)) }, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White), cursorBrush = SolidColor(Color.White), maxLines = 3,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.md).padding(top = Space.sm),
        decorationBox = { inner ->
            Box(Modifier.background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 11.dp)) {
                if (value.isEmpty()) Text("Add a caption…", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyLarge)
                inner()
            }
        })
}

/** Who sees it on the left, the Share button on the right. Both always stay on one line. */
@Composable
internal fun ShareBar(page: Boolean, audience: String, onAudience: (String) -> Unit, ready: Boolean, busy: Boolean, onShare: () -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.md)) {
        if (!page) Row(
            Modifier.weight(1f).height(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(onClickLabel = "Choose who sees it") { choosing = true }.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(audienceIcon(audience), null, Modifier.size(20.dp), tint = if (audience == "close_friends") CloseRing else Color.White)
            Spacer(Modifier.width(Space.sm))
            Text(audienceName(audience), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(PorchIcons.Down, null, Modifier.size(18.dp), tint = Color.White.copy(alpha = 0.7f))
        } else Spacer(Modifier.weight(1f))
        Row(
            Modifier.height(48.dp).clip(CircleShape).background(if (ready || busy) Color.White else Color.White.copy(alpha = 0.22f))
                .clickable(enabled = ready && !busy, role = Role.Button, onClick = onShare).padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (ready || busy) Color.Black else Color.White.copy(alpha = 0.6f)
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.Black)
            else {
                Text("Share", color = ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(Modifier.width(Space.sm))
                Icon(PorchIcons.Send, null, Modifier.size(18.dp), tint = ink)
            }
        }
    }
    if (choosing) AudienceSheet(audience, onDismiss = { choosing = false }, onPick = { choosing = false; onAudience(it) }, onEditList = { choosing = false; list = true })
    if (list) CloseFriendsSheet(onDismiss = { list = false; onAudience("close_friends") })
}

internal fun audienceName(a: String) = when (a) { "everyone" -> "Everyone"; "close_friends" -> "Close friends"; else -> "Friends" }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AudienceSheet(audience: String, onDismiss: () -> Unit, onPick: (String) -> Unit, onEditList: () -> Unit) {
    com.porch.app.ui.components.ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Who can see this story?", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = Space.xl).padding(bottom = Space.sm))
        listOf("friends" to "All your friends on Porch", "close_friends" to "Only people on your Close friends list", "everyone" to "Anyone who can open your profile").forEach { (k, note) ->
            Row(Modifier.fillMaxWidth().clickable { onPick(k) }.padding(start = Space.xl, end = Space.md).heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(audienceIcon(k), null, Modifier.size(24.dp), tint = if (k == "close_friends") CloseRing else MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(Space.lg))
                Column(Modifier.weight(1f)) {
                    Text(audienceName(k), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (k == audience) FontWeight.SemiBold else FontWeight.Normal))
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (k == "close_friends") TextButton(onClick = onEditList) { Text("Edit list") }
                Box(Modifier.size(24.dp)) { if (k == audience) Icon(PorchIcons.Check, "Chosen", tint = MaterialTheme.colorScheme.primary) }
            }
        }
        Spacer(Modifier.height(Space.xl))
    }
}
