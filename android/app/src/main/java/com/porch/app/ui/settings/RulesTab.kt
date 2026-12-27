package com.porch.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppRule
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** A rule in words: "24 hours" instead of a bare number, "No limit" or "Off" instead of 0. */
internal object RuleWords {
    private val unit = Regex(" \\((hours|days|characters|GB|MB)\\)$")
    private val zero = Regex("(Only stops scripts; )?\\b0 (=|turns) [^.]*\\.")

    fun label(r: AppRule) = r.label.replace(unit, "").replace(" (new accounts)", "")
    /** What stands in the list: without the words about 0, which the number itself says. */
    fun help(r: AppRule) = r.help.replace(zero, "").trim()
    fun value(r: AppRule): String {
        val u = unit.find(r.label)?.groupValues?.get(1)
        return when {
            r.value == 0 && "0 = no limit" in r.help || r.value >= 1_000_000_000 -> "No limit"
            r.value == 0 && "0 = free at once" in r.help -> "Free at once"
            r.value == 0 && r.min == 0 -> "Off"
            u == null -> "%,d".format(r.value)
            else -> "%,d ".format(r.value) + if (r.value == 1) u.removeSuffix("s") else u
        }
    }
    fun isSwitch(r: AppRule) = r.min == 0 && r.max == 1
    fun about(rules: List<AppRule>): String {
        val changed = rules.count { it.value != it.def }
        return "${rules.size} ${if (rules.size == 1) "rule" else "rules"}" + if (changed > 0) " · $changed changed" else ""
    }
}

private fun iconOf(group: String) = when (group) {
    "Sign-up" -> PorchIcons.AddPeople; "New accounts" -> PorchIcons.Person; "Everyone" -> PorchIcons.People; "Videos" -> PorchIcons.Video
    "Games" -> PorchIcons.Game; "Names" -> PorchIcons.At; "Bots" -> PorchIcons.Bot; else -> PorchIcons.Settings
}

/** The app's rules (limits against spam, sign-ups). Staff can look; only the owner changes them. */
@Composable
fun RulesPanel(canChange: Boolean) {
    var rules by remember { mutableStateOf<List<AppRule>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<AppRule?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(reload) { attempt { Repo.adminRules() }.onSuccess { rules = it; error = null }.onFailure { error = Errors.message(it) } }
    fun save(r: AppRule, v: Int) {
        scope.launch { attempt { Repo.setRule(r.key, v) }.onSuccess { reload++; AppState.toast("Saved") }.onFailure { AppState.toast(Errors.message(it)) } }
    }
    val list = rules
    if (list == null) { if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ }; return }
    Column(Modifier.padding(bottom = Space.lg)) {
        RulesBody(list, canChange, onSwitch = { r, on -> save(r, if (on) 1 else 0) }, onEdit = { editing = it })
        if (canChange) ReservedWordsCard()
    }
    editing?.let { r -> RuleDialog(r, { editing = null }) { editing = null; save(r, it) } }
}

/** One card for each kind of rule; a tap opens it. */
@Composable
internal fun RulesBody(rules: List<AppRule>, canChange: Boolean, first: String = "", onSwitch: (AppRule, Boolean) -> Unit, onEdit: (AppRule) -> Unit) {
    var open by rememberSaveable { mutableStateOf(first) }
    Column {
        Note(if (canChange) "Tap a group, then a rule to change it. Every change is written in the audit log." else "Only the owner can change these.")
        rules.groupBy { it.grp }.forEach { (group, items) ->
            val on = open == group
            SettingsCard(lineStart = Space.lg) {
                ItemRow(group, RuleWords.about(items), iconOf(group), onClick = { open = if (on) "" else group }, arrow = false,
                    trailing = { Icon(PorchIcons.Down, if (on) "Close" else "Open", Modifier.size(20.dp).rotate(if (on) 180f else 0f), tint = MaterialTheme.colorScheme.outline) })
                items.forEach { r -> AnimatedVisibility(on) { RuleRow(r, canChange, onSwitch, onEdit) } }
            }
        }
    }
}

@Composable
private fun RuleRow(r: AppRule, canChange: Boolean, onSwitch: (AppRule, Boolean) -> Unit, onEdit: (AppRule) -> Unit) {
    if (RuleWords.isSwitch(r)) return ToggleRow(RuleWords.label(r), r.value == 1, RuleWords.help(r), enabled = canChange) { onSwitch(r, it) }
    val help = listOfNotNull(RuleWords.help(r).ifBlank { null }, "Usually ${RuleWords.value(r.copy(value = r.def)).replaceFirstChar { it.lowercase() }}.".takeIf { r.value != r.def }).joinToString(" ")
    ItemRow(RuleWords.label(r), help, value = RuleWords.value(r), arrow = canChange, onClick = if (canChange) ({ onEdit(r) }) else null)
}

@Composable
private fun RuleDialog(r: AppRule, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember(r.key) { mutableStateOf(r.value.toString()) }
    val v = text.toIntOrNull()
    val ok = v != null && v in r.min..r.max
    PorchDialog(
        onDismissRequest = onDismiss,
        title = { Text(r.label) },
        text = {
            Column {
                if (r.help.isNotBlank()) Text(r.help, Modifier.padding(bottom = Space.md), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(text, { text = it.filter(Char::isDigit).take(r.max.toString().length) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("Between %,d and %,d".format(r.min, r.max)) }, isError = !ok)
                if (v != r.def) TextButton(onClick = { text = r.def.toString() }) { Text("Use the usual: %,d".format(r.def)) }
            }
        },
        confirmButton = { DialogConfirm(enabled = ok, onClick = { onSave(v!!) }) { Text("Save") } },
        dismissButton = { DialogCancel(onClick = onDismiss) { Text("Cancel") } },
    )
}
