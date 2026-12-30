package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.ProfileLook
import com.porch.app.data.Repo
import com.porch.app.data.Shop
import com.porch.app.data.ShopItem
import com.porch.app.data.attempt
import com.porch.app.ui.chats.PeoplePicker
import com.porch.app.ui.chats.PickedPerson
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.Looks
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.nameStyle
import com.porch.app.ui.components.profileWash
import com.porch.app.ui.components.BigName
import com.porch.app.ui.components.CoverEffect
import androidx.compose.foundation.selection.selectable
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

// The coin shop (database update 109): picture frames, name fonts and colours, profile themes and cover effects, and
// chat themes. The database decides everything; how a thing looks comes with it, so new things need no new app.

internal class ShopKind(val id: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val about: String)
internal val shopKinds = listOf(
    ShopKind("frame", "Frames", PorchIcons.PersonCircle, "Hats, ears, animals and flowers around your picture, everywhere in Porch. Most of them move."),
    ShopKind("font", "Fonts", PorchIcons.Text, "Fonts for your name, on your profile and in chats. Baul and Adda work in Bangla too; the others are for English letters."),
    ShopKind("name", "Colours", PorchIcons.Palette, "Colours for your name, on your profile and in chats. Some of them shimmer on your profile."),
    ShopKind("profile", "Themes", PorchIcons.Person, "Two colours for the top of your profile. Everyone who visits sees them."),
    ShopKind("effect", "Effects", PorchIcons.Sparkles, "Something moving over the top of your profile: across the cover and down behind your picture and name."),
    ShopKind("bubble", "Bubbles", PorchIcons.MessageFull, "Your messages in a bubble of your own, in all your chats. Everyone you write to sees it."),
    ShopKind("theme", "Chats", PorchIcons.Message, "Themes for your chats. Everyone in the chat sees the theme you pick."),
    ShopKind("mine", "Yours", PorchIcons.Bag, "Everything you have. You can also change what you wear from your profile."),
)

/** The shop as the database says it is, and your look everywhere in the app with it. */
suspend fun loadShop(): Shop = Repo.myShop().also { shop ->
    lastBalance = shop.balance
    Looks.learn(shop.items)
    AppState.me?.id?.let { Looks.set(it, ProfileLook(it, shop.wears)) }
}

@Composable
fun ShopScreen(onBack: () -> Unit, onCoins: () -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var shop by com.porch.app.ui.components.rememberLast<Shop?>("shop", null)
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var claiming by remember { mutableStateOf(false) }
    var kind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("frame") }
    var open by remember { mutableStateOf<ShopItem?>(null) }
    suspend fun load() { attempt { loadShop() }.onSuccess { shop = it; error = null }.onFailure { error = Errors.message(it) }; refreshing = false }
    LaunchedEffect(me.id) { load() }
    androidx.compose.material3.Scaffold(topBar = {
        com.porch.app.ui.components.PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Shop") }, navigationIcon = { com.porch.app.ui.components.BackButton(onBack) }, actions = {
            shop?.let { s ->
                Row(Modifier.padding(end = Space.md).clip(RoundedCornerShape(99.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClickLabel = "Open Coins", onClick = onCoins)
                    .padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoinMark(18.dp)
                    Text(" ${coins(s.balance)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        })
    }) { pad ->
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(refreshing, { refreshing = true; scope.launch { load() } }, Modifier.padding(pad).fillMaxSize()) {
            ShopBody(shop, error, Wearer(me.active.displayName, me.active.username, me.active.avatarUrl, me.active.coverUrl), kind, { kind = it }, claiming, onWelcome = {
                claiming = true
                scope.launch {
                    attempt { Repo.claimWelcomeCoins() }.onSuccess { AppState.toast("100 coins are yours. Enjoy!") }.onFailure { AppState.toast(Errors.message(it)) }
                    load(); claiming = false
                }
            }, onOpen = { open = it })
        }
    }
    open?.let { i -> shop?.let { s -> ShopSheet(s.items.firstOrNull { it.id == i.id } ?: i, s, onDismiss = { open = null }) { shop = it } } }
}

/** Who the shop shows its things on: you, or the friend you give one to. */
internal class Wearer(val name: String, val username: String, val avatar: String?, val cover: String? = null)

@Composable
internal fun ShopBody(shop: Shop?, error: String?, me: Wearer, kind: String, onKind: (String) -> Unit, busy: Boolean, onWelcome: () -> Unit, onOpen: (ShopItem) -> Unit) {
    if (shop == null) { if (error == null) com.porch.app.ui.settings.ListLoading() else Text(error, Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val list = shop.items.filter { if (kind == "mine") it.owned else it.kind == kind }
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val enter = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.tween(220)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val tiltEnabled = remember(context) {
        !com.porch.app.data.SlowPhone.yes && runCatching {
            android.provider.Settings.Global.getFloat(context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(false)
    }
    val target = remember { mutableFloatStateOf(0f) }
    val tilt = androidx.compose.animation.core.animateFloatAsState(target.floatValue, label = "shop tilt")
    val motion = remember(tiltEnabled) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            var last = 0L
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (!tiltEnabled) return androidx.compose.ui.geometry.Offset.Zero
                val now = android.os.SystemClock.uptimeMillis()
                val elapsed = (now - last).coerceAtLeast(8L)
                last = now
                target.floatValue = (available.y / elapsed.toFloat()).coerceIn(-3f, 3f)
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { scrolling -> if (!scrolling) target.floatValue = 0f }
    }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().nestedScroll(motion).graphicsLayer {
        alpha = enter.value
        translationY = 5.dp.toPx() * (1f - enter.value)
    }, state = state, contentPadding = PaddingValues(bottom = 96.dp)) {
        item(key = "you") { ShopPreview(me, shop.look(), Modifier.padding(horizontal = Space.lg).padding(bottom = Space.md)) }
        if (shop.welcome) item(key = "welcome") {
            Row(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.md).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(Space.lg),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(CoinGold, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Gift, null, Modifier.size(22.dp), tint = Color.White) }
                Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
                    Text("A welcome gift for you", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("100 coins, once for each account.", style = MaterialTheme.typography.bodySmall, color = grey)
                }
                ProfileButton("Get it", onWelcome, primary = true, enabled = !busy)
            }
        }
        item(key = "kinds") {
            // All of them in view: a row that slides hides the last ones from people who don't know it does.
            Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                shopKinds.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        row.forEach { k ->
                            val on = k.id == kind
                            val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainer)
                                .selectable(on, role = androidx.compose.ui.semantics.Role.Tab) { onKind(k.id) }.padding(horizontal = 4.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(k.icon, null, Modifier.size(20.dp), tint = ink)
                                Text(k.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Text(shopKinds.first { it.id == kind }.about, Modifier.padding(horizontal = Space.lg, vertical = Space.md), style = MaterialTheme.typography.bodySmall, color = grey)
        }
        if (list.isEmpty()) item(key = "none") { Text("Nothing here yet.", Modifier.padding(horizontal = Space.lg), color = grey) }
        // one collection after the other; the names come from the database
        shopGroups(list, together = kind != "mine").forEach { (pack, things) ->
        if (pack != "") item(key = "pack-$kind-${things.first().id}") { Text(pack ?: "Matching sets", Modifier.padding(horizontal = Space.lg).padding(top = Space.md, bottom = Space.sm), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        things.chunked(3).forEach { row ->
            item(key = "row-$kind-${row.first().id}") {
                Row(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.sm).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    row.forEach { i ->
                        Column(Modifier.weight(1f).fillMaxHeight().graphicsLayer { rotationX = tilt.value }.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable { onOpen(i) }
                            .alpha(if (i.onSale || i.owned) 1f else 0.5f).padding(horizontal = 8.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            ShopPicture(i, me, 64.dp)
                            Text(i.name, Modifier.padding(top = Space.sm), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                when {
                                    shop.wears(i) -> { Icon(PorchIcons.Check, null, Modifier.size(13.dp)); Text(" On", style = MaterialTheme.typography.bodySmall) }
                                    i.owned -> Text("Yours", style = MaterialTheme.typography.bodySmall, color = grey)
                                    !i.onSale -> Text("Hidden", style = MaterialTheme.typography.bodySmall, color = grey)
                                    i.price == 0L -> Text("Free", style = MaterialTheme.typography.bodySmall, color = grey)
                                    else -> { CoinMark(13.dp); Text(" ${coins(i.price)}", style = MaterialTheme.typography.bodySmall, color = grey) }
                                }
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        }
    }
}

internal fun Shop.look(): Map<String, ShopItem> = wears.mapNotNull { (k, id) -> items.firstOrNull { it.id == id }?.let { k to it } }.toMap()

/** The top of a profile as others see it, with everything in [look]. */
@Composable
internal fun ShopPreview(who: Wearer, look: Map<String, ShopItem>, modifier: Modifier = Modifier, whole: Boolean = false) {
    val base = MaterialTheme.colorScheme.surfaceContainer
    com.porch.app.ui.components.OnWash(look["profile"]) { Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(base).then(profileWash(look["profile"]))) {
        val tint = look["profile"]?.shades?.firstOrNull() ?: com.porch.app.ui.components.avatarColor(who.name)
        Box(Modifier.fillMaxWidth().height(144.dp)) {
            Box(Modifier.fillMaxWidth().height(110.dp).background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), tint.copy(alpha = 0.12f))))) {
                if (who.cover != null) com.porch.app.ui.components.CoverImage(who.cover, null)
                look["effect"]?.let { CoverEffect(it, fall = if (whole) 400.dp else 220.dp) }
            }
            Box(Modifier.align(Alignment.BottomStart).padding(start = Space.lg).then(if (look["frame"] == null) Modifier.background(base, androidx.compose.foundation.shape.CircleShape) else Modifier).padding(4.dp)) { Avatar(who.avatar, who.name, 76.dp, frame = look["frame"]) }
        }
        Column(Modifier.padding(horizontal = Space.lg).padding(top = Space.xs, bottom = Space.md)) {
            BigName(who.name, MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), look)
            Text("@${who.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (whole) RestOfProfile()
    } }
}

/** What comes under the name on a profile, only drawn, so the colours show as they will. */
@Composable
private fun RestOfProfile() = Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
    val ink = MaterialTheme.colorScheme.onSurface
    val box = MaterialTheme.colorScheme.surfaceContainerHigh
    @Composable fun line(part: Float) = Box(Modifier.fillMaxWidth(part).height(9.dp).background(ink.copy(alpha = 0.28f), androidx.compose.foundation.shape.CircleShape))
    line(0.75f)
    line(0.5f)
    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        listOf("Follow", "Message").forEach { t ->
            Box(Modifier.weight(1f).height(36.dp).background(box, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Text(t, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
        }
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(18.dp)).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Text("About", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        listOf(PorchIcons.Home to 0.5f, PorchIcons.Cake to 0.35f).forEach { (icon, part) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.md)) { Icon(icon, null, Modifier.size(18.dp)); line(part) }
        }
    }
}

/** A chat theme in a chat: yours are the coloured ones. */
@Composable
internal fun ThemeTalk(item: ShopItem, who: Wearer) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.background).padding(Space.md), verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    val brush = Brush.verticalGradient(item.shades.ifEmpty { listOf(Color.Gray) }.let { it + it.last() })
    listOf(false to "Cha at 5?", true to "Yes! Same place as last time?", true to "I'll bring the samosas", false to "Best news today", true to "See you there").forEachIndexed { i, (mine, words) ->
        if (i == 1 || i == 3) Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
            Text(words, Modifier.clip(RoundedCornerShape(18.dp)).then(if (mine) Modifier.background(brush) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)).padding(horizontal = 14.dp, vertical = 9.dp),
                color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** A profile theme, small: a tiny profile in its real colours (the plain colours are much stronger than what you get). */
@Composable
private fun ThemeTile(item: ShopItem, size: Dp) = Box(Modifier.fillMaxWidth().height(size).clip(RoundedCornerShape(14.dp)).then(profileWash(item))) {
    val ink = MaterialTheme.colorScheme.onSurface
    val a = item.shades.firstOrNull() ?: Color.Gray
    Box(Modifier.fillMaxWidth().height(size * 0.3f).background(Brush.verticalGradient(listOf(a.copy(alpha = 0.95f), a.copy(alpha = 0.6f)))))
    Box(Modifier.padding(start = 8.dp, top = size * 0.14f).size(size * 0.34f).background(MaterialTheme.colorScheme.background, androidx.compose.foundation.shape.CircleShape).padding(2.dp)
        .background(ink.copy(alpha = 0.35f), androidx.compose.foundation.shape.CircleShape))
    Column(Modifier.padding(start = 8.dp, top = size * 0.58f), verticalArrangement = Arrangement.spacedBy(size * 0.08f)) {
        listOf(0.5f, 0.75f).forEach { Box(Modifier.fillMaxWidth(it).height(size * 0.08f).background(ink.copy(alpha = 0.45f), androidx.compose.foundation.shape.CircleShape)) }
    }
}

/** What one thing looks like, on you. */
@Composable
internal fun ShopPicture(item: ShopItem, me: Wearer, size: Dp) {
    when (item.kind) {
        "frame" -> Avatar(me.avatar, me.name, size, frame = item)
        "name", "font" -> Box(Modifier.height(size), contentAlignment = Alignment.Center) {
            Text(me.name, style = nameStyle(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp, textAlign = TextAlign.Center), mapOf(item.kind to item), moving = true),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        "profile" -> ThemeTile(item, size)
        "bubble" -> Box(Modifier.height(size), contentAlignment = Alignment.Center) { com.porch.app.ui.components.BubbleWords(item, "Hi!", small = if (size < 60.dp) 0.56f else 0.7f) }
        "effect" -> Box(Modifier.fillMaxWidth().height(size).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color(0xFF3B4A6B), Color(0xFF20263A))))) { CoverEffect(item, Modifier.fillMaxSize()) }
        else -> Column(Modifier.size(size * 1.3f, size), verticalArrangement = Arrangement.spacedBy(size * 0.06f, Alignment.CenterVertically)) {
            val text = (size.value * 0.18f).sp
            val pad = PaddingValues(horizontal = size * 0.16f, vertical = size * 0.06f)
            Text("Hi!", Modifier.clip(RoundedCornerShape(size * 0.24f)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(pad), fontSize = text, lineHeight = text * 1.3f, fontWeight = FontWeight.SemiBold)
            Text("Cha?", Modifier.align(Alignment.End).clip(RoundedCornerShape(size * 0.24f)).background(Brush.verticalGradient(item.shades.ifEmpty { listOf(Color.Gray) }.let { it + it.last() })).padding(pad),
                color = Color.White, fontSize = text, lineHeight = text * 1.3f, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Buy it, use it, or give it to a friend. Also opened from a chat's themes. */
@Composable
fun ShopSheet(item: ShopItem, shop: Shop, onDismiss: () -> Unit, onShop: (Shop) -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var to by remember { mutableStateOf<PickedPerson?>(null) }
    // Trying the same again keeps its number, so it can't be paid twice.
    val request = remember(item.id, to?.id) { java.util.UUID.randomUUID().toString() }
    PorchSheet(item.name, onDismiss = onDismiss) { close ->
        fun run(done: String?, work: suspend () -> Unit) {
            if (busy) return
            busy = true
            scope.launch {
                attempt { work() }
                    .onSuccess { attempt { loadShop() }.onSuccess(onShop); done?.let { AppState.toast(it) }; close {} }
                    .onFailure { AppState.toast(Errors.message(it)); attempt { loadShop() }.onSuccess(onShop) }
                busy = false
            }
        }
        ShopSheetBody(item, shop, to?.let { Wearer(it.name, it.username, it.avatar) } ?: Wearer(me.active.displayName, me.active.username, me.active.avatarUrl, me.active.coverUrl), to?.name, busy, me.staffRole == "owner",
            onBuy = { run(to?.let { "${it.name} got your gift" } ?: "${item.name} is yours") { Repo.buyShopItem(item.id, item.price, to?.id, request) } },
            onWear = { on -> run(null) { Repo.wearShopItem(item.kind, item.id.takeIf { on }) } },
            onGive = { if (to == null) picking = true else to = null },
            onOwner = { price, sale -> run("Saved") { Repo.ownerShopItem(item.id, price, sale) } })
    }
    if (picking) {
        val friends = com.porch.app.ui.chats.rememberFriends()
        PeoplePicker("Give it to", multi = false, from = friends.orEmpty(), onDismiss = { picking = false }) { to = it.first() }
    }
}

@Composable
internal fun ShopSheetBody(
    item: ShopItem, shop: Shop, who: Wearer, giftTo: String?, busy: Boolean, owner: Boolean,
    onBuy: () -> Unit, onWear: (Boolean) -> Unit, onGive: () -> Unit, onOwner: (Long, Boolean) -> Unit,
) {
    val enough = shop.balance >= item.price
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (item.kind == "theme") Box(Modifier.padding(vertical = Space.md)) { ThemeTalk(item, who) }
        else if (item.kind == "bubble") com.porch.app.ui.components.BubbleTalk(item, Modifier.padding(vertical = Space.md))
        // a theme colours the whole top of a profile and an effect falls over it: a small piece looked nothing like it
        else ShopPreview(who, (if (giftTo == null) shop.look() else emptyMap()) + (item.kind to item), whole = item.kind == "profile" || item.kind == "effect")
        Text(when { giftTo != null -> "$giftTo gets it at once and chooses if they use it."; item.kind == "theme" -> "Yours to keep, for any of your chats: open the chat, then Customize."; else -> (if (item.price == 0L) "Free for everyone, and yours to keep." else "Pay once and keep it.") },
            style = MaterialTheme.typography.bodyMedium, color = grey, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = Space.sm))
        if (giftTo != null) {
            DialogConfirm(onBuy, Modifier.fillMaxWidth(), enabled = !busy && enough && item.onSale) { Text(if (item.price == 0L) "Give it, free" else "Give for ${coins(item.price)} coins") }
            DialogCancel(onGive, Modifier.fillMaxWidth(), enabled = !busy) { Text("Back") }
        } else {
            if (!item.owned && item.onSale) key(item.id, item.price) {
                ShopPurchase(item.price, busy, enough, onBuy)
            }
            if (item.owned && item.kind != "theme") DialogConfirm({ onWear(!shop.wears(item)) }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (shop.wears(item)) "Take it off" else "Use it") }
            if (item.onSale) DialogCancel(onGive, Modifier.fillMaxWidth(), enabled = !busy && enough) { Text("Give to a friend") }
        }
        if (item.onSale && item.price > 0 && (giftTo != null || !item.owned || !enough)) Text(if (enough) "${coins(shop.balance - item.price)} left after this" else "You need ${coins(item.price - shop.balance)} more coins",
            style = MaterialTheme.typography.bodySmall, color = grey)
        if (owner && giftTo == null) {
            var price by remember(item.id, item.price) { mutableStateOf(item.price.toString()) }
            val n = price.toLongOrNull() ?: -1
            OutlinedTextField(price, { v -> price = v.filter { it in '0'..'9' }.take(7) }, Modifier.fillMaxWidth().padding(top = Space.md), singleLine = true, shape = RoundedCornerShape(14.dp),
                label = { Text("Price (only you see this)") }, leadingIcon = { CoinMark(24.dp) }, isError = n !in 1..1_000_000, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                DialogCancel({ onOwner(n, item.onSale) }, Modifier.weight(1f), enabled = !busy && n in 0..1_000_000 && n != item.price) { Text("Save price") }
                DialogCancel({ onOwner(item.price, !item.onSale) }, Modifier.weight(1f), enabled = !busy) { Text(if (item.onSale) "Hide from shop" else "Show in shop") }
            }
        }
    }
}

// The button retains its normal keyboard and accessibility click. The observer never consumes input
// or sends a purchase. Only a completed click can commit, including after a scroll cancels a hold.
@Composable
private fun ShopPurchase(price: Long, busy: Boolean, enough: Boolean, buy: () -> Unit) {
    var review by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    val offset = androidx.compose.animation.core.animateFloatAsState(pull, label = "button pull")
    val fill = androidx.compose.animation.core.animateFloatAsState(if (holding) 1f else 0f,
        androidx.compose.animation.core.tween(if (holding) 700 else 90, easing = androidx.compose.animation.core.LinearEasing), label = "hold")
    val label = if (price == 0L) "Get it free" else "Buy for ${coins(price)} coins"
    val watch = Modifier.pointerInput(price, busy, enough, review) {
        if (busy || !enough || review || price == 0L) return@pointerInput
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                ready = false
                holding = true
                pull = (down.position.x - size.width / 2f) * .035f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val p = event.changes.firstOrNull { it.id == down.id }
                    if (p == null || event.changes.size > 1 || p.position.x !in 0f..size.width.toFloat() ||
                        p.position.y !in 0f..size.height.toFloat()) break
                    if (!p.pressed) {
                        ready = p.uptimeMillis - down.uptimeMillis >= 700L
                        awaitPointerEvent(PointerEventPass.Final)
                        break
                    }
                    if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                }
                holding = false
                pull = 0f
                ready = false
            }
        } finally {
            holding = false
            pull = 0f
            ready = false
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(50))) {
        DialogConfirm({
            if (price == 0L || review || ready) {
                review = false
                buy()
            } else review = true
        }, Modifier.fillMaxWidth().then(watch), enabled = !busy && enough) {
            if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(if (review) "Confirm · $label" else label, modifier = Modifier.graphicsLayer { translationX = offset.value })
        }
        if (holding) Box(Modifier.matchParentSize().graphicsLayer {
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
            scaleX = fill.value
        }.background(Color.White.copy(alpha = .2f)))
    }
    if (review && !busy) DialogCancel({ review = false }, Modifier.fillMaxWidth()) { Text("Cancel") }
    else if (price > 0L && enough && !busy) Text("Hold and release to buy, or tap twice to confirm.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * The collections, one after the other. Neighbours with a single thing here (the matching sets, one of each kind)
 * share a heading (null), or every row would hold one card and nothing else. The website does the same (shopGroups.js).
 */
internal fun shopGroups(list: List<ShopItem>, together: Boolean = true): List<Pair<String?, List<ShopItem>>> {
    val packs = list.groupBy { it.pack }.toList()
    val out = mutableListOf<Pair<String?, List<ShopItem>>>()
    var n = 0
    while (n < packs.size) {
        val alone = if (together) packs.drop(n).takeWhile { (pack, things) -> pack.isNotEmpty() && things.size == 1 } else emptyList()
        if (alone.size > 1) { out += null to alone.flatMap { it.second }; n += alone.size }
        else { out += packs[n]; n++ }
    }
    return out
}
