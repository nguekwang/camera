package dev.nguekwang.unitas.data.work

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters

/**
 * The workers moved from dev.nguekwang.media (before 0.35.0) and dev.nguekwang.camera (before
 * 0.41.0) to dev.nguekwang.unitas. Work queued by an older version is stored under the old class
 * names; this starts it with the new classes, so a pending sync, download or upload is not lost on
 * the update.
 */
object MovedWorkers : WorkerFactory() {
    private val OLD = listOf("dev.nguekwang.media.", "dev.nguekwang.camera.")
    private const val NEW = "dev.nguekwang.unitas."

    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? {
        val name = moved(workerClassName)
        val cls = runCatching { Class.forName(name).asSubclass(ListenableWorker::class.java) }.getOrNull() ?: return null
        return cls.getDeclaredConstructor(Context::class.java, WorkerParameters::class.java)
            .newInstance(appContext, workerParameters)
    }

    /** The class name a worker has now. */
    fun moved(workerClassName: String): String =
        OLD.firstOrNull { workerClassName.startsWith(it) }?.let { NEW + workerClassName.removePrefix(it) } ?: workerClassName
}
