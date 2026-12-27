package dev.nguekwang.camera

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import java.io.File

/** Snaps (photos, videos and audio) live in app-private storage and are deleted when the app is closed. */
object Snaps {
    private val kinds = setOf("jpg", "mp4", "m4a")

    fun dir(context: Context): File = File(context.filesDir, "snaps").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.extension in kinds }
            ?.sortedBy { it.name } ?: emptyList()

    fun isPhoto(file: File) = file.extension == "jpg"

    fun isAudio(file: File) = file.extension == "m4a"

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }
}

/** Runs while snaps exist so that swiping the app away from recents deletes them. */
class SnapCleaner : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        Snaps.clear(this)
        stopSelf()
    }

    companion object {
        fun start(context: Context) {
            runCatching { context.startService(Intent(context, SnapCleaner::class.java)) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SnapCleaner::class.java))
        }
    }
}
