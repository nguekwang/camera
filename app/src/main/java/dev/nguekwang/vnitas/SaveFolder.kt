package dev.nguekwang.vnitas

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import dev.nguekwang.vnitas.data.local.StorageAccess
import java.io.File

/**
 * The folder local:// starts at, kept across restarts. It is chosen inside the app and written
 * through the "All files access" switch ([StorageAccess]), so its address is a file:// one.
 * Everything the app puts on this device goes inside it: events, finished works, captures
 * ([Screenshots]) and downloads (DownloadPlace).
 */
class SaveFolder(private val context: Context) {
    private val prefs = context.getSharedPreferences("save_folder", Context.MODE_PRIVATE)

    /** The chosen folder as a path, or null when none is chosen. A folder chosen in Android's picker by an older version counts. */
    val file: File?
        get() = prefs.getString(PATH, null)?.let(::File)
            ?: prefs.getString(OLD_TREE, null)?.let(Uri::parse)?.let(::fileOf)

    /** The chosen folder when the app can write there now; otherwise null and a folder is asked for. */
    val uri: Uri?
        get() = file?.takeIf { StorageAccess.granted(context) && it.isDirectory }?.let(Uri::fromFile)

    fun set(dir: File) = prefs.edit().putString(PATH, dir.absolutePath).apply()

    companion object {
        private const val PATH = "path"
        private const val OLD_TREE = "tree_uri"
        private const val DEVICE = "com.android.externalstorage.documents"

        fun label(tree: Uri): String {
            val dir = fileOf(tree) ?: return tree.toString()
            @Suppress("DEPRECATION")
            val primary = Environment.getExternalStorageDirectory()
            return if (dir.startsWith(primary)) ("Internal storage/" + dir.relativeTo(primary).path).trimEnd('/') else dir.path
        }

        /** The folder itself as the parent of what is made in it. */
        fun rootDocument(tree: Uri): Uri =
            if (tree.scheme == "file") tree
            else DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

        /** The path of [tree] on the built-in storage or a memory card; null for anything else (a cloud folder). */
        fun fileOf(tree: Uri): File? {
            if (tree.scheme == "file") return tree.path?.let(::File)
            if (tree.authority != DEVICE) return null
            val id = DocumentsContract.getTreeDocumentId(tree)
            val volume = id.substringBefore(':')
            val path = id.substringAfter(':', "")
            @Suppress("DEPRECATION")
            val top = when (volume) {
                "primary" -> Environment.getExternalStorageDirectory()
                "home" -> File(Environment.getExternalStorageDirectory(), Environment.DIRECTORY_DOCUMENTS)
                else -> File("/storage", volume)
            }
            return if (path.isEmpty()) top else File(top, path)
        }
    }
}

data class Doc(val uri: Uri, val name: String, val mime: String, val modified: Long, val size: Long) {
    val isDir: Boolean get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
}

/**
 * Small helpers over the files of the save folder. Its addresses are file:// ones; the content://
 * ones of a folder chosen in Android's picker by an older version (an event still running) work too.
 */
object Docs {
    private val Uri.asFile: File? get() = if (scheme == "file") path?.let(::File) else null

    private fun mimeOf(f: File): String =
        if (f.isDirectory) DocumentsContract.Document.MIME_TYPE_DIR
        else MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"

    fun children(context: Context, tree: Uri, parent: Uri): List<Doc> {
        parent.asFile?.let { dir ->
            return dir.listFiles().orEmpty().map { Doc(Uri.fromFile(it), it.name, mimeOf(it), it.lastModified(), it.length()) }
        }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getDocumentId(parent)
        )
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val out = mutableListOf<Doc>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out += Doc(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                    name = c.getString(1) ?: "",
                    mime = c.getString(2) ?: "",
                    modified = if (c.isNull(3)) 0L else c.getLong(3),
                    size = if (c.isNull(4)) 0L else c.getLong(4),
                )
            }
        }
        return out
    }

    /** Makes an empty file (or a folder, by [mime]) called [name]; a taken name gets " (n)", as Android's own folders do. */
    fun create(context: Context, parent: Uri, mime: String, name: String): Uri? {
        val dir = parent.asFile ?: return DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
        val ext = if (isDir) "" else (name.substringAfterLast('.', "").ifEmpty { MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty() })
        val base = if (!isDir && '.' in name) name.substringBeforeLast('.') else name
        fun named(n: Int) = File(dir, base + (if (n == 0) "" else " ($n)") + (if (ext.isEmpty()) "" else ".$ext"))
        val f = generateSequence(0) { it + 1 }.map(::named).first { !it.exists() }
        val made = if (isDir) f.mkdirs() else f.createNewFile()
        return if (made) Uri.fromFile(f) else null
    }

    /** The child folder called [name], or null. Shared storage does not tell upper from lower case, so neither does this. */
    fun findFolder(context: Context, tree: Uri, parent: Uri, name: String): Uri? =
        children(context, tree, parent).firstOrNull { it.isDir && it.name.equals(name, ignoreCase = true) }?.uri

    /** The child folder called [name], created if it does not exist. */
    fun folder(context: Context, tree: Uri, parent: Uri, name: String): Uri? =
        findFolder(context, tree, parent, name)
            ?: create(context, parent, DocumentsContract.Document.MIME_TYPE_DIR, name)

    fun delete(context: Context, doc: Uri): Boolean = runCatching {
        doc.asFile?.deleteRecursively() ?: DocumentsContract.deleteDocument(context.contentResolver, doc)
    }.getOrDefault(false)

    /** Copies [doc] into [targetParent] and deletes the original. Works across providers. */
    fun move(context: Context, doc: Doc, targetParent: Uri): Boolean {
        val resolver = context.contentResolver
        val target = runCatching { create(context, targetParent, doc.mime, doc.name) }.getOrNull()
            ?: return false
        val copied = runCatching {
            resolver.openInputStream(doc.uri)!!.use { input ->
                resolver.openOutputStream(target)!!.use { input.copyTo(it) }
            }
        }.isSuccess
        if (copied) return delete(context, doc.uri)
        delete(context, target)
        return false
    }
}
