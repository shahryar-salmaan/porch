package com.porch.app.ui.calls

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.data.AppState
import com.porch.app.data.AudioCalls
import com.porch.app.data.MiniProfile
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.PorchTopBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun readableNotice(code: String?) = when (code) {
    "microphone-denied", "microphone-unavailable" -> "Allow microphone access and check that another app isn’t using it."
    "audio-focus" -> "Porch couldn't use the call audio. Try again after the other call or audio ends."
    "network-failed", "relay-unavailable" -> "The audio connection couldn't be made. Try again on Wi-Fi or another network."
    "unsupported" -> "Audio calling is unavailable on this device."
    "no-answer" -> "Nobody answered."
    "full" -> "This call already has four people or invitations."
    "already-invited" -> "This friend was already invited."
    "invite-failed" -> "This friend couldn't be invited."
    "unavailable" -> "That call is unavailable or has already ended."
    else -> "Call ended."
}

@Composable
internal fun StartAudioCallButton(chatId: String, group: Boolean, candidates: List<MiniProfile>, onStarted: (String) -> Unit) {
    val people = candidates.filterNot { it.isBot }
    if (people.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember(chatId) { mutableStateOf<Set<String>>(emptySet()) }
    var choosing by remember(chatId) { mutableStateOf(false) }
    var busy by remember(chatId) { mutableStateOf(false) }
    fun start() {
        if (busy || selected.isEmpty()) return
        busy = true
        scope.launch {
            attempt { AudioCalls.start(chatId, selected.toList()) }.onSuccess(onStarted)
                .onFailure {
                    val text = when {
                        "call_busy" in it.toString() -> "Someone is already in a call."
                        "call_rate_limit" in it.toString() -> "Wait a moment before starting another call."
                        else -> "This conversation can't start an audio call right now."
                    }
                    AppState.toast(text)
                }
            busy = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) start() else AppState.toast("Allow microphone access to make a call.")
    }
    fun confirm() {
        choosing = false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    IconButton(enabled = !busy, onClick = {
        if (group) { selected = emptySet(); choosing = true }
        else { selected = setOf(people.first().id); confirm() }
    }) { Icon(Icons.Outlined.Call, "Start audio call") }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text("Choose up to three people") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                people.forEach { person ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = person.id in selected, enabled = person.id in selected || selected.size < 3,
                            onCheckedChange = { checked -> selected = if (checked) selected + person.id else selected - person.id })
                        Text(person.displayName)
                    }
                }
            }
        },
        confirmButton = { Button(enabled = selected.isNotEmpty(), onClick = { confirm() }) { Text("Start call") } },
        dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
    )
}

@Composable
internal fun AudioCallScreen(callId: String, started: Boolean, onBack: () -> Unit) {
    var host by remember(callId) { mutableStateOf<AudioCallHost?>(null) }
    var ui by remember(callId) { mutableStateOf(AudioCallUi()) }
    var friends by remember(callId) { mutableStateOf<List<MiniProfile>?>(null) }
    var stopped by remember(callId) { mutableStateOf(false) }
    var speakerOn by remember(callId) { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) host?.command("accept") else AppState.toast("Allow microphone access to answer the call.")
    }

    fun close() {
        host?.close()
        host = null
        stopped = true
    }

    androidx.activity.compose.BackHandler { close(); onBack() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        close()
        ui = AudioCallUi(mode = "ended")
    }
    DisposableEffect(callId) {
        onDispose { host?.close() }
    }

    Scaffold(topBar = { PorchTopBar(title = { Text("Audio call") }, navigationIcon = { BackButton { close(); onBack() } }) }) { pad ->
        Box(Modifier.padding(pad)) {
            if (!stopped) AndroidView(modifier = Modifier.size(1.dp), factory = { ctx ->
                try {
                    WebView(ctx).also { web ->
                        host = AudioCallHost(web, callId, started) { status ->
                            if (status.mode == "notice-inline") AppState.toast(readableNotice(status.notice)) else ui = status
                        }
                    }
                } catch (_: RuntimeException) {
                    ui = AudioCallUi(mode = "notice", notice = "unsupported")
                    if (started) scope.launch { attempt { AudioCalls.action(callId, "leave") } }
                    View(ctx)
                }
            })
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Outlined.Call, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Text(when (ui.mode) {
                    "incoming" -> ui.inviter?.let { "$it invited you" } ?: "Incoming audio call"
                    "outgoing" -> "Waiting for someone to answer"
                    "connecting" -> "Connecting audio…"
                    "connected" -> "Call in progress"
                    "reconnecting" -> "Reconnecting…"
                    "elsewhere" -> "This call is open on another device"
                    "notice" -> readableNotice(ui.notice)
                    "ended" -> "Call ended"
                    else -> "Checking call…"
                }, style = MaterialTheme.typography.titleLarge)
                ui.peers.forEach { peer ->
                    Text(if (peer.state == "invited") "${peer.name} · Invited" else peer.name)
                }
                when (ui.mode) {
                    "incoming" -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(enabled = !ui.pending, onClick = { host?.command("decline") }) { Text("Decline") }
                        Button(enabled = !ui.pending, onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                host?.command("accept")
                            } else permission.launch(Manifest.permission.RECORD_AUDIO)
                        }) { Text("Answer") }
                    }
                    "outgoing", "connecting", "connected", "reconnecting" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextButton(onClick = { host?.command("mute") }) { Text(if (ui.muted) "Unmute" else "Mute") }
                            Button(onClick = { host?.command("leave") }) { Text("End call") }
                        }
                        if (ui.mode in setOf("connected", "reconnecting")) TextButton(onClick = {
                            if (host?.speaker(!speakerOn) == true) speakerOn = !speakerOn
                            else AppState.toast("The speaker isn't available for this call.")
                        }) { Text(if (speakerOn) "Turn speaker off" else "Turn speaker on") }
                        if (ui.playbackRequired) TextButton(onClick = { host?.command("play") }) { Text("Play call audio") }
                        if (ui.peers.size < 3) TextButton(enabled = !ui.pending, onClick = {
                            scope.launch {
                                attempt { Repo.friendLists().filter { it.relation == "friends" } }.onSuccess { rows ->
                                    friends = rows.map { MiniProfile(id = it.id, displayName = it.displayName) }
                                }.onFailure { AppState.toast("Couldn't load friends. Please try again.") }
                            }
                        }) { Text("Add a friend") }
                    }
                    "ended", "notice", "elsewhere" -> TextButton(onClick = onBack) { Text("Close") }
                }
            }
        }
    }

    friends?.let { people ->
        AlertDialog(onDismissRequest = { friends = null }, title = { Text("Add a friend") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val choices = people.filter { person -> ui.peers.none { it.id == person.id } }
                if (choices.isEmpty()) Text("No friends to invite.")
                choices.forEach { person -> TextButton(onClick = {
                    friends = null
                    host?.command("invite", person.id)
                }) { Text(person.displayName) } }
            }
        }, confirmButton = { TextButton(onClick = { friends = null }) { Text("Close") } })
    }
}

@Composable
internal fun IncomingAudioCallBanner(profileId: String, onOpen: (String) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var incoming by remember(profileId) { mutableStateOf<String?>(null) }
    LaunchedEffect(profileId, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                incoming = attempt { AudioCalls.incoming() }.getOrNull()
                delay(8000)
            }
        }
    }
    incoming?.let { id -> Button(onClick = { onOpen(id) }) { Text("Incoming audio call · Open") } }
}
