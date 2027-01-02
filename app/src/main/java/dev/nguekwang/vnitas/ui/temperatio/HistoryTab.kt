package dev.nguekwang.vnitas.ui.temperatio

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.ToggleSymbol

private val TARGETS = listOf(
    AppHistory.B2 to Icons.Filled.Cloud,
    AppHistory.GITHUB to Icons.Filled.Code,
    AppHistory.APP to Icons.Filled.SystemUpdate,
)

@Composable
internal fun HistoryTab(history: AppHistory) {
    // Null until read, so the empty mark does not show first.
    val read by produceState<Result<List<HistoryEntry>>?>(null) { value = runCatching { history.all() } }
    read?.fold({ HistoryTable(it) }, { ErrorBanner("The history cannot be read") })
}

/** The entries of [target] (null: every target), only the failed ones when [failed]. */
internal fun filtered(entries: List<HistoryEntry>, target: String?, failed: Boolean): List<HistoryEntry> =
    entries.filter { (target == null || it.service == target) && (!failed || !it.ok) }

/**
 * One row for each entry (owner, 2027-01-02), newest first, in two columns: the target and the
 * time. The symbols on top narrow it down to one target, to what failed, or both; a second tap
 * takes that back.
 */
@Composable
internal fun HistoryTable(entries: List<HistoryEntry>) {
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val shown = remember(entries, target, failed) { filtered(entries, target, failed) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            TARGETS.forEach { (name, icon) ->
                ToggleSymbol(target == name, { target = if (it) name else null }) { Icon(icon, "Only $name") }
            }
            ToggleSymbol(failed, { failed = it }) { Icon(Icons.Filled.Warning, "Only failed") }
        }
        if (shown.isEmpty()) EmptyState(Icons.Filled.Update)
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            items(shown) { HistoryRow(it) }
        }
    }
}

/** The target and the time, with a warning sign at the right end when it failed. A tap shows or hides the rest under it. */
@Composable
private fun HistoryRow(e: HistoryEntry) {
    var open by remember(e) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { open = !open }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(TARGETS.firstOrNull { it.first == e.service }?.second ?: Icons.Filled.Update, e.service, tint = MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(e.time, style = MaterialTheme.typography.bodyLarge)
            if (open) Text(historyText(e), style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (!e.ok) Icon(Icons.Filled.Warning, "Failed", tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** What was done, with what, and why it failed. */
internal fun historyText(e: HistoryEntry): String =
    listOfNotNull(e.action, e.account?.ifEmpty { null }, e.files?.let { "$it files" }, e.removed?.takeIf { it > 0 }?.let { "$it removed" }, e.error)
        .joinToString("  ")
