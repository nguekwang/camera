package dev.nguekwang.vnitas

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

/**
 * The folder local:// starts at (a Storage Access Framework tree URI), kept across restarts.
 * Everything the app puts on this device goes inside it: events, finished works, captures
 * ([Screenshots]) and downloads (DownloadPlace).
 */
class SaveFolder(private val context: Context) {
    private val prefs = context.getSharedPreferences("save_folder", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver

    val uri: Uri?
        get() {
            val stored = prefs.getString(KEY, null)?.let(Uri::parse) ?: return null
            val granted = resolver.persistedUriPermissions.any {
                it.uri == stored && it.isWritePermission
            }
            return if (granted) stored else null
        }

    /** The chosen folder as a path, or null when none is chosen. */
    val file: File? get() = uri?.let(::fileOf)

    /** Keeps [tree]. False, and nothing changes, when it is not a folder on this device. */
    fun set(tree: Uri): Boolean {
        if (fileOf(tree) == null) return false
        val old = prefs.getString(KEY, null)?.let(Uri::parse)
        resolver.takePersistableUriPermission(tree, FLAGS)
        if (old != null && old != tree) {
            runCatching { resolver.releasePersistableUriPermission(old, FLAGS) }
        }
        prefs.edit().putString(KEY, tree.toString()).apply()
        return true
    }

    companion object {
        private const val KEY = "tree_uri"
        private const val DEVICE = "com.android.externalstorage.documents"
        private const val FLAGS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        fun label(tree: Uri): String =
            DocumentsContract.getTreeDocumentId(tree).replaceFirst("primary:", "Internal storage/")

        fun rootDocument(tree: Uri): Uri =
            DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

        /** The path of [tree] on the built-in storage or a memory card; null for anything else (a cloud folder). */
        fun fileOf(tree: Uri): File? {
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

/** Small helpers over DocumentsContract. */
object Docs {
    fun children(context: Context, tree: Uri, parent: Uri): List<Doc> {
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

    fun create(context: Context, parent: Uri, mime: String, name: String): Uri? =
        DocumentsContract.createDocument(context.contentResolver, parent, mime, name)

    /** The child folder called [name], or null. Shared storage does not tell upper from lower case, so neither does this. */
    fun findFolder(context: Context, tree: Uri, parent: Uri, name: String): Uri? =
        children(context, tree, parent).firstOrNull { it.isDir && it.name.equals(name, ignoreCase = true) }?.uri

    /** The child folder called [name], created if it does not exist. */
    fun folder(context: Context, tree: Uri, parent: Uri, name: String): Uri? =
        findFolder(context, tree, parent, name)
            ?: create(context, parent, DocumentsContract.Document.MIME_TYPE_DIR, name)

    fun delete(context: Context, doc: Uri): Boolean =
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, doc) }
            .getOrDefault(false)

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
