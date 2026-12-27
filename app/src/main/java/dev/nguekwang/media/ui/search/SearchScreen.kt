package dev.nguekwang.media.ui.search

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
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
import dev.nguekwang.media.core.MediaKind
import dev.nguekwang.media.core.MediaTypes
import dev.nguekwang.media.data.db.FileQuery
import dev.nguekwang.media.data.db.SortOrder
import dev.nguekwang.media.ui.Actions
import dev.nguekwang.media.ui.MarksViewModel
import dev.nguekwang.media.ui.QueryViewModel
import dev.nguekwang.media.ui.common.EmptyState
import dev.nguekwang.media.ui.common.FileRow
import dev.nguekwang.media.ui.files.FileActionsSheet
import kotlinx.coroutines.delay

private enum class DateRange(val label: String, val days: Int?) { ANY("いつでも", null), WEEK("1週間以内", 7), MONTH("1か月以内", 30), YEAR("1年以内", 365) }

private enum class SizeRange(val label: String, val min: Long?, val max: Long?) {
    ANY("すべてのサイズ", null, null),
    SMALL("10MB未満", null, 10L shl 20),
    MEDIUM("10MB〜100MB", 10L shl 20, 100L shl 20),
    LARGE("100MB〜1GB", 100L shl 20, 1L shl 30),
    HUGE("1GB以上", 1L shl 30, null),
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
    val favs by marks.favorites.collectAsState()
    var menu by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { a.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "戻る") }
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text("ファイル名・曲名・アーティスト・アルバム・フォルダ") },
                trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Close, "消す") } },
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(MediaKind.VIDEO, MediaKind.AUDIO, MediaKind.IMAGE).forEach { k ->
                FilterChip(selected = k in kinds, onClick = { kinds = if (k in kinds) kinds - k else kinds + k; ext = null }, label = { Text(k.label) })
            }
            val exts = (if (kinds.isEmpty()) MediaTypes.VIDEO_EXT + MediaTypes.AUDIO_EXT + MediaTypes.IMAGE_EXT else kinds.flatMap {
                when (it) {
                    MediaKind.VIDEO -> MediaTypes.VIDEO_EXT
                    MediaKind.AUDIO -> MediaTypes.AUDIO_EXT
                    MediaKind.IMAGE -> MediaTypes.IMAGE_EXT
                    else -> emptySet()
                }
            }).sorted()
            ChipMenu(ext?.uppercase() ?: "形式", ext != null, listOf("すべての形式" to null) + exts.map { it.uppercase() to it }) { ext = it }
            ChipMenu(date.label, date != DateRange.ANY, DateRange.entries.map { it.label to it }) { date = it ?: DateRange.ANY }
            ChipMenu(size.label, size != SizeRange.ANY, SizeRange.entries.map { it.label to it }) { size = it ?: SizeRange.ANY }
            ChipMenu(sort.label, sort != SortOrder.NAME, SortOrder.entries.map { it.label to it }) { sort = it ?: SortOrder.NAME }
        }
        if (!hasFilter) {
            EmptyState("検索", "言葉を入れるか、種類・形式・更新日時・サイズで絞り込みます")
            return@Column
        }
        Text("${items.itemCount} 件", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn {
            items(items.itemCount) { i ->
                val f = items[i] ?: return@items
                FileRow(
                    f, onClick = { a.open(f, query.copy(kinds = setOf(f.mediaKind)), -1) }, onLongClick = { menu = f.path },
                    favorite = f.path in favs,
                    subtitle = listOfNotNull(f.artist, "/" + f.parent, dev.nguekwang.media.core.Format.size(f.size)).joinToString("  "),
                )
            }
        }
    }
    menu?.let { FileActionsSheet(a, listOf(it), onDismiss = { menu = null }) }
}

@Composable
private fun <T> ChipMenu(label: String, selected: Boolean, options: List<Pair<String, T?>>, onPick: (T?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = selected, onClick = { open = true }, label = { Text(label) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (text, value) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { onPick(value); open = false })
            }
        }
    }
}
