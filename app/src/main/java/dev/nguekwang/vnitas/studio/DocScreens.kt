package dev.nguekwang.vnitas.studio

import dev.nguekwang.vnitas.ui.common.EditorBar
import dev.nguekwang.vnitas.ui.common.ShownIconButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import dev.nguekwang.vnitas.ui.common.NameDialog
import dev.nguekwang.vnitas.ui.common.ConfirmDialog
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Visibility
import dev.nguekwang.vnitas.ui.common.AppDropdownMenu
import dev.nguekwang.vnitas.ui.common.AppMenuItem
import dev.nguekwang.vnitas.ui.common.AppFab
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nguekwang.vnitas.Outputs
import dev.nguekwang.vnitas.core.Format
import dev.nguekwang.vnitas.core.MediaKind
import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.ui.files.FilePickerDialog
import dev.nguekwang.vnitas.ui.files.Place
import dev.nguekwang.vnitas.ui.Actions
import dev.nguekwang.vnitas.ui.common.EmptyState
import dev.nguekwang.vnitas.ui.theme.DarkGray
import dev.nguekwang.vnitas.ui.theme.Ground
import dev.nguekwang.vnitas.ui.theme.LightGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The route of a document; navigation decodes the name again. */
fun docRoute(name: String) = "studio/doc/" + android.net.Uri.encode(name)

/**
 * The officina's documents sub tab: every document, newest first. Tap opens it, long press renames,
 * copies, writes it out or deletes it. + makes a new one (pick the kind by its extension), the
 * folder symbol brings in a text file from the phone.
 */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DocsPane(a: Actions) {
    val context = LocalContext.current
    val store = remember { DocStore(context) }
    val links = remember { DocLinks(context) }
    val sender = rememberDocSender(a, store, links)
    var version by remember { mutableIntStateOf(0) }
    val files = remember(version) { store.list() }
    val linked = remember(version) { links.all() }
    sender.onTaken = { _, _ -> version++ }
    var creating by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = displayName(context, uri)?.takeIf { DocStore.valid(it) } ?: DocStore.defaultName("txt")
        val text = runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val unique = uniqueName(store, name)
        if (text != null && store.create(unique, text)) {
            version++
            a.nav.navigate(docRoute(unique))
        } else {
            a.message("\u26A0")
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (files.isEmpty()) {
            EmptyState(Icons.Filled.EditNote)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(files, key = { it.name }) { f ->
                    Box {
                        Row(
                            Modifier.fillMaxWidth()
                                .combinedClickable(onClick = { a.nav.navigate(docRoute(f.name)) }, onLongClick = { menuFor = f.name })
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(DarkGray), contentAlignment = Alignment.Center) {
                                Icon(DocLang.of(f.name).icon(), null)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    linked[f.name]?.let { it.repo.substringAfter('/') + "/" + it.path } ?: Format.date(f.lastModified()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            // A document that goes to GitHub: send it from here too.
                            if (linked[f.name] != null) SendButton(sender, f.name)
                        }
                        AppDropdownMenu(expanded = menuFor == f.name, onDismissRequest = { menuFor = null }) {
                            AppMenuItem(onClick = { renaming = f.name; menuFor = null }) { Icon(Icons.Filled.DriveFileRenameOutline, "Rename") }
                            AppMenuItem(onClick = {
                                store.duplicate(f.name); menuFor = null; version++
                            }) { Icon(Icons.Filled.ContentCopy, "Copy") }
                            AppMenuItem(onClick = {
                                menuFor = null
                                // Only a failure is told (AGENTS.md: no word on a successful save).
                                if (!exportDoc(context, f)) a.message("\u26A0")
                            }) { Icon(Icons.Filled.Output, "Write out") }
                            AppMenuItem(onClick = { deleting = f.name; menuFor = null }) { Icon(Icons.Filled.Delete, "Delete") }
                        }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalAlignment = Alignment.End) {
            AppFab(onClick = { importFile.launch(arrayOf("text/*", "application/json", "application/xml", "image/svg+xml", "application/octet-stream")) }) {
                Icon(Icons.Filled.FileOpen, "Open a file")
            }
            Spacer(Modifier.size(12.dp))
            AppFab(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New") }
        }
    }

    if (creating) {
        NewDocDialog(a, store, links, onDismiss = { creating = false }, onDone = { name ->
            creating = false
            version++
            a.nav.navigate(docRoute(name))
        })
    }
    sender.Dialogs()

    renaming?.let { old ->
        key(old) {
            NameDialog(Icons.Filled.DriveFileRenameOutline, old, onDismiss = { renaming = null }, valid = DocStore::valid) { name ->
                if (store.rename(old, name)) {
                    links.rename(old, name)
                    version++
                } else {
                    a.message("\u26A0")
                }
                renaming = null
            }
        }
    }

    deleting?.let { name ->
        ConfirmDialog(Icons.Filled.Delete, name, onDismiss = { deleting = null }, danger = true) {
            // Only the phone's copy: what is on GitHub stays.
            store.delete(name)
            links.set(name, null)
            deleting = null
            version++
        }
    }
}

fun DocLang.icon(): ImageVector = when (this) {
    DocLang.MARKDOWN, DocLang.PLAIN -> Icons.Filled.Description
    DocLang.HTML -> Icons.Filled.Html
    DocLang.SVG -> Icons.Filled.Image
    else -> Icons.Filled.Code
}

private fun uniqueName(store: DocStore, name: String): String = uniqueDocName(store, name)

private fun displayName(context: android.content.Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

private fun mimeOf(lang: DocLang): String = when (lang) {
    DocLang.MARKDOWN -> "text/markdown"
    DocLang.HTML -> "text/html"
    DocLang.SVG -> "image/svg+xml"
    DocLang.JSON -> "application/json"
    DocLang.XML -> "text/xml"
    else -> "text/plain"
}

/** Writes the document out into the event folder or the local:// root, like the other works. */
private fun exportDoc(context: android.content.Context, file: java.io.File): Boolean {
    val ext = file.extension.ifEmpty { "txt" }
    val uri = runCatching { Outputs.create(context, "doc", mimeOf(DocLang.of(file.name)), ext) }.getOrNull() ?: return false
    val ok = runCatching { context.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } } }.isSuccess
    if (!ok) runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
    return ok
}

@Composable
fun DocEditorScreen(a: Actions, name: String) {
    val context = LocalContext.current
    val store = remember { DocStore(context) }
    val links = remember { DocLinks(context) }
    val link = remember(name) { links.get(name) }
    val linked = link != null
    // A document that goes to GitHub first takes GitHub's newer copy, when the phone's is unchanged.
    var initial by remember(name) { mutableStateOf<String?>(null) }
    var loaded by remember(name) { mutableStateOf(false) }
    LaunchedEffect(name) {
        var text = withContext(Dispatchers.IO) { store.read(name) }
        if (text != null && linked) {
            val newer = kotlinx.coroutines.withTimeoutOrNull(8000) { DocGit(a.c.github, links).newer(name, text!!) }
            if (newer != null && withContext(Dispatchers.IO) { store.write(name, newer) }) text = newer
        }
        initial = text
        loaded = true
        if (text == null) {
            a.message("\u26A0")
            a.nav.popBackStack()
        }
    }
    val text = initial
    if (!loaded || text == null) {
        Box(Modifier.fillMaxSize().background(Ground), contentAlignment = Alignment.Center) {
            if (!loaded) androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    val sender = if (linked) rememberDocSender(a, store, links) else null
    DocEditor(a, { store.write(name, it) }, name, name, text, sender, link)
}

fun fileDocRoute(path: String) = "doc/file?path=" + android.net.Uri.encode(path)

/** The same editor on a text file where it lies on this phone (opened from a file list), saved in place. */
@Composable
fun FileDocScreen(a: Actions, path: String) {
    val file = remember(path) { java.io.File(path) }
    var text by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path) {
        text = withContext(Dispatchers.IO) { DocStore.textOf(file) }
        if (text == null) {
            a.message(dev.nguekwang.vnitas.ui.common.Notices.NO_PREVIEW)
            a.nav.popBackStack()
        }
    }
    val initial = text
    if (initial == null) return Box(Modifier.fillMaxSize().background(Ground))
    DocEditor(a, { runCatching { file.writeText(it) }.isSuccess }, path, file.name, initial, null, null)
}

/** What an open document keeps while one of its pictures is shown in the viewer. */
class DocSession : androidx.lifecycle.ViewModel() {
    val undos = mutableStateListOf<TextFieldValue>()
    val redos = mutableStateListOf<TextFieldValue>()
    /** The text when the document was opened, to tell on leaving whether there is something to send. */
    var opened: String? = null
    var preview by mutableStateOf(false)
}

/**
 * Editing one document, with highlighting for its language. Markdown, HTML and SVG switch to a
 * preview with the eye symbol. Changes are saved a moment after typing stops and on leaving.
 * Markdown gets a row of symbols that write its marks (heading, bold, italic, list, task, quote,
 * code, link) at the cursor. The picture symbol puts in a picture or video from B2, this phone or
 * GitHub, by its address ([MediaAddress]).
 */
@Composable
private fun DocEditor(a: Actions, write: (String) -> Boolean, key: String, name: String, initial: String, sender: DocSender?, link: DocLink?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lang = remember(name) { DocLang.of(name) }
    var value by remember { mutableStateOf(TextFieldValue(initial)) }
    var saved by remember { mutableStateOf(initial) }
    val session = androidx.lifecycle.viewmodel.compose.viewModel(key = key) { DocSession() }
    val opened = remember { session.opened ?: initial.also { session.opened = it } }
    val preview = session.preview
    val undos = session.undos
    val redos = session.redos
    val media = remember { DocMedia(context.applicationContext, a.c, link) }
    var picking by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf<Place>(Place.Top) }
    var lastPush by remember { mutableStateOf(0L) }
    val transformation = remember(lang) { HighlightTransformation(lang) }

    fun change(next: TextFieldValue) {
        if (next.text != value.text) {
            // Typing in one burst is one undo step.
            val now = System.currentTimeMillis()
            if (now - lastPush > 1000 || undos.isEmpty()) {
                undos.add(value)
                if (undos.size > 200) undos.removeAt(0)
            }
            lastPush = now
            redos.clear()
        }
        value = next
    }

    fun save(after: () -> Unit = {}) {
        val text = value.text
        if (text == saved) return after()
        scope.launch {
            val ok = withContext(Dispatchers.IO) { write(text) }
            if (ok) saved = text else a.message("\u26A0")
            after()
        }
    }

    LaunchedEffect(value.text) {
        delay(1500)
        save()
    }
    sender?.let {
        it.onTaken = { _, theirs -> value = TextFieldValue(theirs); saved = theirs; undos.clear(); redos.clear() }
        it.Dialogs()
    }
    // Leaving a changed document that goes to GitHub also sends it (a commit on the edits branch).
    fun leave() = save {
        if (sender != null && value.text != opened) sender.send(name)
        a.nav.popBackStack()
    }
    BackHandler { leave() }

    fun insert(before: String, after: String = "", linePrefix: Boolean = false) {
        val t = value.text
        val sel = value.selection
        val next = if (linePrefix) {
            val lineStart = t.lastIndexOf('\n', (sel.min - 1).coerceAtLeast(0)).let { if (sel.min == 0) 0 else if (it < 0) 0 else it + 1 }
            TextFieldValue(t.substring(0, lineStart) + before + t.substring(lineStart), TextRange(sel.min + before.length, sel.max + before.length))
        } else {
            val inner = t.substring(sel.min, sel.max)
            TextFieldValue(
                t.substring(0, sel.min) + before + inner + after + t.substring(sel.max),
                if (inner.isEmpty()) TextRange(sel.min + before.length) else TextRange(sel.min + before.length, sel.max + before.length),
            )
        }
        lastPush = 0
        change(next)
    }

    if (picking) {
        // A picture made of SVG can hold pictures, not videos.
        val kinds = remember { if (lang == DocLang.SVG) setOf(MediaKind.IMAGE) else MediaAddress.KINDS }
        FilePickerDialog(a, place, kinds, onPlace = { place = it }, onDismiss = { picking = false }) { from, row ->
            picking = false
            insert(MediaAddress.snippet(lang, MediaAddress.of(from, row.path, link), row.name))
        }
    }

    Column(Modifier.fillMaxSize().background(Ground).imePadding()) {
        EditorBar(
            canUndo = undos.isNotEmpty() && !preview,
            onUndo = { redos.add(value); value = undos.removeAt(undos.size - 1); lastPush = 0 },
            canRedo = redos.isNotEmpty() && !preview,
            onRedo = { undos.add(value); value = redos.removeAt(redos.size - 1); lastPush = 0 },
        ) {
            if (lang.preview) {
                IconButton(onClick = { session.preview = !preview }) {
                    Icon(if (preview) Icons.Filled.Edit else Icons.Filled.Visibility, if (preview) "Edit" else "Preview")
                }
            }
            // The languages with a preview are the ones that can show a picture.
            if (lang.preview) ShownIconButton(onClick = { picking = true }, enabled = !preview) { Icon(Icons.Filled.AddPhotoAlternate, "Picture or video") }
            // Send to GitHub (a pull request), after saving what is on the screen.
            if (sender != null) SendButton(sender, name, before = { go -> save(go) })
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = LightGray, modifier = Modifier.padding(horizontal = 8.dp))
        }
        if (lang == DocLang.MARKDOWN && !preview) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                MarkButton(Icons.Filled.Title, "Heading") { insert("# ", linePrefix = true) }
                MarkButton(Icons.Filled.FormatBold, "Bold") { insert("**", "**") }
                MarkButton(Icons.Filled.FormatItalic, "Italic") { insert("*", "*") }
                MarkButton(Icons.AutoMirrored.Filled.FormatListBulleted, "List") { insert("- ", linePrefix = true) }
                MarkButton(Icons.Filled.CheckBox, "Task") { insert("- [ ] ", linePrefix = true) }
                MarkButton(Icons.Filled.FormatQuote, "Quote") { insert("> ", linePrefix = true) }
                MarkButton(Icons.Filled.Code, "Code") { insert("`", "`") }
                MarkButton(Icons.Filled.Link, "Link") { insert("[", "]()") }
            }
        }
        if (preview) {
            DocPreview(value.text, lang, media, modifier = Modifier.fillMaxSize(), onOpen = { address ->
                // The viewer takes this screen's place: what is typed is saved first.
                save { if (value.text == saved) a.run { a.open(media.file(address) ?: throw UserError("File not found"), null, -1) } }
            })
        } else {
            BasicTextField(
                value = value,
                onValueChange = ::change,
                visualTransformation = transformation,
                textStyle = TextStyle(color = LightGray, fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp),
                cursorBrush = SolidColor(LightGray),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            )
        }
    }
}

@Composable
private fun MarkButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, label) }
}
