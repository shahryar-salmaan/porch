package com.porch.app.ui.profile

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.porch.app.BuildConfig
import com.porch.app.R
import com.porch.app.data.AppState
import com.porch.app.data.Profile
import com.porch.app.data.attempt
import com.porch.app.ui.PendingLink
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.QuickPlace
import com.porch.app.ui.porchWebLink
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil

/** The colours of the card; the website has the same (src/lib/qrCard.js), which also draws the same card. */
internal val QR_COLORS = listOf(0xFFFFB347 to 0xFFE0533D, 0xFFF857A6 to 0xFF7B4DFF, 0xFF36D1DC to 0xFF3A66DB, 0xFF1FA35B to 0xFF0E7063, 0xFF654EA3 to 0xFF1A1440, 0xFF3A3A3C to 0xFF0B0B0C)
private const val W = 1080
private const val H = 1500

/** What the code says: an address any phone's camera can open. */
internal fun qrLink(username: String) = "https://porch.bd/@$username"

/** A square of the code itself: not of the three big corners, nor in the middle, which stays free for the logo. */
internal fun isDot(n: Int, r: Int, c: Int): Boolean {
    val corner = (r < 8 && c < 8) || (r < 8 && c >= n - 8) || (r >= n - 8 && c < 8)
    val half = ceil(n * 0.115).toInt(); val mid = (n - 1) / 2.0
    return !corner && !(abs(r - mid) <= half && abs(c - mid) <= half)
}

/** The middle of the three corners: the card's colour, dark enough for every scanner (the plain purple couldn't be read). */
internal fun eyeColor(c: Long): Int = listOf(16, 8, 0).fold(0xFF) { a, by -> (a shl 8) or ((c shr by and 0xFF) * 0.5).toInt() }

/** Draws the whole card. [face] is their picture, or null for their first letter. */
internal fun drawQrCard(c: Context, name: String, username: String, face: Bitmap?, colors: Pair<Long, Long>): Bitmap {
    val code = Encoder.encode(qrLink(username), ErrorCorrectionLevel.H).matrix; val n = code.width
    val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val g = Canvas(out)
    fun font(id: Int) = runCatching { ResourcesCompat.getFont(c, id) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    val bold = font(R.font.tiktok_bold); val medium = font(R.font.tiktok_medium)
    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.color = color }
    val white = 0xFFFFFFFF.toInt(); val ink = 0xFF141414.toInt(); val soft = 0xFF6B6B6B.toInt()
    val back = fill(white).apply { shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), colors.first.toInt(), colors.second.toInt(), Shader.TileMode.CLAMP) }
    g.drawRect(0f, 0f, W.toFloat(), H.toFloat(), back)
    g.drawCircle(60f, 180f, 260f, fill(0x1AFFFFFF)); g.drawCircle(1040f, 1330f, 340f, fill(0x1AFFFFFF))
    g.drawRoundRect(RectF(120f, 230f, 960f, 1270f), 72f, 72f, fill(white).apply { setShadowLayer(48f, 0f, 20f, 0x38000000) })
    // the face, over the card's upper edge
    g.drawCircle(540f, 230f, 122f, fill(white))
    fun inside(p: Path, draw: () -> Unit) { g.save(); g.clipPath(p); draw(); g.restore() }
    fun words(t: String, y: Float, size: Float, face: Typeface, color: Int, most: Float) {
        val p = fill(color).apply { typeface = face; textSize = size; textAlign = Paint.Align.CENTER }
        while (p.textSize > 26f && p.measureText(t) > most) p.textSize -= 2f
        g.drawText(android.text.TextUtils.ellipsize(t, android.text.TextPaint(p), most, android.text.TextUtils.TruncateAt.END).toString(), 540f, y, p)
    }
    inside(Path().apply { addCircle(540f, 230f, 110f, Path.Direction.CW) }) {
        if (face != null) { val s = maxOf(220f / face.width, 220f / face.height); g.drawBitmap(face, null, RectF(540 - face.width * s / 2, 230 - face.height * s / 2, 540 + face.width * s / 2, 230 + face.height * s / 2), fill(white)) }
        else { g.drawRect(430f, 120f, 650f, 340f, back); words(name.ifBlank { username }.let { it.substring(0, it.offsetByCodePoints(0, 1)) }.uppercase(), 266f, 100f, bold, white, 200f) }
    }
    words(name, 430f, 58f, bold, ink, 740f); words("@$username", 486f, 38f, medium, soft, 740f)
    val size = 640f; val x0 = 220f; val y0 = 550f; val m = size / n; val dark = fill(ink)
    for (r in 0 until n) for (q in 0 until n) if (code.get(q, r).toInt() == 1 && isDot(n, r, q)) g.drawCircle(x0 + (q + 0.5f) * m, y0 + (r + 0.5f) * m, m * 0.46f, dark)
    for ((q, r) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
        val x = x0 + q * m; val y = y0 + r * m
        fun square(at: Int, wide: Int, round: Float, p: Paint) = g.drawRoundRect(RectF(x + at * m, y + at * m, x + (at + wide) * m, y + (at + wide) * m), round * m, round * m, p)
        square(0, 7, 2.1f, dark); square(1, 5, 1.4f, fill(white)); square(2, 3, 0.9f, fill(eyeColor(colors.second)))
    }
    ResourcesCompat.getDrawable(c.resources, R.drawable.ic_porch_logo, null)?.let { d -> val s = size * 0.19f; val y = y0 + size / 2; d.setBounds((540 - s / 2).toInt(), (y - s / 2).toInt(), (540 + s / 2).toInt(), (y + s / 2).toInt()); d.draw(g) }
    words("Scan to find me on Porch", 1242f, 32f, medium, soft, 740f); words("porch.bd/@$username", 1378f, 44f, bold, white, 900f)
    return out
}

/** Reads a code from a picture, or null when there is none. */
internal fun readQr(b: Bitmap): String? {
    val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
    val source = RGBLuminanceSource(b.width, b.height, px)
    val hints = mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)
    return listOf(source, source.invert()).firstNotNullOfOrNull { s -> runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(s)), hints).text }.getOrNull() }
}

private fun pictureFrom(c: Context, uri: Uri): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    o.inJustDecodeBounds = false; o.inSampleSize = (maxOf(o.outWidth, o.outHeight) / 1400).coerceAtLeast(1)
    return c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
}

/** The card and the scanner, from anywhere in the app. */
internal object QrCard {
    var of by mutableStateOf<Profile?>(null)
    /** A code that isn't Porch's: asked first, never opened by itself. */
    var other by mutableStateOf<String?>(null)

    fun found(c: Context, text: String?) {
        val link = text?.trim()?.let { porchWebLink(it, BuildConfig.SITE_URL) }
        when {
            link != null -> { of = null; PendingLink.open(c, Uri.parse(link.appUri())) }
            text.isNullOrBlank() -> AppState.toast("There's no QR code in that picture.")
            else -> other = text.trim().take(2000)
        }
    }

    /** Google's own scanner: Porch never sees the camera, only what the code says. */
    fun scan(c: Context, then: (String?) -> Unit = { found(c, it) }) {
        runCatching {
            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(c, com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE).enableAutoZoom().build())
                .startScan().addOnSuccessListener { then(it.rawValue) }
                .addOnFailureListener { AppState.toast("The scanner isn't ready yet. Try again in a minute, or scan from a photo.") }
        }.onFailure { AppState.toast("This phone has no scanner. You can scan from a photo.") }
    }
}

@Composable
internal fun QrCardHere() {
    val context = LocalContext.current
    QrCard.of?.let { QrSheet(it) { QrCard.of = null } }
    QrCard.other?.let { text ->
        val web = text.startsWith("https://", true) || text.startsWith("http://", true)
        ConfirmDialog("This code isn't from Porch", text, if (web) "Open it" else "Copy it", onDismiss = { QrCard.other = null }, onConfirm = {
            QrCard.other = null
            if (web) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(text)).addCategory(Intent.CATEGORY_BROWSABLE)) }.onFailure { AppState.toast("No app on this phone can open that.") }
            else copy(context, text)
        })
    }
}

private fun copy(c: Context, text: String) {
    c.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Porch", text))
    AppState.toast("Copied")
}

private fun png(b: Bitmap) = java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

@Composable
internal fun QrSheet(p: Profile, start: Bitmap? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val kept = remember { context.getSharedPreferences("qr", Context.MODE_PRIVATE) }
    var color by remember { mutableIntStateOf(kept.getInt("color", 0).coerceIn(QR_COLORS.indices)) }
    var card by remember { mutableStateOf(start) }
    var face by remember { mutableStateOf<Pair<Boolean, Bitmap?>>(false to null) }   // looked for yet, and what was found
    LaunchedEffect(p.avatarUrl) { face = true to withContext(Dispatchers.IO) { com.porch.app.notify.Notifier.loadBitmap(context, p.avatarUrl, 440) } }
    LaunchedEffect(p, color, face) { if (face.first) attempt { withContext(Dispatchers.Default) { drawQrCard(context, p.displayName, p.username, face.second, QR_COLORS[color]) } }.onSuccess { card = it }.onFailure { AppState.toast("The card couldn't be made. Please try again.") } }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { QrCard.found(context, withContext(Dispatchers.Default) { runCatching { pictureFrom(context, uri)?.let(::readQr) }.getOrNull() }) }
    }
    fun share() {
        val b = card ?: return
        scope.launch { attempt {
            val file = withContext(Dispatchers.IO) { java.io.File(java.io.File(context.cacheDir, "updates").apply { mkdirs() }, "porch-${p.username}.png").apply { writeBytes(png(b)) } }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, qrLink(p.username)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri(null, uri)
            context.startActivity(Intent.createChooser(send, "Share ${p.displayName}"))
        }.onFailure { AppState.toast("The card couldn't be shared. Please try again.") } }
    }
    val save = com.porch.app.ui.home.rememberKeep { card?.let { b -> scope.launch {
        val ok = withContext(Dispatchers.IO) { runCatching { com.porch.app.ui.components.keepInGallery(context, png(b), "png", "image/png") } }
        AppState.toast(if (ok.isSuccess) "Saved to your photos" else "Couldn't save it. Please try again.")
    } } }
    PorchSheet("Share profile", onDismiss = onDismiss) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth(0.72f).aspectRatio(W.toFloat() / H).clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                card?.let { Image(it.asImageBitmap(), "QR code of ${p.displayName}, @${p.username}", Modifier.fillMaxWidth()) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.lg, bottom = Space.sm), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            QR_COLORS.forEachIndexed { i, (a, b) ->
                Box(Modifier.size(34.dp).then(if (i == color) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier).padding(4.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(a), Color(b)))).clickable(role = Role.RadioButton) { color = i; kept.edit().putInt("color", i).apply() }.semantics { contentDescription = "Colour ${i + 1}" })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), horizontalArrangement = Arrangement.SpaceEvenly) {
            QuickPlace(PorchIcons.Share, "Share", onClick = ::share)
            QuickPlace(PorchIcons.Download, "Save", onClick = save)
            QuickPlace(PorchIcons.Link, "Copy link") { copy(context, qrLink(p.username)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), horizontalArrangement = Arrangement.SpaceEvenly) {
            QuickPlace(PorchIcons.Send, "Send link") { shareLink(context, p) }
            QuickPlace(PorchIcons.Scan, "Scan") { QrCard.scan(context) }
            QuickPlace(PorchIcons.Photo, "From photo") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
    }
}
