package dev.nguekwang.vnitas.net

import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.asFlow
import androidx.media3.common.util.UnstableApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.FileNaming
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Hash
import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.data.local.StorageAccess
import dev.nguekwang.vnitas.data.work.WorkScheduler
import dev.nguekwang.vnitas.data.work.putOnB2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The saves of the indago tab, one after another in the background. */
@UnstableApi
object NetQueue {
    private const val WORK = "net"
    private const val ID = "net:"
    const val PROGRESS = "progress"

    fun add(context: Context, items: List<NetItem>, audio: Boolean, b2: Boolean) {
        val wm = WorkManager.getInstance(context)
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        items.forEach { i ->
            wm.enqueueUniqueWork(
                WORK, ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<NetWorker>()
                    .setConstraints(network)
                    .setInputData(
                        workDataOf(
                            "id" to i.id, "url" to i.url, "title" to i.title.take(300), "channel" to i.channel.take(100),
                            "part" to i.part, "audio" to audio, "b2" to b2,
                        ),
                    )
                    .addTag(ID + i.id)
                    .build(),
            )
        }
    }

    /** What is waiting or being saved: the entry's id to how far it is (0 while it waits). */
    fun running(context: Context): Flow<Map<String, Float>> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(WORK).asFlow().map { all ->
            all.filter { !it.state.isFinished }.mapNotNull { info ->
                info.tags.firstOrNull { it.startsWith(ID) }?.let { it.removePrefix(ID) to info.progress.getFloat(PROGRESS, 0f) }
            }.toMap()
        }

    /** Stops the one being saved and drops the ones that wait. What is saved already stays. */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }
}

/**
 * Saves one entry: yt-dlp writes it into the app's cache, then it moves to
 * local://net/YYYYMMDD_{channel}/ or goes to B2 under the same folders. It always ends in success, as
 * a failure would drop everything queued behind it; the reason is shown instead.
 */
@UnstableApi
class NetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val title get() = inputData.getString("title").orEmpty()

    override suspend fun getForegroundInfo(): ForegroundInfo {
        WorkScheduler.ensureChannel(applicationContext)
        val n = NotificationCompat.Builder(applicationContext, WorkScheduler.TRANSFER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle("\u2193 $title")
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION, n)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = (applicationContext as App).container
        val id = inputData.getString("id") ?: return@withContext Result.success()
        val url = inputData.getString("url") ?: return@withContext Result.success()
        val audio = inputData.getBoolean("audio", false)
        val b2 = inputData.getBoolean("b2", false)
        runCatching { setForeground(getForegroundInfo()) }
        val cache = File(applicationContext.cacheDir, "net")
        val dir = File(cache, Hash.sha1Hex("$id $audio"))
        dropOld(cache, keep = dir)
        try {
            val done = File(dir, "done")
            // Downloaded in an earlier try, and only the way to B2 failed.
            val file = done.takeIf { it.exists() }?.let { File(dir, it.readText()) }?.takeIf { it.exists() }
                ?: c.ytDlp.download(url, inputData.getInt("part", 0), audio, dir) { setProgressAsync(workDataOf(NetQueue.PROGRESS to it)) }
                    .also { done.writeText(it.name) }
            val folder = "$FOLDER/" + FileNaming.eventFolder(FileNaming.eventName(inputData.getString("channel").orEmpty()) ?: FOLDER)
            val stamp = if (audio) FileNaming.audioName() else FileNaming.videoName()
            val name = stamp.substringBeforeLast('.') + "." + file.extension
            if (b2) {
                val path = "$folder/" + unusedOnB2(folder, name)
                applicationContext.putOnB2(Uri.fromFile(file), path)
                // The list shows the title, not the time in the file's name. Sound is read from the file itself.
                c.db.files().get(path)?.takeIf { it.kind != 2 }?.let { f ->
                    c.db.files().setMetadata(path, title, f.artist, f.album, f.albumKey, f.artistKey, f.trackNo, f.durationMs, f.artPath, f.metaState)
                }
            } else {
                if (!StorageAccess.granted(applicationContext)) throw UserError("No access to local://")
                toPhone(file, File(StorageAccess.volumes(applicationContext).first().root, folder), name)
            }
            c.net.markSaved(id)
            dir.deleteRecursively()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (b2 && e is IOException && runAttemptCount < 3) return@withContext Result.retry()
            c.notices.post("$title: ${ErrorText.of(e)}")
            Result.success()
        }
    }

    private suspend fun unusedOnB2(folder: String, name: String): String {
        val files = (applicationContext as App).container.db.files()
        var free = name
        val taken = mutableSetOf<String>()
        while (files.get("$folder/$free") != null) {
            taken += free
            free = FileNaming.unique(name) { it in taken }
        }
        return free
    }

    private fun toPhone(file: File, folder: File, name: String) {
        if (!folder.isDirectory && !folder.mkdirs()) throw UserError("The folder ${folder.name} could not be made")
        val target = File(folder, FileNaming.unique(name) { File(folder, it).exists() })
        // The cache and the shared storage are different volumes: copied under another name, then renamed.
        val part = File(target.path + ".part")
        try {
            file.copyTo(part, overwrite = true)
            if (!part.renameTo(target)) throw IOException("Could not save the file")
        } finally {
            part.delete()
        }
        MediaScannerConnection.scanFile(applicationContext, arrayOf(target.absolutePath), null, null)
    }

    /** Downloads given up on a day ago or more, such as stopped ones. */
    private fun dropOld(cache: File, keep: File) {
        cache.listFiles().orEmpty().filter { it != keep && System.currentTimeMillis() - it.lastModified() > DAY }
            .forEach { it.deleteRecursively() }
    }

    private companion object {
        const val FOLDER = "net"
        const val NOTIFICATION = 7000
        const val DAY = 24L * 60 * 60 * 1000
    }
}
