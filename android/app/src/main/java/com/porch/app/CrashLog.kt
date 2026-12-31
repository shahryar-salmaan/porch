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

    private fun kept(context: Context) = File(context.filesDir, "kept_crash.txt")

    /** The details of a crash nobody was asked about yet. They stay on the phone until they are sent, or a newer crash comes. */
    fun take(context: Context): String? {
        val f = file(context)
        if (!f.exists()) return null
        return runCatching { f.readText().also { kept(context).writeText(it) } }.getOrNull().also { f.delete() }
    }
    /** Still here after "Not now": Settings → Report a problem offers them again. */
    fun waiting(context: Context): String? = runCatching { kept(context).takeIf { it.exists() }?.readText() }.getOrNull()
    fun sent(context: Context) { kept(context).delete() }

    /** To the people who look after problems (Staff tools → Problems). */
    suspend fun send(context: Context, text: String): Result<Unit> = com.porch.app.data.attempt {
        com.porch.app.data.Problems.send(checkNotNull(com.porch.app.data.AppState.me).id, "problem", shortCrash(text), emptyList())
    }.onSuccess { sent(context) }

    /** The phone's own Share list, for someone who isn't signed in. */
    fun share(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Porch crash report").putExtra(Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(Intent.createChooser(send, "Share crash details").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/**
 * A crash in at most [most] letters, as a problem report may be: which phone, and of every error what it was and the first
 * lines where it happened, the real cause (the last one) with the most. What an error quotes from an answer of the server is
 * left out: that could be somebody's words.
 */
internal fun shortCrash(text: String, most: Int = 1900): String {
    val lines = text.lines()
    val top = lines.takeWhile { it.isNotBlank() }
    val errors = mutableListOf<MutableList<String>>()
    lines.drop(top.size).filter { it.isNotBlank() }.forEach { l ->
        val at = l.trim()
        if (at.startsWith("at ") && at.endsWith(")")) errors.lastOrNull()?.add(at.removePrefix("at "))
        else if (l.first().isWhitespace() && at.startsWith("...")) Unit
        else if (errors.isEmpty() || at.startsWith("Caused by:")) errors.add(mutableListOf(at.substringBefore("JSON input").trim().take(220)))
    }
    val out = StringBuilder("Porch closed unexpectedly\n").append(top.joinToString("\n"))   // (the long build number stands in every line: said once, more lines fit)
    val cause = errors.lastOrNull()
    (listOfNotNull(cause) + errors.dropLast(1)).forEachIndexed { i, e -> out.append("\n\n").append(e.take(if (i == 0) 16 else 6).joinToString("\n")) }
    val tidy = com.porch.app.data.tidyCrash(out.toString())
    if (tidy.length <= most) return tidy.trim()
    val build = tidy.lines().last().takeIf { it.startsWith("Build ") }.orEmpty()
    return (tidy.take(most - build.length - 1).trim() + "\n" + build).trim()
}

/** After a crash: "Porch closed unexpectedly" with a button that sends the details to us. */
@Composable
fun CrashReportPrompt() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.take(context)) }
    val text = report ?: return
    PorchDialog(
        onDismissRequest = { report = null },
        title = { Text("Porch closed unexpectedly") },
        text = { Text("Sorry about that. Send us the technical details so we can fix it. They only say where the app failed, not your messages.") },
        confirmButton = {
            DialogConfirm(onClick = {
                report = null
                if (com.porch.app.data.AppState.me == null || com.porch.app.data.ViewAs.on) CrashLog.share(context, text)
                else com.porch.app.data.AppState.finish { CrashLog.send(context.applicationContext, text)
                    .onSuccess { com.porch.app.data.AppState.toast("Thank you! We got it.") }
                    .onFailure { com.porch.app.data.AppState.toast("That didn't go through. You can send it later in Settings, Report a problem.") } }
            }) { Text("Send details") }
        },
        dismissButton = { DialogCancel(onClick = { report = null }) { Text("Not now") } },
    )
}
