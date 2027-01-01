package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.ProfileLook
import com.porch.app.data.Repo
import com.porch.app.data.Shop
import com.porch.app.data.ShopItem
import com.porch.app.data.attempt
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.Looks
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Used on the main thread. Recover once, after all rapid taps have been saved. */
internal class StyleSaves {
    private var revision = 0L
    private var pending = 0
    private var recover = false
    fun beginRead() = ++revision
    fun accepts(ticket: Long) = pending == 0 && revision == ticket
    fun start() { revision++; pending++ }
    fun finish(failed: Boolean): Boolean {
        recover = recover || failed
        pending--
        if (pending != 0 || !recover) return false
        recover = false
        return true
    }
}

/** What a profile wears; a chat theme belongs to a chat. */
private val styleKinds = listOf("frame", "font", "name", "profile", "effect", "bubble")

/** Your style: put on and take off what you have from the shop, from your own profile. [onShop] null: no way to the shop from here. */
@Composable
fun MyStyleSheet(onShop: (() -> Unit)?, onDismiss: () -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    val turn = remember { Mutex() }   // quick taps are saved one after another, in order
    var shop by com.porch.app.ui.components.rememberLast<Shop?>("shop", null)
    var error by remember { mutableStateOf<String?>(null) }
    val saves = remember(me.id) { StyleSaves() }
    suspend fun refresh() {
        val ticket = saves.beginRead()
        // loadShop publishes immediately. Fetch first and publish only if this is still the latest read.
        val result = attempt { Repo.myShop() }
        if (AppState.me?.id != me.id || !saves.accepts(ticket)) return
        result.onSuccess {
            shop = it
            error = null
            lastBalance = it.balance
            Looks.learn(it.items)
            Looks.set(me.id, ProfileLook(me.id, it.wears))
        }.onFailure {
            error = Errors.message(it)
            if (shop != null) AppState.toast(Errors.message(it))
        }
    }
    LaunchedEffect(me.id) { refresh() }
    fun wear(kind: String, item: ShopItem?) {
        val now = shop ?: return
        if (now.wears[kind] == item?.id) return
        // shows at once, everywhere; the database has the last word
        val next = now.copy(wears = if (item == null) now.wears - kind else now.wears + (kind to item.id))
        shop = next; Looks.set(me.id, ProfileLook(me.id, next.wears)); saves.start()
        scope.launch {
            val done = turn.withLock { attempt { Repo.wearShopItem(kind, item?.id) } }
            done.onFailure { AppState.toast(Errors.message(it)) }
            if (saves.finish(done.isFailure)) refresh()
        }
    }
    PorchSheet("Your style", onDismiss = onDismiss) { close ->
        MyStyleBody(shop, error, Wearer(me.active.displayName, me.active.username, me.active.avatarUrl, me.active.coverUrl), ::wear, onShop?.let { go -> { close(go) } })
    }
}

@Composable
internal fun MyStyleBody(shop: Shop?, error: String?, who: Wearer, onWear: (String, ShopItem?) -> Unit, onShop: (() -> Unit)?) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (shop == null) { if (error == null) com.porch.app.ui.settings.ListLoading(4) else Text(error, Modifier.padding(vertical = Space.xl), color = grey); return@Column }
        ShopPreview(who, shop.look())
        shop.look()["bubble"]?.let { com.porch.app.ui.components.BubbleWords(it, "This is how I write", Modifier.align(Alignment.End)) }
        val mine = shop.items.filter { it.owned && it.kind in styleKinds }
        if (mine.isEmpty()) Text("Nothing here yet. Get hats, fonts and colours in the shop, then change them here any time.",
            Modifier.fillMaxWidth().padding(Space.md), color = grey, textAlign = TextAlign.Center)
        shopKinds.filter { k -> k.id in styleKinds && mine.any { it.kind == k.id } }.forEach { k ->
            Text(k.label, Modifier.padding(top = Space.sm), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            (listOf<ShopItem?>(null) + mine.filter { it.kind == k.id }).chunked(4).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    row.forEach { i ->
                        val on = shop.wears[k.id] == i?.id
                        val shape = RoundedCornerShape(16.dp)
                        Column(Modifier.weight(1f).fillMaxHeight().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(2.dp, if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, shape)
                            .selectable(on, role = Role.RadioButton) { onWear(k.id, i) }.padding(horizontal = 6.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            if (i == null) Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(40.dp).border(1.5.dp, grey.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Close, null, Modifier.size(18.dp), tint = grey) }
                            } else ShopPicture(i, who, 52.dp)
                            Text(i?.name ?: "None", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (onShop != null) DialogConfirm(onShop, Modifier.fillMaxWidth().padding(top = Space.sm)) { Text(if (mine.isEmpty()) "Open the shop" else "Get more in the shop") }
    }
}
