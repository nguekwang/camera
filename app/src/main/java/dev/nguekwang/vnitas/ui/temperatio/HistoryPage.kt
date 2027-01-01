package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FullPage
import dev.nguekwang.vnitas.ui.common.InfoLine

/** The clock with a clockwise arrow around it (owner, 2027-01-01): opens the history of [service]. */
@Composable
fun HistoryButton(history: AppHistory, service: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Filled.Update, "$service history", tint = MaterialTheme.colorScheme.onSurface) }
    if (open) FullPage(onClose = { open = false }) {
        // Null until read, so the empty mark does not show first.
        val read by produceState<Result<List<HistoryEntry>>?>(null) { value = runCatching { history.of(service) } }
        read?.fold({ HistoryList(it) }, { ErrorBanner("The history cannot be read") })
    }
}

/** [entries] newest first: when, then what it was connected to, or why it failed. */
@Composable
internal fun HistoryList(entries: List<HistoryEntry>) {
    if (entries.isEmpty()) return EmptyState(Icons.Filled.Update)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        items(entries) { e ->
            val icon = when {
                !e.ok -> Icons.Filled.Warning
                e.action == "sync" -> Icons.Filled.Refresh
                e.action == "update" -> Icons.Filled.SystemUpdate
                else -> Icons.Filled.CloudSync
            }
            InfoLine(icon, "${e.time}\n${historyText(e)}", if (e.ok) e.action else "${e.action} failed")
        }
    }
}

internal fun historyText(e: HistoryEntry): String =
    listOfNotNull(e.account?.ifEmpty { null }, e.files?.let { "$it files" }, e.removed?.takeIf { it > 0 }?.let { "$it removed" }, e.error)
        .joinToString("  ")
