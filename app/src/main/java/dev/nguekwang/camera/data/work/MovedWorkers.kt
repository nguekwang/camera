package dev.nguekwang.camera.data.work

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters

/**
 * The workers moved from dev.nguekwang.media to dev.nguekwang.camera (0.35.0). Work queued by an
 * older version is stored under the old class names; this starts it with the new classes, so a
 * pending sync, download or upload is not lost on the update.
 */
object MovedWorkers : WorkerFactory() {
    private const val OLD = "dev.nguekwang.media."
    private const val NEW = "dev.nguekwang.camera."

    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? {
        val name = moved(workerClassName)
        val cls = runCatching { Class.forName(name).asSubclass(ListenableWorker::class.java) }.getOrNull() ?: return null
        return cls.getDeclaredConstructor(Context::class.java, WorkerParameters::class.java)
            .newInstance(appContext, workerParameters)
    }

    /** The class name a worker has now. */
    fun moved(workerClassName: String): String =
        if (workerClassName.startsWith(OLD)) NEW + workerClassName.removePrefix(OLD) else workerClassName
}
