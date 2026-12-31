package dev.nguekwang.camera

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Screenshots, screen recordings and audio captures taken during an event are moved into the
 * event folder. Those left in the screenshot folder are deleted after [KEEP_MS].
 */
object Screenshots {
    const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
    private const val WORK = "screenshots"

    /** Moves screenshots taken since the event started into its folder. Returns how many moved. */
    fun sweepInto(context: Context, event: Event): Int {
        val tree = SaveFolder(context, SaveFolder.SCREENSHOTS).uri ?: return 0
        val now = System.currentTimeMillis()
        return Docs.children(context, tree, SaveFolder.rootDocument(tree))
            .filter { !it.isDir && isCapture(it.mime) && it.modified in event.startedAt..now }
            .count { Docs.move(context, it, event.folder) }
    }

    /** Deletes screenshots older than [KEEP_MS]. Returns how many were deleted. */
    fun purge(context: Context): Int {
        val tree = SaveFolder(context, SaveFolder.SCREENSHOTS).uri ?: return 0
        val cutoff = System.currentTimeMillis() - KEEP_MS
        return Docs.children(context, tree, SaveFolder.rootDocument(tree))
            .filter { !it.isDir && isCapture(it.mime) && it.modified in 1 until cutoff }
            .count { Docs.delete(context, it.uri) }
    }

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
