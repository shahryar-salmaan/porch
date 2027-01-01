package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.AuditRow
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.rememberLast
import com.porch.app.ui.theme.Space
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What an action in the log is called in plain words, its group (for the buttons on top) and icon. "{who}" is the person it was about. */
internal class AuditKind(val group: String, val icon: ImageVector, val words: String)

internal val AUDIT_KINDS: Map<String, AuditKind> = mapOf(
    "account.investigate_activity" to AuditKind("look", PorchIcons.Eye, "Looked at {who}'s activity"),
    "chat.investigate_list" to AuditKind("look", PorchIcons.Eye, "Opened {who}'s list of chats"),
    "account.view_as_enter" to AuditKind("look", PorchIcons.Eye, "Opened a read-only view of {who}'s account"),
    "account.view_as_chat" to AuditKind("look", PorchIcons.Eye, "Opened one of {who}'s chats in the read-only view"),
    "account.view_as_app" to AuditKind("look", PorchIcons.Eye, "Opened one of {who}'s mini apps in the read-only view"),
    "account.view_as_remove" to AuditKind("content", PorchIcons.Trash, "Removed something from the read-only view of {who}'s account"),
    "account.view_as_exit" to AuditKind("look", PorchIcons.Eye, "Closed the read-only view of {who}'s account"),
    "chat.investigate_read" to AuditKind("look", PorchIcons.Eye, "Read messages in a chat"),
    "chat.investigate_media" to AuditKind("look", PorchIcons.Eye, "Looked at photos and voice messages in a chat"),
    "chat.investigate_reactions" to AuditKind("look", PorchIcons.Eye, "Looked at reactions in a chat"),
    "chat.investigate_removed" to AuditKind("look", PorchIcons.Eye, "Looked at messages removed from {who}"),
    "chat.message_removed" to AuditKind("content", PorchIcons.Trash, "Removed a chat message from {who}"),
    "chat.reaction_removed" to AuditKind("content", PorchIcons.Trash, "Removed {who}'s reaction in a chat"),
    "content.message_removed" to AuditKind("content", PorchIcons.Trash, "Removed a reported message from {who}"),
    "content.post_removed" to AuditKind("content", PorchIcons.Trash, "Removed a post by {who}"),
    "content.comment_removed" to AuditKind("content", PorchIcons.Trash, "Removed a comment by {who}"),
    "content.note_removed" to AuditKind("content", PorchIcons.Trash, "Removed {who}'s note"),
    "content.story_removed" to AuditKind("content", PorchIcons.Trash, "Removed a story by {who}"),
    "user.content_removed" to AuditKind("content", PorchIcons.Trash, "Removed everything {who} posted"),
    "content.post_edited" to AuditKind("content", PorchIcons.Edit, "Edited a post by {who}"),
    "content.comment_edited" to AuditKind("content", PorchIcons.Edit, "Edited a comment by {who}"),
    "group.edited" to AuditKind("content", PorchIcons.Edit, "Edited a group made by {who}"),
    "group.deleted" to AuditKind("content", PorchIcons.Trash, "Deleted a group made by {who}"),
    "post.boost" to AuditKind("content", PorchIcons.Rocket, "Changed the reach of a post by {who}"),
    "report.remove" to AuditKind("content", PorchIcons.Flag, "Handled a report: removed what {who} shared"),
    "report.dismiss" to AuditKind("content", PorchIcons.Flag, "Dismissed a report about {who}"),
    "report.deleted" to AuditKind("content", PorchIcons.Trash, "Deleted a resolved report about {who} for good"),
    "user.banned" to AuditKind("people", PorchIcons.Block, "Banned {who}"),
    "user.suspended" to AuditKind("people", PorchIcons.Block, "Suspended {who}"),
    "user.unbanned" to AuditKind("people", PorchIcons.Check, "Lifted the ban on {who}"),
    "user.restrict" to AuditKind("people", PorchIcons.Block, "Changed what {who} can do"),
    "profile.edited" to AuditKind("people", PorchIcons.Edit, "Edited {who}'s profile"),
    "profile.reach" to AuditKind("people", PorchIcons.Rocket, "Changed how far {who}'s posts reach"),
    "staff.role_changed" to AuditKind("people", PorchIcons.Shield, "Changed {who}'s staff role"),
    "staff.powers_changed" to AuditKind("people", PorchIcons.Shield, "Changed what {who} may do as staff"),
    "account.recovery_requested" to AuditKind("people", PorchIcons.Key, "Started account recovery for {who}"),
    "notice.sent" to AuditKind("people", PorchIcons.Mail, "Sent a notice to {who}"),
    "bot.paused" to AuditKind("people", PorchIcons.Bot, "Paused the bot {who}"),
    "bot.staff_on" to AuditKind("people", PorchIcons.Bot, "Took the bot {who} into the staff"),
    "bot.staff_off" to AuditKind("people", PorchIcons.Bot, "Took the bot {who} out of the staff"),
    "bot.resumed" to AuditKind("people", PorchIcons.Bot, "Let the bot {who} go on"),
    "bot.access_reviewed" to AuditKind("people", PorchIcons.Bot, "Reviewed what the bot {who} can do"),
    "verification.approved" to AuditKind("badges", PorchIcons.Verified, "Verified {who}"),
    "verification.declined" to AuditKind("badges", PorchIcons.Verified, "Declined {who}'s verification request"),
    "verification.kept" to AuditKind("badges", PorchIcons.Verified, "Rechecked {who}'s tick and kept it"),
    "verification.removed" to AuditKind("badges", PorchIcons.Verified, "Removed {who}'s verified tick"),
    "verification.id_opened" to AuditKind("look", PorchIcons.Eye, "Opened the ID {who} sent"),
    "verification.id_cleanup" to AuditKind("badges", PorchIcons.Trash, "Deleted leftover ID pictures"),
    "verification.set" to AuditKind("badges", PorchIcons.Verified, "Changed {who}'s verification"),
    "badge.give" to AuditKind("badges", PorchIcons.Star, "Gave {who} a badge"),
    "badge.take" to AuditKind("badges", PorchIcons.Star, "Took a badge from {who}"),
    "badge.save" to AuditKind("badges", PorchIcons.Star, "Saved a badge"),
    "badge.delete" to AuditKind("badges", PorchIcons.Star, "Deleted a badge"),
    "shop.changed" to AuditKind("app", PorchIcons.Coins, "Changed the coin shop"),
    "coins.gift" to AuditKind("app", PorchIcons.Gift, "Gave everyone coins"),
    "coins.gift_ended" to AuditKind("app", PorchIcons.Gift, "Ended a gift to everyone"),
    "quest.saved" to AuditKind("app", PorchIcons.Coins, "Changed a quest"),
    "coins.given" to AuditKind("app", PorchIcons.Coins, "Gave coins to {who}"),
    "coins.taken" to AuditKind("app", PorchIcons.Coins, "Took coins back from {who}"),
    "announcement.set" to AuditKind("app", PorchIcons.Bell, "Put up the banner"),
    "announcement.cleared" to AuditKind("app", PorchIcons.Bell, "Took the banner down"),
    "broadcast.sent" to AuditKind("app", PorchIcons.Bell, "Sent a message to everyone"),
    "appeal.accepted" to AuditKind("people", PorchIcons.Undo, "Looked again and lifted what held for {who}"),
    "appeal.declined" to AuditKind("people", PorchIcons.Undo, "Looked again and kept what holds for {who}"),
    "problem.new" to AuditKind("people", PorchIcons.Mail, "Opened {who}'s problem report again"),
    "problem.doing" to AuditKind("people", PorchIcons.Mail, "Is looking into {who}'s problem report"),
    "problem.done" to AuditKind("people", PorchIcons.Mail, "Finished {who}'s problem report"),
    "problem.deleted" to AuditKind("people", PorchIcons.Trash, "Deleted {who}'s problem report"),
    "rule.set" to AuditKind("app", PorchIcons.Settings, "Changed a rule"),
    "username.reserved" to AuditKind("app", PorchIcons.At, "Added a username nobody can take"),
    "username.released" to AuditKind("app", PorchIcons.At, "Took a word off the usernames nobody can take"),
)
private val GROUPS = listOf("all" to "All", "look" to "Investigations", "people" to "People", "content" to "Posts and chats", "badges" to "Verification and badges", "app" to "App")

/** Actions with no words of their own yet (a newer database) still read as words. */
internal fun auditKind(action: String): AuditKind = AUDIT_KINDS[action] ?: when {
    action.startsWith("report.") -> AuditKind("content", PorchIcons.Flag, "Handled a report about {who}")
    action.startsWith("chat.investigate") || action.startsWith("account.investigate") -> AuditKind("look", PorchIcons.Eye, "Investigated {who}")
    else -> AuditKind("app", PorchIcons.History, action.replace('.', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() })
}

private fun plain(v: JsonElement?): String = when (v) {
    null, JsonNull -> ""
    is JsonPrimitive -> when (v.content) { "true" -> "yes"; "false" -> "no"; else -> v.content.replace("\\n", "\n") }
    is JsonObject -> v.entries.filter { plain(it.value).isNotBlank() }.joinToString("\n") { (k, x) -> "${label(k)}: ${plain(x)}" }
    is kotlinx.serialization.json.JsonArray -> v.joinToString(", ") { plain(it).replace('.', ' ') }
}
private fun label(key: String) = when (key) {
    "post_id", "post" -> "Post number"; "comment_id" -> "Comment number"; "message_id" -> "Message number"; "request_id" -> "Request number"
    "report_id" -> "Report number"; "notice_id" -> "Notice number"; "story_id" -> "Story number"; "chat" -> "Chat ID"; "self" -> "Own request"
    "before" -> "Before"; "days" -> "Days"; "recipients" -> "Sent to"; "key" -> "Badge"; "what" -> "Asked for"
    else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** The one detail worth seeing without opening the line: "Member → Moderator", "7 days", "50 coins"... */
internal fun auditDetail(r: AuditRow): String {
    val d = r.details ?: return ""
    fun s(k: String) = plain(d[k])
    if ("from" in d || "to" in d) return listOfNotNull(s("rule").ifBlank { null }?.replace('_', ' ')?.let { "$it:" }, s("from").ifBlank { "none" }, "→", s("to").ifBlank { "none" }).joinToString(" ")
    return when (r.action) {
        "user.suspended" -> s("days").let { if (it == "1") "1 day" else if (it.isBlank()) "" else "$it days" }
        "shop.changed" -> "${s("item")} · ${s("amount")} coins" + if (s("on_sale") == "yes") "" else " · hidden"
        "coins.given", "coins.taken" -> "${s("amount")} coins"
        "coins.gift" -> "${s("title")} · ${s("amount")} coins"
        "broadcast.sent" -> listOf(s("title"), s("recipients").let { if (it.isBlank()) "" else "to $it people" }).filter { it.isNotBlank() }.joinToString(" · ")
        "profile.edited" -> s("changed")
        "username.reserved", "username.released" -> return s("word")   // as it is, no capital
        "bot.paused" -> s("reason") + if (s("hours").isBlank()) " · until resumed" else " · ${s("hours")} h"
        "bot.access_reviewed" -> s("what") + if (s("approved") == "yes") " · approved" else " · declined"
        "verification.approved", "verification.declined", "verification.kept", "verification.removed" -> s("kind").let { if (it.isBlank()) "" else if (it == "identity") "ID tick" else "$it tick" }
        else -> listOf("kind", "name", "group", "title", "body", "key", "boost", "reach").firstNotNullOfOrNull { k -> s(k).ifBlank { null } }.orEmpty()
    }.replaceFirstChar { it.uppercase() }
}
internal fun auditReason(r: AuditRow): String = listOf("reason", "note").firstNotNullOfOrNull { plain(r.details?.get(it)).trim().ifBlank { null } }.orEmpty()

/** The same thing done again and again (reading page after page) is one line with a count; opening it shows every time. */
internal fun auditFold(rows: List<AuditRow>): List<List<AuditRow>> {
    val out = mutableListOf<MutableList<AuditRow>>()
    rows.forEach { r ->
        val last = out.lastOrNull()?.first()
        if (last != null && last.action == r.action && last.actorProfile == r.actorProfile && last.targetProfile == r.targetProfile && last.result == r.result && (last.undoneAt == null) == (r.undoneAt == null) &&
            auditReason(last) == auditReason(r) && auditDetail(last) == auditDetail(r) && localTime(last.createdAt)?.toLocalDate() == localTime(r.createdAt)?.toLocalDate()) out.last() += r
        else out += mutableListOf(r)
    }
    return out
}

private fun localTime(iso: String): ZonedDateTime? = runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()) }.getOrNull()
private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private fun dayName(d: LocalDate?): String = when (d) {
    null -> ""; LocalDate.now() -> "Today"; LocalDate.now().minusDays(1) -> "Yesterday"
    else -> d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "EEEE, d MMMM" else "d MMMM yyyy", Locale.ENGLISH))
}

/** Admin → Audit log: who did what, newest first. */
@Composable
fun AdminAudit(onOpenProfile: (String) -> Unit, actor: String? = null) {
    val scope = rememberCoroutineScope()
    var rows by rememberLast<List<AuditRow>?>("audit-rows${actor.orEmpty()}", null)
    var names by rememberLast<Map<String, String>>("audit-names", emptyMap())
    var error by remember { mutableStateOf<String?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var show by rememberSaveable { mutableStateOf(PAGE) }
    var q by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("all") }
    var open by remember { mutableStateOf<List<AuditRow>?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        attempt { Repo.auditLog(actor = actor) }.onSuccess { (r, n) -> rows = r; names = names + n; end = r.size < Repo.AUDIT_PAGE; error = null }.onFailure { error = Errors.message(it) }
    }
    fun more(lines: Int) {
        if (lines > show) { show += PAGE; return }
        val last = rows?.lastOrNull()?.id ?: return
        if (loading) return
        loading = true
        scope.launch {
            attempt { Repo.auditLog(before = last, actor = actor) }
                .onSuccess { (r, n) -> rows = rows.orEmpty() + r; names = names + n; end = r.size < Repo.AUDIT_PAGE; show += PAGE }.onFailure { AppState.toast(Errors.message(it)) }
            loading = false
        }
    }
    val owner = AppState.me?.staffRole == "owner"
    AuditBody(rows, names, error, end, loading, show, q, { q = it; show = PAGE }, group, { group = it; show = PAGE }, onOpen = { open = it }, onMore = ::more, onUndone = if (owner) ({ reload++ }) else null)
    open?.let { fold ->
        PorchSheet("Log details", onDismiss = { open = null }) { close ->
            AuditDetails(fold, names, if (owner) { { close { reload++ } } } else null) { user -> close { onOpenProfile(user) } }
        }
    }
}
private const val PAGE = 40

@Composable
internal fun AuditBody(
    rows: List<AuditRow>?, names: Map<String, String>, error: String?, end: Boolean, loading: Boolean, show: Int, q: String, onQ: (String) -> Unit,
    group: String, onGroup: (String) -> Unit, onOpen: (List<AuditRow>) -> Unit, onMore: (Int) -> Unit, onUndone: (() -> Unit)? = null,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val lines = remember(rows, names, q, group) {
        val s = q.trim().lowercase()
        auditFold(rows.orEmpty().filter { r ->
            (group == "all" || auditKind(r.action).group == group) &&
                (s.isEmpty() || "${sentence(r, names)} ${names[r.actorProfile]} ${r.action} ${r.details}".lowercase().contains(s))
        })
    }
    Column(Modifier.padding(vertical = Space.sm)) {
        SearchBox(q, onQ, "Search the log")
        PillTabs(GROUPS.map { it.second }, GROUPS.indexOfFirst { it.first == group }.coerceAtLeast(0), { onGroup(GROUPS[it].first) })
        when {
            rows == null && error == null -> ListLoading()
            rows == null -> Text(error.orEmpty(), Modifier.padding(Space.lg), color = quiet)
            lines.isEmpty() -> Text(if (q.isBlank()) "Nothing here yet." else "Nothing found.", Modifier.padding(Space.lg), color = quiet)
        }
        lines.take(show).groupBy { localTime(it.first().createdAt)?.toLocalDate() }.forEach { (day, list) ->
            Text(dayName(day), Modifier.padding(horizontal = Space.lg).padding(top = Space.md, bottom = Space.sm), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                list.forEachIndexed { i, it ->
                    if (i > 0) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 66.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    AuditLine(it, names, onUndone) { onOpen(it) }
                }
            }
        }
        if (rows != null && (lines.size > show || !end)) TextButton(onClick = { onMore(lines.size) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (loading) "Loading…" else "Show older")
        }
    }
}

private fun who(id: String?, names: Map<String, String>) = if (id == null) "someone" else names[id]?.let { "@$it" } ?: "a deleted profile"
private fun sentence(r: AuditRow, names: Map<String, String>) = auditKind(r.action).words.replace("{who}", who(r.targetProfile, names))

@Composable
private fun AuditTitle(r: AuditRow, names: Map<String, String>, modifier: Modifier = Modifier) {
    val parts = auditKind(r.action).words.split("{who}")
    Text(buildAnnotatedString {
        append(parts[0])
        if (parts.size > 1) { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(who(r.targetProfile, names)) }; append(parts[1]) }
    }, modifier, style = MaterialTheme.typography.bodyLarge)
}

/** Red for what was taken away, green for what was given or allowed, quiet for the rest. */
@Composable
private fun auditInk(action: String) = when (action) {
    in TOOK -> MaterialTheme.colorScheme.error
    in GAVE -> androidx.compose.ui.graphics.Color(0xFF31A24C)
    else -> MaterialTheme.colorScheme.onSurface
}
private val TOOK = AUDIT_KINDS.filterValues { k -> listOf("Removed", "Banned", "Suspended", "Deleted", "Took", "Declined", "Paused").any { k.words.startsWith(it) } }.keys
private val GAVE = AUDIT_KINDS.filterValues { k -> listOf("Verified", "Lifted", "Gave", "Rechecked", "Let ").any { k.words.startsWith(it) } }.keys

@Composable
private fun AuditLine(fold: List<AuditRow>, names: Map<String, String>, onUndone: (() -> Unit)?, onClick: () -> Unit) {
    val r = fold.first()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val bad = r.result != "ok"
    val ink = auditInk(r.action)
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "See details", onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Box(Modifier.size(38.dp).background(ink.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(auditKind(r.action).icon, null, Modifier.size(19.dp), tint = ink)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row {
                AuditTitle(r, names, Modifier.weight(1f))
                Text(localTime(r.createdAt)?.format(CLOCK).orEmpty(), Modifier.padding(start = Space.sm, top = 3.dp), style = MaterialTheme.typography.labelSmall, color = quiet)
            }
            val detail = auditDetail(r)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val reason = auditReason(r)
            if (reason.isNotBlank()) Text("“$reason”", style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(listOfNotNull(if (r.actorProfile == null) "By the system" else "By ${who(r.actorProfile, names)}", if (fold.size > 1) "${fold.size} times" else null, if (bad) "Didn't go through" else null)
                    .joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = if (bad) MaterialTheme.colorScheme.error else quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (r.undoneAt != null) Text("Undone", style = MaterialTheme.typography.labelMedium, color = quiet, fontWeight = FontWeight.SemiBold)
                else if (onUndone != null && fold.size == 1 && canUndo(r)) UndoButton(r, onUndone) { busy, ask ->
                    Text(if (busy) "Undoing…" else "Undo", Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(enabled = !busy, onClick = ask).padding(horizontal = 14.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Asks first, then the database turns it back, or says why it can't. */
@Composable
private fun UndoButton(r: AuditRow, onUndone: () -> Unit, button: @Composable (Boolean, () -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    button(busy) { asking = true }
    if (asking) com.porch.app.ui.components.ConfirmDialog("Undo this?", undoWords(r), "Undo", danger = false, onConfirm = {
        asking = false; busy = true
        scope.launch {
            attempt { com.porch.app.data.OwnerTools.undo(r.id) }.onSuccess { AppState.toast("Undone."); onUndone() }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }, onDismiss = { asking = false })
}

/** Everything the log holds about a line, with each exact time. */
@Composable
internal fun AuditDetails(fold: List<AuditRow>, names: Map<String, String>, onUndone: (() -> Unit)? = null, onOpenProfile: (String) -> Unit) {
    val r = fold.first()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun field(name: String, value: String) = Column {
        Text(name, style = MaterialTheme.typography.labelMedium, color = quiet)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        AuditTitle(r, names)
        field("Done by", (if (r.actorProfile == null) "System" else who(r.actorProfile, names)) + (r.actorRole?.let { " · $it" } ?: ""))
        if (r.result != "ok") field("Result", r.result.replace('_', ' ').replaceFirstChar { it.uppercase() })
        fold.forEach { x ->
            val shown = x.details?.entries?.mapNotNull { (k, v) -> plain(v).ifBlank { null }?.let { label(k) to it } }.orEmpty()
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text(localTime(x.createdAt)?.let { "${dayName(it.toLocalDate())}, ${it.format(CLOCK)}" }.orEmpty(), style = MaterialTheme.typography.titleSmall)
                shown.forEach { (k, v) -> field(k, v) }
                if (onUndone != null) OwnerOnLine(x, onUndone) else if (x.undoneAt != null) UndoneNote(x)
            }
        }
        r.targetProfile?.let { names[it] }?.let { user -> DialogConfirm({ onOpenProfile(user) }, Modifier.fillMaxWidth()) { Text("Open @$user") } }
    }
}

/** Lines the owner can turn back; the database decides (`owner_undo`), and says why when it can't. */
private val CAN_UNDO = setOf("user.suspended", "user.banned", "user.unbanned", "user.restrict", "verification.set", "verification.removed", "verification.approved", "staff.role_changed", "staff.powers_changed", "coins.given", "coins.taken",
    "badge.give", "badge.take", "rule.set", "post.boost", "profile.reach", "content.post_removed", "content.comment_removed", "bot.paused", "bot.resumed")
internal fun canUndo(r: AuditRow): Boolean = r.result == "ok" && r.undoneAt == null &&
    (r.action in CAN_UNDO || r.action == "report.remove" && (plain(r.details?.get("post_id")).isNotBlank() || plain(r.details?.get("comment_id")).isNotBlank()))

@Composable
private fun UndoneNote(r: AuditRow) = Text("Undone ${r.undoneAt?.let(::localTime)?.let { "${dayName(it.toLocalDate()).lowercase()}, ${it.format(CLOCK)}" }.orEmpty()}",
    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)

/** For the owner: undo, and the words of a message sent as Porch. */
@Composable
private fun OwnerOnLine(r: AuditRow, onUndone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val notice = remember(r) { plain(r.details?.get("notice_id")).toLongOrNull() }
    if (notice != null) {
        var words by remember { mutableStateOf<String?>(null) }
        if (words == null) TextButton(onClick = { scope.launch { attempt { com.porch.app.data.OwnerTools.noticeText(notice) }.onSuccess { words = it.ifBlank { "It was deleted." } }.onFailure { AppState.toast(Errors.message(it)) } } }) { Text("Read the message") }
        else Text(words.orEmpty(), style = MaterialTheme.typography.bodyLarge)
    }
    if (r.undoneAt != null) UndoneNote(r)
    if (canUndo(r)) UndoButton(r, onUndone) { busy, ask -> CardButton(if (busy) "Undoing…" else "Undo this", Modifier.padding(top = Space.sm).fillMaxWidth(), enabled = !busy, onClick = ask) }
}

internal fun undoWords(r: AuditRow): String = when (r.action) {
    "content.post_removed", "content.comment_removed", "report.remove" -> "It comes back where it was, and the person is told. Its reactions and comments don't come back."
    "verification.removed" -> "The tick comes back, and the person is told."
    "verification.approved" -> "The tick is taken away."
    "user.suspended", "user.banned" -> "They can use Porch again at once."
    "user.unbanned" -> "They are locked out again, the way they were."
    "coins.given" -> "The coins are taken back, if they still have them."
    "coins.taken" -> "They get the coins back."
    else -> "It goes back to how it was before."
}
