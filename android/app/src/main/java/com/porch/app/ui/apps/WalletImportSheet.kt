package com.porch.app.ui.apps

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.MiniApps
import com.porch.app.data.WalletAccount
import com.porch.app.data.WalletCategory
import com.porch.app.data.WalletEntry
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TOO_BIG = 10_000_000
private const val NOT_A_TABLE = "Porch couldn't find entries in that file. It needs a CSV file with a date and an amount in each line."

/** The file's words, or what is wrong with it. Read on the phone only; it is never sent anywhere. */
internal fun wordsOf(bytes: ByteArray): Result<String> {
    fun starts(a: Int, b: Int) = bytes.size > 1 && bytes[0] == a.toByte() && bytes[1] == b.toByte()
    return if (bytes.size > TOO_BIG) Result.failure(Exception("That file is too big."))
    else if (starts(0x50, 0x4b) || starts(0xd0, 0xcf)) Result.failure(Exception("That is an Excel file. Open it in Excel or Google Sheets, save it as CSV, and choose that one."))
    else Result.success(String(bytes, if (starts(0xff, 0xfe)) Charsets.UTF_16LE else if (starts(0xfe, 0xff)) Charsets.UTF_16BE else Charsets.UTF_8))
}
private fun read(c: Context, uri: Uri): Result<String> = runCatching {
    c.contentResolver.openInputStream(uri)!!.use { s ->
        val out = java.io.ByteArrayOutputStream(); val part = ByteArray(64 * 1024)
        while (out.size() <= TOO_BIG) { val n = s.read(part); if (n < 0) break; out.write(part, 0, n) }
        out.toByteArray()
    }
}.fold({ wordsOf(it) }, { Result.failure(Exception("That file couldn't be opened. Save it on your phone first.")) })

/** What was added, so that it can be taken out again. [before]: the accounts as they were. */
private class Added(val plan: ImportPlan, val before: List<WalletAccount>, val own: List<WalletCategory>)

/** Saves a plan: accounts first, then everything in them. */
private fun add(plan: ImportPlan, who: String, accounts: List<WalletAccount>, cats: List<WalletCategory>): Added {
    val own = plan.categories.take(maxOf(0, 200 - cats.size)).mapIndexed { i, (kind, name) -> WalletCategory(MiniApps.newId(), who, kind, name, "🏷️", position = cats.size + i) }
    val kept = plan.kept.mapTo(HashSet()) { it.id }
    MiniApps.accounts.putAll(plan.newAccounts + plan.kept); MiniApps.entries.putAll(plan.entries); MiniApps.categories.putAll(own)
    return Added(plan, accounts.filter { it.id in kept }, own)
}
private fun takeOut(a: Added) {
    MiniApps.entries.putAll(a.plan.entries.map { it.copy(deleted = true) })
    MiniApps.accounts.putAll(a.before + a.plan.newAccounts.map { it.copy(deleted = true) }); MiniApps.categories.putAll(a.own.map { it.copy(deleted = true) })
}

/** History from another money app: choose its file, see what was found, and only then add it. */
@Composable
internal fun WalletImportSheet(me: String, accounts: List<WalletAccount>, entries: List<WalletEntry>, cats: List<WalletCategory>, main: String, startWith: String? = null, onDismiss: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(startWith) }
    var problem by remember { mutableStateOf<String?>(null) }
    var dayFirst by remember { mutableStateOf(true) }
    var into by remember { mutableStateOf<String?>(null) }
    var looked by remember { mutableStateOf<Pair<FoundEntries, ImportPlan>?>(null) }
    var added by remember { mutableStateOf<Added?>(null) }
    var undone by remember { mutableStateOf(false) }
    val live = accounts.filter { !it.archived }
    val fallback = live.firstOrNull { it.id == into } ?: live.firstOrNull()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            looked = null; text = null; problem = null
            withContext(Dispatchers.IO) { read(context, uri).mapCatching { t -> t.takeIf { readEntries(it)?.rows?.isNotEmpty() == true } ?: throw Exception(NOT_A_TABLE) } }
                .fold({ text = it }, { problem = it.message ?: NOT_A_TABLE })
        }
    }
    // thousands of lines: worked out beside the screen
    LaunchedEffect(text, dayFirst, fallback, accounts, entries, cats) {
        val t = text
        if (added == null) looked = if (t == null) null else withContext(Dispatchers.Default) {
            readEntries(t, cats, fallback?.currency ?: main, dayFirst)?.let { it to planImport(it, me, accounts, entries, cats, fallback) }
        }
    }
    PorchSheet("Bring in from another app", onDismiss = onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            val a = added; val l = looked
            if (a != null) {
                Row(Modifier.padding(vertical = Space.md), verticalAlignment = Alignment.CenterVertically) {
                    Icon(PorchIcons.Check, null, tint = WalletGreen); Spacer(Modifier.width(10.dp))
                    Text(if (undone) "Taken out again" else "${count(a.plan.entries.size)} added", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Button({ close {} }, Modifier.fillMaxWidth()) { Text("Done") }
                if (!undone) TextButton({ takeOut(a); undone = true }, Modifier.fillMaxWidth()) { Text("Take them out again") }
            } else if (l != null) Found(l.first, l.second, accounts, entries.size, cats, live, fallback, { into = it }, dayFirst, { dayFirst = it }, { pick.launch("*/*") }) { added = add(l.second, me, accounts, cats) }
            else {
                Text(problem ?: if (text != null) "Reading the file…" else "In your old money app, look for Export, Backup or Report and save a CSV file. Then choose that file here.")
                Text("It is read on this phone. You see what was found first, and nothing is added until you say yes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (text == null) Button({ pick.launch("*/*") }, Modifier.fillMaxWidth().padding(top = Space.sm)) { Text(if (problem == null) "Choose the file" else "Choose another file") }
            }
        }
    }
}

private fun count(n: Int) = if (n == 1) "1 entry" else "${"%,d".format(Locale.ENGLISH, n)} entries"
private val dayWords = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private fun dayOf(iso: String) = LocalDate.parse(iso).format(dayWords)

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
@Composable
private fun Part(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 6.dp), content = content)
@Composable
private fun Line(title: String, under: String, side: String, sign: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    sign(); Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f).padding(end = 8.dp)) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis); if (under.isNotEmpty()) Small(under) }
    Text(side, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Found(found: FoundEntries, plan: ImportPlan, accounts: List<WalletAccount>, have: Int, cats: List<WalletCategory>, live: List<WalletAccount>, fallback: WalletAccount?, onInto: (String) -> Unit,
    dayFirst: Boolean, onDayFirst: (Boolean) -> Unit, onOther: () -> Unit, onAdd: () -> Unit) {
    val n = plan.entries.size
    Text(if (n == 0) "Everything in this file is here already." else count(n), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    if (n > 0) { val from = plan.entries.minOf { it.happenedOn }; val to = plan.entries.maxOf { it.happenedOn }; Text(if (from == to) dayOf(from) else "${dayOf(from)} – ${dayOf(to)}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (n > 0 && plan.already > 0) Small("Already here, left out: ${plan.already}")
    if (found.skipped > 0) Small("Lines that couldn't be read, left out: ${found.skipped}")
    found.unsure?.let { (a, b) ->
        Text("Which date is right?", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(a to true, b to false).forEach { (d, first) -> if (d != null) FilterChip(dayFirst == first, { onDayFirst(first) }, { Text(dayOf(d)) }) } }
    }
    if (!found.hasAccounts && live.size > 1) {
        Text("Which account is it?", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { live.forEach { a -> FilterChip(a.id == fallback?.id, { onInto(a.id) }, { Text(a.name) }, leadingIcon = { Icon(kindIcon(a.kind), null, Modifier.size(16.dp)) }) } }
    }
    if (n > 0) {
        val used = plan.entries.flatMapTo(HashSet()) { listOfNotNull(it.accountId, it.toAccountId) }
        val byId = (accounts + plan.newAccounts).associateBy { it.id }
        fun icon(a: WalletAccount): @Composable () -> Unit = { Icon(kindIcon(a.kind), null, Modifier.size(22.dp), tint = colorOf(accountColor(a))) }
        Part {
            plan.newAccounts.forEach { a -> val v = plan.sums[a.id] ?: 0.0; Line(a.name, "New", (if (v < 0) "−" else "") + symbol(a.currency) + seen(kotlin.math.abs(v)), icon(a)) }
            accounts.filter { it.id in used }.forEach { Line(it.name, "Keeps the amount it shows now", "", icon(it)) }
        }
        if (plan.newAccounts.isNotEmpty()) Small("New ones show what the file adds up to. If it isn't right, open the account and press Set balance.")
        Text("The newest ones", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge)
        Part {
            plan.entries.sortedByDescending { it.happenedOn }.take(3).forEach { e ->
                val a = byId[e.accountId]!!
                Line(if (e.kind == "transfer") "To ${byId[e.toAccountId]?.name}" else e.note.ifBlank { e.category }, "${dayOf(e.happenedOn)} · ${a.name}", (when (e.kind) { "income" -> "+"; "expense" -> "−"; else -> "" }) + symbol(a.currency) + seen(e.amount)) {
                    if (e.kind == "transfer") Icon(PorchIcons.Swap, null, Modifier.size(22.dp)) else SmallSign(categoryEmoji(e.category, cats), categoryColor(e.category), 22.dp)
                }
            }
        }
        val full = have + n > 50_000 || accounts.size + plan.newAccounts.size > 50
        if (full) Text("That would be more than the Wallet can hold: 50,000 entries and 50 accounts.", color = MaterialTheme.colorScheme.error)
        Button(onAdd, Modifier.fillMaxWidth().padding(top = Space.sm), enabled = !full) { Text("Add ${count(n)}") }
    }
    TextButton(onOther, Modifier.fillMaxWidth()) { Text("Choose another file") }
}
