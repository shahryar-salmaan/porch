package com.porch.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as PlainText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

/**
 * Emoji drawn as smooth 3D pictures (Microsoft Fluent Emoji, free to use), the same as on
 * the website, instead of the phone's own emoji font. The pictures come from the website
 * (/emoji/…) and are kept on the phone after the first time. An emoji with no picture,
 * or with no internet yet, shows the phone's own emoji.
 */
object EmojiImages {
    @Volatile private var names: Set<String>? = null

    private fun names(context: Context): Set<String> = names ?: synchronized(this) {
        names ?: runCatching {
            context.applicationContext.assets.open("emoji_names.txt").bufferedReader().readLines().filter { it.isNotBlank() }.toHashSet()
        }.getOrDefault(emptySet()).also { names = it }
    }

    private fun pictographic(cp: Int) = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF ||
        cp in 0x2B00..0x2BFF || cp == 0x20E3 || cp == 0x00A9 || cp == 0x00AE || cp in 0x2100..0x21FF || cp in 0x2900..0x297F ||
        cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299

    /** Signs that are part of ordinary writing: a picture only when the person picked the emoji (it then ends in fe0f). */
    private val SIGNS = "©®™‼⁉ℹ↔↕↖↗↘↙↩↪▪▫▶◀◻◼☑♀♂♠♣♦♟✔✖✳✴❇➡⬅⬆⬇〰〽Ⓜ".codePoints().toArray().toHashSet()

    /** The picture's name for one emoji ("1f600", "2764-fe0f"…), or null if there's none. */
    fun code(context: Context, g: String): String? {
        val cps = g.codePoints().toArray()
        if (cps.none { pictographic(it) }) return null
        if (cps.size == 1 && cps[0] in SIGNS) return null
        val set = names(context)
        val parts = cps.map { Integer.toHexString(it).padStart(4, '0') }
        val full = parts.joinToString("-")
        if (full in set) return full
        val bare = parts.filter { it != "fe0f" }
        if (bare.joinToString("-") in set) return bare.joinToString("-")
        val withVs = (listOf(bare.first(), "fe0f") + bare.drop(1)).joinToString("-")
        return withVs.takeIf { it in set }
    }

    // the first address on purpose: phones keep these pictures by address, and a new one would mean downloading them all again
    fun url(code: String) = "https://porch-alpha.vercel.app/emoji/$code.webp"

    /** Splits text into characters as people see them (an emoji with skin tone counts as one). */
    fun graphemes(text: String): List<String> {
        val it = android.icu.text.BreakIterator.getCharacterInstance()
        it.setText(text)
        val out = ArrayList<String>()
        var start = it.first()
        var end = it.next()
        while (end != android.icu.text.BreakIterator.DONE) { out.add(text.substring(start, end)); start = end; end = it.next() }
        return out
    }

    /** True if the text might hold an emoji (a quick check before the real work). */
    fun mayHave(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (pictographic(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }
}

/** True once the picture of an emoji took a while: until it is here the phone's own is shown, never an empty place. */
@Composable
private fun isSlow(key: Any): Boolean {
    var slow by remember(key) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(key) { kotlinx.coroutines.delay(350); slow = true }
    return slow
}

/** The black tick stays black, but on dark it gets a thin light edge, as on the website; without it nobody sees it. */
@Composable
private fun LightEdge(url: String, size: Dp) = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).forEach { (x, y) ->
    AsyncImage(url, null, Modifier.size(size).graphicsLayer { translationX = x * 0.8.dp.toPx(); translationY = y * 0.8.dp.toPx() }, colorFilter = ColorFilter.tint(Color.White))
}

/** One emoji as a picture, [size] across. */
@Composable
fun Emoji(e: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val code = remember(e) { EmojiImages.code(context, e) }
    var failed by remember(e) { mutableStateOf(false) }
    if (code == null || failed) {
        val px = with(LocalDensity.current) { (size * 0.82f).toSp() }
        Box(modifier.size(size), contentAlignment = Alignment.Center) { PlainText(e, fontSize = px, lineHeight = px) }
    } else {
        var here by remember(e) { mutableStateOf(false) }
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            if (!here && isSlow(e)) { val px = with(LocalDensity.current) { (size * 0.82f).toSp() }; PlainText(e, fontSize = px, lineHeight = px) }
            if (e.startsWith("✔") && MaterialTheme.colorScheme.background.luminance() < 0.5f) LightEdge(EmojiImages.url(code), size)
            AsyncImage(EmojiImages.url(code), e, Modifier.size(size), onError = { failed = true }, onSuccess = { here = true })
        }
    }
}

/**
 * Puts emoji pictures into text: gives the text with each emoji marked, and what to draw
 * for each mark. Links and styles in the text are kept.
 */
@Composable
fun rememberEmojiText(text: AnnotatedString): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    val context = LocalContext.current
    return remember(text) {
        if (!EmojiImages.mayHave(text.text)) return@remember text to emptyMap()
        val codes = HashMap<String, String>()   // inline id -> the emoji
        val out = buildAnnotatedString {
            // the words between two emoji go in as one piece, so a link or an @name in them stays whole
            var pos = 0
            var kept = 0
            for (g in EmojiImages.graphemes(text.text)) {
                val code = EmojiImages.code(context, g)
                if (code != null) {
                    if (pos > kept) append(text.subSequence(kept, pos))
                    codes[code] = g; appendInlineContent(code, g)
                    kept = pos + g.length
                }
                pos += g.length
            }
            if (pos > kept) append(text.subSequence(kept, pos))
        }
        if (codes.isEmpty()) return@remember text to emptyMap()
        out to codes.mapValues { (code, g) ->
            InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) {
                var failed by remember { mutableStateOf(false) }
                var here by remember { mutableStateOf(false) }
                if (failed || !here && isSlow(code)) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val px = with(LocalDensity.current) { (maxHeight * 0.8f).toSp() }   // as big as the words around it
                    PlainText(g, fontSize = px, lineHeight = px, softWrap = false)
                }
                if (!failed) AsyncImage(EmojiImages.url(code), g, Modifier.fillMaxSize(), onError = { failed = true }, onSuccess = { here = true })
            }
        }
    }
}

/** Plain text with its emoji drawn as pictures. */
@Composable
fun EmojiText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = LocalTextStyle.current,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) {
    val (t, inline) = rememberEmojiText(AnnotatedString(text))
    PlainText(t, modifier, color = color, style = style, maxLines = maxLines, inlineContent = inline,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/**
 * All words in the app are drawn with these two instead of Material's Text (files import this one), so an emoji
 * looks the same everywhere: a name, a note, a chat's last line. Words without emoji cost only a quick look.
 */
@Composable
fun Text(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, autoSize: TextAutoSize? = null, fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1, onTextLayout: ((TextLayoutResult) -> Unit)? = null, style: TextStyle = LocalTextStyle.current,
) {
    if (remember(text) { EmojiImages.mayHave(text) })
        Text(AnnotatedString(text), modifier, color, autoSize, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration, textAlign, lineHeight, overflow, softWrap, maxLines, minLines, emptyMap(), onTextLayout ?: {}, style)
    else PlainText(text, modifier, color, autoSize, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration, textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style)
}

/** Text with links or styles. One that comes with its own [inlineContent] is drawn as it is. */
@Composable
fun Text(
    text: AnnotatedString, modifier: Modifier = Modifier, color: Color = Color.Unspecified, autoSize: TextAutoSize? = null, fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null, fontWeight: FontWeight? = null, fontFamily: FontFamily? = null, letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1, inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {}, style: TextStyle = LocalTextStyle.current,
) {
    val (words, pictures) = if (inlineContent.isEmpty()) rememberEmojiText(text) else text to inlineContent
    PlainText(words, modifier, color, autoSize, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration, textAlign, lineHeight, overflow, softWrap, maxLines, minLines, pictures, onTextLayout, style)
}
