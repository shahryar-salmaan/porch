package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.ReservedWord
import com.porch.app.data.ReservedWords
import com.porch.app.data.attempt
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Rules: usernames nobody can take (database update 155). Owner only, the database checks it. */
@Composable
internal fun ReservedWordsCard() {
    var words by remember { mutableStateOf<List<ReservedWord>?>(null) }
    var again by remember { mutableIntStateOf(0) }
    var off by remember { mutableStateOf<ReservedWord?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(again) { attempt { ReservedWords.all() }.onSuccess { words = it }.onFailure { if (words != null) AppState.toast(Errors.message(it)) } }
    fun change(w: String, on: Boolean, anywhere: Boolean = false) {
        scope.launch { attempt { ReservedWords.set(w, on, anywhere) }.onSuccess { again++ }.onFailure { AppState.toast(Errors.message(it)) } }
    }
    ReservedWordsBody(words ?: return, onAdd = { w, any -> change(w, true, any) }, onTap = { off = it })
    off?.let { w ->
        ConfirmDialog("Let people use \"${w.word}\"?", "It goes off the list, and anyone can take it as a username.", "Take off the list",
            onConfirm = { off = null; change(w.word, false) }, onDismiss = { off = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReservedWordsBody(words: List<ReservedWord>, onAdd: (String, Boolean) -> Unit, onTap: (ReservedWord) -> Unit) {
    var typed by remember { mutableStateOf("") }
    var anywhere by remember { mutableStateOf(false) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(horizontal = Space.lg).padding(top = Space.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Usernames nobody can take", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text("Also with dots, dashes or a few numbers, like ad.min1. Only you can still use them. Tap a word to take it off the list.", style = MaterialTheme.typography.bodySmall, color = quiet)
        val taken = words.filter { it.usedBy.isNotEmpty() }
        if (taken.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Already in use", style = MaterialTheme.typography.labelLarge)
            Text(taken.flatMap { it.usedBy }.distinct().joinToString { "@$it" }, style = MaterialTheme.typography.bodyMedium)
            Text("They keep it until you change it: open their profile, then edit it.", style = MaterialTheme.typography.bodySmall, color = quiet)
        }
        OutlinedTextField(typed, { typed = ReservedWords.clean(it) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            placeholder = { Text("Find or add a word") },
            trailingIcon = { if (typed.length >= 2 && words.none { it.word == typed }) TextButton(onClick = { onAdd(typed, anywhere && typed.length >= 4); typed = ""; anywhere = false }) { Text("Add") } })
        if (typed.length >= 4 && words.none { it.word == typed }) Row(Modifier.fillMaxWidth().clickable { anywhere = !anywhere }, verticalAlignment = Alignment.CenterVertically) {
            Text("Also inside longer usernames, like my$typed", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(anywhere, { anywhere = it })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            words.filter { typed in it.word }.forEach { w ->
                Text(if (w.anywhere) "…${w.word}…" else w.word, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { onTap(w) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
