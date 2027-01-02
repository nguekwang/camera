package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FullPage
import dev.nguekwang.vnitas.ui.common.GroupFrame
import dev.nguekwang.vnitas.ui.common.GroupLine
import dev.nguekwang.vnitas.ui.common.InfoLine

/** Rows of a [HistoryGroup]; B2 syncs every hour, so all of them would push the next group far down. */
private const val NEWEST = 5

/** The newest entries of [service] in its frame; the dots open all of them on a page of their own. */
@Composable
fun HistoryGroup(history: AppHistory, service: String, icon: ImageVector) {
    var open by remember { mutableStateOf(false) }
    // Null until read, so the empty mark does not show first.
    val read by produceState<Result<List<HistoryEntry>>?>(null) { value = runCatching { history.of(service) } }
    val entries = read?.getOrNull().orEmpty()
    GroupFrame {
        GroupLine(icon, "$service history", if (read?.getOrNull()?.isEmpty() == true) "\u2014" else "") {
            if (entries.size > NEWEST) IconButton(onClick = { open = true }) {
                Icon(Icons.Filled.MoreHoriz, "All of it", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (read?.isFailure == true) ErrorBanner("The history cannot be read")
        entries.take(NEWEST).forEach { HistoryRow(it) }
    }
    if (open) FullPage(onClose = { open = false }) { HistoryList(entries) }
}

/** [entries] newest first. */
@Composable
internal fun HistoryList(entries: List<HistoryEntry>) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) { items(entries) { HistoryRow(it) } }
}

/** When, then what it was connected to, or why it failed. */
@Composable
private fun HistoryRow(e: HistoryEntry) {
    val icon = when {
        !e.ok -> Icons.Filled.Warning
        e.action == "sync" -> Icons.Filled.Refresh
        e.action == "update" -> Icons.Filled.SystemUpdate
        else -> Icons.Filled.CloudSync
    }
    InfoLine(icon, "${e.time}\n${historyText(e)}", if (e.ok) e.action else "${e.action} failed")
}

internal fun historyText(e: HistoryEntry): String =
    listOfNotNull(e.account?.ifEmpty { null }, e.files?.let { "$it files" }, e.removed?.takeIf { it > 0 }?.let { "$it removed" }, e.error)
        .joinToString("  ")
