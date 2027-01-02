package dev.nguekwang.vnitas.ui.net

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TravelExplore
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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
import dev.nguekwang.vnitas.net.NetFound
import dev.nguekwang.vnitas.net.NetItem
import dev.nguekwang.vnitas.net.NetKind
import dev.nguekwang.vnitas.net.NetQueue
import dev.nguekwang.vnitas.net.NetSort
import dev.nguekwang.vnitas.net.NetSource
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.Clearance
import dev.nguekwang.vnitas.ui.common.AppAlertDialog
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import dev.nguekwang.vnitas.ui.common.CancelButton
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import dev.nguekwang.vnitas.ui.common.DialogTitle
import dev.nguekwang.vnitas.ui.common.ErrorBanner
import dev.nguekwang.vnitas.ui.common.FillButton
import dev.nguekwang.vnitas.ui.common.ListRow
import dev.nguekwang.vnitas.ui.common.OkButton
import dev.nguekwang.vnitas.ui.common.RowProgress
import dev.nguekwang.vnitas.ui.common.ThumbBox
import dev.nguekwang.vnitas.ui.common.ToggleSymbol
import dev.nguekwang.vnitas.ui.theme.DarkGray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One list of one source. [items] is null while it is being read. */
data class NetList(val items: List<NetItem>? = null, val error: String? = null)

/** What a search by name found. [found] is null while it runs. */
data class NetHits(val found: List<NetFound>? = null, val error: String? = null)

/** Finds the channel IDs of what was added, one after another, and searches by name. */
@UnstableApi
class NetSourcesViewModel(private val c: AppContainer) : ViewModel() {
    private val tried = mutableSetOf<String>()
    private val oneByOne = Mutex()
    /** The [NetSource.key] of those being looked up. */
    var finding by mutableStateOf(emptySet<String>())
        private set

    /** The last search; null when there is none. */
    var hits by mutableStateOf<NetHits?>(null)
        private set
    private var searching: Job? = null

    fun search(name: String) {
        endSearch()
        hits = NetHits()
        searching = viewModelScope.launch {
            hits = try {
                NetHits(c.ytDlp.search(name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NetHits(error = ErrorText.of(e))
            }
        }
    }

    fun endSearch() {
        searching?.cancel()
        hits = null
    }

    fun add(source: NetSource) {
        tried -= source.key
        c.net.add(source)
        find(source) { c.notices.post("${source.name}: ${ErrorText.of(it)}") }
    }

    /** Those still without an ID, as after an add with no network; once each, and silent. */
    fun findRest() = c.net.sources.value.forEach { find(it) {} }

    private fun find(source: NetSource, onError: (Exception) -> Unit) {
        if (!source.unknown || !tried.add(source.key)) return
        finding += source.key
        viewModelScope.launch {
            try {
                oneByOne.withLock { c.net.update(c.ytDlp.identify(source)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e)
            } finally {
                finding -= source.key
            }
        }
    }
}

@UnstableApi
class NetViewModel(private val c: AppContainer) : ViewModel() {
    private var job: Job? = null
    var shown by mutableStateOf(NetList())
        private set

    fun show(key: String, again: Boolean = false) {
        val source = c.net.sources.value.firstOrNull { it.key == key } ?: return
        job?.cancel()
        c.net.lists[key]?.takeIf { !again }?.let { shown = NetList(it); return }
        shown = NetList()
        job = viewModelScope.launch {
            shown = try {
                val known = if (source.isChannel && source.channelId == null) c.ytDlp.identify(source).also(c.net::update) else source
                val items = c.ytDlp.list(known)
                c.net.lists[key] = items
                if (known.title == null) items.singleOrNull()?.let { c.net.update(known.copy(title = it.title)) }
                NetList(items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NetList(error = ErrorText.of(e))
            }
        }
    }
}

private val KINDS = listOf(
    NetKind.VIDEO to (Icons.Filled.Videocam to "Videos"),
    NetKind.SHORT to (Icons.Filled.Bolt to "Shorts"),
    NetKind.LIVE to (Icons.Filled.Sensors to "Live"),
)

/** The indago tab: the channels and pages on the web, each with its channel ID. A tap opens one ([NetScreen]). */
@UnstableApi
@Composable
fun NetSourcesScreen(a: Actions) {
    val vm: NetSourcesViewModel = viewModel { NetSourcesViewModel(a.c) }
    val sources by a.c.net.sources.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.findRest() }
    NetSources(
        sources, vm.finding, vm.hits,
        onOpen = { a.nav.navigate("indago/" + android.net.Uri.encode(it.key)) },
        onAdd = {
            vm.add(it)
            // An address is pasted to save what is there, so it opens at once.
            if (!it.isChannel) a.nav.navigate("indago/" + android.net.Uri.encode(it.key))
        },
        onRemove = a.c.net::remove,
        onSearch = vm::search,
        onSearchEnd = vm::endSearch,
    )
}

@Composable
fun NetSources(
    sources: List<NetSource>,
    finding: Set<String>,
    hits: NetHits? = null,
    onOpen: (NetSource) -> Unit = {},
    onAdd: (NetSource) -> Unit = {},
    onRemove: (NetSource) -> Unit = {},
    onSearch: (String) -> Unit = {},
    onSearchEnd: () -> Unit = {},
) {
    var text by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<NetSource?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val clear = { text = ""; onSearchEnd() }
    // An address or ID is added as it is; anything else is a name to look for on YouTube.
    val go = {
        val typed = text.trim()
        if (typed.isNotEmpty()) {
            keyboard?.hide()
            NetSource.of(typed)?.let { onAdd(it); clear() } ?: onSearch(typed)
        }
    }
    BackHandler(enabled = text.isNotEmpty()) { clear() }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = text, onValueChange = { text = it; onSearchEnd() }, singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            // Typing alone narrows the list below; this one goes out to YouTube.
            trailingIcon = if (text.isBlank()) null else ({ IconButton(onClick = go) { Icon(Icons.Filled.TravelExplore, "Search or add") } }),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).semantics { contentDescription = "Name, address or ID" },
        )
        val own = sources.filter { s -> listOf(s.name, s.key, s.channelId.orEmpty()).any { it.contains(text.trim(), ignoreCase = true) } }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(own, key = { it.key }) { s ->
                ListRow(
                    title = s.name, subtitle = s.about,
                    onClick = { onOpen(s) }, onLongClick = { removing = s }, quiet = true,
                    leading = {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(DarkGray), contentAlignment = Alignment.Center) {
                            if (s.isChannel) Text(s.name.removePrefix("@").take(1).uppercase()) else Icon(Icons.Filled.Public, null)
                        }
                    },
                ) { if (s.key in finding) CircularProgressIndicator(Modifier.size(18.dp)) }
            }
            if (hits != null) {
                if (own.isNotEmpty()) item { Spacer(Modifier.height(16.dp)) }
                when {
                    hits.error != null -> item { ErrorBanner(hits.error, go) }
                    hits.found == null -> item { Reading() }
                    hits.found.isEmpty() -> item { Nothing() }
                    else -> items(hits.found, key = { "found " + it.source.same }) { f ->
                        val have = sources.firstOrNull { it.same == f.source.same }
                        ListRow(
                            title = if (f.source.isChannel) f.by else f.source.name,
                            subtitle = if (f.source.isChannel) f.source.channelId.orEmpty() else f.by,
                            onClick = { if (have != null) onOpen(have) else onAdd(f.source) }, quiet = true,
                            leading = {
                                if (f.source.isChannel) ThumbBox(f.thumb, Icons.Filled.Person, corner = 24.dp)
                                else ThumbBox(f.thumb, if ("list=" in f.source.page) Icons.AutoMirrored.Filled.QueueMusic else Icons.Filled.Videocam)
                            },
                        ) { Icon(if (have != null) Icons.Filled.Check else Icons.Filled.Add, if (have != null) "Added" else "Add") }
                    }
                }
            }
        }
    }
    removing?.let { s ->
        ConfirmDialog(Icons.Filled.Delete, s.name, { removing = null }, danger = true) {
            removing = null
            onRemove(s)
        }
    }
}

/** What one channel or page lists: filtered, picked and saved to this phone or to B2. */
@UnstableApi
@Composable
fun NetScreen(a: Actions, key: String) {
    val context = LocalContext.current
    val vm: NetViewModel = viewModel { NetViewModel(a.c) }
    val saved by a.c.net.saved.collectAsState()
    val running by remember { NetQueue.running(context) }.collectAsState(emptyMap())
    androidx.compose.runtime.LaunchedEffect(key) { vm.show(key) }
    NetContent(
        NetSource.of(key)?.isChannel == true, vm.shown, saved, running,
        onRetry = { vm.show(key, again = true) },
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
    /** A YouTube channel, whose list has videos, shorts and live streams. */
    channel: Boolean,
    list: NetList,
    saved: Set<String>,
    running: Map<String, Float>,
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
    var picked by remember(filter) { mutableStateOf(emptySet<String>()) }
    var saving by remember { mutableStateOf(false) }

    // The only thing on a page is what was wanted.
    androidx.compose.runtime.LaunchedEffect(list.items) {
        list.items?.singleOrNull()?.let { if (!channel && it.id !in saved && it.id !in running) picked = setOf(it.id) }
    }
    BackHandler(enabled = picked.isNotEmpty()) { picked = emptySet() }
    val all = list.items
    val shown = remember(all, filter, sort) { filter.apply(all.orEmpty(), sort) }
    Column(Modifier.fillMaxSize()) {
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
            if (showFilter && all != null) item(key = "filter") { FilterFields(filter, channel) { filter = it } }
            when {
                list.error != null -> item { ErrorBanner(list.error, onRetry) }
                all == null -> item { Reading() }
                shown.isEmpty() -> item { Nothing() }
                else -> items(shown, key = { it.id }) { i ->
                    NetRow(i, i.id in picked, i.id in saved, running[i.id]) {
                        if (i.id !in running) picked = if (i.id in picked) picked - i.id else picked + i.id
                    }
                }
            }
        }
        if (picked.isNotEmpty()) {
            BottomRow {
                IconButton(onClick = { picked = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") }
                Text("${picked.size}")
                FillButton(onClick = { saving = true }) { Icon(Icons.Filled.Download, "Save") }
            }
        } else if (running.isNotEmpty()) {
            BottomRow {
                Icon(Icons.Filled.Download, null)
                Text("${running.size}")
                IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Stop saving") }
            }
        }
    }

    if (saving) AppAlertDialog(
        onDismissRequest = { saving = false },
        title = { DialogTitle(Icons.Filled.Download, "${picked.size}") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BottomRow {
                    ToggleSymbol(!audio, { audio = false }) { Icon(Icons.Filled.Videocam, "Video") }
                    ToggleSymbol(audio, { audio = true }) { Icon(Icons.Filled.MusicNote, "Sound only") }
                }
                BottomRow {
                    ToggleSymbol(!b2, { b2 = false }) { Icon(Icons.Filled.Storage, "To local://") }
                    ToggleSymbol(b2, { b2 = true }) { Icon(Icons.Filled.Cloud, "To B2") }
                }
            }
        },
        confirmButton = {
            OkButton({
                saving = false
                if (onSave(list.items.orEmpty().filter { it.id in picked }, audio, b2)) picked = emptySet()
            })
        },
        dismissButton = { CancelButton { saving = false } },
    )
}

@Composable
private fun Reading() = Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }

@Composable
private fun Nothing() = Text("\u2205", Modifier.fillMaxWidth().padding(24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)

private fun box(on: Boolean): ImageVector = if (on) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank

@Composable
private fun BottomRow(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = content,
)

@Composable
private fun NetRow(i: NetItem, picked: Boolean, saved: Boolean, progress: Float?, onClick: () -> Unit) {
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
                    ThumbBox(i.thumb, KINDS.first { it.first == i.kind }.second.first)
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
private fun FilterFields(f: NetFilter, channel: Boolean, onChange: (NetFilter) -> Unit) = Column(Modifier.padding(horizontal = 12.dp)) {
    if (channel) BottomRow {
        KINDS.forEach { (kind, look) ->
            ToggleSymbol(kind in f.kinds, { on -> onChange(f.copy(kinds = if (on) f.kinds + kind else f.kinds - kind)) }) { Icon(look.first, look.second) }
        }
    }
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
    Modifier.fillMaxWidth().padding(vertical = Clearance / 2),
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
