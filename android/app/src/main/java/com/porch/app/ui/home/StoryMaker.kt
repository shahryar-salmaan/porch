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
import com.porch.app.data.BackSend
import com.porch.app.data.BackSends
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.Sending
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class Step { Start, Picture, Words }
private enum class Under { Share, Ground, Draw, Trim }

/** Make a story: a photo or a video with words, stickers and drawings on it, or words on a colour. */
@Composable
internal fun StoryMaker(onClose: () -> Unit) {
    com.porch.app.ui.components.HideChatHeads()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        com.porch.app.ui.components.MessagesHere()
        StoryMakerPage(onClose)
    }
}

@Composable
internal fun StoryMakerPage(onClose: () -> Unit, startPhoto: Uri? = null, startText: Boolean = false, startPieces: List<StoryPiece> = emptyList(), start: StoryDraft? = null, startWriting: StoryPiece? = null, startWith: Uri? = null) {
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
    LaunchedEffect(startWith) { use(startWith) }   // shared from another app
    val busy = making.busy
    fun leave() {
        if (busy) return
        if (start != null && step == Step.Picture && d.onlyPost) onClose()
        else if (step == Step.Picture && d.started || step == Step.Words && words.isNotBlank()) leaving = true else if (step != Step.Start) step = Step.Start else onClose()
    }
    fun wroteAll() { writing?.let { p -> p.text = p.text.trim(); if (p.text.isEmpty()) d.pieces.remove(p) }; writing = null }
    BackHandler { if (writing != null) wroteAll() else leave() }

    // The page closes at once; making a video small and sending go on, and your circle on Home shows how far it is.
    fun share() {
        making.busy = true
        scope.launch {
            attempt { if (step == Step.Words) words.let { w -> val song = d.song; making.back(me.id) { Repo.postStory(me.id, null, w, bg, audience, song = song) } } else making.story(context, d, me.id, audience) }
                .onSuccess { BackSends.start(it); onClose() }.onFailure { AppState.toast(Errors.message(it)) }
            making.busy = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when (step) {
                Step.Start -> StoryStart(onClose, ::gallery, ::takePhoto, onWords = { step = Step.Words },
                    onPaste = if (remember { ClipPhotos.available(context) }) ({ ClipPhotos.take(context).firstOrNull()?.let(::use) ?: AppState.toast("There's no photo to paste.") }) else null)
                Step.Picture -> PicturePage(d, me.id, me.active.isPage, making, writing, { writing = it }, audience, { audience = it }, ::gallery, ::leave, ::share)
                Step.Words -> WordsPage(d, words, { words = it }, bg, { bg = it }, ::leave, onDecorate = {
                    // the same words, now on a picture of their own: any font, stickers, drawing
                    val song = d.song; d.clear(); d.song = song; d.ground = Ground.Paint(listOf(hexColor(bg), hexColor(bg)))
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
        onConfirm = { leaving = false; if (start != null || startWith != null) onClose() else { d.clear(); words = ""; d.song = null; step = Step.Start } }, onDismiss = { leaving = false })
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
    val post = d.postPhoto.takeIf { d.media == null }
    LaunchedEffect(post) {
        val small = post?.let { withContext(Dispatchers.IO) { com.porch.app.notify.Notifier.loadBitmap(context, it, 60) } } ?: return@LaunchedEffect
        attempt { d.own = withContext(Dispatchers.Default) { photoColors(small.copy(Bitmap.Config.ARGB_8888, false)) } }
    }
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

/** Turning what is on the screen into what is posted. */
internal class Making {
    var whole: GraphicsLayer? = null
    var over: GraphicsLayer? = null
    var busy by mutableStateOf(false)

    suspend fun picture(layer: GraphicsLayer? = whole): Bitmap { withFrameNanos { }; withFrameNanos { }; return layer!!.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false) }

    fun back(me: String, forget: () -> Unit = {}, work: suspend ((Float) -> Unit) -> Unit) =
        BackSend(BackSend.STORY, me, done = { StoryTray.load(me, evenIfFresh = true) }, forget = forget, work = work)

    /** Takes from the screen what is needed; the rest is done after it has closed. What was made or sent already isn't done again after "Try again". */
    suspend fun story(context: android.content.Context, d: StoryDraft, me: String, audience: String): BackSend {
        val caption = withMentions(d.caption, d.pieces); val color = d.paint.first().hex()
        val post = d.postId; val uri = d.media; val song = d.song; val v = d.film; val cut = d.cut; val app = context.applicationContext
        if (d.isFilm && uri != null && v != null && cut != null) {
            val things = if (d.pieces.isEmpty() && d.inks.isEmpty()) null else picture(over)
            val zoom = d.zoom; val turn = d.turn; val at = d.at; val paint = d.paint
            var small: com.porch.app.data.ReadyVideo? = null; var sent: Pair<com.porch.app.data.VideoRef, String>? = null
            return back(me, { small?.forget() }) { progress ->
                val ready = small ?: storyFilm(app, uri, v, cut, zoom, turn, at, paint, things) { progress(it * Sending.SMALL) }.also { small = it }
                val (ref, cover) = sent ?: Videos.upload(me, null, ready, { progress(Sending.SMALL + it * (0.99f - Sending.SMALL)) }, story = true).also { sent = it }
                Repo.postStory(me, cover, caption, color, audience, ref, post)
            }
        }
        // a GIF goes up as it is, so it keeps moving; everything else is what you see
        val (bytes, gif) = if (d.moving && uri != null) withContext(Dispatchers.IO) { readPhoto(context, uri, 1600) } else { val shown = picture(); withContext(Dispatchers.Default) { storyJpeg(shown) } to false }
        var address: String? = null
        return back(me) { progress ->
            progress(0.2f)
            val a = address ?: Repo.uploadPhoto(me, bytes, gif).also { address = it }
            progress(0.8f); Repo.postStory(me, a, caption, color, audience, postId = post, song = song)
        }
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
    val busy = making.busy
    making.whole = rememberGraphicsLayer(); making.over = rememberGraphicsLayer()
    fun new(p: StoryPiece) { chosen = p }
    val save = rememberKeep { scope.launch {
        chosen = null
        val shown = making.picture()
        val ok = withContext(Dispatchers.IO) { runCatching { com.porch.app.ui.components.keepInGallery(context, storyJpeg(shown)) } }
        AppState.toast(if (ok.isSuccess) "Saved to your photos" else "Couldn't save it. Please try again.")
    } }
    BackHandler(under != Under.Share || taking != null) { if (taking != null) taking = null else under = Under.Share }
    // a post stands chosen from the start, so its looks are in sight
    LaunchedEffect(d.media) { chosen = if (d.media == null) d.pieces.singleOrNull()?.takeIf { it.post != null } else null; under = Under.Share }
    var music by remember { mutableStateOf(false) }
    val tools = if (d.moving) listOf(StoryTool(PorchIcons.Photo, "Another photo") { onGallery() }, StoryTool(PorchIcons.Music, "Song") { music = true }) else listOfNotNull(
        StoryTool(PorchIcons.Text, "Text") { chosen = null; onWrite(d.add { StoryPiece(it) }) },
        StoryTool(PorchIcons.Smile, "Stickers") { chosen = null; stickers = true },
        if (!d.isFilm) StoryTool(PorchIcons.Music, "Song") { chosen = null; music = true } else null,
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
                        d.song?.let { s -> com.porch.app.ui.components.SongSign(s, { music = true }, Modifier.align(Alignment.TopStart).padding(start = Space.md, top = 72.dp), sound = false) }
                        chosen?.let { c -> Row(Modifier.align(Alignment.BottomCenter).padding(bottom = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                            c.post?.let { post ->
                                DarkPill(PorchIcons.Palette, "Look: ${lookOf(c).label}") { nextLook(c) }
                                if (post.photoUrls.size > 1 && lookOf(c) != PostLook.Words) DarkPill(PorchIcons.Photo, "${c.photo % post.photoUrls.size + 1} of ${post.photoUrls.size}") { c.photo = (c.photo + 1) % post.photoUrls.size }
                            }
                            DarkPill(PorchIcons.Trash, "Delete") { d.pieces.remove(c); chosen = null }
                        } }
                    }
                    if (under == Under.Draw) SizeSlider(penWidth, { penWidth = it }, Modifier.align(Alignment.CenterStart).padding(start = 4.dp), from = 0.4f, to = 4f)
                }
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
            ShareBar(page, audience, onAudience, ready = d.started && (!d.isFilm || d.cut != null), busy) { chosen = null; onShare() }
        }
    }
    if (music) StorySongSheet(d) { music = false }
    asking?.let { kind -> AskSign(kind, meId, { asking = null }) { text -> asking = null; new(d.add { StoryPiece(it, text, pill = kind) }) } }
    if (stickers) StoryStickers(meId, onDismiss = { stickers = false }) { s -> stickers = false; new(d.add { StoryPiece(it, sticker = s) }) }
}

/** Chooses the story's song, or shows the chosen one with another and none. */
@Composable
private fun StorySongSheet(d: StoryDraft, onDone: () -> Unit) {
    var other by remember { mutableStateOf(d.song == null) }
    val s = d.song
    if (other || s == null) com.porch.app.ui.components.SongPicker(onPick = { d.song = it }, onDismiss = onDone)
    else com.porch.app.ui.components.PorchSheet("Song", onDismiss = onDone) { close ->
        com.porch.app.ui.components.SongCard(s, "maker/${s.id}", Modifier.padding(horizontal = Space.lg)) { close { d.song = null } }
        androidx.compose.material3.TextButton({ other = true }, Modifier.fillMaxWidth().padding(Space.md)) { Text("Choose another song") }
    }
}

/** The room the caption and the share bar take under the picture. */
private val BARS = 126.dp

/** Saving into the phone's gallery: older phones ask for permission first. */
@Composable
internal fun rememberKeep(onKeep: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) onKeep() else AppState.toast("Allow storage to save photos.") }
    return {
        val free = Build.VERSION.SDK_INT >= 29 || androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (free) onKeep() else ask.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
}

/** Just words on a colour. They stay words (a small, quick story); [onDecorate] turns them into a picture. */
@Composable
private fun WordsPage(d: StoryDraft, words: String, onWords: (String) -> Unit, bg: String, onBg: (String) -> Unit, onLeave: () -> Unit, onDecorate: () -> Unit, bar: @Composable () -> Unit) = Column(Modifier.fillMaxSize().imePadding()) {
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
        var music by remember { mutableStateOf(false) }
        Column(Modifier.align(Alignment.TopEnd).padding(Space.md), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkPill(PorchIcons.Sparkles, "Fonts & stickers", onDecorate)
            d.song?.let { s -> com.porch.app.ui.components.SongSign(s, { music = true }, sound = false) } ?: DarkPill(PorchIcons.Music, "Song") { music = true }
        }
        if (music) StorySongSheet(d) { music = false }
        if (words.length > 150) Text("${200 - words.length}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.TopEnd).padding(top = 124.dp, end = Space.lg))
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
