package com.porch.app.notify

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * Many phones (Infinix, Tecno, Xiaomi, Oppo, Vivo, Huawei…) stop apps in the background to save
 * battery, so messages and notifications arrive late or not at all. Android lets an app *ask*
 * to be left alone; the person always decides in Android's own screen. Nothing is changed silently.
 */
object BackgroundRun {
    /** Android's battery saver leaves Porch alone. */
    fun allowed(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

    /** Android's "Let Porch run in the background?" question, or its battery list if that can't open. */
    fun ask(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        val tries = listOf(direct, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appDetails(context))
        open(context, tries)
    }

    /** Phones from these makers also have their own "Auto-start" or "App launch" switch. */
    val hasAutoStart: Boolean
        get() = Build.MANUFACTURER.lowercase() in setOf("infinix", "tecno", "itel", "xiaomi", "redmi", "poco", "oppo", "realme",
            "oneplus", "vivo", "iqoo", "huawei", "honor", "asus", "letv", "meizu")

    /** Opens the maker's auto-start screen when we know where it is, otherwise Porch's app info. */
    fun openAutoStart(context: Context) {
        val screens = listOf(
            "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity",           // Infinix, Tecno, itel
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity", // Xiaomi
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity", // Oppo, Realme
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oplus.battery" to "com.oplus.startupapp.view.StartupAppListActivity",
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity", // Vivo
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity", // Huawei
            "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity", // Honor
            "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
        ).map { (pkg, cls) -> Intent().setComponent(ComponentName(pkg, cls)) }
        open(context, screens + appDetails(context))
    }

    private fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    private fun open(context: Context, tries: List<Intent>) {
        for (i in tries) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(i) }.isSuccess) return
        }
    }

    private const val PREFS = "background_run"

    fun askedBefore(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("asked", false)
    fun markAsked(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("asked", true).apply()
}

/** Asked once, after signing in, when Android may stop Porch in the background. Settings → Notifications has it too. */
@Composable
fun BackgroundRunPrompt() {
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    // a few seconds in, after Android's "Allow notifications?" question
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(4000)
        show = !BackgroundRun.allowed(context) && !BackgroundRun.askedBefore(context)
    }
    if (!show) return
    fun close() { show = false; BackgroundRun.markAsked(context) }
    PorchDialog(
        onDismissRequest = { close() },
        title = { Text("Get messages on time") },
        text = {
            Column {
                Text("Your phone may stop Porch in the background to save battery, so messages and notifications can arrive late or not at all.")
                Spacer(Modifier.height(8.dp))
                Text("Tap Allow, then choose Allow (or \"Don't optimise\") in the next screen. Porch only wakes up when something arrives.")
                if (BackgroundRun.hasAutoStart) {
                    Spacer(Modifier.height(8.dp))
                    Text("On this phone, also turn on Auto-start for Porch in Settings → Notifications → Keep Porch running.")
                }
            }
        },
        confirmButton = { DialogConfirm(onClick = { close(); BackgroundRun.ask(context) }) { Text("Allow") } },
        dismissButton = { DialogCancel(onClick = { close() }) { Text("Not now") } },
    )
}
