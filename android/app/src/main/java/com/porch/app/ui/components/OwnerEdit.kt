package com.porch.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import com.porch.app.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Community
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.settings.ToggleRow
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** One thing the owner can change: its name on screen, what it says now, how long it may be. */
private class Field(val label: String, val now: String, val max: Int, val lines: Int = 1)

/**
 * The owner corrects something that isn't theirs (database update 095). The database checks it's
 * really the owner, keeps the old text, logs it, and tells the person what changed and why.
 * [onSave] gets the new texts (null where nothing changed), which switches are on, and the reason.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OwnerEditSheet(title: String, fields: List<Field>, switches: List<String>, onDismiss: () -> Unit, onSave: suspend (List<String?>, List<Boolean>, String) -> Unit) {
    var texts by remember { mutableStateOf(fields.map { it.now }) }
    var on by remember { mutableStateOf(switches.map { false }) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val changed = on.any { it } || texts.indices.any { texts[it].trim() != fields[it].now.trim() }
    val shape = RoundedCornerShape(14.dp)
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(horizontal = Space.lg).padding(bottom = Space.lg),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("They get a notice that says what changed, and it's saved in the audit log.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            fields.forEachIndexed { i, f ->
                OutlinedTextField(texts[i], { v -> texts = texts.toMutableList().also { it[i] = v.take(f.max) } }, Modifier.fillMaxWidth(),
                    label = { Text(f.label) }, singleLine = f.lines == 1, minLines = f.lines, maxLines = if (f.lines == 1) 1 else 10, shape = shape)
            }
            switches.forEachIndexed { i, s -> ToggleRow(s, on[i]) { v -> on = on.toMutableList().also { it[i] = v } } }
            OutlinedTextField(reason, { reason = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Reason (optional, they see it)") }, minLines = 2, shape = shape)
            Button(enabled = changed && !busy, modifier = Modifier.fillMaxWidth().height(50.dp), onClick = {
                busy = true
                scope.launch {
                    attempt { onSave(texts.mapIndexed { i, t -> t.trim().takeIf { it != fields[i].now.trim() } }, on, reason.trim().takeIf { it.length >= 3 } ?: "No reason given") }
                        .onSuccess { AppState.toast("Changed"); onDismiss() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            }) { Text(if (busy) "Saving…" else "Save") }
        }
    }
}

@Composable
internal fun OwnerTextEdit(what: String, now: String, max: Int, onDismiss: () -> Unit, save: suspend (body: String, reason: String) -> Unit) =
    OwnerEditSheet("Edit this $what", listOf(Field("Text", now, max, 4)), emptyList(), onDismiss) { t, _, reason -> save(t[0] ?: now, reason) }

@Composable
internal fun OwnerProfileEdit(p: Profile, onDismiss: () -> Unit, onDone: () -> Unit) {
    val removable = listOfNotNull("Remove their photo".takeIf { p.avatarUrl != null }, "Remove their cover".takeIf { p.coverUrl != null })
    OwnerEditSheet("Edit @${p.username}", listOf(Field("Name", p.displayName, 40), Field("Username", p.username, 30), Field("Bio", p.bio, 160, 3)),
        removable, onDismiss) { t, on, reason ->
        fun picked(s: String) = removable.indexOf(s).let { it >= 0 && on[it] }
        Repo.ownerEditProfile(p.id, reason, t[0], t[1], t[2], picked("Remove their photo"), picked("Remove their cover"))
        onDone()
    }
}

@Composable
internal fun OwnerGroupEdit(g: Community, onDismiss: () -> Unit, onDone: () -> Unit) {
    OwnerEditSheet("Edit ${g.name}", listOf(Field("Name", g.name, 60), Field("About", g.description, 500, 3), Field("Rules", g.rules, 2000, 3)),
        listOfNotNull("Remove the cover".takeIf { g.coverUrl != null }), onDismiss) { t, on, reason ->
        Repo.ownerEditGroup(g.id, reason, t[0], t[1], t[2], on.firstOrNull() == true)
        onDone()
    }
}
