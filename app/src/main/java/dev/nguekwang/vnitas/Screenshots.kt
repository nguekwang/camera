package dev.nguekwang.vnitas

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Screenshots, screen recordings and audio captures taken outside an event go to [FOLDER] inside
 * the local:// root. Those taken since an event started are moved into the event folder; the
 * rest are deleted after [KEEP_MS].
 */
object Screenshots {
    const val FOLDER = "screenshots"
    const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
    private const val WORK = "screenshots"

    /** The folder itself, made if needed. Null when no root is chosen. */
    fun folder(context: Context): Uri? = SaveFolder(context).uri?.let { tree ->
        runCatching { Docs.folder(context, tree, SaveFolder.rootDocument(tree), FOLDER) }.getOrNull()
    }

    /** The captures in the folder; empty when there is no folder yet. */
    private fun captures(context: Context): List<Doc> = runCatching {
        val tree = SaveFolder(context).uri ?: return emptyList()
        val folder = Docs.findFolder(context, tree, SaveFolder.rootDocument(tree), FOLDER) ?: return emptyList()
        Docs.children(context, tree, folder).filter { !it.isDir && isCapture(it.mime) }
    }.getOrDefault(emptyList())

    /** Moves screenshots taken since the event started into its folder. Returns how many moved. */
    fun sweepInto(context: Context, event: Event): Int {
        val now = System.currentTimeMillis()
        return captures(context).filter { it.modified in event.startedAt..now }
            .count { Docs.move(context, it, event.folder) }
    }

    /** Deletes the app's own captures older than [KEEP_MS]. Returns how many were deleted. */
    fun purge(context: Context): Int {
        val cutoff = System.currentTimeMillis() - KEEP_MS
        return captures(context).filter { expired(it, cutoff) }.count { Docs.delete(context, it.uri) }
    }

    /** Only files named by the app: the user may keep other pictures in a folder of this name. */
    fun expired(doc: Doc, cutoff: Long): Boolean =
        FileNaming.isStamped(doc.name) && doc.modified in 1 until cutoff

    /** A file the screenshot folder holds: a picture, a screen recording or an audio capture. */
    fun isCapture(mime: String): Boolean =
        mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/")

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<Worker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            EventStore(applicationContext).current?.let { sweepInto(applicationContext, it) }
            purge(applicationContext)
            Snaps.purge(applicationContext)
            return Result.success()
        }
    }
}
