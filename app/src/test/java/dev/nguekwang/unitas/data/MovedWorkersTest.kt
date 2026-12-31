package dev.nguekwang.unitas.data

import dev.nguekwang.unitas.data.work.MovedWorkers
import org.junit.Assert.assertEquals
import org.junit.Test

/** Work queued by older versions is stored under dev.nguekwang.media or dev.nguekwang.camera names. */
class MovedWorkersTest {
    @Test fun oldWorkerNamesMoveToTheOnePackage() {
        assertEquals(dev.nguekwang.unitas.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.media.data.work.SyncWorker"))
        assertEquals(dev.nguekwang.unitas.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.camera.data.work.SyncWorker"))
        assertEquals("dev.nguekwang.unitas.data.work.UploadWorker", MovedWorkers.moved("dev.nguekwang.unitas.data.work.UploadWorker"))
        assertEquals("androidx.work.impl.workers.ConstraintTrackingWorker", MovedWorkers.moved("androidx.work.impl.workers.ConstraintTrackingWorker"))
    }
}
