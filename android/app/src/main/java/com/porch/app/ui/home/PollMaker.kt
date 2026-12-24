package com.porch.app.ui.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.theme.Space

internal const val POLL_MAX = 6
internal const val CHOICE_MAX = 80

/** What a poll still needs before it can be posted, or null when it's ready. */
internal fun pollNeeds(question: String, choices: List<String>): String? {
    val filled = choices.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    return when {
        question.isBlank() -> "Write your question above."
        filled.size < 2 -> "Fill in at least 2 choices."
        filled.distinct().size < filled.size -> "Two choices are the same."
        else -> null
    }
}

/** The poll part of a new post, in one card. The question is the post's own text. */
@Composable
internal fun PollMaker(
    question: String, choices: List<String>, onChoices: (List<String>) -> Unit, days: Int, onDays: (Int) -> Unit,
    multi: Boolean, onMulti: (Boolean) -> Unit, onRemove: () -> Unit,
    /** Only the choices, for a poll in a chat: no card, title or end date. */ plain: Boolean = false, most: Int = POLL_MAX,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val focus = remember { List(most) { FocusRequester() } }
    var goTo by remember { mutableStateOf<Int?>(null) }   // the choice to write in next, once it's on screen
    LaunchedEffect(goTo, choices.size) { goTo?.let { runCatching { focus[it].requestFocus() }; goTo = null } }
    fun add() { if (choices.size < most) { goTo = choices.size; onChoices(choices + "") } }

    Column(Modifier.fillMaxWidth().then(if (plain) Modifier else Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)).animateContentSize().padding(bottom = if (plain) 0.dp else Space.lg)) {
        if (!plain) Row(Modifier.padding(start = Space.lg, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Poll", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = onRemove) { Icon(PorchIcons.Close, "Remove poll", Modifier.size(20.dp), tint = quiet) }
        }
        Column(Modifier.padding(horizontal = if (plain) 0.dp else Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            choices.forEachIndexed { i, text ->
                val last = i == most - 1
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        text, { v -> onChoices(choices.toMutableList().also { it[i] = v.take(CHOICE_MAX) }) },
                        Modifier.weight(1f).focusRequester(focus[i]).padding(vertical = 13.dp), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (last) ImeAction.Done else ImeAction.Next),
                        // Next goes to the following choice, and makes a new one after the last
                        keyboardActions = KeyboardActions(onNext = { if (i < choices.lastIndex) focus[i + 1].requestFocus() else if (text.isNotBlank()) add() }),
                        decorationBox = { inner -> Box { if (text.isEmpty()) Text("Choice ${i + 1}", style = MaterialTheme.typography.bodyLarge, color = quiet); inner() } },
                    )
                    if (text.length >= CHOICE_MAX - 15) Text("${CHOICE_MAX - text.length}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = quiet)
                    if (choices.size > 2) IconButton(onClick = { onChoices(choices.filterIndexed { j, _ -> j != i }) }) {
                        Icon(PorchIcons.Close, "Remove choice ${i + 1}", Modifier.size(18.dp), tint = quiet)
                    } else Spacer(Modifier.width(14.dp))
                }
            }
            if (choices.size < most) Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { add() }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.Plus, null, Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("Add a choice", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
            }
            if (!plain) Text("Voting ends after", style = MaterialTheme.typography.labelLarge, color = quiet)
            if (!plain) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(1 to "1 day", 3 to "3 days", 7 to "1 week").forEach { (d, name) ->
                    val on = d == days
                    Box(Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(on, role = Role.RadioButton) { onDays(d) }, contentAlignment = Alignment.Center) {
                        Text(name, maxLines = 1, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(multi, role = Role.Switch, onValueChange = onMulti), verticalAlignment = Alignment.CenterVertically) {
                Text("People can pick more than one", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(multi, onCheckedChange = null)
            }
            pollNeeds(question, choices)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = quiet) }
        }
    }
}
