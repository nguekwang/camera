package dev.nguekwang.vnitas.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.asFlow
import androidx.media3.common.util.UnstableApi
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.data.settings.AppSettings
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.ErrorBanner

/**
 * The top of the temperatio tab: manual sync of the B2 list with the time of the last sync,
 * and why the last sync failed (owner, 2026-12-31).
 */
@UnstableApi
@Composable
fun HomePanel(a: Actions) {
    val settings by a.c.settings.flow.collectAsState(initial = AppSettings())
    val context = LocalContext.current
    val syncing by produceState(false) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData("sync-now").asFlow().collect { list ->
            value = list.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        }
    }

    Column {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !syncing) { a.syncNow() }.padding(horizontal = 16.dp, vertical = 12.dp),
            // Not a sentence, so centered (AGENTS.md).
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.Refresh, null, tint = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(12.dp))
            val last = if (settings.lastSyncAt > 0) Format.date(settings.lastSyncAt) else "\u2014"
            Text("manual sync [last-synced: $last]", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        if (settings.lastSyncError.isNotEmpty()) {
            val (cause, next) = ErrorText.lines(settings.lastSyncError)
            ErrorBanner(if (next == null) cause else "$cause\n$next")
        }
    }
}
