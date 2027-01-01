package com.porch.app.ui.chats

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.porch.app.data.MentionSuggestion
import com.porch.app.ui.components.MentionTextField
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.theme.Space

/** A photo copied in another app (or a screenshot), ready to paste into a chat. */
internal object ClipPhotos {
    private const val RECENT = 10 * 60_000L
    /** When the copied photo we already offered was copied: it isn't offered twice. */
    private var handled = -1L

    private fun manager(context: Context) = context.getSystemService(ClipboardManager::class.java)

    /** Is there a photo to paste? Only looks at what kind of thing was copied, not at the photo. */
    fun available(context: Context): Boolean =
        runCatching { manager(context).primaryClipDescription?.hasMimeType("image/*") == true }.getOrDefault(false)

    /** A photo copied in the last few minutes that hasn't been pasted or waved away yet. */
    fun fresh(context: Context, now: Long = System.currentTimeMillis()): Boolean = available(context) && stamp(context).let {
        it != handled && (it <= 0 || now - it < RECENT)
    }

    fun markHandled(context: Context) { handled = stamp(context) }

    fun take(context: Context): List<Uri> = runCatching {
        val clip = manager(context).primaryClip ?: return emptyList()
        (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
    }.getOrDefault(emptyList())

    private fun stamp(context: Context) = runCatching { manager(context).primaryClipDescription?.timestamp }.getOrNull() ?: 0L
}

/** "Paste photo", shown above the message box for a while after you copy a photo or a screenshot. */
@Composable
internal fun PastePhotoChip(enabled: Boolean, onPaste: () -> Unit) {
    val context = LocalContext.current
    var fresh by remember { mutableStateOf(false) }
    // Android only lets the app you're looking at see what was copied, so look again on coming back.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) fresh = ClipPhotos.fresh(context) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(ClipboardManager::class.java)
        val listener = ClipboardManager.OnPrimaryClipChangedListener { fresh = ClipPhotos.fresh(context) }
        manager.addPrimaryClipChangedListener(listener)
        onDispose { manager.removePrimaryClipChangedListener(listener) }
    }
    AnimatedVisibility(enabled && fresh, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        PastePhotoRow(
            onPaste = { ClipPhotos.markHandled(context); fresh = false; onPaste() },
            onClose = { ClipPhotos.markHandled(context); fresh = false },
        )
    }
}

@Composable
internal fun PastePhotoRow(onPaste: () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Space.md, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onPaste)
                .heightIn(min = 44.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PorchIcons.Paste, null, Modifier.size(20.dp))
            Spacer(Modifier.width(Space.sm))
            Text("Paste photo", style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
            Icon(PorchIcons.Close, "Don't paste", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What the buttons inside the message box do. */
internal class ComposerActions(
    val onCamera: () -> Unit, val onPhotos: () -> Unit, val onPaste: () -> Unit,
    val onMic: () -> Unit, val onStickers: () -> Unit, val onImage: (Uri) -> Unit,
    val onPlus: () -> Unit = {},
    /** Holding the microphone. Null: a tap is all there is. */
    val hold: HoldToTalk? = null,
)

/**
 * The message box: + and photo, the words, then voice and stickers, all in one rounded bar.
 * While you type, photo and voice step aside so the message has the room (they're still under the +).
 * Nothing to press stands in the middle: that is right above the phone's home button, and a thumb on its way there
 * kept opening the photos.
 */
@Composable
internal fun ChatMessageBar(
    text: TextFieldValue, onText: (TextFieldValue) -> Unit, barColor: Color, actions: ComposerActions,
    modifier: Modifier = Modifier, fieldModifier: Modifier = Modifier,
    chatId: String? = null, people: List<MentionSuggestion>? = null, allowEveryone: Boolean = false,
    /** Photos, voice and stickers can be sent now (not while editing, or when only text is allowed). */
    extras: Boolean = true, canRecord: Boolean = true, canSticker: Boolean = true, stickersOpen: Boolean = false,
    plusOpen: Boolean = false,
) {
    val typing = text.text.isNotEmpty()
    val turn by animateFloatAsState(if (plusOpen) 45f else 0f, tween(PANEL_MS), label = "plus")
    MentionTextField(
        text, onText, "Message", modifier, chatId = chatId, maxLines = 5, maxLength = 2000, pill = true,
        fieldModifier = fieldModifier, allowEveryone = allowEveryone, localPeople = people, onImage = actions.onImage, barColor = barColor,
        leading = {
            // the + turns into a × while its panel is open
            if (extras) {
                BarIcon(PorchIcons.Plus, if (plusOpen) "Close" else "Add to your message", actions.onPlus, Modifier.rotate(turn))
                AnimatedVisibility(!typing, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                    BarIcon(PorchIcons.Photo, "Add photos or a video", actions.onPhotos)
                }
            } else Spacer(Modifier.width(12.dp))
        },
        trailing = {
            AnimatedVisibility(extras && canRecord && !typing, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                MicButton(actions.onMic, actions.hold)
            }
            BarIcon(if (stickersOpen) PorchIcons.Keyboard else PorchIcons.Smile,
                if (stickersOpen) "Show the keyboard" else if (extras && canSticker) "Stickers and emoji" else "Emoji", actions.onStickers)
        },
    )
}

@Composable
private fun BarIcon(icon: ImageVector, label: String, onClick: () -> Unit, iconModifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = Modifier.size(width = 42.dp, height = 48.dp)) {
        Icon(icon, label, iconModifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** How long a panel under the message box takes to open or close. */
internal const val PANEL_MS = 220

/** Between the + panel and the keyboard. */
internal class PlusTurn {
    /** The keyboard is on its way back over the panel: the x is a + again at once, not when the panel is gone. */
    var leaving by mutableStateOf(false)
    /** The + was tapped while typing, so the x gives the keyboard back. */
    var overKeyboard = false
}

/** One thing you can add to a chat, in the panel the + opens. */
internal class PlusChoice(val icon: ImageVector, val label: String, val ink: Color = Color.Unspecified, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * What the + opens, under the message box where the keyboard was, so no message is covered.
 * It is exactly as tall as the keyboard, so switching between the two moves nothing (never less than what's in it).
 */
@Composable
internal fun PlusPanel(open: Boolean, tile: Color, choices: List<PlusChoice>, onClose: () -> Unit, onPaste: () -> Unit, turn: PlusTurn = remember { PlusTurn() }) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val ime = WindowInsets.ime.exclude(WindowInsets.navigationBars)
    val canPaste = remember(open) { open && ClipPhotos.available(context) }
    val part = remember { Animatable(0f) }
    val screen = LocalWindowInfo.current.containerSize.height
    val last = remember { intArrayOf(0) }
    remember(open) {
        if (open) androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            val now = ime.getBottom(density)
            turn.leaving = false
            turn.overKeyboard = now > 0
            last[0] = if (now > 0) now else if (screen > 0) keyboardPx.coerceAtMost(screen / 2) else keyboardPx
        }
        open
    }
    LaunchedEffect(open) {
        if (ime.getBottom(density) > 0) part.snapTo(if (open) 1f else 0f) else part.animateTo(if (open) 1f else 0f, tween(PANEL_MS))
    }
    // Tapping the message box brings the keyboard back, and the panel gives it the place.
    val settled = remember(open) { booleanArrayOf(false) }
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(open, ime, density) {
        if (open) snapshotFlow { ime.getBottom(density) }.collectLatest {
            if (it == 0) settled[0] = true
            else if (settled[0]) { turn.leaving = true; kotlinx.coroutines.delay(250); close() }
        }
    }
    BackHandler(open, onClose)
    val shown by remember(open) { androidx.compose.runtime.derivedStateOf { open || part.value > 0f } }
    if (!shown) return
    Box(propagateMinConstraints = true, modifier = Modifier.fillMaxWidth().clipToBounds().layout { measurable, limits ->
        val placed = measurable.measure(limits.copy(minHeight = last[0], maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        layout(placed.width, ((placed.height * part.value).toInt() - ime.getBottom(this)).coerceAtLeast(0)) { placed.place(0, 0) }
    }) { PlusBody(tile, choices, canPaste, onPaste) }
}

@Composable
internal fun PlusBody(tile: Color, choices: List<PlusChoice>, canPaste: Boolean, onPaste: () -> Unit) = androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    // three beside each other, always at the same place; two when that leaves none alone
    val beside = if (choices.size == 4 || choices.size == 2) 2 else choices.size.coerceIn(1, 3)
    val lines = choices.chunked(beside)
    val gap = 10.dp
    // the cards share the keyboard's place, so nothing floats in empty space
    val room = minHeight - Space.sm - Space.md - gap * (lines.size - 1) - (if (canPaste) 58.dp else 0.dp)
    val tall = (room / lines.size.coerceAtLeast(1)).coerceIn(96.dp, 150.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.md).padding(top = Space.sm, bottom = Space.md), verticalArrangement = Arrangement.spacedBy(gap)) {
        if (canPaste) Row(
            Modifier.fillMaxWidth().clip(CircleShape).background(tile).clickable(onClick = onPaste).height(48.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PorchIcons.Paste, null, Modifier.size(20.dp))
            Spacer(Modifier.width(Space.sm))
            Text("Paste copied photo", style = MaterialTheme.typography.labelLarge)
        }
        lines.forEach { line -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            line.forEach { c -> PlusCard(c, tile, Modifier.weight(1f).height(tall)) }
            repeat(beside - line.size) { Spacer(Modifier.weight(1f)) }
        } }
    }
}

@Composable
private fun PlusCard(c: PlusChoice, tile: Color, modifier: Modifier) {
    val ink = c.ink.takeOrElse { MaterialTheme.colorScheme.onSurface }
    Column(modifier.graphicsLayer { alpha = if (c.enabled) 1f else 0.4f }.clip(RoundedCornerShape(24.dp)).background(tile).clickable(enabled = c.enabled, role = Role.Button, onClick = c.onClick),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) { Icon(c.icon, null, Modifier.size(24.dp), tint = if (c.ink == Color.Unspecified) MaterialTheme.colorScheme.surface else Color.White) }
        Text(c.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    }
}

/** What can be added to a chat, each in its own colour. Voice goes pale instead of away while something is written, so nothing moves under a finger. */
internal fun plusChoices(canTalk: Boolean, withPeople: Boolean, onCamera: () -> Unit, onGallery: () -> Unit, onVoice: () -> Unit, onPoll: () -> Unit, onGame: () -> Unit, onCoins: () -> Unit) = listOf(
    PlusChoice(PorchIcons.Camera, "Camera", Color(0xFFE0533D), onClick = onCamera), PlusChoice(PorchIcons.Photos, "Gallery", Color(0xFF7B4DFF), onClick = onGallery), PlusChoice(PorchIcons.Mic, "Voice", Color(0xFF2F7DE1), canTalk, onVoice),
) + if (!withPeople) emptyList() else listOf(PlusChoice(PorchIcons.Poll, "Poll", Color(0xFF16877C), onClick = onPoll), PlusChoice(PorchIcons.Game, "Game", Color(0xFFD23C86), onClick = onGame), PlusChoice(PorchIcons.Coins, "Coins", Color(0xFFC27803), onClick = onCoins))

/** How tall this phone's keyboard was last time, so the sticker panel can take exactly its place. */
internal var keyboardPx by androidx.compose.runtime.mutableIntStateOf(0)

/** Emoji or stickers: what was open last time (until Porch closes). */
private var stickersFirst by mutableStateOf(false)

/**
 * Emoji and stickers under the message box, in the keyboard's place. As the keyboard slides away the panel
 * fills the room it leaves, so the chat above doesn't move. Tapping the message box closes it.
 * The keyboard's height is read while measuring, never while composing: that is one frame late, and the message box jumped.
 */
@Composable
internal fun StickerPanel(
    profileId: String, open: Boolean, onClose: () -> Unit, onSend: (String) -> Unit,
    /** Writes this emoji where the cursor is. */
    onEmoji: (String) -> Unit, onDelete: () -> Unit,
    /** False when only words can be sent now: just the emoji. */
    stickers: Boolean = true,
) {
    val density = LocalDensity.current
    // the part of the keyboard above the phone's navigation strip (the page already leaves room for that)
    val ime = WindowInsets.ime.exclude(WindowInsets.navigationBars)
    LaunchedEffect(ime, density) { snapshotFlow { ime.getBottom(density) }.collectLatest { if (it > 0) { kotlinx.coroutines.delay(200); keyboardPx = it } } }
    val screen = LocalWindowInfo.current.containerSize.height
    val full = with(density) { maxOf(keyboardPx, 300.dp.roundToPx()) }.let { if (screen > 0) it.coerceAtMost(screen / 2) else it }
    var searching by remember { mutableStateOf(false) }
    val part = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (!open) searching = false
        if (ime.getBottom(density) > 0) part.snapTo(if (open) 1f else 0f) else part.animateTo(if (open) 1f else 0f, tween(PANEL_MS))
    }
    // The keyboard came back for the message box: once it stands still, the panel (behind it by then) goes.
    val settled = remember(open) { booleanArrayOf(false) }
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(open, searching, ime, density) {
        if (open) snapshotFlow { ime.getBottom(density) }.collectLatest {
            if (it == 0 || searching) settled[0] = true
            else if (settled[0]) { kotlinx.coroutines.delay(250); close() }
        }
    }
    val focus = LocalFocusManager.current
    BackHandler(open) { if (searching) focus.clearFocus(); onClose() }
    val shown by remember(open) { androidx.compose.runtime.derivedStateOf { open || part.value > 0f } }
    if (!shown) return
    Box(Modifier.fillMaxWidth().clipToBounds().layout { measurable, limits ->
        val least = if (open && searching) 230.dp.roundToPx() else 0
        val height = maxOf(least, (full * part.value).toInt() - ime.getBottom(this))
        val inner = if (searching) height else full
        val placed = measurable.measure(limits.copy(minHeight = inner, maxHeight = inner))
        layout(placed.width, height) { placed.place(0, 0) }
    }) {
        EmojiAndStickers(!stickers || !stickersFirst, stickers, { stickersFirst = !it }, { searching = it }, onEmoji, onDelete) {
            StickerPicker(profileId, Modifier.fillMaxSize(), onSearching = { searching = it }, onSend = onSend, onEmoji = null)
        }
    }
}

/** The two halves of the panel. [board]: the stickers. */
@Composable
internal fun EmojiAndStickers(
    emoji: Boolean, stickers: Boolean, onEmojiTab: (Boolean) -> Unit, onSearching: (Boolean) -> Unit,
    onEmoji: (String) -> Unit, onDelete: () -> Unit, board: @Composable () -> Unit,
) {
    var finding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md).padding(top = Space.xs).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (emoji && finding) {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                com.porch.app.ui.components.SearchField(query, { query = it.take(40) }, "Search emoji",
                    Modifier.weight(1f).focusRequester(focus).onFocusChanged { onSearching(it.isFocused) })
                BarIcon(PorchIcons.Close, "Stop searching", { finding = false; query = ""; onSearching(false) })
            } else {
                @Composable fun tab(label: String, on: Boolean, click: () -> Unit) = Text(label, style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                        .clickable(role = Role.Tab, onClick = click).semantics { selected = on }.padding(horizontal = 16.dp, vertical = 9.dp))
                tab("Emoji", emoji) { onEmojiTab(true) }
                if (stickers) tab("Stickers", !emoji) { onEmojiTab(false) }
                Spacer(Modifier.weight(1f))
                if (emoji) {
                    BarIcon(PorchIcons.Search, "Search emoji", { finding = true })
                    DeleteKey(onDelete)
                }
            }
        }
        Box(Modifier.weight(1f)) { if (emoji) com.porch.app.ui.components.EmojiBoard(if (finding) query else "", onEmoji) else board() }
    }
}

/** Takes off the last letter or emoji, and goes on while held, like the one on a keyboard. */
@Composable
private fun DeleteKey(onDelete: () -> Unit) {
    val delete by rememberUpdatedState(onDelete)
    Box(Modifier.size(width = 42.dp, height = 48.dp).clip(CircleShape)
        .semantics { role = Role.Button; contentDescription = "Delete"; onClick { delete(); true } }
        .pointerInput(Unit) {
            coroutineScope {
                val scope = this
                detectTapGestures(onPress = {
                    val going = scope.launch { delete(); kotlinx.coroutines.delay(400); while (true) { delete(); kotlinx.coroutines.delay(70) } }
                    tryAwaitRelease(); going.cancel()
                })
            }
        }, contentAlignment = Alignment.Center) { Icon(PorchIcons.Backspace, null, Modifier.size(24.dp)) }
}

/** [emoji] written where the cursor is, or over what is selected. */
internal fun TextFieldValue.insert(emoji: String, most: Int): TextFieldValue {
    if (text.length - selection.length + emoji.length > most) return this
    return TextFieldValue(text.replaceRange(selection.min, selection.max, emoji), TextRange(selection.min + emoji.length))
}

/** Without what is selected, or the one letter or whole emoji before the cursor. */
internal fun TextFieldValue.deleteOne(): TextFieldValue {
    if (!selection.collapsed) return TextFieldValue(text.removeRange(selection.min, selection.max), TextRange(selection.min))
    if (selection.start == 0) return this
    val before = text.substring(0, selection.start)
    val from = java.text.BreakIterator.getCharacterInstance().run { setText(before); last(); previous() }.coerceAtLeast(0)
    return TextFieldValue(text.removeRange(from, selection.start), TextRange(from))
}
