package com.porch.app.ui.chats

import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A chat's colour theme, like Messenger: your bubbles take its colours. The same list is
 * on the website (src/lib/chatStyle.js) and in the database (migration 019).
 */
data class ChatTheme(val key: String?, val name: String, val a: Color, val b: Color) {
    val brush: Brush get() = Brush.verticalGradient(listOf(a, b))
    val accent: Color get() = b
}

object ChatStyle {
    const val QUICK_DEFAULT = "❤️"
    val themes = listOf(
        ChatTheme(null, "Classic", Color(0xFF141414), Color(0xFF141414)),
        ChatTheme("sunset", "Sunset", Color(0xFFFF8A3D), Color(0xFFE8436F)),
        ChatTheme("ocean", "Ocean", Color(0xFF00B4DB), Color(0xFF2F6FED)),
        ChatTheme("forest", "Forest", Color(0xFF34B36B), Color(0xFF0F766E)),
        ChatTheme("berry", "Berry", Color(0xFFD6336C), Color(0xFF7B2CBF)),
        ChatTheme("lavender", "Lavender", Color(0xFFB79CFF), Color(0xFF7C5CE0)),
        ChatTheme("candy", "Candy", Color(0xFFFF9A8B), Color(0xFFFF5FA2)),
        ChatTheme("midnight", "Midnight", Color(0xFF4B5D8A), Color(0xFF1E2A4A)),
        ChatTheme("mono", "Mono", Color(0xFF6B6B6B), Color(0xFF2A2A2A)),
        ChatTheme("gold", "Gold", Color(0xFFD9920A), Color(0xFFB45F00)),
        ChatTheme("love", "Love", Color(0xFFFF5C7A), Color(0xFFC9184A)),
    )
    /** The chat's theme, or null for Classic (the app's own colours). */
    fun of(key: String?, shop: Map<String, com.porch.app.data.ShopItem> = emptyMap()): ChatTheme? =
        key?.let { k -> themes.firstOrNull { it.key == k } ?: shop[k]?.let(::fromShop) }
    /** A theme from the coin shop (109). */
    fun fromShop(i: com.porch.app.data.ShopItem): ChatTheme? = if (i.kind != "theme" || i.shades.size < 2) null else ChatTheme(i.id, i.name, i.shades[0], i.shades[1])
}

/** The open chat's theme (null: Classic). */
val LocalChatTheme = staticCompositionLocalOf<ChatTheme?> { null }

/** Theme, quick reaction and nicknames for one chat, in one sheet (like Messenger's "Customize"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeChatSheet(
    theme: String?,
    quick: String?,
    onTheme: (String?) -> Unit,
    onQuick: () -> Unit,
    onNicknames: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Themes from the coin shop: yours, and the ones you can buy (with their price).
    var shop by remember { mutableStateOf<com.porch.app.data.Shop?>(null) }
    var buying by remember { mutableStateOf<com.porch.app.data.ShopItem?>(null) }
    LaunchedEffect(Unit) { com.porch.app.data.attempt { com.porch.app.ui.apps.loadShop() }.onSuccess { shop = it } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Customize chat", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(16.dp))
            Text("Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(GridCells.Adaptive(52.dp), Modifier.heightIn(max = 300.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(ChatStyle.themes, key = { it.key ?: "classic" }) { t ->
                    val on = t.key == theme
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(48.dp)
                                .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape).padding(4.dp) else Modifier)
                                .clip(CircleShape)
                                .background(if (t.key == null) Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary)) else t.brush)
                                .clickable(role = Role.RadioButton) { onTheme(t.key) }
                                .semantics { contentDescription = "${t.name} theme" + if (on) ", chosen" else "" },
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(PorchIcons.Check, null, tint = if (t.key == null) MaterialTheme.colorScheme.onPrimary else Color.White) }
                        Text(t.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                shop?.items.orEmpty().filter { it.kind == "theme" && (it.owned || it.onSale) }.forEach { i ->
                    val t = ChatStyle.fromShop(i) ?: return@forEach
                    item(key = "shop-" + i.id) {
                        val on = t.key == theme
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(48.dp)
                                    .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape).padding(4.dp) else Modifier)
                                    .clip(CircleShape).background(t.brush)
                                    .clickable(role = Role.RadioButton) { if (i.owned) onTheme(i.id) else buying = i }
                                    .semantics { contentDescription = "${t.name} theme" + if (on) ", chosen" else if (!i.owned) ", ${i.price} coins" else "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) Icon(PorchIcons.Check, null, tint = Color.White)
                                else if (!i.owned) Text("${i.price}", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                            Text(t.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ListItem(
                headlineContent = { Text("Quick reaction") },
                supportingContent = { Text("The button next to the message box") },
                trailingContent = { com.porch.app.ui.components.Emoji(quick ?: ChatStyle.QUICK_DEFAULT, 30.dp) },
                modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onQuick),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
            ListItem(
                headlineContent = { Text("Nicknames") },
                leadingContent = { Icon(PorchIcons.IdCard, null) },
                trailingContent = { Icon(PorchIcons.Right, null) },
                modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onNicknames),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
    }
    buying?.let { b -> com.porch.app.ui.apps.ShopSheet(shop?.items?.firstOrNull { it.id == b.id } ?: b, shop ?: return@let, onDismiss = { buying = null }) { shop = it } }
}
