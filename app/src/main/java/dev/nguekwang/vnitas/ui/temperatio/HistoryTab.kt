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
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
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
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FullPage
import dev.nguekwang.vnitas.ui.common.OkButton
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import java.time.LocalDate
import java.time.ZoneOffset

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

/** The entries of [target], of the days [from] to [to] (YYYY-MM-DD, both included), that ended as [ok] says; null means any. */
internal fun filtered(entries: List<HistoryEntry>, target: String? = null, from: String? = null, to: String? = null, ok: Boolean? = null): List<HistoryEntry> =
    entries.filter {
        // Dates written this way sort as text.
        val day = it.time.take(10)
        (target == null || it.service == target) && (from == null || day >= from) && (to == null || day <= to) && (ok == null || it.ok == ok)
    }

/**
 * A table with one row for each entry (owner, 2027-01-02), newest first: Target, Time, Status, in
 * words. A tap on a column's title narrows the table down by that column; the title then sits on
 * the shared pill and shows what was chosen.
 */
@Composable
internal fun HistoryTable(entries: List<HistoryEntry>) {
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var from by rememberSaveable { mutableStateOf<String?>(null) }
    var to by rememberSaveable { mutableStateOf<String?>(null) }
    var ok by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val shown = remember(entries, target, from, to, ok) { filtered(entries, target, from, to, ok) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(WIDTHS[0])) { ChoiceTitle("Target", TARGETS, target) { target = it } }
            Box(Modifier.weight(WIDTHS[1])) {
                Title(if (from == null) "Time" else if (from == to) "$from" else "$from\n$to", chosen = from != null) { picking = true }
            }
            Box(Modifier.weight(WIDTHS[2])) { ChoiceTitle("Status", STATUSES, ok) { ok = it } }
        }
        if (shown.isEmpty()) EmptyState(Icons.Filled.Update)
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            items(shown) { HistoryRow(it) }
        }
    }
    if (picking) FullPage(onClose = { picking = false }) {
        DaysPicker(from, to, onClose = { picking = false }) { a, b -> from = a; to = b; picking = false }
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

/** A calendar to pick the first and the last day; one day alone is both. The crossed-out funnel takes the days back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DaysPicker(from: String?, to: String?, onClose: () -> Unit, onPick: (String?, String?) -> Unit) {
    // The picker counts in UTC midnights, whatever the phone's zone is.
    fun millis(day: String?) = day?.let { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    fun day(ms: Long?) = ms?.let { LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L)).toString() }
    val state = rememberDateRangePickerState(millis(from), millis(to))
    Column(Modifier.fillMaxSize()) {
        DateRangePicker(
            state, Modifier.weight(1f), title = null, headline = null, showModeToggle = false,
            colors = DatePickerDefaults.colors(
                containerColor = Ground, weekdayContentColor = LightGray, subheadContentColor = LightGray,
                dayContentColor = LightGray, todayContentColor = LightGray, todayDateBorderColor = DarkGray,
                selectedDayContainerColor = DarkGray, selectedDayContentColor = LightGray,
                dayInSelectionRangeContainerColor = DarkGray, dayInSelectionRangeContentColor = LightGray, dividerColor = DarkGray,
            ),
        )
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            CancelButton(onClose)
            if (from != null) TextButton(onClick = { onPick(null, null) }) { Icon(Icons.Filled.FilterAltOff, "All days", tint = LightGray) }
            val first = day(state.selectedStartDateMillis)
            OkButton({ onPick(first, day(state.selectedEndDateMillis) ?: first) }, enabled = first != null)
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
