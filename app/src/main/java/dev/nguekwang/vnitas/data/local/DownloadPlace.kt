package dev.nguekwang.vnitas.data.local

import android.content.Context
import android.media.MediaScannerConnection
import dev.nguekwang.vnitas.AppContainer
import dev.nguekwang.vnitas.data.db.DownloadStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Where a file downloaded from B2 goes. remote:// is what B2 holds now; a download is a copy on
 * this device, so it belongs in local://, under the same folders as on B2:
 * remote://a/b.mp4 is downloaded to local://remote/a/b.mp4 (inside the local:// root).
 *
 * Writing there needs "All files access" (the same switch local:// asks for). Until it is on,
 * downloads go to the same tree inside the app's own storage, and [sync] moves them out once it is.
 */
object DownloadPlace {
    const val FOLDER = "remote"

    /** The top of the downloaded tree: local://remote, or the app's own copy of it without access. */
    fun root(context: Context): File =
        if (StorageAccess.granted(context)) File(StorageAccess.volumes(context).first().root, FOLDER)
        else File(context.getExternalFilesDir(null) ?: context.filesDir, FOLDER)

    /** The file that [path] on B2 is downloaded to. */
    fun target(context: Context, path: String): File {
        val parts = path.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
        require(parts.isNotEmpty()) { "Empty path" }
        return parts.fold(root(context)) { dir, p -> File(dir, p) }
    }

    /**
     * Keeps the downloads list the same as the files on the device: moves downloads made before
     * access was on (or by an older version, under flattened names) to their place in
     * local://remote, and forgets downloads whose file was deleted or moved away in local://.
     */
    suspend fun sync(context: Context, c: AppContainer) = lock.withLock { place(context, c) }

    // Called from several screens and at start: one at a time, so two never move the same file.
    private val lock = Mutex()

    private suspend fun place(context: Context, c: AppContainer) {
        // The root is on a memory card that is out: nothing was deleted, so forget nothing.
        if (StorageAccess.granted(context) && !StorageAccess.volumes(context).first().root.isDirectory) return
        val dao = c.db.downloads()
        val changed = mutableListOf<String>()
        for (d in dao.allOnce()) {
            if (d.status != DownloadStatus.DONE) continue
            val now = File(d.localPath)
            if (!now.exists()) { dao.delete(d.path); continue }
            val want = runCatching { target(context, d.path) }.getOrNull() ?: continue
            if (now.absolutePath == want.absolutePath) continue
            if (want.exists()) {
                // Already there (downloaded again, or copied by hand): keep that one.
                now.delete()
            } else {
                want.parentFile?.mkdirs()
                // A rename fails across volumes (the app's storage and the shared one): copy, then delete.
                if (!now.renameTo(want)) {
                    val copied = runCatching { now.copyTo(want) }.isSuccess
                    if (!copied) { want.delete(); continue }
                    now.delete()
                }
                changed += want.absolutePath
            }
            dao.setLocalPath(d.path, want.absolutePath)
        }
        if (changed.isNotEmpty() && StorageAccess.granted(context)) {
            MediaScannerConnection.scanFile(context, changed.toTypedArray(), null, null)
        }
    }
}
