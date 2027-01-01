package com.porch.app.calls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.CallActivity
import com.porch.app.data.CallPerson
import com.porch.app.data.ChatCall
import com.porch.app.data.ChatMember
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.delay

private val Green = Color(0xFF23834A)
private val Red = Color(0xFFC8412F)

/** "Calling…", "2:07", "No answer": the same words as on the website. */
fun callWords(c: Call, seconds: Long): String = when (c.phase) {
    CallPhase.Calling -> if (c.rings) "Ringing…" else "Calling…"
    CallPhase.Ringing -> "Voice call on Porch"
    CallPhase.Connecting -> "Connecting…"
    CallPhase.Talking -> if (c.weak) "Reconnecting…" else callTime(seconds)
    CallPhase.Over -> when (c.end) {
        CallEnd.Missed -> "No answer"
        CallEnd.Elsewhere -> "Answered on another device"
        CallEnd.Lost -> "The connection was lost"
        null -> "Call ended" + (c.lasted?.let { " · " + callTime(it) } ?: "")
    }
}

@Composable
private fun secondsOf(c: Call): Long {
    fun at() = c.since?.let { (android.os.SystemClock.elapsedRealtime() - it) / 1000 } ?: 0
    var s by remember(c.since) { mutableLongStateOf(at()) }
    LaunchedEffect(c.since, c.phase) { while (c.phase == CallPhase.Talking) { s = at(); delay(500) } }
    return s
}

@Composable
fun CallScreen(c: Call, onAnswer: () -> Unit, onEnd: () -> Unit, onMute: (Boolean) -> Unit, onRoute: (CallRoute) -> Unit, onSmaller: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = Color(0xFF14110F), contentColor = Color.White) {
        Column(Modifier.background(Brush.verticalGradient(listOf(Color(0xFF3A2619), Color(0xFF14110F)))).safeDrawingPadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(56.dp)) {
                if (c.phase != CallPhase.Ringing) IconButton(onSmaller, Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) { Icon(PorchIcons.Down, "Back to Porch") }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 560
                Box(Modifier.size(if (short) 96.dp else 190.dp), contentAlignment = Alignment.Center) {
                    if (!short && (c.phase == CallPhase.Ringing || c.phase == CallPhase.Calling)) Waves()
                    Avatar(c.person.avatarUrl, c.person.displayName, if (short) 84.dp else 128.dp, id = c.person.id)
                }
                Text(c.person.displayName, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(callWords(c, secondsOf(c)), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
                Text(if (c.theyMuted && c.phase == CallPhase.Talking) "Their microphone is off" else " ", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f))
            }
            Row(Modifier.fillMaxWidth().widthIn(max = 420.dp).padding(horizontal = 20.dp).padding(bottom = 36.dp, top = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                when {
                    c.phase == CallPhase.Ringing -> {
                        Round(PorchIcons.Call, "Decline", Red, turned = true, onClick = onEnd)
                        Round(PorchIcons.Call, "Answer", Green, onClick = onAnswer)
                    }
                    c.on -> {
                        Round(if (c.muted) PorchIcons.MicOff else PorchIcons.Mic, if (c.muted) "Unmute" else "Mute", on = c.muted) { onMute(!c.muted) }
                        SoundButton(c, onRoute)
                        Round(PorchIcons.Call, "End", Red, turned = true, onClick = onEnd)
                    }
                    else -> Spacer(Modifier.height(100.dp))
                }
            }
        }
    }
}

@Composable
private fun SoundButton(c: Call, onRoute: (CallRoute) -> Unit) {
    val headphones = c.routes.any { it == CallRoute.Bluetooth || it == CallRoute.Headset }
    var open by remember { mutableStateOf(false) }
    Box {
        val sign = when (c.route) { CallRoute.Bluetooth -> PorchIcons.Bluetooth; CallRoute.Headset -> PorchIcons.Headphones; else -> PorchIcons.Speaker }
        Round(sign, if (headphones) routeName(c.route) else "Speaker", on = c.route == CallRoute.Speaker) {
            if (headphones) open = true else onRoute(if (c.route == CallRoute.Speaker) CallRoute.Phone else CallRoute.Speaker)
        }
        DropdownMenu(open, { open = false }) {
            c.routes.forEach { r -> DropdownMenuItem(text = { Text(routeName(r)) }, onClick = { open = false; onRoute(r) }, trailingIcon = { if (r == c.route) Icon(PorchIcons.Check, null) }) }
        }
    }
}
private fun routeName(r: CallRoute) = when (r) { CallRoute.Phone -> "Phone"; CallRoute.Speaker -> "Speaker"; CallRoute.Headset -> "Headphones"; CallRoute.Bluetooth -> "Bluetooth" }

@Composable
private fun Round(icon: ImageVector, words: String, color: Color? = null, turned: Boolean = false, on: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.widthIn(min = 92.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = color ?: if (on) Color.White else Color.White.copy(alpha = 0.16f), contentColor = if (on && color == null) Color(0xFF14110F) else Color.White, modifier = Modifier.size(68.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(28.dp).graphicsLayer { rotationZ = if (turned) 135f else 0f }) }
        }
        Text(words, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
    }
}

@Composable
private fun Waves() {
    if (com.porch.app.data.SlowPhone.yes) return
    val go = rememberInfiniteTransition(label = "waves").animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "wave")
    Box(Modifier.size(190.dp).drawBehind {
        for (k in 0..1) { val t = (go.value + k * 0.5f) % 1f; drawCircle(Color.White.copy(alpha = 0.16f * (1 - t)), radius = 64.dp.toPx() + 31.dp.toPx() * t) }
    })
}

/** Everything in Porch, with a green bar above it while a call goes on: tap it to go back to the call. */
@Composable
fun WithCallBar(content: @Composable () -> Unit) {
    val call by Calls.now.collectAsState()
    val c = call?.takeIf { it.on && it.phase != CallPhase.Ringing }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        AnimatedVisibility(c != null, enter = expandVertically(), exit = shrinkVertically()) {
            val shown = c ?: return@AnimatedVisibility
            Row(Modifier.fillMaxWidth().background(Green).clickable(role = Role.Button) { CallActivity.show(context) }.statusBarsPadding().heightIn(min = 40.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(PorchIcons.Call, null, Modifier.size(16.dp), tint = Color.White)
                Text("${shown.person.displayName} · ${callWords(shown, secondsOf(shown))}", Modifier.padding(start = 8.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.weight(1f).then(if (c != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { content() }
    }
}

/** Calls the other person of a chat; null when that isn't possible (a group, a bot, a request, the owner's view). */
@Composable
fun rememberCaller(chatId: String, kind: String?, members: List<ChatMember>, me: String): (() -> Unit)? {
    val context = LocalContext.current
    val other = members.singleOrNull { it.profileId != me }?.profile
    if (kind != "direct" || !Calls.available || other == null || other.isBot || members.size != 2 || members.any { it.requestState != "open" }) return null
    return remember(chatId, other) { { if (Calls.now.value?.on == true) CallActivity.show(context) else CallActivity.dial(context, chatId, CallPerson(other.id, other.displayName, other.avatarUrl)) } }
}

/** For "Call back" on the line of a missed call. */
val LocalCaller = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun CallButton(call: (() -> Unit)?) {
    if (call != null) IconButton(call, Modifier.size(48.dp)) { Icon(PorchIcons.Call, "Voice call", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** The line a call leaves in the chat: what happened and when, and one press to call again. */
@Composable
fun CallLine(call: ChatCall, mine: Boolean, time: String, click: Modifier) {
    val missed = call.result != "answered"
    val again = LocalCaller.current.takeIf { missed }
    val tint = if (!missed) Green else if (mine) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    val words = if (!missed) "Voice call" else if (mine) "No answer" else "Missed voice call"
    val under = listOfNotNull(if (missed) null else callTime(call.seconds ?: 0), time).joinToString(" · ")
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(20.dp), modifier = Modifier.then(if (again != null) Modifier.width(232.dp) else Modifier.widthIn(max = 260.dp)).then(click)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(tint.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(PorchIcons.Call, null, Modifier.size(21.dp).graphicsLayer { rotationZ = if (missed) 135f else 0f }, tint = tint)
                }
                Column(Modifier.padding(start = 12.dp, end = 4.dp)) {
                    Text(words, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(under, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            if (again != null) Row(
                Modifier.padding(top = 11.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)).clickable(role = Role.Button, onClick = again),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PorchIcons.Call, null, Modifier.size(16.dp))
                Text(if (mine) "Call again" else "Call back", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 7.dp))
            }
        }
    }
}
