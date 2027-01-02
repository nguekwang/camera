package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.theme.DarkGray

private val TARGETS = listOf(AppHistory.B2 to "b2", AppHistory.GITHUB to "git", AppHistory.APP to "app")
private val STATUSES = listOf(true to "ok", false to "failed")

/** How the width is shared by target, time and status, the same in the titles and the rows. */
private val WIDTHS = listOf(0.9f, 2f, 1.1f)

@Composable
internal fun HistoryTab(history: AppHistory) {
    // Null until read, so the empty mark does not show first.
    val read by produceState<Result<List<HistoryEntry>>?>(null) { value = runCatching { history.all() } }
    read?.fold({ HistoryTable(it) }, { ErrorBanner("The history cannot be read") })
}

/** The entries of [target] that ended as [ok] says; null for either means any. */
internal fun filtered(entries: List<HistoryEntry>, target: String? = null, ok: Boolean? = null): List<HistoryEntry> =
    entries.filter { (target == null || it.service == target) && (ok == null || it.ok == ok) }

/**
 * A table with one row for each entry (owner, 2027-01-02), newest first: Target, Time, Status, in
 * words. A tap on Target or Status narrows the table down by that column; the title then sits on
 * the shared pill and shows what was chosen.
 */
@Composable
internal fun HistoryTable(entries: List<HistoryEntry>) {
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var ok by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val shown = remember(entries, target, ok) { filtered(entries, target, ok) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(WIDTHS[0])) { ChoiceTitle("Target", TARGETS, target) { target = it } }
            Text("Time", Modifier.weight(WIDTHS[1]).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
            Box(Modifier.weight(WIDTHS[2])) { ChoiceTitle("Status", STATUSES, ok) { ok = it } }
        }
        if (shown.isEmpty()) EmptyState(Icons.Filled.Update)
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            items(shown) { HistoryRow(it) }
        }
    }
}

/** A column's title, on the pill while its column is narrowed down. */
@Composable
private fun Title(text: String, chosen: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(percent = 50)).then(if (chosen) Modifier.background(DarkGray) else Modifier)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

/** A title that opens a menu of its column's values; "all" takes the choice back. */
@Composable
private fun <T : Any> ChoiceTitle(name: String, values: List<Pair<T, String>>, chosen: T?, onChoose: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Title(values.firstOrNull { it.first == chosen }?.second ?: name, chosen != null) { open = true }
    AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        (listOf<Pair<T?, String>>(null to "all") + values).forEach { (value, text) ->
            AppMenuItem(onClick = { onChoose(value); open = false }, selected = value == chosen) { Text(text) }
        }
    }
}

/** The target, the time and the status. A tap shows or hides the rest under them. */
@Composable
private fun HistoryRow(e: HistoryEntry) {
    var open by remember(e) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { open = !open }
            .heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(Modifier.fillMaxWidth()) {
            val cells = listOf(TARGETS.firstOrNull { it.first == e.service }?.second ?: e.service, e.time, STATUSES.first { it.first == e.ok }.second)
            cells.forEachIndexed { i, text -> Text(text, Modifier.weight(WIDTHS[i]).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1) }
        }
        if (open) Text(historyText(e), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** What was done, with what, and why it failed. */
internal fun historyText(e: HistoryEntry): String =
    listOfNotNull(e.action, e.account?.ifEmpty { null }, e.files?.let { "$it files" }, e.removed?.takeIf { it > 0 }?.let { "$it removed" }, e.error)
        .joinToString("  ")
