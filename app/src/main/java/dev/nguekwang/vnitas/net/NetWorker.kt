package dev.nguekwang.vnitas.net

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.FileNaming
import dev.nguekwang.vnitas.MainActivity
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.Hash
import dev.nguekwang.vnitas.core.UserError
import dev.nguekwang.vnitas.data.local.StorageAccess
import dev.nguekwang.vnitas.data.work.WorkScheduler
import dev.nguekwang.vnitas.data.work.putOnB2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * The saves of the indago tab, one after another in the background. The list of what is still to
 * do is kept by [NetStore], so it outlives the app's process.
 *
 * A stream of some hours takes hours to save, and Android stops ordinary background work after ten
 * minutes (six hours a day with a notice). So from Android 14 the saves run as a data transfer the
 * user started ([NetJobService]), which has no such limit; [NetWorker] does them on older phones and
 * when Android refuses the other. A notice tells when all of them have ended.
 */
@UnstableApi
object NetQueue {
    private const val WORK = "net"
    private const val JOB = 1
    private const val NAMESPACE = "net"
    private const val TRIES = 3
    const val NOTIFICATION = 7000
    private const val NOTIFICATION_DONE = 7001

    /** The entry on its way and how far it is. */
    private val progress = MutableStateFlow<Pair<String, Float>?>(null)
    private val working = Mutex()
    private val tally = NetTally()

    private fun store(context: Context) = (context.applicationContext as App).container.net

    fun add(context: Context, items: List<NetItem>, audio: Boolean, b2: Boolean) {
        store(context).enqueue(items.map { NetJob(it.id, it.url, it.title.take(300), it.channel.take(100), it.part, audio, b2) })
        start(context)
    }

    /** What is waiting or being saved: the entry's id to how far it is (0 while it waits). */
    fun running(context: Context): Flow<Map<String, Float>> =
        store(context).queue.combine(progress) { queue, p -> queue.associate { it.id to if (p?.first == it.id) p.second else 0f } }

    /** Stops the one being saved and drops the ones that wait. What is saved already stays. */
    fun cancel(context: Context) {
        store(context).clearQueue()
        tally.take()
        if (Build.VERSION.SDK_INT >= 34) jobs(context).cancel(JOB)
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    /** Goes on with what an earlier run of the app left undone. Called when the app comes to the front. */
    fun resume(context: Context) {
        if (store(context).queue.value.isNotEmpty()) start(context)
    }

    private fun start(context: Context) {
        if (working.isLocked) return
        if (Build.VERSION.SDK_INT >= 34 && schedule(context)) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<NetWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    // In a namespace of its own: WorkManager numbers its jobs too.
    @RequiresApi(34)
    private fun jobs(context: Context) = context.getSystemService(JobScheduler::class.java).forNamespace(NAMESPACE)

    /** False when Android does not allow it, as when the app is not on screen. */
    @RequiresApi(34)
    private fun schedule(context: Context): Boolean = runCatching {
        val job = JobInfo.Builder(JOB, ComponentName(context, NetJobService::class.java))
            .setUserInitiated(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .build()
        jobs(context).schedule(job) == JobScheduler.RESULT_SUCCESS
    }.getOrDefault(false)

    /** The notice Android asks for while a save runs. */
    fun notice(context: Context, title: String): Notification {
        WorkScheduler.ensureChannel(context)
        return NotificationCompat.Builder(context, WorkScheduler.TRANSFER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle("\u2193 $title".trim())
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
    }

    /**
     * Does every save that waits, one after another, and tells when all have ended. [show] is
     * called with the title of each as it starts. Only one runs at a time: a second call returns at once.
     */
    suspend fun drain(context: Context, show: suspend (String) -> Unit) {
        val app = context.applicationContext
        val c = (app as App).container
        // Asked again after the lock is given back: one added in that moment is not left waiting.
        while (c.net.queue.value.isNotEmpty()) {
            if (!working.tryLock()) return
            try {
                while (true) {
                    val job = c.net.queue.value.firstOrNull() ?: break
                    show(job.title)
                    val error = attempt(app, job)
                    // Stopped with the button while it ran: nothing is told about it.
                    if (c.net.queue.value.none { it.id == job.id }) continue
                    c.net.dequeue(job.id)
                    tally.add(job.title, error)
                    if (error != null) c.notices.post("${job.title}: $error")
                }
            } finally {
                progress.value = null
                working.unlock()
            }
        }
        tell(app)
    }

    /** Null when [job] was saved, else why not. A lost connection on the way to B2 is tried again. */
    private suspend fun attempt(context: Context, job: NetJob): String? {
        var tries = 0
        while (true) {
            try {
                NetSave.save(context, job) { progress.value = job.id to it }
                return null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!(job.b2 && e is IOException && ++tries < TRIES)) return ErrorText.of(e)
                delay(tries * 30_000L)
            }
        }
    }

    /** The notice that all saves have ended: how many were saved, and which were not and why. */
    private fun tell(context: Context) {
        val (title, text) = tally.take() ?: return
        WorkScheduler.ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, WorkScheduler.TRANSFER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle(title)
            .apply { if (text != null) setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)) }
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Without the permission Android shows nothing, and nothing fails.
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_DONE, n)
    }
}

/** What the saves since the last notice came to. */
class NetTally {
    private val saved = ArrayList<String>()
    private val failed = ArrayList<String>()

    @Synchronized
    fun add(title: String, error: String?) {
        if (error == null) saved += title else failed += "$title: $error"
    }

    /**
     * The title and the longer text of the notice, and starts anew; null when there is nothing to
     * tell. One saved entry is named, more are counted; each one that failed is named with its reason.
     */
    @Synchronized
    fun take(): Pair<String, String?>? {
        if (saved.isEmpty() && failed.isEmpty()) return null
        val ok = when (saved.size) { 0 -> null; 1 -> "\u2713 ${saved[0]}"; else -> "\u2713 ${saved.size}" }
        val alone = ok == null && failed.size == 1
        val bad = when { failed.isEmpty() -> null; alone -> "! ${failed[0]}"; else -> "! ${failed.size}" }
        val text = if (failed.isEmpty() || alone) null else failed.joinToString("\n")
        saved.clear()
        failed.clear()
        return listOfNotNull(ok, bad).joinToString("  ") to text
    }
}

/**
 * The saves as a data transfer the user started (from Android 14): Android lets it run as long as
 * it takes, with its notice, and starts it again after the network came back.
 */
@UnstableApi
@RequiresApi(34)
class NetJobService : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        fun show(title: String) = setNotification(params, NetQueue.NOTIFICATION, NetQueue.notice(this, title), JOB_END_NOTIFICATION_POLICY_REMOVE)
        show("")
        work = (application as App).container.appScope.launch(Dispatchers.IO) {
            try {
                NetQueue.drain(this@NetJobService) { show(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            jobFinished(params, false)
        }
        return true
    }

    /** True: Android starts it again when it can, for what is left. */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        // Stopped by the user in Android's list of running apps: the same as the stop button.
        if (params.stopReason == JobParameters.STOP_REASON_USER) NetQueue.cancel(this)
        return (application as App).container.net.queue.value.isNotEmpty()
    }
}

/** The saves as ordinary background work: before Android 14, and when Android refuses [NetJobService]. */
@UnstableApi
class NetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private fun info(title: String): ForegroundInfo {
        val n = NetQueue.notice(applicationContext, title)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NetQueue.NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NetQueue.NOTIFICATION, n)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = info("")

    override suspend fun doWork(): Result {
        // Queued by an older version, which kept one piece of work for each save.
        inputData.getString("id")?.let { id ->
            (applicationContext as App).container.net.enqueue(
                listOf(
                    NetJob(
                        id, inputData.getString("url") ?: return Result.success(), inputData.getString("title").orEmpty(),
                        inputData.getString("channel").orEmpty(), inputData.getInt("part", 0),
                        inputData.getBoolean("audio", false), inputData.getBoolean("b2", false),
                    ),
                ),
            )
        }
        runCatching { setForeground(info("")) }
        NetQueue.drain(applicationContext) { title -> runCatching { setForeground(info(title)) } }
        return Result.success()
    }
}

/**
 * Saves one entry: yt-dlp writes it into the app's cache, then it moves to
 * local://net/YYYYMMDD_{channel}/ or goes to B2 under the same folders.
 */
@UnstableApi
object NetSave {
    suspend fun save(context: Context, job: NetJob, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val c = (context.applicationContext as App).container
        val cache = File(context.cacheDir, "net")
        val dir = File(cache, Hash.sha1Hex("${job.id} ${job.audio}"))
        dropOld(cache, keep = dir)
        val done = File(dir, "done")
        // Downloaded in an earlier try, and only the way to B2 failed.
        val file = done.takeIf { it.exists() }?.let { File(dir, it.readText()) }?.takeIf { it.exists() }
            ?: c.ytDlp.download(job.url, job.part, job.audio, dir, progress).also { done.writeText(it.name) }
        val folder = "$FOLDER/" + FileNaming.eventFolder(FileNaming.eventName(job.channel) ?: FOLDER)
        val stamp = if (job.audio) FileNaming.audioName() else FileNaming.videoName()
        val name = stamp.substringBeforeLast('.') + "." + file.extension
        if (job.b2) {
            val path = "$folder/" + unusedOnB2(context, folder, name)
            context.putOnB2(Uri.fromFile(file), path)
            // The list shows the title, not the time in the file's name. Sound is read from the file itself.
            c.db.files().get(path)?.takeIf { it.kind != 2 }?.let { f ->
                c.db.files().setMetadata(path, job.title, f.artist, f.album, f.albumKey, f.artistKey, f.trackNo, f.durationMs, f.artPath, f.metaState)
            }
        } else {
            if (!StorageAccess.granted(context)) throw UserError("No access to local://")
            toPhone(context, file, File(StorageAccess.volumes(context).first().root, folder), name)
        }
        c.net.markSaved(job.id)
        dir.deleteRecursively()
        Unit
    }

    private suspend fun unusedOnB2(context: Context, folder: String, name: String): String {
        val files = (context.applicationContext as App).container.db.files()
        var free = name
        val taken = mutableSetOf<String>()
        while (files.get("$folder/$free") != null) {
            taken += free
            free = FileNaming.unique(name) { it in taken }
        }
        return free
    }

    private fun toPhone(context: Context, file: File, folder: File, name: String) {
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
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
    }

    /** Downloads given up on a day ago or more, such as stopped ones. */
    private fun dropOld(cache: File, keep: File) {
        cache.listFiles().orEmpty().filter { it != keep && System.currentTimeMillis() - it.lastModified() > DAY }
            .forEach { it.deleteRecursively() }
    }

    private const val FOLDER = "net"
    private const val DAY = 24L * 60 * 60 * 1000
}
