package com.porch.app.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Brain
import com.porch.app.data.Errors
import com.porch.app.data.Feelings
import com.porch.app.data.Personality
import com.porch.app.data.Repo
import com.porch.app.data.TestHistory
import com.porch.app.data.TestResult
import com.porch.app.data.attempt
import com.porch.app.data.parseInstant
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "31 Dec 2026". */
internal fun testDay(iso: String): String =
    parseInstant(iso)?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)).orEmpty()

@Composable
internal fun rememberTestHistory(): TestHistory { val c = LocalContext.current; return remember { TestHistory(Personality.get(c), Brain.get(c), Feelings.get(c)) } }

/** Your own results, newest first; null until they are here. */
@Composable
internal fun rememberTestResults(): List<TestResult>? {
    var all by com.porch.app.ui.components.rememberLast<List<TestResult>?>("tests/${AppState.me?.id}", null)
    val version by AppState.version.collectAsState()
    LaunchedEffect(version) { attempt { Repo.testResults() }.onSuccess { all = it } }
    return all
}

/** Under your own result: when you took it, and how you changed since the first time. Only you see it. */
@Composable
internal fun OverTime(test: String, ink: Color) {
    val all = rememberTestResults() ?: return
    val mine = remember(all) { all.filter { it.test == test } }
    val scope = rememberCoroutineScope()
    var gone by remember { mutableStateOf<TestResult?>(null) }
    if (mine.isNotEmpty()) OverTimeBody(rememberTestHistory(), test, mine, ink) { gone = it }
    gone?.let { r ->
        ConfirmDialog("Delete this result?", "The one from ${testDay(r.takenAt)}. This can't be undone.", "Delete", onConfirm = {
            gone = null
            scope.launch { attempt { Repo.forgetTestResult(r.id) }.onSuccess { AppState.bump() }.onFailure { AppState.toast(Errors.message(it)) } }
        }, onDismiss = { gone = null })
    }
}

/** How many times the small lines go back, and how many the list shows at first. */
private const val POINTS = 12
private const val FIRST = 4

@Composable
internal fun OverTimeBody(h: TestHistory, test: String, mine: List<TestResult>, ink: Color, onDelete: (TestResult) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var open by remember { mutableStateOf(false) }
    Text("Over time", Modifier.padding(top = Space.sm), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (mine.size > 1) {
        val line = remember(mine) { mine.take(POINTS).reversed().map { h.parts(test, it.result) } }
        line.last().indices.forEach { i ->
            val points = line.mapNotNull { it.getOrNull(i) }
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(points.last().name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Line(points.map { it.percent }, ink)
                Text("${points.first().says} → ${points.last().says}", Modifier.widthIn(min = 96.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, maxLines = 1)
            }
        }
    }
    (if (open) mine else mine.take(FIRST)).forEachIndexed { i, r ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(testDay(r.takenAt), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(listOfNotNull(h.name(test, r.result), mine.getOrNull(i + 1)?.let { h.change(test, it.result, r.result) }).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
            IconButton(onClick = { onDelete(r) }) { Icon(PorchIcons.Trash, "Delete the result of ${testDay(r.takenAt)}", Modifier.size(18.dp), tint = quiet) }
        }
    }
    if (!open && mine.size > FIRST) Text("See all ${mine.size}", Modifier.clickable { open = true }.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Text(if (mine.size > 1) "Only you see this." else "Only you see this. Take the test again in a year and see how you changed.", style = MaterialTheme.typography.bodySmall, color = quiet)
}

/** One thing through the years, 0 at the bottom and 100 on top. */
@Composable
private fun Line(points: List<Int>, ink: Color) = Canvas(Modifier.padding(horizontal = 10.dp).width(76.dp).height(26.dp)) {
    val edge = 4.dp.toPx()
    fun at(i: Int) = Offset(edge + (size.width - 2 * edge) * i / (points.size - 1), edge + (size.height - 2 * edge) * (100 - points[i]) / 100f)
    for (i in 1 until points.size) drawLine(ink.copy(alpha = 0.6f), at(i - 1), at(i), 2.dp.toPx(), StrokeCap.Round)
    drawCircle(ink, 3.5.dp.toPx(), at(points.size - 1))
}
