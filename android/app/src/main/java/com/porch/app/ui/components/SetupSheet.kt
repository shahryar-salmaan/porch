package com.porch.app.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.porch.app.notify.ChatHeads
import com.porch.app.notify.Notifier
import com.porch.app.notify.PushTokens
import com.porch.app.ui.theme.Space

/**
 * "Get the most out of Porch": notifications and chat heads, in one friendly place.
 * Shown only while one of them is off, at most three times, a week apart.
 */
object Setup {
    private const val PREFS = "setup_sheet"
    private const val WEEK = 7L * 24 * 3600_000

    fun needed(context: Context): Boolean = !Notifier.canNotify(context) || !ChatHeads.active(context)

    fun shouldShow(context: Context): Boolean {
        if (!needed(context)) return false
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val times = p.getInt("times", 0)
        return times < 3 && System.currentTimeMillis() - p.getLong("last", 0) > WEEK
    }

    fun markShown(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putInt("times", p.getInt("times", 0) + 1).putLong("last", System.currentTimeMillis()).apply()
    }

    /** Opens Android's page for Porch's notifications (when the permission can't be asked again). */
    fun openNotificationSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Sends the person to "Display over other apps"; chat heads switch on when they come back allowed. */
    fun askChatHeads(context: Context) {
        if (ChatHeads.canDraw(context)) { ChatHeads.setEnabled(context, true); return }
        context.getSharedPreferences("chat_heads", Context.MODE_PRIVATE).edit().putBoolean("pending", true).apply()
        runCatching { context.startActivity(ChatHeads.permissionIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Back from Android's settings: if they allowed it, chat heads go on. Returns true when that happened. */
    fun finishPending(context: Context): Boolean {
        val p = context.getSharedPreferences("chat_heads", Context.MODE_PRIVATE)
        if (!p.getBoolean("pending", false) || !ChatHeads.canDraw(context)) return false
        p.edit().putBoolean("pending", false).apply()
        ChatHeads.setEnabled(context, true)
        return true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var notifyOn by remember { mutableStateOf(Notifier.canNotify(context)) }
    var headsOn by remember { mutableStateOf(ChatHeads.active(context)) }
    var asked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        PushTokens.register(context)
        notifyOn = Notifier.canNotify(context)
        // Said no before: Android won't ask again, so open its settings page instead.
        if (!notifyOn && asked) Setup.openNotificationSettings(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        Setup.finishPending(context)
        notifyOn = Notifier.canNotify(context)
        headsOn = ChatHeads.active(context)
        if (notifyOn && headsOn) onDismiss()
    }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = Space.xl).navigationBarsPadding().padding(bottom = Space.lg)) {
            Text("Never miss a message", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(Space.xs))
            Text("Two quick settings make chatting on Porch feel instant.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.xl))
            SetupRow(
                Icons.Outlined.NotificationsActive, "Notifications",
                "New messages, friend requests and replies. Choose exactly which in Settings.",
                done = notifyOn,
            ) {
                if (Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                else Setup.openNotificationSettings(context)
            }
            Spacer(Modifier.height(Space.lg))
            SetupRow(
                Icons.Outlined.ChatBubbleOutline, "Chat heads",
                "Round pictures of your friends float over other apps. Tap one to reply without leaving what you're doing. " +
                    "Android will ask you to allow \"Display over other apps\".",
                done = headsOn,
            ) { Setup.askChatHeads(context) }
            Spacer(Modifier.height(Space.xl))
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (notifyOn && headsOn) "Done" else "Not now")
            }
        }
    }
}

@Composable
private fun SetupRow(icon: ImageVector, title: String, text: String, done: Boolean, onTurnOn: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.sm))
            if (done) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
                Text("On", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            } else if (title == "Notifications") Button(onClick = onTurnOn) { Text("Turn on") }
            else FilledTonalButton(onClick = onTurnOn) { Text("Turn on") }
        }
    }
}
