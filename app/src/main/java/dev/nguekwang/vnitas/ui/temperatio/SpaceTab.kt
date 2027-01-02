package dev.nguekwang.vnitas.ui.temperatio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.data.api.GhRepo
import dev.nguekwang.vnitas.data.db.KindUsage
import dev.nguekwang.vnitas.data.local.LocalFiles
import dev.nguekwang.vnitas.data.local.StorageAccess
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.GroupFrame
import dev.nguekwang.vnitas.ui.common.GroupLine
import dev.nguekwang.vnitas.ui.common.InfoLine
import dev.nguekwang.vnitas.ui.common.icon
import dev.nguekwang.vnitas.ui.local.StorageGate
import dev.nguekwang.vnitas.ui.theme.DarkGray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** One part of a used space: a kind of file, or a repository. [name] is how many files, or the repository's name. */
internal data class SpacePart(val icon: ImageVector, val label: String, val name: String, val bytes: Long)

/** The space used on B2 (as of the last sync), on GitHub and under the local:// root, each in the same frame. */
@UnstableApi
@Composable
internal fun SpaceTab(a: Actions) {
    val context = LocalContext.current
    val b2 by a.c.db.files().usage().collectAsState(initial = null)
    SpaceGroup(Icons.Filled.Cloud, "B2", b2?.let { Result.success(kindParts(it)) })

    val github by produceState<Result<List<SpacePart>>?>(null) { value = reading { repoParts(a.c.github.repos()) } }
    SpaceGroup(Icons.Filled.Code, "GitHub", github)

    // Until the app may read the storage, the key symbol that asks for it is in the frame.
    var granted by remember { mutableStateOf(StorageAccess.granted(context)) }
    LifecycleResumeEffect(Unit) { granted = StorageAccess.granted(context); onPauseOrDispose {} }
    if (!granted) GroupFrame { StorageGate {} }
    else {
        val local by produceState<Result<List<SpacePart>>?>(null) {
            value = reading {
                withContext(Dispatchers.IO) { kindParts(LocalFiles.usage(StorageAccess.volumes(context).map { it.root }) { !isActive }) }
            }
        }
        SpaceGroup(Icons.Filled.PhoneAndroid, "This device", local)
    }
}

private suspend fun <T> reading(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/** The four kinds, always all of them and in one order, so B2 and the phone line up. */
internal fun kindParts(usage: List<KindUsage>): List<SpacePart> = MediaKind.entries.map { k ->
    val u = usage.firstOrNull { it.kind == k.code }
    SpacePart(k.icon(), k.label, "${u?.count ?: 0}", u?.bytes ?: 0)
}

/** The three largest repositories, and how many others there are, together. */
internal fun repoParts(repos: List<GhRepo>): List<SpacePart> {
    val sorted = repos.sortedByDescending { it.bytes }
    // Four fit: with exactly four, the last one is shown by its name as well.
    val named = if (sorted.size <= 4) sorted else sorted.take(3)
    val rest = sorted.drop(named.size)
    return named.map { SpacePart(Icons.Filled.Folder, it.fullName, it.fullName.substringAfter('/'), it.bytes) } +
        if (rest.isEmpty()) emptyList() else listOf(SpacePart(Icons.Filled.MoreHoriz, "Others", "${rest.size}", rest.sumOf { it.bytes }))
}

/** The whole on the first line, a bar split by the parts, then each part. A turning mark while [parts] is null. */
@Composable
internal fun SpaceGroup(icon: ImageVector, label: String, parts: Result<List<SpacePart>>?) {
    GroupFrame {
        val list = parts?.getOrNull()
        val total = list?.sumOf { it.bytes } ?: 0
        GroupLine(icon, label, if (list != null) Format.size(total) else "") {
            if (parts == null) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        parts?.exceptionOrNull()?.let { InfoLine(Icons.Filled.Warning, ErrorText.of(it), "Could not read", MaterialTheme.colorScheme.error) }
        if (list.isNullOrEmpty()) return@GroupFrame
        if (total > 0) Row(Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            list.filter { it.bytes > 0 }.forEach {
                Box(Modifier.fillMaxHeight().weight(it.bytes.toFloat() / total).background(DarkGray, RoundedCornerShape(4.dp)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            list.forEach { p ->
                Column(Modifier.weight(1f).padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(p.icon, p.label, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                    Text(p.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Text(Format.size(p.bytes), style = MaterialTheme.typography.bodySmall, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
