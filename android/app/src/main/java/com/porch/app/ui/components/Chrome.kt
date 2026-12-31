package com.porch.app.ui.components

import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The app's frame: the bar at the top of each screen and the tab bar at the
 * bottom. Flat, quiet and the same everywhere, like Instagram and Threads.
 */

/**
 * The bar at the top of a screen. Same colour as the page (no grey tint when
 * scrolling); a hairline fades in under it once the page is scrolled.
 * [big] is for the main tabs (Chats, Friends...): a bold title on the left.
 */
@Composable
fun PorchTopBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
    big: Boolean = false,
) {
    val bg = MaterialTheme.colorScheme.background
    val scrolled = (scrollBehavior?.state?.overlappedFraction ?: 0f) > 0.01f ||
        (scrollBehavior?.state?.contentOffset ?: 0f) < -1f
    val line by animateFloatAsState(if (scrolled) 1f else 0f, tween(180), label = "line")
    Column {
        TopAppBar(
            title = {
                androidx.compose.material3.ProvideTextStyle(
                    if (big) MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
                    else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp, letterSpacing = (-0.2).sp),
                ) { title() }
            },
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = bg, scrolledContainerColor = bg),
        )
        HorizontalDivider(Modifier.alpha(line), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Title that never wraps onto two lines: long text gets a bit smaller, then "…". */
@Composable
fun BarTitle(text: String) {
    val style = androidx.compose.material3.LocalTextStyle.current
    val shrink = when {
        text.length > 20 -> 0.78f
        text.length > 14 -> 0.88f
        else -> 1f
    }
    val size = style.fontSize * shrink
    androidx.compose.foundation.text.BasicText(
        text, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = style.merge(color = style.color.takeOrElse { androidx.compose.material3.LocalContentColor.current }, fontSize = size),
        // next to several buttons there may be less room still: a little smaller before cutting it off
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = size * 0.65f, maxFontSize = size, stepSize = 0.5.sp),
    )
}

data class NavTab(val key: Any, val label: String, val icon: ImageVector, val selectedIcon: ImageVector, val badge: Int = 0)

/** Height of the bottom tab bar, not counting the phone's own navigation area. */
val TabBarHeight = 56.dp

/**
 * The bottom tab bar: icons only, no labels, a hairline on top. The chosen
 * icon is filled and gives a small bounce; tapping it again scrolls to the top.
 */
@Composable
fun PorchTabBar(tabs: List<NavTab>, selected: Any?, onSelect: (NavTab) -> Unit, avatarFor: Any? = null) {
    val me = com.porch.app.data.AppState.me?.active
    Column(Modifier.background(MaterialTheme.colorScheme.background)) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).height(TabBarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { t ->
                val on = t.key == selected
                val source = remember { MutableInteractionSource() }
                val press = pressedScale(source, 0.85f)
                val bounce = remember { Animatable(1f) }
                LaunchedEffect(on) {
                    if (on) { bounce.snapTo(0.8f); bounce.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium)) }
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(interactionSource = source, indication = null, role = Role.Tab) { onSelect(t) }
                        .semantics { contentDescription = t.label + if (t.badge > 0) ", ${t.badge} new" else ""; this.selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.scale(press * bounce.value)) {
                        AnimatedContent(
                            on,
                            transitionSpec = { (fadeIn(tween(120)) + scaleIn(tween(160), 0.85f)) togetherWith fadeOut(tween(90)) },
                            label = "tab",
                        ) { isOn ->
                            // Your own picture for the Profile tab, with a ring when chosen.
                            if (t.key == avatarFor && me != null) Box(
                                Modifier.size(29.dp).border(if (isOn) 2.dp else 0.dp,
                                    if (isOn) MaterialTheme.colorScheme.onBackground else androidx.compose.ui.graphics.Color.Transparent, CircleShape).padding(3.dp),
                            ) { Avatar(me.avatarUrl, me.displayName, 23.dp, id = me.id) }
                            else Icon(
                                if (isOn) t.selectedIcon else t.icon, null, Modifier.size(27.dp),
                                tint = if (isOn) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (t.badge > 0) CountBadge(t.badge, Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-5).dp).clearAndSetSemantics { })
                    }
                }
            }
        }
    }
}

/** A small red counter (1, 2 ... 99+) that pops in when it appears. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    AnimatedContent(
        count,
        transitionSpec = { scaleIn(spring(dampingRatio = 0.5f)) togetherWith scaleOut(tween(80)) },
        modifier = modifier,
        label = "badge",
    ) { n ->
        Box(
            Modifier.defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                .background(MaterialTheme.colorScheme.background, RoundedCornerShape(50)).padding(2.dp)
                .background(com.porch.app.ui.theme.LikeRed, RoundedCornerShape(50)).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (n > 99) "99+" else "$n", color = androidx.compose.ui.graphics.Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, lineHeight = 12.sp)
        }
    }
}

/** A tiny dot (for "something new" without a number). */
@Composable
fun Dot(modifier: Modifier = Modifier) =
    Box(modifier.size(8.dp).background(com.porch.app.ui.theme.LikeRed, CircleShape))

/**
 * Small rounded tabs in a row ("For You  Following  Friends"). The chosen one
 * is filled; the fill slides between them instead of jumping.
 */
@Composable
fun PillTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, badges: List<Int> = emptyList()) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState((selected - 1).coerceAtLeast(0))
    val ink = MaterialTheme.colorScheme.onBackground
    val last = remember { mutableIntStateOf(selected) }
    val from = remember(selected) { last.intValue }
    val slide = remember(selected) { Animatable(if (from == selected) 1f else 0f) }
    LaunchedEffect(selected) {
        last.intValue = selected
        if (from != selected) slide.animateTo(1f, tween(220))
    }
    // Use actual measured widths, including count badges. Read offsets at draw time while scrolling.
    androidx.compose.foundation.lazy.LazyRow(
        modifier.fillMaxWidth().drawBehind {
            val layout = list.layoutInfo
            val end = layout.visibleItemsInfo.firstOrNull { it.index == selected } ?: return@drawBehind
            val start = layout.visibleItemsInfo.firstOrNull { it.index == from } ?: end
            val t = slide.value
            val width = start.size + (end.size - start.size) * t
            val left = start.offset + (end.offset - start.offset) * t - layout.viewportStartOffset
            val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - left - width else left
            val y = 8.dp.toPx()
            val height = (size.height - 2 * y).coerceAtLeast(0f)
            drawRoundRect(ink, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Size(width, height),
                androidx.compose.ui.geometry.CornerRadius(height / 2))
        },
        state = list,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        items(labels.size) { i ->
            val on = i == selected
            val fg by androidx.compose.animation.animateColorAsState(
                if (on) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground, tween(180), label = "fg")
            val border by androidx.compose.animation.animateColorAsState(
                if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outlineVariant, tween(180), label = "border")
            val source = remember { MutableInteractionSource() }
            val press = pressedScale(source, 0.94f)
            Row(
                Modifier.scale(press)
                    .clip(RoundedCornerShape(50))
                    .androidxBorder(if (on) androidx.compose.ui.graphics.Color.Transparent else border)
                    .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), role = Role.Tab) { onSelect(i) }
                    .semantics { this.selected = on }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(labels[i], color = fg, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp))
                val b = badges.getOrNull(i) ?: 0
                if (b > 0) {
                    androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                    Box(Modifier.background(com.porch.app.ui.theme.LikeRed, RoundedCornerShape(50)).padding(horizontal = 6.dp)) {
                        Text(if (b > 99) "99+" else "$b", color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun Modifier.androidxBorder(color: androidx.compose.ui.graphics.Color) =
    this.then(Modifier.border(1.dp, color, RoundedCornerShape(50)))

/** A soft grey search bar with a magnifier and a clear button (no outline box). */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch() }),
        modifier = modifier.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PorchIcons.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    inner()
                }
                androidx.compose.animation.AnimatedVisibility(value.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .clickable(role = Role.Button) { onValueChange("") }.semantics { contentDescription = "Clear search" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(20.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(PorchIcons.Close, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.surfaceContainerHigh)
                        }
                    }
                }
            }
        },
    )
}
