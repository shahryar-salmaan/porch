package com.porch.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.PersonFacts
import com.porch.app.data.Repo
import com.porch.app.data.ViewAs
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private val CHOICES = listOf(Pick("female", "Female"), Pick("male", "Male"), Pick("private", "Prefer not to say"))
private const val WHY = "Nobody sees it on your profile. It only counts in our totals."

/** Home asks once, in a small card; "x" and it never asks again. This is also where the app tells its facts, once a week. */
@Composable
internal fun GenderQuestion() {
    val me = AppState.me ?: return
    if (ViewAs.on) return
    var account by remember(me.id) { mutableStateOf("") }   // known only while the question is on screen
    val scope = rememberCoroutineScope()
    LaunchedEffect(me.id) {
        attempt { PersonFacts.tell() }
        if (me.active.isPage || me.active.isBot) return@LaunchedEffect
        attempt {
            val id = Repo.accountId()
            if (id != null && !PersonFacts.askedBefore(id) && PersonFacts.gender() == "") account = id
        }
    }
    if (account.isNotEmpty()) GenderCardBody(onClose = { PersonFacts.dontAsk(account); account = "" }) { g ->
        PersonFacts.dontAsk(account); account = ""
        scope.launch { attempt { PersonFacts.setGender(g) }.onSuccess { AppState.toast("Thank you!") }.onFailure { AppState.toast(Errors.message(it)) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenderCardBody(onClose: () -> Unit, onPick: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm)) {
        Column(Modifier.padding(start = Space.lg, end = Space.xs, top = Space.xs, bottom = Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("What's your gender?", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Don't ask") }
            }
            Text(WHY, Modifier.padding(end = Space.md, bottom = Space.xs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) { CHOICES.forEach { c -> OutlinedButton(onClick = { onPick(c.key) }) { Text(c.label) } } }
        }
    }
}

/** Settings → Account. */
@Composable
internal fun GenderCard() {
    var value by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { attempt { PersonFacts.gender() }.onSuccess { value = it } }
    val now = value ?: return
    SettingsCard("About you", footer = WHY) {
        PickRow("Gender", PorchIcons.Person, CHOICES + Pick("", "Not set"), now) { g ->
            value = g
            scope.launch { attempt { PersonFacts.setGender(g) }.onFailure { value = now; AppState.toast(Errors.message(it)) } }
        }
    }
}
