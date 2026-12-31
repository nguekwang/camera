package dev.nguekwang.camera.studio

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import dev.nguekwang.camera.Outputs
import dev.nguekwang.camera.core.Format
import dev.nguekwang.camera.ui.Actions
import dev.nguekwang.camera.ui.common.CancelButton
import dev.nguekwang.camera.ui.common.DialogTitle
import dev.nguekwang.camera.ui.common.EmptyState
import dev.nguekwang.camera.ui.common.OkButton
import dev.nguekwang.camera.ui.theme.DarkGray
import dev.nguekwang.camera.ui.theme.Ground
import dev.nguekwang.camera.ui.theme.LightGray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The route of a document; navigation decodes the name again. */
fun docRoute(name: String) = "studio/doc/" + android.net.Uri.encode(name)

/**
 * The officina's document tab: every document, newest first. Tap opens it, long press renames,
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
            EmptyState(Icons.Filled.Description)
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
                        DropdownMenu(expanded = menuFor == f.name, onDismissRequest = { menuFor = null }) {
                            DropdownMenuItem(text = {}, leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, "Rename") }, onClick = { renaming = f.name; menuFor = null })
                            DropdownMenuItem(text = {}, leadingIcon = { Icon(Icons.Filled.ContentCopy, "Copy") }, onClick = {
                                store.duplicate(f.name); menuFor = null; version++
                            })
                            DropdownMenuItem(text = {}, leadingIcon = { Icon(Icons.Filled.Output, "Write out") }, onClick = {
                                menuFor = null
                                a.message(if (exportDoc(context, f)) "\u2713" else "\u26A0")
                            })
                            DropdownMenuItem(text = {}, leadingIcon = { Icon(Icons.Filled.Delete, "Delete") }, onClick = { deleting = f.name; menuFor = null })
                        }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalAlignment = Alignment.End) {
            FloatingActionButton(onClick = { importFile.launch(arrayOf("text/*", "application/json", "application/xml", "image/svg+xml", "application/octet-stream")) }) {
                Icon(Icons.Filled.FileOpen, "Open a file")
            }
            Spacer(Modifier.size(12.dp))
            FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, "New") }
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
        var name by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { DialogTitle(Icons.Filled.DriveFileRenameOutline) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                OkButton(enabled = DocStore.valid(name.trim()), onClick = {
                    if (store.rename(old, name.trim())) {
                        links.rename(old, name.trim())
                        version++
                    } else {
                        a.message("\u26A0")
                    }
                    renaming = null
                })
            },
            dismissButton = { CancelButton { renaming = null } },
        )
    }

    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { DialogTitle(Icons.Filled.Delete, name) },
            confirmButton = {
                OkButton(danger = true, onClick = {
                    // Only the phone's copy: what is on GitHub stays.
                    store.delete(name)
                    links.set(name, null)
                    deleting = null
                    version++
                })
            },
            dismissButton = { CancelButton { deleting = null } },
        )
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

/** Writes the document out into the event folder or the save folder, like the other works. */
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
    val linked = remember(name) { links.get(name) != null }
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
    DocEditor(a, store, name, text, sender)
}

/**
 * Editing one document, with highlighting for its language. Markdown, HTML and SVG switch to a
 * preview with the eye symbol. Changes are saved a moment after typing stops and on leaving.
 * Markdown gets a row of symbols that write its marks (heading, bold, italic, list, task, quote,
 * code, link) at the cursor.
 */
@Composable
private fun DocEditor(a: Actions, store: DocStore, name: String, initial: String, sender: DocSender?) {
    val scope = rememberCoroutineScope()
    val lang = remember(name) { DocLang.of(name) }
    var value by remember { mutableStateOf(TextFieldValue(initial)) }
    var saved by remember { mutableStateOf(initial) }
    var preview by remember { mutableStateOf(false) }
    val undos = remember { mutableStateListOf<TextFieldValue>() }
    val redos = remember { mutableStateListOf<TextFieldValue>() }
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
            val ok = withContext(Dispatchers.IO) { store.write(name, text) }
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
        if (sender != null && value.text != initial) sender.send(name)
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

    Column(Modifier.fillMaxSize().background(Ground).imePadding()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { leave() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            IconButton(enabled = undos.isNotEmpty() && !preview, onClick = {
                redos.add(value); value = undos.removeAt(undos.size - 1); lastPush = 0
            }) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
            IconButton(enabled = redos.isNotEmpty() && !preview, onClick = {
                undos.add(value); value = redos.removeAt(redos.size - 1); lastPush = 0
            }) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
            if (lang.preview) {
                IconButton(onClick = { preview = !preview }) {
                    Icon(if (preview) Icons.Filled.Edit else Icons.Filled.Visibility, if (preview) "Edit" else "Preview")
                }
            }
            // Send to GitHub (a pull request), after saving what is on the screen.
            if (sender != null) SendButton(sender, name, before = { go -> save(go) })
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = DarkGray, modifier = Modifier.padding(horizontal = 8.dp))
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
        HorizontalDivider(color = DarkGray)
        if (preview) {
            DocPreview(value.text, lang, Modifier.fillMaxSize())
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
