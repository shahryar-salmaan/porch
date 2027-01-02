package com.porch.app.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.crossfade
import com.porch.app.ui.theme.Space
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.max

// ------------------------------------------------------------------ avatar

private val avatarColors = listOf(
    Color(0xFFD9692B), Color(0xFF7B5CD6), Color(0xFF2E9E5B), Color(0xFF2B7BD9),
    Color(0xFFC8412F), Color(0xFFB08A1E), Color(0xFF1E9AA8), Color(0xFF9C4A8B),
)

/** The colour someone's initials circle uses (also tints their profile when there's no cover). */
fun avatarColor(name: String): Color = avatarColors[(name.hashCode() and 0x7fffffff) % avatarColors.size]

/** A tap on a picture. The round shine isn't made by cutting the picture round: a hat or ears from the shop stick out. */
fun Modifier.pictureTap(size: Dp, label: String? = null, onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = androidx.compose.material3.ripple(bounded = false, radius = size / 2), onClickLabel = label, onClick = onClick)

private val picturesShown = HashSet<String>()

/** True inside a conversation: moving profile pictures show their first picture only, so nothing moves beside the words. */
val LocalStillPictures = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Someone's picture. [still]: only the first one of a moving picture; on a slow phone, small moving ones all over a list make scrolling stutter. */
@Composable
private fun facePicture(url: String, name: String, still: Boolean): coil3.request.ImageRequest {
    val context = androidx.compose.ui.platform.LocalContext.current
    // the same person's picture from before stays until their new one is here (never someone else's: a list uses its places again)
    val before = remember(name) { arrayOfNulls<String>(1) }
    return remember(url, still, before) { facePicture(context, url, still, before[0]).also { before[0] = faceKey(url, still) } }
}

/** Under which name a face is kept in memory: chat heads, notifications and conversations share the still one, so it is there at once. */
internal fun faceKey(url: String, still: Boolean) = if (still) "still:$url" else "face:$url"

/** [before]: the key of what stood in this place. No fading in: the initials' colour shone through it, like a yellow flash. */
internal fun facePicture(context: android.content.Context, url: String, still: Boolean, before: String? = null): coil3.request.ImageRequest =
    coil3.request.ImageRequest.Builder(context).data(url).memoryCacheKey(faceKey(url, still))
        .placeholderMemoryCacheKey(before ?: faceKey(url, still = true)).crossfade(false)
        .apply { if (still) decoderFactory(coil3.decode.BitmapFactoryDecoder.Factory()) }.build()

/** Profile picture, or coloured initials when there is none. */
@Composable
fun Avatar(url: String?, name: String, size: Dp = 44.dp, modifier: Modifier = Modifier, id: String? = null, frame: com.porch.app.data.ShopItem? = null) {
    // [id]: whose picture it is, to show the frame they wear from the coin shop. [frame]: this one instead (trying it on).
    val around = if (size < 24.dp) null else frame ?: wornBy(id)["frame"]
    if (around != null) {
        Box(modifier.size(size).then(frameModifier(around, size)), contentAlignment = Alignment.Center) { Avatar(url, name, size * 0.8f) }
        return
    }
    // Tiny pictures (seen markers) have room for one letter only.
    val initials = remember(name, size) { com.porch.app.data.initialsOf(name, if (size < 24.dp) 1 else 2) }
    // The letters wait under the picture only until it is there. One that showed before comes straight from memory.
    var shown by remember(url) { mutableStateOf(url != null && url in picturesShown) }
    val color = avatarColors[(name.hashCode() and 0x7fffffff) % avatarColors.size]
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        // Sized from the circle (not the phone's text size), with no extra line spacing or font
        // padding, so the letters sit exactly in the middle even in the smallest circles.
        if (!shown) { val fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * if (initials.length > 1) 0.38f else 0.46f).toSp() }
        Text(
            initials, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            style = androidx.compose.ui.text.TextStyle(
                fontSize = fontSize, lineHeight = fontSize,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            ),
        ) }
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = facePicture(url, name, still = LocalStillPictures.current || com.porch.app.data.SlowPhone.yes && size < 60.dp),
                onSuccess = { if (!shown) { shown = true; if (picturesShown.size > 2000) picturesShown.clear(); picturesShown += url } },
                onError = { shown = false },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The verified badge (blue: creators, public figures, businesses; news, organizations and government have their own; gold: official; green shield: proved it with an ID), or a small robot for bots. */
@Composable
fun NameBadges(verified: String?, isBot: Boolean = false, size: Dp = 17.dp, of: String? = null, onCompany: ((String) -> Unit)? = null) {
    if (verified != null) {
        Spacer(Modifier.width(4.dp))
        Icon(
            verifiedIcon(verified),
            contentDescription = verifiedWords(verified),
            tint = verifiedColor(verified),
            modifier = Modifier.size(size),
        )
    }
    companyOf(of)?.let { CompanyLogo(it, size, onCompany) }   // [of]: whose name it is, for the logo of where they work
    if (isBot) {
        Spacer(Modifier.width(4.dp))
        Icon(PorchIcons.Bot, contentDescription = "Bot", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size))
    }
}

fun verifiedLabel(kind: String) = when (kind) {
    "person" -> "Verified"
    "creator" -> "Creator"
    "business" -> "Business"
    "figure" -> "Public figure"
    "media" -> "News"
    "organization" -> "Organization"
    "government" -> "Government"
    "official" -> "Official"
    "identity" -> "ID"
    "staff" -> "Porch Staff"
    else -> ""
}

/** The whole words: "Verified creator", "ID verified", "Porch Staff". */
fun verifiedWords(kind: String) = when (kind) {
    "identity" -> "ID verified"
    "staff", "person" -> verifiedLabel(kind)
    else -> "Verified ${verifiedLabel(kind).lowercase()}".trim()
}

@Composable
fun NameLine(name: String, verified: String?, isBot: Boolean = false, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall, id: String? = null, of: String? = id) {
    val styled = nameStyle(style, wornBy(id))   // [id]: shows the font and colour they wear (in chats; names in the feed stay plain)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = styled, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        NameBadges(verified, isBot, of = of)
    }
}

// ------------------------------------------------------------------ states

@Composable
fun Loading(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) {
        LoadingIndicator(modifier = Modifier.semantics { contentDescription = "Loading" })
    }
}

@Composable
fun SmallLoading() {
    Box(Modifier.fillMaxWidth().padding(Space.lg), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(modifier = Modifier.size(28.dp))
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String = "", action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.xxl, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(72.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.height(Space.lg))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (text.isNotBlank()) {
            Spacer(Modifier.height(Space.xs))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(Space.lg))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit) {
    EmptyState(PorchIcons.CloudOff, "Couldn't load this", message, action = "Try again", onAction = onRetry)
}

/** A full-width button that shows a spinner and can't be pressed twice while busy. */
@Composable
fun BusyButton(text: String, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = modifier.height(52.dp)) {
        if (busy) ContainedLoadingIndicator(modifier = Modifier.size(28.dp)) else Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

// ------------------------------------------------------------------ inputs

/** Password box with an eye button. Showing or hiding never clears what was typed. */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    isNew: Boolean = false,
    supporting: String? = null,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        shape = RoundedCornerShape(14.dp),
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (visible) KeyboardType.Text else KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }, onGo = { onDone() }),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) PorchIcons.Hide else PorchIcons.Eye,
                    contentDescription = if (visible) "Hide password" else "Show password",
                )
            }
        },
        modifier = modifier.semantics { if (isNew) contentDescription = label },
    )
}

fun passwordProblem(p: String): String? = when {
    p.length < 8 -> "Use at least 8 characters."
    p.length > 72 -> "Use at most 72 characters."
    !p.any { it.isLetter() } || !p.any { it.isDigit() } -> "Mix letters and numbers."
    else -> null
}

val usernameRegex = Regex("^[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]$")
fun validUsername(u: String) = usernameRegex.matches(u) && !Regex("[._-]{2}").containsMatchIn(u) && !u.endsWith("bot")
/** Usernames to offer for a name ("Nadia Rahman": nadia.rahman, nadiarahman, nadia.rahman7...); none when it has too few Latin letters. The same in the website's welcome.js, same examples in both tests. */
fun usernamesFrom(name: String, number: Int = (10..99).random()): List<String> {
    val words = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).lowercase().replace(Regex("\\p{M}"), "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.take(3)
    val whole = words.joinToString(".").take(17).trimEnd('.')
    return listOf(whole, words.joinToString("").take(17), whole + number, (words.firstOrNull() ?: "").take(15) + number).filter { validUsername(it) && it.any { c -> c in 'a'..'z' } }.distinct()
}
fun cleanUsername(v: String) = v.lowercase().filter { !it.isWhitespace() }.take(20)

// ------------------------------------------------------------------ dialogs

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    PorchDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            DialogConfirm(onClick = { onConfirm(); onDismiss() }, danger = danger) { Text(confirm) }
        },
        dismissButton = { DialogCancel(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(PorchIcons.Back, contentDescription = "Back") }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = Space.lg, end = Space.lg, top = Space.xl, bottom = Space.sm),
    )
}

@Composable
fun PillButton(text: String, onClick: () -> Unit, primary: Boolean, enabled: Boolean = true, modifier: Modifier = Modifier) {
    if (primary) {
        Button(onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = ButtonDefaults.ContentPadding) { Text(text) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text(text) }
    }
}

/**
 * Instagram-style button for profiles: soft corners, equal widths in a row.
 * [primary] is filled black (or white in dark mode); others are light grey.
 */
@Composable
fun ProfileButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, icon: ImageVector? = null, waiting: Boolean = false) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = pressedScale(src, 0.96f)
    Button(
        onClick = onClick, enabled = enabled, interactionSource = src,
        modifier = modifier.height(38.dp).graphicsLayer { scaleX = press; scaleY = press },
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        if (waiting) androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = androidx.compose.material3.LocalContentColor.current, strokeWidth = 2.dp)
        else ButtonWords(text)
    }
}

/** One line that always fits: long words get a little smaller instead of losing their end ("Switch to this"). */
@Composable
private fun ButtonWords(text: String) {
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    Text(text, style = style, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        autoSize = if (text.length < 14) null   // short ones always fit: nothing to measure
        else androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = style.fontSize * 0.7f, maxFontSize = style.fontSize, stepSize = 0.5.sp))
}

@Composable
fun ClickableRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) { content() }
}

// ------------------------------------------------------------------ time

fun timeAgo(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val then = com.porch.app.data.parseInstant(iso) ?: return ""
    val d = Duration.between(then, Instant.now())
    return when {
        d.seconds < 60 -> "now"
        d.toMinutes() < 60 -> "${d.toMinutes()}m"
        d.toHours() < 24 -> "${d.toHours()}h"
        d.toDays() < 7 -> "${d.toDays()}d"
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(then)
    }
}

fun dateText(iso: String?): String {
    val then = com.porch.app.data.parseInstant(iso) ?: return ""
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withZone(ZoneId.systemDefault()).format(then)
}

fun clockText(iso: String?): String {
    val then = com.porch.app.data.parseInstant(iso) ?: return ""
    return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(then)
}

/** Postgres sends "2026-01-02 10:11:12.123+00"; java.time wants ISO-8601. */
// ------------------------------------------------------------------ photos

/**
 * Reads a picked photo and shrinks it (longest side [maxSize] px, JPEG) so
 * uploads are quick on slow connections. GIFs are kept as they are so they
 * keep moving. Returns the bytes and whether it is a GIF.
 */
fun readPhoto(context: Context, uri: Uri, maxSize: Int = 1600): Pair<ByteArray, Boolean> {
    val resolver = context.contentResolver
    val type = typeOf(context, uri)
    if (type == "image/gif") {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't read that photo.")
        if (bytes.size > 5 * 1024 * 1024) error("That GIF is too big (over 5 MB).")
        return bytes to true
    }
    val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val longest = max(info.size.width, info.size.height)
            if (longest > maxSize) {
                val scale = maxSize.toFloat() / longest
                decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (max(opts.outWidth, opts.outHeight) / sample > maxSize * 2) sample *= 2
        val raw = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Couldn't read that photo.")
        val longest = max(raw.width, raw.height)
        if (longest > maxSize) {
            val scale = maxSize.toFloat() / longest
            Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
        } else raw
    }
    // JPEG has no see-through parts: put a see-through picture (a sticker, a logo) on white,
    // or its clear parts come out black.
    val flat = if (bitmap.hasAlpha()) Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
        android.graphics.Canvas(it).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
    } else bitmap
    val out = ByteArrayOutputStream()
    flat.compress(Bitmap.CompressFormat.JPEG, 82, out)
    return out.toByteArray() to false
}

/** A picture's type: from the phone, or for our own copies from the file's first bytes. */
fun typeOf(context: Context, uri: Uri): String {
    context.contentResolver.getType(uri)?.let { return it }
    val head = runCatching { context.contentResolver.openInputStream(uri)?.use { s -> ByteArray(12).also { s.read(it) } } }.getOrNull()
        ?: return ""
    fun at(i: Int, t: String) = t.indices.all { head[i + it] == t[it].code.toByte() }
    return when {
        at(0, "GIF8") -> "image/gif"
        at(0, "RIFF") && at(8, "WEBP") -> "image/webp"
        at(1, "PNG") -> "image/png"
        else -> "image/jpeg"
    }
}

/**
 * A photo for a chat message: the bytes and the file type (gif, webp, png or jpg).
 * GIFs, and small WebP or PNG pictures (keyboard stickers), stay as they are, so they keep
 * moving and keep their see-through parts; everything else is shrunk to a JPEG.
 */
fun readChatPhoto(context: Context, uri: Uri): Pair<ByteArray, String> {
    val type = typeOf(context, uri)
    if (type == "image/webp" || type == "image/png") {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't read that photo.")
        if (bytes.size <= 1024 * 1024) return bytes to (if (type == "image/webp") "webp" else "png")
    }
    val (bytes, gif) = readPhoto(context, uri)
    return bytes to (if (gif) "gif" else "jpg")
}

/** A photo for a comment: a GIF or a moving sticker stays as it is; everything else is shrunk to a JPEG (which also drops where it was taken). */
fun readCommentPhoto(context: Context, uri: Uri): Pair<ByteArray, String> {
    if (typeOf(context, uri) == "image/webp") {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Couldn't read that photo.")
        if (bytes.size <= 1024 * 1024 && isMovingWebp(bytes)) return bytes to "webp"
    }
    val (bytes, gif) = readPhoto(context, uri, 1400)
    return bytes to (if (gif) "gif" else "jpg")
}

/** Does this WebP picture move? Its header says so (the "VP8X" part, second bit). */
internal fun isMovingWebp(b: ByteArray): Boolean =
    b.size > 20 && String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(b, 8, 8, Charsets.ISO_8859_1) == "WEBPVP8X" && (b[20].toInt() and 2) != 0

/**
 * A picture the keyboard gave us (a GIF or sticker). The keyboard only lends it for a
 * moment, so it is copied into the app's own cache straight away.
 */
fun keepKeyboardImage(context: Context, uri: Uri): Uri {
    // Photos are made smaller before sending, so a big one is fine; GIFs go out as they are.
    val gif = runCatching { context.contentResolver.getType(uri) }.getOrNull() == "image/gif"
    val most = if (gif) 5 else 30
    val bytes = context.contentResolver.openInputStream(uri)?.use { s ->
        val buf = ByteArrayOutputStream(); val chunk = ByteArray(64 * 1024); var total = 0
        while (true) {
            val n = s.read(chunk); if (n < 0) break
            total += n; if (total > most * 1024 * 1024) error("That ${if (gif) "GIF" else "photo"} is too big (over $most MB).")
            buf.write(chunk, 0, n)
        }
        buf.toByteArray()
    } ?: error("Couldn't read that photo.")
    val dir = java.io.File(context.cacheDir, "keyboard").apply { mkdirs() }
    // Old copies from earlier messages are no longer needed.
    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
    val f = java.io.File(dir, "${System.nanoTime()}")
    f.writeBytes(bytes)
    return Uri.fromFile(f)
}

/** A small green dot on someone's picture when they're active right now (amber when away, red for do-not-disturb). */
@Composable
fun ActiveDot(state: String?, size: Dp = 14.dp, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedVisibility(
        state != null,
        enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut(),
        modifier = modifier,
    ) {
        val color = when (state) { "away" -> Color(0xFFF5A623); "dnd" -> Color(0xFFFF453A); else -> Color(0xFF31C653) }
        Box(
            Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.background)
                .padding(size / 7).clip(CircleShape).background(color),
        )
    }
}
