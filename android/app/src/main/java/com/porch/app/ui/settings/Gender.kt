package com.porch.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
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

internal val GENDER_PICKS = listOf(Pick("female", "Female"), Pick("male", "Male"), Pick("private", "Prefer not to say"))
private const val WHY = "It goes in your About. You choose who sees it in Edit profile."

/** Home asks once, in a small card; "x" and it never asks again. This is also where the app tells its facts, once a week. */
@Composable
internal fun GenderQuestion() {
    val me = AppState.me ?: return
    if (ViewAs.on) return
    var account by remember(me.id) { mutableStateOf("") }   // known only while the question is on screen
    val scope = rememberCoroutineScope()
    LaunchedEffect(me.id) {
        attempt { PersonFacts.tell() }
        if (me.active.isPage || me.active.isBot || com.porch.app.ui.home.Welcome.isNew(me)) return@LaunchedEffect   // not in the first days: it stood at sign-up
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) { GENDER_PICKS.forEach { c -> OutlinedButton(onClick = { onPick(c.key) }) { Text(c.label) } } }
        }
    }
}

/** What a profile says; "Prefer not to say" says nothing. */
internal fun genderShown(gender: String): String? = GENDER_PICKS.firstOrNull { it.key == gender && it.key != "private" }?.label

/** Three choices side by side, or none: tapping the chosen one again takes it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenderChoice(value: String, onPick: (String) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
    GENDER_PICKS.forEach { c -> FilterChip(value == c.key, { onPick(if (value == c.key) "" else c.key) }, label = { Text(c.label) }) }
}

@Composable
internal fun GenderAtSignUp(value: String, onPick: (String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    Text("Gender (optional)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    GenderChoice(value, onPick)
    Text("Friends see it in your About. You can change who sees it in Edit profile.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
