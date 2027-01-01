package dev.nguekwang.vnitas.ui.search

import dev.nguekwang.vnitas.ui.common.icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.paging.compose.collectAsLazyPagingItems
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.data.db.FileQuery
import dev.nguekwang.vnitas.data.db.SortOrder
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.MarksViewModel
import dev.nguekwang.vnitas.ui.QueryViewModel
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.FileRow
import dev.nguekwang.vnitas.ui.files.FileActionsSheet
import kotlinx.coroutines.delay

/** [label] is drawn on the chip; null means "any", drawn as the chip's icon alone. */
private enum class DateRange(val label: String?, val days: Int?) { ANY(null, null), WEEK("1w", 7), MONTH("1m", 30), YEAR("1y", 365) }

private enum class SizeRange(val label: String?, val min: Long?, val max: Long?) {
    ANY(null, null, null),
    SMALL("<10MB", null, 10L shl 20),
    MEDIUM("10\u2013100MB", 10L shl 20, 100L shl 20),
    LARGE("100MB\u20131GB", 100L shl 20, 1L shl 30),
    HUGE("\u22651GB", 1L shl 30, null),
}

/** Search by file name, title, artist, album or folder, with filters and sort. */
@UnstableApi
@Composable
fun SearchScreen(a: Actions) {
    var text by rememberSaveable { mutableStateOf("") }
    var debounced by rememberSaveable { mutableStateOf("") }
    var kinds by rememberSaveable { mutableStateOf(setOf<MediaKind>()) }
    var ext by rememberSaveable { mutableStateOf<String?>(null) }
    var date by rememberSaveable { mutableStateOf(DateRange.ANY) }
    var size by rememberSaveable { mutableStateOf(SizeRange.ANY) }
    var sort by rememberSaveable { mutableStateOf(SortOrder.NAME) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(text) {
        delay(250)
        debounced = text
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val dayStart = remember(date) { date.days?.let { System.currentTimeMillis() - it * 86_400_000L } }
    val query = FileQuery(
        text = debounced, kinds = kinds, ext = ext, modifiedAfter = dayStart,
        minSize = size.min, maxSize = size.max, sort = sort,
    )
    val hasFilter = debounced.isNotBlank() || kinds.isNotEmpty() || ext != null || date != DateRange.ANY || size != SizeRange.ANY
    val vm: QueryViewModel = viewModel(key = "search:$query") { QueryViewModel(a.c, query) }
    val items = vm.items.collectAsLazyPagingItems()
    val marks: MarksViewModel = viewModel { MarksViewModel(a.c) }
    val progress by marks.progress.collectAsState()
    var menu by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(MediaKind.VIDEO, MediaKind.AUDIO, MediaKind.IMAGE).forEach { k ->
                FilterChip(selected = k in kinds, onClick = { kinds = if (k in kinds) kinds - k else kinds + k; ext = null }, label = { Icon(k.icon(), k.label, Modifier.size(18.dp)) }, shape = Pill)
            }
            val exts = (if (kinds.isEmpty()) MediaTypes.VIDEO_EXT + MediaTypes.AUDIO_EXT + MediaTypes.IMAGE_EXT else kinds.flatMap {
                when (it) {
                    MediaKind.VIDEO -> MediaTypes.VIDEO_EXT
                    MediaKind.AUDIO -> MediaTypes.AUDIO_EXT
                    MediaKind.IMAGE -> MediaTypes.IMAGE_EXT
                    else -> emptySet()
                }
            }).sorted()
            ChipMenu(Icons.AutoMirrored.Filled.InsertDriveFile, ext?.uppercase(), listOf(null to null) + exts.map { Option(it.uppercase()) to it }) { ext = it }
            ChipMenu(Icons.Filled.CalendarMonth, date.label, DateRange.entries.map { (it.label?.let(::Option)) to it }) { date = it ?: DateRange.ANY }
            ChipMenu(Icons.Filled.Straighten, size.label, SizeRange.entries.map { (it.label?.let(::Option)) to it }) { size = it ?: SizeRange.ANY }
            ChipMenu(sort.icon, null, SortOrder.entries.map { Option(icon = it.icon) to it }, selected = sort != SortOrder.NAME) { sort = it ?: SortOrder.NAME }
        }
        if (!hasFilter) {
            EmptyState(Icons.Filled.Search)
            return@Column
        }
        Text("${items.itemCount}", style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn {
            items(items.itemCount) { i ->
                val f = items[i] ?: return@items
                FileRow(
                    f, onClick = { a.open(f, query.copy(kinds = setOf(f.mediaKind)), -1) }, onLongClick = { menu = f.path },
                    progress = progress[f.path],
                    subtitle = listOfNotNull(f.artist, "/" + f.parent, dev.nguekwang.vnitas.core.Format.size(f.size)).joinToString("  "),
                )
            }
        }
    }
    menu?.let { FileActionsSheet(a, listOf(it), onDismiss = { menu = null }) }
}

/** Filters are toggles, so they share the one pill shape (AGENTS.md). */
private val Pill = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)

/** One menu entry: a short value (a format, "1w", "<10MB") or an icon. A null option means "any". */
private data class Option(val text: String? = null, val icon: ImageVector? = null)

/** A filter chip drawn as [icon] plus the chosen value, centered; its menu lists the values, "any" first. */
@Composable
private fun <T> ChipMenu(
    icon: ImageVector, value: String?, options: List<Pair<Option?, T?>>,
    selected: Boolean = value != null, onPick: (T?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected, onClick = { open = true },
            // Symbol and value go in the label together, so the chip's padding is the same on both
            // sides and they sit in its center (AGENTS.md). A leading icon with an empty label sat left.
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(18.dp))
                    if (value != null) Text(value, Modifier.padding(start = 6.dp))
                }
            },
            shape = Pill,
        )
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (option, v) ->
                DropdownMenuItem(
                    text = {
                        when {
                            option == null -> Icon(Icons.Filled.AllInclusive, null)
                            option.icon != null -> Icon(option.icon, null)
                            else -> Text(option.text ?: "")
                        }
                    },
                    onClick = { onPick(v); open = false },
                )
            }
        }
    }
}
