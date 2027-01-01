package com.porch.app.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.Text
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A call belongs to the profile it was made with, so it can't go on after a switch or a sign-out. It used to end without a word;
 * now everything that changes who you are asks here first (the owner's wish, like WhatsApp).
 */
object CallFirst {
    internal class Ask(val answer: CompletableDeferred<Boolean> = CompletableDeferred())
    internal val ask = MutableStateFlow<Ask?>(null)

    /** True: no call is on (any more), go on. False: they stay in their call. */
    suspend fun ready(): Boolean {
        if (Calls.now.value?.on != true) return true
        val a = Ask()
        ask.value?.answer?.complete(false)
        ask.value = a
        val yes = try { a.answer.await() } finally { ask.compareAndSet(a, null) }
        if (yes) Calls.hangUp()
        return yes
    }
}

/** Beside the whole app, so it stands above any screen. */
@Composable
fun CallFirstDialog() {
    val ask by CallFirst.ask.collectAsState()
    val call by Calls.now.collectAsState()
    val a = ask ?: return
    // the other one hung up meanwhile: nothing left to ask
    LaunchedEffect(a, call?.on) { if (call?.on != true) a.answer.complete(true) }
    CallFirstQuestion(call?.person?.displayName) { a.answer.complete(it) }
}

@Composable
internal fun CallFirstQuestion(name: String?, onAnswer: (Boolean) -> Unit) = PorchDialog(
    onDismissRequest = { onAnswer(false) },
    title = { Text("You're in a call") },
    text = { Text("Your call${if (name.isNullOrBlank()) "" else " with $name"} will end if you do this now.") },
    confirmButton = { DialogConfirm(onClick = { onAnswer(true) }, danger = true) { Text("End call") } },
    dismissButton = { DialogCancel(onClick = { onAnswer(false) }) { Text("Stay in call") } },
)
