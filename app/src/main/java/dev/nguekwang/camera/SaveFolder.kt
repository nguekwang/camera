package dev.nguekwang.camera

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/** The user-chosen save folder (a Storage Access Framework tree URI), kept across restarts. */
class SaveFolder(private val context: Context) {
    private val prefs = context.getSharedPreferences("save_folder", Context.MODE_PRIVATE)

    val uri: Uri?
        get() {
            val stored = prefs.getString(KEY, null)?.let(Uri::parse) ?: return null
            val granted = context.contentResolver.persistedUriPermissions.any {
                it.uri == stored && it.isWritePermission
            }
            return if (granted) stored else null
        }

    fun set(tree: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val old = prefs.getString(KEY, null)?.let(Uri::parse)
        context.contentResolver.takePersistableUriPermission(tree, flags)
        if (old != null && old != tree) {
            runCatching { context.contentResolver.releasePersistableUriPermission(old, flags) }
        }
        prefs.edit().putString(KEY, tree.toString()).apply()
    }

    fun label(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        return id.replaceFirst("primary:", "Internal storage/")
    }

    /** Creates an empty file in the folder and returns its document URI. */
    fun createFile(tree: Uri, name: String, mime: String): Uri? {
        val parent = DocumentsContract.buildDocumentUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree)
        )
        return DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
    }

    fun delete(doc: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, doc) }
    }

    private companion object {
        const val KEY = "tree_uri"
    }
}
