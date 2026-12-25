package com.porch.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.Accounts
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.SavedAccount
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.theme.Space

/** The accounts kept here, without the one in use. */
@Composable
private fun others(): List<SavedAccount> {
    val kept by Accounts.kept.collectAsState()
    val status by AppState.status.collectAsState()   // who you are now changes the list as well
    return Accounts.others(kept, (status as? com.porch.app.data.AppStatus.SignedIn)?.me)
}

/** What "Sign out?" says: with other accounts kept on this phone, that those stay. */
@Composable
internal fun signOutWords(): String {
    return "You'll stop getting notifications on this phone." + if (others().isEmpty()) "" else " Your other accounts stay here."
}

/** The accounts kept on this phone, besides the one in use: tap one to use it, no password. */
@Composable
internal fun SavedAccountRows(list: List<SavedAccount>, busy: String?, onOpen: (SavedAccount) -> Unit, onRemove: ((SavedAccount) -> Unit)? = null) {
    list.forEach { a ->
        val p = a.me.active
        ItemRow(p.displayName, if (busy == a.id) "Opening…" else "@${p.username}", leading = { Avatar(p.avatarUrl, p.displayName, 48.dp, id = p.id) },
            trailing = {
                if (busy == a.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (onRemove != null) IconButton(onClick = { onRemove(a) }) {
                    Icon(PorchIcons.Close, "Remove @${p.username} from this phone", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, arrow = false, onClick = { if (busy == null) onOpen(a) })
    }
}

/** The same with everything behind it: opening, and removing after asking. */
@Composable
internal fun KeptAccounts(removable: Boolean) {
    val busy by Accounts.busy.collectAsState()
    var removing by remember { mutableStateOf<SavedAccount?>(null) }
    SavedAccountRows(others(), busy, onOpen = { Accounts.open(it.id) }, onRemove = if (removable) { a -> removing = a } else null)
    removing?.let { a ->
        ConfirmDialog("Remove @${a.me.active.username}?", "The account itself stays. You'll need its password to add it to this phone again.", "Remove",
            onConfirm = { AppState.finish { attempt { Accounts.remove(a) }.onFailure { AppState.toast(Errors.message(it)) } } }, onDismiss = { removing = null })
    }
}

/** On the sign-in screen: the accounts still kept here. */
@Composable
internal fun ContinueAs() {
    if (others().isEmpty()) return
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text("Continue as", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onBackground)
        KeptAccounts(removable = true)
    }
}

/** The top of "Add another account": what happens, and the way back. */
@Composable
internal fun AddingTop(name: String, onCancel: () -> Unit) = Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
    Box(Modifier.fillMaxWidth()) {
        Text("Add another account", Modifier.align(Alignment.CenterStart).padding(end = 100.dp), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onBackground)
        OutlinedButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterEnd)) { Text("Cancel") }
    }
    Text("Sign in once and it stays on this phone. $name stays signed in too, and you can switch in one tap.",
        Modifier.padding(top = Space.sm), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
