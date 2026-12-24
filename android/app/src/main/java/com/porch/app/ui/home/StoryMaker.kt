package com.porch.app.ui.home

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.chats.ClipPhotos
import com.porch.app.ui.chats.StickerPicker
import com.porch.app.ui.chats.Stickers
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.typeOf
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Something put on top of a story photo: words, or a sticker. Where it sits is a share of the picture's size. */
internal class StoryPiece(val id: Int, text: String = "", val sticker: String? = null, color: Color = Color.White, label: Boolean = false) {
    var text by mutableStateOf(text)
    var color by mutableStateOf(color)
    /** Words on a solid label instead of straight on the photo. */
    var label by mutableStateOf(label)
    var x by mutableFloatStateOf(0.5f)
    var y by mutableFloatStateOf(0.4f)
    var scale by mutableFloatStateOf(1f)
    var turn by mutableFloatStateOf(0f)
}

/** How far a finger moved, seen from the picture instead of from the turned and resized piece under it. */
internal fun pieceMove(pan: Offset, scale: Float, turn: Float): Offset {
    val a = Math.toRadians(turn.toDouble())
    return Offset((pan.x * cos(a) - pan.y * sin(a)).toFloat() * scale, (pan.x * sin(a) + pan.y * cos(a)).toFloat() * scale)
}

private val PIECE_COLORS = listOf(Color.White, Color.Black, Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFD60A), Color(0xFF34C759), Color(0xFF0A84FF), Color(0xFFBF5AF2), Color(0xFFFF6FAE))

private enum class Step { Start, Photo, Words }

/** Make a story: pick or take a photo and put words and stickers on it, or write on a colour. */
@Composable
internal fun StoryMaker(onClose: () -> Unit, onPosted: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        StoryMakerPage(onClose, onPosted)
    }
}

@Composable
internal fun StoryMakerPage(onClose: () -> Unit, onPosted: () -> Unit, startPhoto: Uri? = null, startText: Boolean = false, startPieces: List<StoryPiece> = emptyList()) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(if (startPhoto != null) Step.Photo else if (startText) Step.Words else Step.Start) }
    var photo by remember { mutableStateOf(startPhoto) }
    var caption by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    var bg by remember { mutableStateOf(STORY_COLORS[0]) }
    var audience by remember { mutableStateOf(if (me.active.isPage) "everyone" else "friends") }
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    // what is on the photo, and how the photo itself is moved
    val pieces = remember { mutableStateListOf<StoryPiece>().apply { addAll(startPieces) } }
    var chosen by remember { mutableStateOf<StoryPiece?>(null) }
    var writing by remember { mutableStateOf<StoryPiece?>(null) }
    var stickers by remember { mutableStateOf(false) }
    var photoScale by remember { mutableFloatStateOf(1f) }
    var photoAt by remember { mutableStateOf(Offset.Zero) }
    val picture = rememberGraphicsLayer()
    val moving = remember(photo) { photo?.let { typeOf(context, it) == "image/gif" } == true }

    fun use(uri: Uri?) {
        if (uri == null) return
        photo = uri; photoScale = 1f; photoAt = Offset.Zero; step = Step.Photo
        if (typeOf(context, uri) == "image/gif") pieces.clear()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { use(it) }
    fun gallery() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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
    val started = photo != null && step == Step.Photo || words.isNotBlank()
    fun leave() { if (busy) return; if (started) leaving = true else if (step != Step.Start) step = Step.Start else onClose() }
    BackHandler { if (writing != null) writing = null else leave() }

    fun share() {
        busy = true; chosen = null
        scope.launch {
            attempt {
                val url = if (step == Step.Photo) photo?.let { u ->
                    val changed = pieces.isNotEmpty() || photoScale != 1f || photoAt != Offset.Zero
                    val (bytes, gif) = if (changed) {
                        withFrameNanos { }; withFrameNanos { }   // the outline around the chosen piece is gone
                        val shown = picture.toImageBitmap().asAndroidBitmap()
                        withContext(Dispatchers.Default) { storyJpeg(shown) } to false
                    } else withContext(Dispatchers.IO) { readPhoto(context, u, 1600) }
                    Repo.uploadPhoto(me.id, bytes, gif)
                } else null
                Repo.postStory(me.id, url, if (step == Step.Photo) caption else words, bg, audience)
            }.onSuccess { AppState.toast("Added to your story"); onPosted(); onClose() }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        when (step) {
            Step.Start -> StoryStart(onClose, ::gallery, ::takePhoto, onWords = { step = Step.Words },
                onPaste = if (remember { ClipPhotos.available(context) }) ({ ClipPhotos.take(context).firstOrNull()?.let(::use) ?: AppState.toast("There's no photo to paste.") }) else null)

            Step.Photo -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.sm).padding(top = Space.sm), contentAlignment = Alignment.Center) {
                    Box(Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(18.dp))) {
                        PhotoCanvas(photo, pieces, chosen, { chosen = it }, { writing = it }, photoScale, photoAt,
                            onPhotoMove = { pan, zoom -> photoScale = (photoScale * zoom).coerceIn(1f, 5f); photoAt = if (photoScale == 1f) Offset.Zero else photoAt + pan },
                            modifier = Modifier.drawWithContent { picture.record { this@drawWithContent.drawContent() }; drawLayer(picture) }, locked = moving || busy)
                    }
                    Tool(PorchIcons.Close, "Close", Modifier.align(Alignment.TopStart).padding(Space.md)) { leave() }
                    // the tools, in one column on the right
                    Column(Modifier.align(Alignment.TopEnd).padding(Space.md), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!moving) {
                            Tool(PorchIcons.Text, "Add words") { StoryPiece(pieces.size + 1).let { pieces += it; writing = it } }
                            Tool(PorchIcons.Smile, "Add a sticker") { chosen = null; stickers = true }
                        }
                        Tool(PorchIcons.Photo, "Choose another photo") { gallery() }
                    }
                    chosen?.let { c ->
                        Row(Modifier.align(Alignment.BottomCenter).padding(Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                            if (c.sticker == null) DarkPill(PorchIcons.Edit, "Edit") { writing = c }
                            DarkPill(PorchIcons.Trash, "Delete") { pieces.remove(c); chosen = null }
                        }
                    }
                }
                CaptionBox(caption) { caption = it }
                ShareBar(me.active.isPage, audience, { audience = it }, ready = photo != null, busy, ::share)
            }

            Step.Words -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.sm).padding(top = Space.sm).clip(RoundedCornerShape(18.dp)).background(hexColor(bg)), contentAlignment = Alignment.Center) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    val short = words.length < 60
                    val style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        fontSize = if (short) 30.sp else 22.sp, lineHeight = if (short) 38.sp else 30.sp, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)
                    BasicTextField(words, { words = it.take(200) }, textStyle = style, cursorBrush = SolidColor(Color.White),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = 64.dp).focusRequester(focus),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (words.isEmpty()) Text("Type something…", style = style.copy(color = Color.White.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth())
                                inner()
                            }
                        })
                    Tool(PorchIcons.Close, "Close", Modifier.align(Alignment.TopStart).padding(Space.md)) { leave() }
                    if (words.length > 150) Text("${200 - words.length}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.align(Alignment.TopEnd).padding(Space.lg))
                    Row(Modifier.align(Alignment.BottomCenter).horizontalScroll(rememberScrollState()).padding(Space.md), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        STORY_COLORS.forEach { c -> ColorDot(hexColor(c), c == bg) { bg = c } }
                    }
                }
                ShareBar(me.active.isPage, audience, { audience = it }, ready = words.isNotBlank(), busy, ::share)
            }
        }
        writing?.let { p ->
            WordsEditor(p) {
                p.text = p.text.trim()
                if (p.text.isEmpty()) { pieces.remove(p); if (chosen == p) chosen = null } else chosen = p
                writing = null
            }
        }
    }
    if (stickers) StoryStickers(me.id, onDismiss = { stickers = false }) { s ->
        stickers = false
        StoryPiece(pieces.size + 1, sticker = s).let { pieces += it; chosen = it }
    }
    if (leaving) com.porch.app.ui.components.ConfirmDialog("Leave this story?", "What you made here isn't kept.", "Leave", danger = true,
        onConfirm = { leaving = false; photo = null; words = ""; caption = ""; pieces.clear(); chosen = null; step = Step.Start }, onDismiss = { leaving = false })
}

/** The finished picture, at most 1080 wide, as a JPEG. */
private fun storyJpeg(shown: Bitmap): ByteArray {
    // pictures that live in graphics memory can't be written straight to a file
    val soft = shown.copy(Bitmap.Config.ARGB_8888, false)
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
        StartCard(PorchIcons.Photos, "Photo", "Choose one from your phone, then add words and stickers", listOf(Color(0xFFFF9A44), Color(0xFFE1306C)), Modifier.weight(1.25f), onGallery)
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

/** The photo with everything on top of it. This exact picture is what gets posted. */
@Composable
private fun PhotoCanvas(
    photo: Uri?, pieces: List<StoryPiece>, chosen: StoryPiece?, onChoose: (StoryPiece?) -> Unit, onWrite: (StoryPiece) -> Unit,
    scale: Float, at: Offset, onPhotoMove: (Offset, Float) -> Unit, modifier: Modifier, locked: Boolean,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier.fillMaxSize().background(Color(0xFF111111)).onSizeChanged { size = it }
        .pointerInput(locked) { if (!locked) detectTransformGestures { _, pan, zoom, _ -> onPhotoMove(pan, zoom) } }
        .pointerInput(Unit) { detectTapGestures { onChoose(null) } }) {
        StoryBackdrop(photo)
        AsyncImage(photo, "Your photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = at.x; translationY = at.y })
        pieces.forEach { p ->
            key(p) {
                var own by remember { mutableStateOf(IntSize.Zero) }
                Box(
                    Modifier.offset { IntOffset((p.x * size.width - own.width / 2f).roundToInt(), (p.y * size.height - own.height / 2f).roundToInt()) }
                        .onSizeChanged { own = it }
                        .graphicsLayer { scaleX = p.scale; scaleY = p.scale; rotationZ = p.turn }
                        .pointerInput(locked) {
                            if (!locked) detectTransformGestures { _, pan, zoom, turn ->
                                val move = pieceMove(pan, p.scale, p.turn)
                                if (size.width > 0) {
                                    p.x = (p.x + move.x / size.width).coerceIn(0f, 1f)
                                    p.y = (p.y + move.y / size.height).coerceIn(0f, 1f)
                                }
                                p.scale = (p.scale * zoom).coerceIn(0.4f, 6f)
                                p.turn += turn
                                onChoose(p)
                            }
                        }
                        .pointerInput(locked) { if (!locked) detectTapGestures { if (chosen == p && p.sticker == null) onWrite(p) else onChoose(p) } }
                        .then(if (chosen == p) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(10.dp)) else Modifier)
                        .padding(10.dp),
                ) {
                    if (p.sticker != null) AsyncImage(Stickers.picture(p.sticker), "Sticker", contentScale = ContentScale.Fit, modifier = Modifier.size(130.dp))
                    else if (p.text.isNotBlank()) PieceWords(p)
                }
            }
        }
    }
}

@Composable
private fun PieceWords(p: StoryPiece) {
    Text(p.text, style = pieceStyle(p), textAlign = TextAlign.Center, modifier = pieceLabel(p))
}

private fun pieceLabel(p: StoryPiece) = Modifier.widthIn(max = 300.dp)
    .then(if (p.label) Modifier.background(p.color, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp) else Modifier)

@Composable
private fun pieceStyle(p: StoryPiece): TextStyle {
    val ink = if (!p.label) p.color else if (p.color.luminance() > 0.45f) Color.Black else Color.White
    return MaterialTheme.typography.headlineSmall.copy(color = ink, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 35.sp, textAlign = TextAlign.Center,
        // straight on a photo, a soft shadow keeps the words readable
        shadow = if (p.label) null else androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 8f))
}

/** Writing on the photo: type in the middle, pick a colour, and with or without a label behind the words. */
@Composable
private fun WordsEditor(p: StoryPiece, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(p) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(interactionSource = null, indication = null, onClick = onDone)) {
        Row(Modifier.fillMaxWidth().padding(Space.sm), verticalAlignment = Alignment.CenterVertically) {
            DarkPill(PorchIcons.Text, if (p.label) "Label on" else "Label off") { p.label = !p.label }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDone) { Text("Done", color = Color.White, style = MaterialTheme.typography.titleMedium) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(Space.lg), contentAlignment = Alignment.Center) {
            BasicTextField(p.text, { p.text = it.take(200) }, textStyle = pieceStyle(p), cursorBrush = SolidColor(if (p.label) pieceStyle(p).color else Color.White),
                modifier = pieceLabel(p).widthIn(min = 40.dp).width(IntrinsicSize.Min).focusRequester(focus))
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(Space.md), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            PIECE_COLORS.forEach { c -> ColorDot(c, c == p.color) { p.color = c } }
        }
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

@Composable
private fun Tool(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(23.dp), tint = Color.White)
    }
}

@Composable
private fun DarkPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ColorDot(color: Color, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClickLabel = "Colour", onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (on) 34.dp else 28.dp).clip(CircleShape).background(color).border(if (on) 3.dp else 1.5.dp, Color.White, CircleShape))
    }
}
