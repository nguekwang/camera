package dev.nguekwang.vnitas.data.work

import dev.nguekwang.vnitas.data.local.AppHistory
import dev.nguekwang.vnitas.data.local.HistoryEntry
import dev.nguekwang.vnitas.data.local.DownloadPlace
import dev.nguekwang.vnitas.data.settings.SYNC_INTERVAL_HOURS
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.nguekwang.vnitas.App
import dev.nguekwang.vnitas.R
import dev.nguekwang.vnitas.core.ErrorText
import dev.nguekwang.vnitas.core.MediaTypes
import dev.nguekwang.vnitas.core.StorageFullException
import dev.nguekwang.vnitas.data.SyncEngine
import dev.nguekwang.vnitas.data.SyncStore
import dev.nguekwang.vnitas.data.db.Download
import dev.nguekwang.vnitas.data.db.DownloadStatus
import dev.nguekwang.vnitas.data.db.Folder
import dev.nguekwang.vnitas.data.db.MediaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@UnstableApi
object WorkScheduler {
    private const val SYNC_PERIODIC = "sync-periodic"
    private const val SYNC_NOW = "sync-now"
    private const val METADATA = "metadata"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun syncNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            SYNC_NOW, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network).build(),
        )
    }

    /** Always on, every [SYNC_INTERVAL_HOURS] hours. */
    fun schedulePeriodic(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            SYNC_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SyncWorker>(SYNC_INTERVAL_HOURS.toLong(), TimeUnit.HOURS).setConstraints(network).build(),
        )
    }

    fun readMetadata(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            METADATA, ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<MetadataWorker>().setConstraints(network).build(),
        )
    }

    fun download(context: Context, path: String) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "download:$path", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(network)
                .setInputData(workDataOf("path" to path))
                .addTag("download")
                .build(),
        )
    }

    fun cancelDownload(context: Context, path: String) {
        WorkManager.getInstance(context).cancelUniqueWork("download:$path")
    }

    fun upload(context: Context, uri: Uri, targetPath: String) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "upload:$targetPath", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<UploadWorker>()
                .setConstraints(network)
                .setInputData(workDataOf("uri" to uri.toString(), "path" to targetPath))
                .addTag("upload")
                .build(),
        )
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(TRANSFER_CHANNEL, "Transfers", NotificationManager.IMPORTANCE_LOW))
    }

    const val TRANSFER_CHANNEL = "transfers"
}

@UnstableApi
private fun Context.container() = (applicationContext as App).container

@UnstableApi
private class RoomSyncStore(private val context: Context) : SyncStore {
    private val db = context.container().db
    override suspend fun existing(paths: List<String>): Map<String, MediaFile> =
        db.files().getMany(paths).associateBy { it.path }
    override suspend fun upsertFiles(files: List<MediaFile>) = db.files().upsert(files)
    override suspend fun touch(file: MediaFile, gen: Long) =
        db.files().touch(file.path, gen, file.size, file.modified, file.contentType)
    override suspend fun upsertFolders(folders: List<Folder>) = db.folders().upsert(folders)
    override suspend fun deleteFilesOlderThan(gen: Long) = db.files().deleteOlderThan(gen)
    override suspend fun deleteFoldersOlderThan(gen: Long) = db.folders().deleteOlderThan(gen)
}

/** Mirrors the bucket listing into Room (manual and periodic sync). */
@UnstableApi
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container()
        val bucket = c.settings.current().bucket
        return try {
            val api = c.api()
            val engine = SyncEngine(
                list = { start, limit -> api.list(start = start, limit = limit) },
                store = RoomSyncStore(applicationContext),
            )
            val gen = System.currentTimeMillis()
            val r = engine.run(gen) { n -> setProgress(workDataOf("files" to n)) }
            c.settings.setSyncResult(System.currentTimeMillis(), "")
            c.history.add(HistoryEntry(AppHistory.B2, "sync", ok = true, account = bucket, files = r.files, removed = r.removed))
            WorkScheduler.readMetadata(applicationContext)
            Result.success()
        } catch (e: Exception) {
            c.settings.setSyncResult(System.currentTimeMillis(), ErrorText.sync(e))
            // Before a key is set there is nothing to connect to, so nothing to keep.
            if (e !is dev.nguekwang.vnitas.core.NotConfiguredException) {
                c.history.add(HistoryEntry(AppHistory.B2, "sync", ok = false, account = bucket, error = ErrorText.of(e)))
            }
            // Worth another try: a broken connection, and B2 being busy. Any other answer of B2 stays the same.
            val passing = if (e is dev.nguekwang.vnitas.core.ApiException) e.status == 503 else e is java.io.IOException
            if (runAttemptCount < 3 && passing) Result.retry() else Result.failure()
        }
    }
}

/** Reads title, artist, album, track, duration and album art of music files. */
@UnstableApi
class MetadataWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext.container()
        val dao = c.db.files()
        val sem = Semaphore(3)
        while (!isStopped) {
            val batch = dao.needingMetadata(30)
            if (batch.isEmpty()) break
            coroutineScope {
                batch.map { f -> async { sem.withPermit { readOne(f) } } }.awaitAll()
            }
        }
        Result.success()
    }

    private suspend fun readOne(f: MediaFile) {
        val c = applicationContext.container()
        var opened: MediaMetadataRetriever? = null
        try {
            val r = c.repository.openRetriever(f).also { opened = it }
            val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
            val artist = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.trim()
            val album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()
            val track = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.trim()?.toIntOrNull()
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val albumKey = album?.takeIf { it.isNotBlank() } ?: f.albumKey
            val artistKey = artist?.takeIf { it.isNotBlank() } ?: ""
            val art = r.embeddedPicture?.let { saveArt(it, "$artistKey\u0000$albumKey") }
            c.db.files().setMetadata(f.path, title, artist, album, albumKey, artistKey, track, duration, art, 1)
        } catch (e: Exception) {
            c.db.files().setMetadata(f.path, null, null, null, f.albumKey, "", null, null, null, 2)
        } finally {
            runCatching { opened?.release() }
        }
    }

    private fun saveArt(bytes: ByteArray, key: String): String? {
        val dir = applicationContext.container().artDir
        val name = dev.nguekwang.vnitas.core.Hash.sha1Hex(key) + ".jpg"
        val out = File(dir, name)
        if (out.exists()) return out.absolutePath
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > 1024 || opts.outHeight / sample > 1024) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val tmp = File(dir, "$name.tmp")
        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
        return if (tmp.renameTo(out)) out.absolutePath else null
    }
}

/** Downloads one file into local://remote (the same folders as on B2) for offline use. Resumes with Range. */
@UnstableApi
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = foreground("\u2193", 0, 0)

    private fun foreground(title: String, done: Long, total: Long): ForegroundInfo {
        WorkScheduler.ensureChannel(applicationContext)
        val n = NotificationCompat.Builder(applicationContext, WorkScheduler.TRANSFER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle(title)
            .setOngoing(true)
            .setProgress(100, if (total > 0) (done * 100 / total).toInt() else 0, total <= 0)
            .build()
        val id = 2000 + (inputData.getString("path")?.hashCode() ?: 0).and(0xfff)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(id, n)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext.container()
        val path = inputData.getString("path") ?: return@withContext Result.failure()
        val file = c.db.files().get(path) ?: return@withContext Result.failure()
        val dao = c.db.downloads()
        // Same folders as on B2, in local://remote (see DownloadPlace).
        val target = DownloadPlace.target(applicationContext, path)
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        dao.upsert(Download(path, target.absolutePath, DownloadStatus.RUNNING, part.length(), file.size, null, System.currentTimeMillis()))
        runCatching { setForeground(foreground("\u2193 " + file.name, part.length(), file.size)) }
        try {
            val free = StatFs(target.parentFile!!.path).availableBytes
            val need = file.size - part.length()
            if (need > free - 50L * 1024 * 1024) throw StorageFullException(need)
            val url = c.downloadAuth.urlFor(c.mediaBaseUrl(), path)
            val req = Request.Builder().url(url).apply {
                if (part.length() > 0) header("Range", "bytes=${part.length()}-")
            }.build()
            c.mediaHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw dev.nguekwang.vnitas.core.ApiException(resp.code, "download", "HTTP ${resp.code}")
                val append = resp.code == 206
                var done = if (append) part.length() else 0L
                var lastReport = 0L
                FileOutputStream(part, append).use { out ->
                    val src = resp.body.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isStopped) return@withContext Result.failure()
                        val n = src.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 700) {
                            lastReport = now
                            dao.update(path, DownloadStatus.RUNNING, done, file.size, null)
                            runCatching { setForeground(foreground("\u2193 " + file.name, done, file.size)) }
                        }
                    }
                }
            }
            if (!part.renameTo(target)) throw java.io.IOException("Could not save the file")
            dao.update(path, DownloadStatus.DONE, target.length(), target.length(), null)
            // So that other apps (gallery, music players) see it too.
            if (dev.nguekwang.vnitas.data.local.StorageAccess.granted(applicationContext)) {
                android.media.MediaScannerConnection.scanFile(applicationContext, arrayOf(target.absolutePath), null, null)
            }
            Result.success()
        } catch (e: Exception) {
            dao.update(path, DownloadStatus.FAILED, part.length(), file.size, ErrorText.of(e))
            Result.failure()
        }
    }
}

/** Uploads a file picked from the device to the bucket (through the API server). */
@UnstableApi
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        WorkScheduler.ensureChannel(applicationContext)
        val n = NotificationCompat.Builder(applicationContext, WorkScheduler.TRANSFER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_transfer)
            .setContentTitle("\u2191 " + MediaTypes.nameOf(inputData.getString("path") ?: ""))
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        val id = 3000 + (inputData.getString("path")?.hashCode() ?: 0).and(0xfff)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(id, n)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext.container()
        val uri = Uri.parse(inputData.getString("uri") ?: return@withContext Result.failure())
        val path = inputData.getString("path") ?: return@withContext Result.failure()
        runCatching { setForeground(getForegroundInfo()) }
        try {
            applicationContext.putOnB2(uri, path)
            Result.success()
        } catch (e: Exception) {
            c.notices.post(ErrorText.of(e))
            Result.failure(workDataOf("error" to ErrorText.of(e)))
        }
    }
}

/** Sends the file or document at [uri] to [path] on B2 and puts it in the library's list. Every upload goes through here. */
@UnstableApi
suspend fun Context.putOnB2(uri: Uri, path: String) {
    val c = container()
    val cr = contentResolver
    // file:// is a file of this phone; content:// a file of an event folder chosen by an older version.
    val size = if (uri.scheme == "file") {
        java.io.File(uri.path ?: "").let { if (it.isFile) it.length() else -1L }
    } else cr.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cur ->
        if (cur.moveToFirst() && !cur.isNull(0)) cur.getLong(0) else -1L
    } ?: -1L
    if (size < 0) throw dev.nguekwang.vnitas.core.UserError("File size is unknown")
    val type = if (uri.scheme == "file") {
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(MediaTypes.extension(path))
    } else cr.getType(uri)
    val body = object : RequestBody() {
        override fun contentType() = type?.toMediaTypeOrNull()
        override fun contentLength() = size
        override fun writeTo(sink: BufferedSink) {
            cr.openInputStream(uri)!!.source().use { sink.writeAll(it) }
        }
    }
    val dto = c.api().upload(path, body)
    val gen = System.currentTimeMillis()
    c.db.files().upsert(listOf(SyncEngine.toEntity(dto, gen)))
    c.db.folders().upsert(MediaTypes.ancestors(dto.name).map { Folder(it, MediaTypes.parentOf(it), MediaTypes.nameOf(it), gen) })
    if (MediaTypes.kindOf(dto.name).code == 2) WorkScheduler.readMetadata(this)
}
