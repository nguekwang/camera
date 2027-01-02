package dev.nguekwang.vnitas.ui.net

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.NotConfiguredException
import dev.nguekwang.vnitas.data.local.StorageAccess
import dev.nguekwang.vnitas.net.NetFilter
import dev.nguekwang.vnitas.net.NetItem
import dev.nguekwang.vnitas.net.NetKind
import dev.nguekwang.vnitas.net.NetQueue
import dev.nguekwang.vnitas.net.NetSort
import dev.nguekwang.vnitas.net.NetSource
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FillButton
import dev.nguekwang.vnitas.ui.common.ListRow
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.RowProgress
import dev.nguekwang.vnitas.ui.common.SectionDivider
import dev.nguekwang.vnitas.ui.common.SubTabs
import dev.nguekwang.vnitas.ui.common.ThumbBox
import dev.nguekwang.vnitas.ui.common.ToggleSymbol
import dev.nguekwang.vnitas.ui.theme.DarkGray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One list of one source. [items] is null while it is being read. */
data class NetList(val items: List<NetItem>? = null, val error: String? = null)

/** Keeps the lists read since indago was opened, so going between channels does not read them again. */
@UnstableApi
class NetViewModel(private val c: AppContainer) : ViewModel() {
    private val lists = mutableMapOf<String, NetList>()
    private var job: Job? = null
    var shown by mutableStateOf(NetList())
        private set

    fun show(source: NetSource, kind: NetKind, again: Boolean = false) {
        val address = source.address(kind)
        job?.cancel()
        lists[address]?.takeIf { it.items != null && !again }?.let { shown = it; return }
        shown = NetList()
        job = viewModelScope.launch {
            val got = try {
                NetList(c.ytDlp.list(source, kind))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NetList(error = ErrorText.of(e))
            }
            lists[address] = got
            shown = got
        }
    }
}

private val KINDS = listOf(
    NetKind.VIDEO to (Icons.Filled.Videocam to "Videos"),
    NetKind.SHORT to (Icons.Filled.Bolt to "Shorts"),
    NetKind.LIVE to (Icons.Filled.Sensors to "Live"),
)

/** The indago tab: channels and pages on the web; what they list is filtered, picked and saved to this phone or to B2. */
@UnstableApi
@Composable
fun NetScreen(a: Actions) {
    val context = LocalContext.current
    val vm: NetViewModel = viewModel { NetViewModel(a.c) }
    val sources by a.c.net.sources.collectAsState()
    val saved by a.c.net.saved.collectAsState()
    val running by remember { NetQueue.running(context) }.collectAsState(emptyMap())
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(NetKind.VIDEO) }
    val source = sources.firstOrNull { it.name == name } ?: sources.firstOrNull()
    androidx.compose.runtime.LaunchedEffect(source, kind) { source?.let { vm.show(it, kind) } }
    NetContent(
        sources, source, kind, if (source == null) NetList(emptyList()) else vm.shown, saved, running,
        onSource = { name = it.name },
        onKind = { kind = it },
        onAdd = { a.c.net.add(it); name = it.name },
        onRemove = { a.c.net.remove(it) },
        onRetry = { source?.let { vm.show(it, kind, again = true) } },
        onCancel = { NetQueue.cancel(context) },
        onSave = { items, audio, b2 ->
            when {
                b2 && !a.c.secrets.hasStored() -> { a.message(ErrorText.of(NotConfiguredException())); false }
                // local:// asks for the access it needs.
                !b2 && !StorageAccess.granted(context) -> { a.nav.navigate("local"); false }
                else -> { NetQueue.add(context, items, audio, b2); true }
            }
        },
    )
}

@Composable
fun NetContent(
    sources: List<NetSource>,
    source: NetSource?,
    kind: NetKind,
    list: NetList,
    saved: Set<String>,
    running: Map<String, Float>,
    onSource: (NetSource) -> Unit = {},
    onKind: (NetKind) -> Unit = {},
    onAdd: (NetSource) -> Unit = {},
    onRemove: (NetSource) -> Unit = {},
    onRetry: () -> Unit = {},
    onCancel: () -> Unit = {},
    /** Saves the picked ones: only the sound or not, to B2 or this phone. False when it could not start. */
    onSave: (List<NetItem>, Boolean, Boolean) -> Boolean = { _, _, _ -> true },
    filterOpen: Boolean = false,
) {
    var filter by remember { mutableStateOf(NetFilter()) }
    var sort by rememberSaveable { mutableStateOf(NetSort.DATE) }
    var showFilter by rememberSaveable { mutableStateOf(filterOpen) }
    var audio by rememberSaveable { mutableStateOf(false) }
    var b2 by rememberSaveable { mutableStateOf(true) }
    var picked by remember(source, kind, filter) { mutableStateOf(emptySet<String>()) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<NetSource?>(null) }

    if (source == null) {
        EmptyState(Icons.Filled.Public, Icons.Filled.Add to { adding = true })
    } else {
        val all = list.items
        val shown = remember(all, filter, sort) { filter.apply(all.orEmpty(), sort) }
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                sources.forEach { s -> SourcePill(s.name, s == source, { onSource(s) }, { removing = s }) }
                IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add channel") }
            }
            if (source.isChannel) {
                SubTabs(KINDS.indexOfFirst { it.first == kind }, KINDS.map { it.second }, { onKind(KINDS[it].first) })
            }
            if (all != null) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // Select all takes what the filter shows, without what is saved already or on its way.
                val free = shown.filter { it.id !in saved && it.id !in running }.map { it.id }
                val full = free.isNotEmpty() && picked.containsAll(free)
                IconButton(onClick = { picked = if (full) emptySet() else picked + free }) { Icon(box(full), "Select all") }
                Text("${shown.size} / ${all.size}", Modifier.weight(1f))
                SortButton(sort) { sort = it }
                ToggleSymbol(showFilter, { showFilter = it }) { Icon(Icons.Filled.FilterList, "Filter") }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                // In the list, so that it scrolls away and leaves the room to the entries.
                if (showFilter && all != null) item(key = "filter") { FilterFields(filter) { filter = it } }
                when {
                    list.error != null -> item { ErrorBanner(list.error, onRetry) }
                    all == null -> item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
                    }
                    shown.isEmpty() -> item { Text("\u2205", Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    else -> items(shown, key = { it.id }) { i ->
                        NetRow(i, kind, i.id in picked, i.id in saved, running[i.id]) {
                            if (i.id !in running) picked = if (i.id in picked) picked - i.id else picked + i.id
                        }
                    }
                }
            }
            if (picked.isNotEmpty()) {
                SectionDivider()
                BottomRow {
                    IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") }
                    Text("${picked.size}")
                    Row {
                        ToggleSymbol(!audio, { audio = false }) { Icon(Icons.Filled.Videocam, "Video") }
                        ToggleSymbol(audio, { audio = true }) { Icon(Icons.Filled.MusicNote, "Sound only") }
                    }
                    Row {
                        ToggleSymbol(!b2, { b2 = false }) { Icon(Icons.Filled.Storage, "To local://") }
                        ToggleSymbol(b2, { b2 = true }) { Icon(Icons.Filled.Cloud, "To B2") }
                    }
                    FillButton(onClick = {
                        if (onSave(all.orEmpty().filter { it.id in picked }, audio, b2)) picked = emptySet()
                    }) { Icon(Icons.Filled.Download, "Save") }
                }
            } else if (running.isNotEmpty()) {
                SectionDivider()
                BottomRow {
                    Icon(Icons.Filled.Download, null)
                    Text("${running.size}")
                    IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Stop saving") }
                }
            }
        }
    }

    if (adding) NameDialog(Icons.Filled.Add, "", { adding = false }, valid = { NetSource.of(it) != null }) { typed ->
        adding = false
        NetSource.of(typed)?.let(onAdd)
    }
    removing?.let { s ->
        ConfirmDialog(Icons.Filled.Delete, s.name, { removing = null }, danger = true) {
            removing = null
            onRemove(s)
        }
    }
}

private fun box(on: Boolean): ImageVector = if (on) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank

@Composable
private fun BottomRow(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = content,
)

/** A channel or page; the shown one sits on the shared pill. A long press takes it off the list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourcePill(name: String, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(50))
        .then(if (selected) Modifier.background(DarkGray) else Modifier)
        .combinedClickable(onLongClick = onLongClick, onClick = onClick)
        .heightIn(min = 40.dp).padding(horizontal = 14.dp),
    contentAlignment = Alignment.Center,
) { Text(name.removePrefix("https://"), maxLines = 1) }

@Composable
private fun NetRow(i: NetItem, kind: NetKind, picked: Boolean, saved: Boolean, progress: Float?, onClick: () -> Unit) {
    ListRow(
        title = i.title,
        subtitle = listOfNotNull(
            i.at?.let(Format::date), i.seconds?.let { Format.duration(it * 1000) }, i.views?.let { "%,d".format(java.util.Locale.US, it) },
        ).joinToString("  "),
        onClick = onClick,
        leading = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(box(picked), if (picked) "Picked" else "Not picked")
                Box {
                    ThumbBox(i.thumb, KINDS.first { it.first == kind }.second.first)
                    RowProgress(progress)
                }
            }
        },
    ) {
        if (saved) Icon(Icons.Filled.DownloadDone, "Saved", Modifier.size(18.dp))
    }
}

@Composable
private fun SortButton(sort: NetSort, onPick: (NetSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val icon = { s: NetSort ->
        when (s) {
            NetSort.DATE -> Icons.Filled.CalendarMonth
            NetSort.VIEWS -> Icons.Filled.Visibility
            NetSort.LENGTH -> Icons.Filled.Schedule
        }
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            NetSort.entries.forEach { s ->
                AppMenuItem(onClick = { onPick(s); open = false }, selected = s == sort) { Icon(icon(s), s.name.lowercase()) }
            }
        }
    }
}

@Composable
private fun FilterFields(f: NetFilter, onChange: (NetFilter) -> Unit) = Column(Modifier.padding(horizontal = 12.dp)) {
    FilterRow(Icons.Filled.Add) {
        Field(f.include, "Title has", bad = !f.validInclude()) { onChange(f.copy(include = it)) }
        ToggleSymbol(f.regex, { onChange(f.copy(regex = it)) }, Modifier.semantics { contentDescription = "Regular expression" }) { Text(".*") }
    }
    FilterRow(Icons.Filled.Remove) {
        Field(f.exclude, "Title has not", bad = !f.validExclude()) { onChange(f.copy(exclude = it)) }
    }
    FilterRow(Icons.Filled.Schedule) {
        Field(f.minutesFrom, "Minutes from", KeyboardType.Decimal) { onChange(f.copy(minutesFrom = it)) }
        Text("\u2013")
        Field(f.minutesTo, "Minutes to", KeyboardType.Decimal) { onChange(f.copy(minutesTo = it)) }
        Text("min")
    }
    FilterRow(Icons.Filled.CalendarMonth) {
        Field(f.dayFrom, "Date from", hint = "YYYY-MM-DD") { onChange(f.copy(dayFrom = it)) }
        Text("\u2013")
        Field(f.dayTo, "Date to", hint = "YYYY-MM-DD") { onChange(f.copy(dayTo = it)) }
    }
    FilterRow(Icons.Filled.Visibility) {
        Field(f.viewsFrom, "Views from", KeyboardType.Number) { onChange(f.copy(viewsFrom = it)) }
        Text("\u2013")
        Field(f.viewsTo, "Views to", KeyboardType.Number) { onChange(f.copy(viewsTo = it)) }
    }
}

@Composable
private fun FilterRow(icon: ImageVector, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 3.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null)
    content()
}

/** One filter value. [bad] puts the warning sign in it: a regular expression that cannot be read. */
@Composable
private fun RowScope.Field(
    value: String, label: String, keyboard: KeyboardType = KeyboardType.Text, hint: String? = null, bad: Boolean = false,
    onChange: (String) -> Unit,
) = OutlinedTextField(
    value = value, onValueChange = onChange, singleLine = true,
    placeholder = hint?.let { { Text(it, maxLines = 1, style = androidx.compose.material3.MaterialTheme.typography.bodySmall) } },
    trailingIcon = if (bad) ({ Icon(Icons.Filled.Warning, "Cannot be read") }) else null,
    keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
    modifier = Modifier.weight(1f).semantics { contentDescription = label },
)
