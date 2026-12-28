package com.porch.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.porch.app.data.SignupPolicy
import com.porch.app.ui.profile.TwoStepCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SignupPolicyCard() {
    var policy by remember { mutableStateOf<SignupPolicy?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    suspend fun run(action: String) {
        busy = true
        try {
            policy = SignupPolicy.runAction(action)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            policy = null
        } finally { busy = false }
    }
    LaunchedEffect(Unit) { run("read") }
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Require email confirmation", style = MaterialTheme.typography.titleMedium)
            Text("Resend Free allows 100 emails a day, including resends and password resets. This only affects new email signups.",
                style = MaterialTheme.typography.bodyMedium)
            val current = policy
            when {
                busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
                current == null -> {
                    Text("Could not confirm the setting. Check the server setup and try again.")
                    TextButton(onClick = { scope.launch { run("read") } }) { Text("Try again") }
                }
                else -> {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(if (current.required) "On · Confirm before signing in" else "Off · Sign in immediately", Modifier.weight(1f))
                        Switch(checked = current.required, enabled = current.required || current.branded,
                            onCheckedChange = { pending = if (it) "require" else "skip" })
                    }
                    if (current.branded) Text("Porch email design applied", style = MaterialTheme.typography.bodySmall)
                    else OutlinedButton(onClick = { pending = "brand" }) { Text("Apply Porch email design") }
                }
            }
        }
    }
    pending?.let { action ->
        Dialog(onDismissRequest = { pending = null }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                    Box(Modifier.weight(1f)) {
                        TwoStepCheck(why = when (action) {
                            "brand" -> "Replace signup and password reset emails with the Porch design. Signup emails include a code and a link."
                            "skip" -> "Turn off confirmation? People can register with an address they do not own."
                            else -> "Require a code or link before new email accounts can sign in?"
                        }, onVerified = {
                            if (pending == action) {
                                pending = null
                                scope.launch { run(action) }
                            }
                        })
                    }
                    TextButton(onClick = { pending = null }) { Text("Cancel") }
                }
            }
        }
    }
}
