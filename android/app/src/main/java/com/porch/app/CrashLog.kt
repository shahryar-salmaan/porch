package com.porch.app

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import android.content.Context
import android.content.Intent
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.io.File

/**
 * When Porch crashes, the technical details (which line of code failed; no messages,
 * names or anything you typed) are kept on this phone. Next time you open Porch it asks
 * whether to share them with the developer. Nothing is sent unless you choose to.
 */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = android.util.Log.getStackTraceString(error).take(12_000)
                file(app).writeText(
                    "Porch ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), Android ${android.os.Build.VERSION.RELEASE} " +
                        "(API ${android.os.Build.VERSION.SDK_INT}), ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
                        "Thread: ${thread.name}\n\n$trace",
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun take(context: Context): String? {
        val f = file(context)
        if (!f.exists()) return null
        return runCatching { f.readText() }.getOrNull().also { f.delete() }
    }
}

/** After a crash: "Porch closed unexpectedly" with a button to share the details. */
@Composable
fun CrashReportPrompt() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.take(context)) }
    val text = report ?: return
    PorchDialog(
        onDismissRequest = { report = null },
        title = { Text("Porch closed unexpectedly") },
        text = { Text("Sorry about that. You can share the technical details with the developer so it can be fixed. They only say where the app failed, not your messages.") },
        confirmButton = {
            DialogConfirm(onClick = {
                report = null
                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Porch crash report")
                    .putExtra(Intent.EXTRA_TEXT, text)
                runCatching { context.startActivity(Intent.createChooser(send, "Share crash details").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Text("Share details") }
        },
        dismissButton = { DialogCancel(onClick = { report = null }) { Text("Not now") } },
    )
}
