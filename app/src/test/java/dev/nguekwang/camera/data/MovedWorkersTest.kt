package dev.nguekwang.camera.data

import dev.nguekwang.camera.data.work.MovedWorkers
import org.junit.Assert.assertEquals
import org.junit.Test

/** Work queued by versions before 0.35.0 is stored under dev.nguekwang.media names. */
class MovedWorkersTest {
    @Test fun oldWorkerNamesMoveToTheOnePackage() {
        assertEquals(dev.nguekwang.camera.data.work.SyncWorker::class.java.name, MovedWorkers.moved("dev.nguekwang.media.data.work.SyncWorker"))
        assertEquals("dev.nguekwang.camera.data.work.UploadWorker", MovedWorkers.moved("dev.nguekwang.camera.data.work.UploadWorker"))
        assertEquals("androidx.work.impl.workers.ConstraintTrackingWorker", MovedWorkers.moved("androidx.work.impl.workers.ConstraintTrackingWorker"))
    }
}
