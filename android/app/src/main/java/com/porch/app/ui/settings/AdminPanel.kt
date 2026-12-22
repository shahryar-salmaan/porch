package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppRule
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** The Admin dashboard: the main numbers at a glance; tap one that needs attention to open it. */
@Composable
fun AdminDashboard(onOpenTab: (String) -> Unit) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { Repo.adminOverview() }.onSuccess { data = it }.onFailure { error = Errors.message(it) } }
    val d = data
    if (d == null) { Text(error ?: "Loading…", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    fun n(k: String) = d[k]?.jsonPrimitive?.intOrNull ?: 0
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Needs attention", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Open reports", n("open_reports"), Modifier.weight(1f), urgent = n("open_reports") > 0) { onOpenTab("Reports") }
            Stat("Verification", n("pending_verification"), Modifier.weight(1f), urgent = n("pending_verification") > 0) { onOpenTab("Verification") }
        }
        Text("People", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Accounts", n("accounts"), Modifier.weight(1f))
            Stat("New this week", n("new_accounts_7d"), Modifier.weight(1f))
            Stat("Active this week", n("active_7d"), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Banned", n("banned"), Modifier.weight(1f))
            Stat("Staff", n("staff"), Modifier.weight(1f))
            Stat("Bots", n("bots"), Modifier.weight(1f))
        }
        Text("Content", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Posts", n("posts"), Modifier.weight(1f))
            Stat("Posts this week", n("posts_7d"), Modifier.weight(1f))
            Stat("Comments", n("comments"), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("Groups", n("groups"), Modifier.weight(1f))
            Stat("Pages", n("pages"), Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
        }
        Text("More tools (people, posts, announcements, the audit log) are in Admin on the Porch website.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.sm))
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier, urgent: Boolean = false, onClick: (() -> Unit)? = null) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp),
    ) {
        Text(java.text.NumberFormat.getIntegerInstance().format(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelMedium,
            color = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The app's rules (limits against spam, sign-ups). Staff can look; only the owner changes them. */
@Composable
fun RulesPanel(canChange: Boolean) {
    var rules by remember { mutableStateOf<List<AppRule>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<AppRule?>(null) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(reload) { runCatching { Repo.adminRules() }.onSuccess { rules = it; error = null }.onFailure { error = Errors.message(it) } }
    val list = rules
    if (list == null) { Text(error ?: "Loading…", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    Column(Modifier.padding(vertical = Space.sm)) {
        Text(if (canChange) "Tap a rule to change it. Every change is written in the audit log."
             else "Only the owner can change these.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg))
        list.groupBy { it.grp }.forEach { (group, items) ->
            Text(group, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.lg, bottom = 4.dp))
            items.forEach { r ->
                val onOff = r.min == 0 && r.max == 1
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = canChange && !onOff) { editing = r }.padding(horizontal = Space.lg, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.label, style = MaterialTheme.typography.bodyLarge)
                        if (r.help.isNotBlank()) Text(r.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.value != r.def) Text("Default: ${r.def}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.width(Space.md))
                    if (onOff) Switch(r.value == 1, enabled = canChange, onCheckedChange = { on ->
                        scope.launch { runCatching { Repo.setRule(r.key, if (on) 1 else 0) }.onSuccess { reload++ }.onFailure { AppState.toast(Errors.message(it)) } }
                    })
                    else Text(r.value.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    editing?.let { r ->
        var text by remember(r.key) { mutableStateOf(r.value.toString()) }
        val v = text.toIntOrNull()
        val ok = v != null && v in r.min..r.max
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(r.label) },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.filter(Char::isDigit).take(5) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text("Between ${r.min} and ${r.max}. Default ${r.def}.") }, isError = !ok)
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { text = r.def.toString() }) { Text("Use the default") }
                }
            },
            confirmButton = {
                TextButton(enabled = ok, onClick = {
                    editing = null
                    scope.launch { runCatching { Repo.setRule(r.key, v!!) }.onSuccess { reload++; AppState.toast("Saved") }.onFailure { AppState.toast(Errors.message(it)) } }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}
