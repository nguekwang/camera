package dev.nguekwang.camera

import android.content.Context
import java.io.File

/**
 * Snaps (photos, videos and audio) live in app-private storage and are deleted 7 days after they
 * were taken (the owner's choice for everything temporary, 2026-12-31; screenshots and screen
 * recordings outside an event are kept the same 7 days). They can be deleted sooner in the list.
 */
object Snaps {
    private val kinds = setOf("jpg", "mp4", "m4a")

    fun dir(context: Context): File = File(context.filesDir, "snaps").apply { mkdirs() }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.extension in kinds }
            ?.sortedBy { it.name } ?: emptyList()

    fun isPhoto(file: File) = file.extension == "jpg"

    fun isAudio(file: File) = file.extension == "m4a"

    /** How long a snap is kept. */
    const val KEEP_MS = 7L * 24 * 60 * 60 * 1000

    /** Deletes the snaps older than [KEEP_MS]. */
    fun purge(context: Context, now: Long = System.currentTimeMillis()) {
        dir(context).listFiles()?.forEach { if (now - it.lastModified() >= KEEP_MS) it.delete() }
    }
}
